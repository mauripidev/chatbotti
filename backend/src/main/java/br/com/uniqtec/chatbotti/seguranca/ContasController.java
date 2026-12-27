package br.com.uniqtec.chatbotti.seguranca;

import java.util.*;
import java.security.Principal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/admin")
class ContasController {
    private final JdbcTemplate db;
    private final PasswordEncoder encoder;
    private final int dias;
    private static final String LOGIN="[a-z][a-z0-9._-]{2,59}";

    ContasController(JdbcTemplate db,PasswordEncoder encoder,@Value("${chatbotti.retencao.dias}") int dias) {
        this.db=db;
        this.encoder=encoder;
        if (dias<1) throw new IllegalArgumentException("Prazo de retenção inválido");
        this.dias=dias;
    }

    @Bean
    static ApplicationRunner primeiraConta(JdbcTemplate db,PasswordEncoder encoder,TransactionTemplate tx,
            @Value("${chatbotti.admin.inicial}") String login,
            @Value("${chatbotti.admin.senha-inicial}") String senha) {
        return args->tx.executeWithoutResult(status->{
            if (login.isBlank() && senha.isBlank()) return;
            db.execute("lock table usuarios in share row exclusive mode");
            if (db.queryForObject("select exists(select from usuarios)",Boolean.class)) return;
            if (!login.matches(LOGIN) || !aceita(senha))
                throw new IllegalStateException("Configuração da primeira conta inválida");
            db.update("insert into usuarios(login,senha_hash,perfil) values(?,?,'ADMIN')",login,encoder.encode(senha));
            db.update("insert into eventos_acesso(responsavel,acao,alvo) values(?,'INICIAL',?)",login,login);
        });
    }

    enum Perfil { ADMIN, TECNICO, AUDITOR }
    record Sessao(String login,String perfil,String csrf,boolean configurado) {}
    record Nova(@NotNull @Pattern(regexp=LOGIN) String login,@NotNull Perfil perfil,String senha) {
        @Override public String toString() { return "Nova conta"; }
    }
    record Mudanca(@Positive long versao,@NotNull Perfil perfil,@NotNull Boolean ativo,String senha) {
        @Override public String toString() { return "Atualização de conta"; }
    }

    private static boolean aceita(String senha) {
        return senha!=null && !senha.isBlank() && senha.length()>=15 && senha.length()<=128;
    }

    @GetMapping("/sessao")
    Sessao sessao(Authentication auth,CsrfToken csrf) {
        String perfil=auth==null?null:auth.getAuthorities().stream().map(a->a.getAuthority())
            .filter(a->a.startsWith("ROLE_")).map(a->a.substring(5)).findFirst().orElse(null);
        return new Sessao(auth==null?null:auth.getName(),perfil,csrf.getToken(),
            db.queryForObject("select exists(select from usuarios)",Boolean.class));
    }

    @GetMapping("/usuarios")
    Map<String,Object> usuarios() {
        return Map.of("contas",db.queryForList("select login,perfil,ativo,versao from usuarios order by login"),
            "eventos",db.queryForList("select instante,responsavel,acao,alvo from eventos_acesso order by id desc limit 50"),
            "dias",dias,"paraRevisar",db.queryForObject("""
                select count(*) from atendimentos where encerrado_em < now()-make_interval(days=>?)
                """,Long.class,dias));
    }

    @PostMapping("/usuarios")
    @Transactional
    void criar(@Valid @RequestBody Nova conta,Principal autor) {
        if (!aceita(conta.senha())) throw new ResponseStatusException(BAD_REQUEST);
        if (db.update("insert into usuarios(login,senha_hash,perfil) values(?,?,?) on conflict do nothing",
                conta.login(),encoder.encode(conta.senha()),conta.perfil().name())!=1)
            throw new ResponseStatusException(CONFLICT);
        db.update("insert into eventos_acesso(responsavel,acao,alvo) values(?,?,?)",
            autor.getName(),"CRIAR_"+conta.perfil(),conta.login());
    }

    @PutMapping("/usuarios/{login}")
    @Transactional
    void alterar(@PathVariable String login,@Valid @RequestBody Mudanca m,Principal autor) {
        if (autor.getName().equals(login) || (m.senha()!=null && !aceita(m.senha())))
            throw new ResponseStatusException(BAD_REQUEST);
        db.execute("lock table usuarios in share row exclusive mode");
        if (!db.queryForObject("select exists(select from usuarios where login=? and ativo and perfil='ADMIN')",
                Boolean.class,autor.getName())) throw new ResponseStatusException(FORBIDDEN);
        if (db.update("""
            update usuarios set perfil=?,ativo=?,versao=versao+1,senha_hash=coalesce(?,senha_hash)
            where login=? and versao=?
            """,m.perfil().name(),m.ativo(),m.senha()==null?null:encoder.encode(m.senha()),login,m.versao())!=1)
            throw new ResponseStatusException(CONFLICT);
        db.update("insert into eventos_acesso(responsavel,acao,alvo) values(?,?,?)",autor.getName(),
            (m.ativo()?"ATIVO_":"INATIVO_")+m.perfil()+(m.senha()==null?"":"_NOVA_SENHA"),login);
    }
}
