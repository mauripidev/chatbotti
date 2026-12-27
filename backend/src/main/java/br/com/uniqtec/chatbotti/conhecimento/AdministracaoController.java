package br.com.uniqtec.chatbotti.conhecimento;

import java.util.*;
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
    Importador.Relatorio importar() { return importador.executar(arquivo,false); }

    @GetMapping("/importacoes")
    List<Map<String,Object>> historico() {
        return db.queryForList("select * from importacoes_planilha order by id desc limit 20");
    }

    @GetMapping("/problemas")
    List<Map<String,Object>> listar() {
        return db.queryForList("select id_origem,descricao,ativo,versao from problemas order by id_origem");
    }

    @GetMapping("/problemas/{origem}")
    @Transactional(readOnly=true,isolation=org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    Map<String,Object> detalhe(@PathVariable long origem) {
        var registros=db.queryForList("select id,ativo,versao from problemas where id_origem=?",origem);
        if (registros.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        var p=registros.getFirst();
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
    void revisar(@PathVariable long origem,@PathVariable int ordem,@RequestBody @Valid Revisao r) {
        long id=bloquear(origem,r.versao());
        if (db.update("update etapas_solucao set risco=?,revisado=? where problema_id=? and ordem=?",
                r.risco().name(),r.aprovado(),id,ordem)!=1) throw new ResponseStatusException(NOT_FOUND);
        db.update("""
            update problemas set versao=versao+1,revisado=not exists(
              select from etapas_solucao where problema_id=? and (not revisado or risco in ('PENDENTE','ALTO')))
            where id=?
            """,id,id);
        db.update("""
            insert into registros_auditoria(id_origem,versao,acao,ordem,risco,aprovado)
            values(?,?,'REVISAR',?,?,?)
            """,origem,r.versao()+1,ordem,r.risco().name(),r.aprovado());
    }

    @PutMapping("/problemas/{origem}/estado")
    @Transactional
    void alterar(@PathVariable long origem,@RequestBody @Valid Estado estado) {
        long id=bloquear(origem,estado.versao());
        db.update("update problemas set ativo=?,versao=versao+1 where id=?",estado.ativo(),id);
        db.update("insert into registros_auditoria(id_origem,versao,acao) values(?,?,?)",
            origem,estado.versao()+1,estado.ativo()?"ATIVAR":"DESATIVAR");
    }
}
