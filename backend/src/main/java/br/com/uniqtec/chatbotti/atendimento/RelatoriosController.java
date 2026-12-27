package br.com.uniqtec.chatbotti.atendimento;

import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@RestController
@RequestMapping("/api/admin/relatorios")
class RelatoriosController {
    private static final ZoneId ZONA=ZoneId.of("America/Sao_Paulo");
    private static final String PERIODO=" where a.criado_em>=? and a.criado_em<? ";
    private final JdbcTemplate db;

    RelatoriosController(JdbcTemplate db) { this.db=db; }

    record Indicadores(long total,long resolvidos,long encaminhados,long semProblema,
                       Double segundosMedios,long avaliacoes,Double notaMedia) {}
    record Problema(long idOrigem,String descricao,long total,long encaminhados) {}
    record Motivo(String motivo,long total) {}
    record Nota(int nota,long total) {}
    record Relatorio(LocalDate inicio,LocalDate fim,Indicadores indicadores,List<Problema> problemas,
                     List<Motivo> motivos,List<Nota> notas) {}

    @GetMapping
    @Transactional(readOnly=true,isolation=Isolation.REPEATABLE_READ)
    Relatorio consultar(@RequestParam(required=false) LocalDate inicio,@RequestParam(required=false) LocalDate fim) {
        if (fim==null) fim=LocalDate.now(ZONA);
        if (fim.getYear()<1 || fim.getYear()>9999) throw new ResponseStatusException(BAD_REQUEST);
        if (inicio==null) inicio=fim.minusDays(29);
        if (inicio.getYear()<1 || inicio.isAfter(fim)) throw new ResponseStatusException(BAD_REQUEST);
        var de=inicio.atStartOfDay(ZONA).toOffsetDateTime();
        var ate=fim.plusDays(1).atStartOfDay(ZONA).toOffsetDateTime();
        var indicadores=db.queryForObject("""
            select count(*), count(*) filter(where a.estado='RESOLVIDO'),
                count(*) filter(where a.estado='TECNICO'), count(*) filter(where a.id_origem is null),
                avg(extract(epoch from (a.encerrado_em-a.criado_em)))::float8,
                count(v.nota),avg(v.nota)::float8
            from atendimentos a left join avaliacoes v on v.atendimento_id=a.id
            """+PERIODO,(rs,n)->new Indicadores(rs.getLong(1),rs.getLong(2),rs.getLong(3),rs.getLong(4),
                rs.getObject(5,Double.class),rs.getLong(6),rs.getObject(7,Double.class)),de,ate);
        var problemas=db.query("""
            select a.id_origem,p.descricao,count(*),count(*) filter(where a.estado='TECNICO')
            from atendimentos a join problemas p on p.id_origem=a.id_origem
            """+PERIODO+"group by a.id_origem,p.descricao order by count(*) desc,a.id_origem limit 10",
            (rs,n)->new Problema(rs.getLong(1),rs.getString(2),rs.getLong(3),rs.getLong(4)),de,ate);
        var motivos=db.query("select motivo,count(*) from atendimentos a"+PERIODO+
            "and estado='TECNICO' group by motivo order by count(*) desc,motivo",
            (rs,n)->new Motivo(rs.getString(1),rs.getLong(2)),de,ate);
        var notas=db.query("select nota,count(*) from atendimentos a join avaliacoes v on v.atendimento_id=a.id"+
            PERIODO+"group by nota order by nota desc",(rs,n)->new Nota(rs.getInt(1),rs.getLong(2)),de,ate);
        return new Relatorio(inicio,fim,indicadores,problemas,motivos,notas);
    }
}
