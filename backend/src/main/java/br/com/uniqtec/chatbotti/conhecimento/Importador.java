package br.com.uniqtec.chatbotti.conhecimento;

import java.util.List;
import java.io.IOException;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.dao.DataIntegrityViolationException;

@Service
class Importador {
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    Importador(JdbcTemplate db, TransactionTemplate tx) {
        this.db=db;
        this.tx=tx;
    }

    record Relatorio(long id,int inseridos,int atualizados,int inalterados,int rejeitados,String resultado) {}

    Relatorio executar(Resource arquivo, boolean inicial) {
        return executar(arquivo,inicial,null);
    }

    Relatorio executar(Resource arquivo, boolean inicial,String autor) {
        List<Problema> linhas;
        try (var entrada=arquivo.getInputStream()) {
            linhas=LeitorPlanilha.ler(entrada);
        } catch (IOException | RuntimeException ex) {
            return registrar(0,0,0,1,"Arquivo rejeitado. Verifique XLSX, aba, colunas, IDs e duplicações.",autor);
        }
        try {
            return tx.execute(status -> importar(linhas,inicial,autor));
        } catch (DataIntegrityViolationException ex) {
            return registrar(0,0,0,linhas.size(),"Lote rejeitado. Verifique a numeração e os campos.",autor);
        }
    }

    private Relatorio registrar(int novos,int alterados,int iguais,int rejeitados,String resultado,String autor) {
        long id=db.queryForObject("""
            insert into importacoes_planilha(inseridos,atualizados,inalterados,rejeitados,resultado,responsavel)
            values(?,?,?,?,?,?) returning id
            """,Long.class,novos,alterados,iguais,rejeitados,resultado,autor);
        return new Relatorio(id,novos,alterados,iguais,rejeitados,resultado);
    }

    private Relatorio importar(List<Problema> linhas,boolean inicial,String autor) {
        db.execute("lock table problemas in share row exclusive mode");
        if (inicial && db.queryForObject("select exists(select from problemas)",Boolean.class))
            return new Relatorio(0,0,0,0,0,"Base já preenchida");
        var lote=registrar(0,0,0,0,"Importado",autor);
        int novos=0, alterados=0, iguais=0;
        for (var p:linhas) {
            var origem=p.getIdOrigem();
            var categoria=p.getCategoria();
            var descricao=p.getDescricao();
            var original=p.getSolucaoOriginal();
            var atual=db.queryForList("""
                select categoria=? and descricao=? and solucao_original=? from problemas where id_origem=?
                """,Boolean.class,categoria,descricao,original,origem);
            if (atual.contains(true)) {
                iguais++;
                continue;
            }
            db.update("insert into grupos_categoria(nome) values(grupo_de(?)) on conflict do nothing",categoria);
            db.update("""
                insert into categorias(nome,grupo_id) select ?,id from grupos_categoria where nome=grupo_de(?)
                on conflict do nothing
                """,categoria,categoria);
            long id=db.queryForObject("""
                insert into problemas(id_origem,categoria,descricao,solucao_original,categoria_id)
                select ?,?,?,?,id from categorias where nome=?
                on conflict(id_origem) do update set categoria=excluded.categoria,
                  categoria_id=excluded.categoria_id, descricao=excluded.descricao,
                  solucao_original=excluded.solucao_original,revisado=false,versao=problemas.versao+1
                returning id
                """,Long.class,origem,categoria,descricao,original,categoria);
            if (atual.isEmpty()) novos++;
            else {
                alterados++;
                db.update("delete from etapas_solucao where problema_id=?",id);
            }
            db.update("insert into etapas_solucao(problema_id,ordem,instrucao) select ?,e.* from separar_etapas(?) e",id,original);
            db.update("""
                insert into registros_auditoria(id_origem,versao,acao,importacao_id,responsavel)
                select id_origem,versao,?,?,? from problemas where id=?
                """,atual.isEmpty()?"INSERIR":"ATUALIZAR",lote.id(),autor,id);
        }
        db.update("update importacoes_planilha set inseridos=?,atualizados=?,inalterados=? where id=?",
            novos,alterados,iguais,lote.id());
        return new Relatorio(lote.id(),novos,alterados,iguais,0,lote.resultado());
    }
}
