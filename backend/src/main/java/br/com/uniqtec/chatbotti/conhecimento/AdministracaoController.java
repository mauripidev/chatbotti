package br.com.uniqtec.chatbotti.conhecimento;

import java.util.*;
import java.security.Principal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/admin")
class AdministracaoController {
    private final JdbcTemplate db;
    private final Importador importador;
    private final Resource arquivo;

    AdministracaoController(JdbcTemplate db,Importador importador,
            @Value("${chatbotti.importacao.arquivo}") Resource arquivo) {
        this.db=db;
        this.importador=importador;
        this.arquivo=arquivo;
    }

    @PostMapping("/importacoes")
    Importador.Relatorio importar(Principal autor) { return importador.executar(arquivo,false,autor.getName()); }

    @GetMapping("/importacoes")
    List<Map<String,Object>> historico(@RequestParam(defaultValue="0") int pagina) {
        if (pagina<0) throw new ResponseStatusException(BAD_REQUEST);
        return db.queryForList("select * from importacoes_planilha order by id desc limit 20 offset ?",pagina*20L);
    }

    @GetMapping("/importacoes/{id}")
    List<Map<String,Object>> alteracoes(@PathVariable long id) {
        return db.queryForList("""
            select id_origem,versao,acao from registros_auditoria
            where importacao_id=? order by id_origem
            """,id);
    }

    @GetMapping("/categorias")
    Map<String,Object> categorias() {
        return Map.of("grupos",db.queryForList("select id,nome from grupos_categoria order by nome"),
            "categorias",db.queryForList("""
                select c.id,c.nome,c.grupo_id,c.versao,count(p.id) total,
                  count(p.id) filter(where p.ativo and p.revisado) liberados
                from categorias c left join problemas p on p.categoria_id=c.id
                group by c.id order by c.nome
                """));
    }

    record Agrupamento(@Positive long versao,@Positive long grupo) {}

    @PutMapping("/categorias/{id}/grupo")
    @Transactional
    void agrupar(@PathVariable long id,@Valid @RequestBody Agrupamento entrada,Principal autor) {
        var anterior=db.queryForList("select grupo_id from categorias where id=? and versao=? for update",
            Long.class,id,entrada.versao());
        if (anterior.isEmpty()) throw new ResponseStatusException(CONFLICT);
        if (anterior.getFirst()==entrada.grupo()) return;
        if (db.update("""
            update categorias set grupo_id=?,versao=versao+1
            where id=? and exists(select from grupos_categoria where id=?)
            """,entrada.grupo(),id,entrada.grupo())!=1) throw new ResponseStatusException(BAD_REQUEST);
        db.update("""
            insert into historico_grupos(categoria_id,versao,grupo_anterior,grupo_novo,responsavel)
            values(?,?,?,?,?)
            """,id,entrada.versao()+1,anterior.getFirst(),entrada.grupo(),autor.getName());
    }

    @GetMapping("/problemas")
    List<Map<String,Object>> listar() {
        return db.queryForList("""
            select p.id_origem,p.descricao,p.ativo,p.versao,p.categoria,p.revisado,
                count(*) filter(where not e.revisado) pendentes,bool_or(e.risco='ALTO') alto
            from problemas p join etapas_solucao e on e.problema_id=p.id
            group by p.id order by p.id_origem
            """);
    }

    @GetMapping("/problemas/{origem}")
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    Map<String,Object> detalhe(@PathVariable long origem) {
        var registros=db.queryForList("select id,descricao,categoria,ativo,versao from problemas where id_origem=?",origem);
        if (registros.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        var p=registros.getFirst();
        p.put("historico",db.queryForList("""
            select instante,versao,acao,ordem,risco,aprovado,importacao_id,responsavel
            from registros_auditoria where id_origem=? order by id desc limit 50
            """,origem));
        p.put("etapas",db.queryForList("""
            select ordem,instrucao,risco,revisado from etapas_solucao where problema_id=? order by ordem
            """,p.remove("id")));
        return p;
    }

    enum Risco { BAIXO, MODERADO, ALTO }
    record Revisao(@Positive long versao,@NotNull Risco risco,@NotNull Boolean aprovado) {}
    record Estado(@Positive long versao,@NotNull Boolean ativo) {}

    private long bloquear(long origem,long versao) {
        var ids=db.queryForList("select id from problemas where id_origem=? and versao=? for update",
            Long.class,origem,versao);
        if (ids.isEmpty()) throw new ResponseStatusException(CONFLICT);
        return ids.getFirst();
    }

    @PutMapping("/problemas/{origem}/etapas/{ordem}")
    @Transactional
    void revisar(@PathVariable long origem,@PathVariable int ordem,@RequestBody @Valid Revisao r,Principal autor) {
        long id=bloquear(origem,r.versao());
        if (db.update("update etapas_solucao set risco=?,revisado=? where problema_id=? and ordem=?",
                r.risco().name(),r.aprovado(),id,ordem)!=1) throw new ResponseStatusException(NOT_FOUND);
        db.update("""
            update problemas set versao=versao+1,revisado=not exists(
              select from etapas_solucao where problema_id=? and (not revisado or risco in ('PENDENTE','ALTO')))
            where id=?
            """,id,id);
        db.update("""
            insert into registros_auditoria(id_origem,versao,acao,ordem,risco,aprovado,responsavel)
            values(?,?,'REVISAR',?,?,?,?)
            """,origem,r.versao()+1,ordem,r.risco().name(),r.aprovado(),autor.getName());
    }

    @PutMapping("/problemas/{origem}/estado")
    @Transactional
    void alterar(@PathVariable long origem,@RequestBody @Valid Estado estado,Principal autor) {
        long id=bloquear(origem,estado.versao());
        db.update("update problemas set ativo=?,versao=versao+1 where id=?",estado.ativo(),id);
        db.update("insert into registros_auditoria(id_origem,versao,acao,responsavel) values(?,?,?,?)",
            origem,estado.versao()+1,estado.ativo()?"ATIVAR":"DESATIVAR",autor.getName());
    }
}
