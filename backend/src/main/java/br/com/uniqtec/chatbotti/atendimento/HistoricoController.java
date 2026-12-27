package br.com.uniqtec.chatbotti.atendimento;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/admin/atendimentos")
@Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
class HistoricoController {
    private static final int TAMANHO=20;
    private static final ZoneId ZONA=ZoneId.of("America/Sao_Paulo");
    private final JdbcTemplate db;

    HistoricoController(JdbcTemplate db) { this.db=db; }

    record Pagina(long total,List<Map<String,Object>> itens) {}

    @GetMapping
    Pagina listar(@RequestParam(required=false) Atendimentos.EstadoFluxo estado,
                  @RequestParam(required=false) Long origem,
                  @RequestParam(required=false) UUID id,
                  @RequestParam(required=false) LocalDate inicio,
                  @RequestParam(required=false) LocalDate fim,
                  @RequestParam(defaultValue="0") int pagina) {
        if (pagina<0 || (inicio!=null && fim!=null && inicio.isAfter(fim)))
            throw new ResponseStatusException(BAD_REQUEST);
        var filtros=new StringBuilder(" from atendimentos where true");
        var valores=new ArrayList<Object>();
        if (estado!=null) { filtros.append(" and estado=?"); valores.add(estado.name()); }
        if (origem!=null) { filtros.append(" and id_origem=?"); valores.add(origem); }
        if (id!=null) { filtros.append(" and id=?"); valores.add(id); }
        if (inicio!=null) { filtros.append(" and criado_em>=?"); valores.add(inicio.atStartOfDay(ZONA).toOffsetDateTime()); }
        if (fim!=null) { filtros.append(" and criado_em<?"); valores.add(fim.plusDays(1).atStartOfDay(ZONA).toOffsetDateTime()); }
        long total=db.queryForObject("select count(*)"+filtros,Long.class,valores.toArray());
        valores.add(TAMANHO);
        valores.add((long)pagina*TAMANHO);
        return new Pagina(total,db.queryForList("""
            select id,id_origem,versao_problema,estado,ordem,motivo,criado_em,encerrado_em
            """+filtros+" order by criado_em desc,id limit ? offset ?",valores.toArray()));
    }

    @GetMapping("/{id}")
    List<Map<String,Object>> eventos(@PathVariable UUID id) {
        var itens=db.queryForList("""
            select revisao,instante,acao,ordem,estado from etapas_atendimento
            where atendimento_id=? order by revisao
            """,id);
        if (itens.isEmpty()) throw new ResponseStatusException(NOT_FOUND);
        return itens;
    }
}
