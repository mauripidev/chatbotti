package br.com.uniqtec.chatbotti.conhecimento;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class BuscaProblemas {
    private final JdbcTemplate db;

    BuscaProblemas(JdbcTemplate db) {
        this.db=db;
    }

    public record Candidato(long idOrigem, long versao, String descricao) {}

    public List<Candidato> selecionar(String relato) {
        // Se nenhum documento contiver todos os termos, buscar aproximações em toda a base ativa.
        return db.query("""
            with consulta as (
                select texto, plainto_tsquery('portuguese',texto) termos
                from (select lower(unaccent(?)) texto) entrada
            ), exatos as (
                select id_origem,versao,descricao,
                    ts_rank_cd(to_tsvector('portuguese',texto_busca),termos,32)
                    + word_similarity(texto,texto_busca) nota
                from problemas cross join consulta
                where ativo and to_tsvector('portuguese',texto_busca) @@ termos
            )
            select * from exatos
            union all
            select id_origem,versao,descricao,word_similarity(texto,texto_busca) nota
            from problemas cross join consulta
            where not exists(select from exatos) and ativo and numnode(termos)>0
              and word_similarity(texto,texto_busca)>=0.35
            order by nota desc,id_origem limit 5
            """,(rs,n)->new Candidato(rs.getLong(1),rs.getLong(2),rs.getString(3)),relato);
    }

    public enum Estado { ALTERADO, TECNICO, REVISADO }

    public record Etapa(int ordem,String risco,String instrucao,boolean ultima) {}

    // A administração e a importação também bloqueiam a linha do problema antes de alterar etapas.
    @org.springframework.transaction.annotation.Transactional(propagation=org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.Optional<Etapa> etapaSegura(long origem,long versao,int ordem) {
        var ids=db.queryForList("""
            select id from problemas where id_origem=? and ativo and versao=? for share
            """,Long.class,origem,versao);
        if (ids.isEmpty() || verificar(origem,versao)!=Estado.REVISADO) return java.util.Optional.empty();
        return db.query("""
            select ordem,risco,instrucao,not exists(
                select from etapas_solucao s where s.problema_id=e.problema_id and s.ordem>e.ordem)
            from etapas_solucao e where problema_id=? and ordem=? and revisado and risco in ('BAIXO','MODERADO')
            """,(rs,n)->new Etapa(rs.getInt(1),rs.getString(2),rs.getString(3),rs.getBoolean(4)),
            ids.getFirst(),ordem).stream().findFirst();
    }

    public Estado verificar(long origem,long versao) {
        var resultados=db.queryForList("""
            select revisado and exists(select from etapas_solucao where problema_id=p.id)
              and not exists(select from etapas_solucao where problema_id=p.id
                and (not revisado or risco not in ('BAIXO','MODERADO')))
            from problemas p where ativo and id_origem=? and versao=?
            """,Boolean.class,origem,versao);
        if (resultados.isEmpty()) return Estado.ALTERADO;
        return resultados.getFirst()?Estado.REVISADO:Estado.TECNICO;
    }
}
