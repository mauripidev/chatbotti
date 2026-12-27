package br.com.uniqtec.chatbotti.atendimento;

import java.util.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas;
import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas.*;

@Service
@Transactional
public class Atendimentos {
    private final JdbcTemplate db;
    private final BuscaProblemas base;

    Atendimentos(JdbcTemplate db, BuscaProblemas base) {
        this.db=db;
        this.base=base;
    }

    enum EstadoFluxo { INICIAL, AUTORIZACAO, ETAPA, RESOLVIDO, TECNICO }
    enum Acao { INICIAR, AUTORIZAR, RECUSAR, CONTINUAR, RESOLVIDO, TECNICO }
    record Resumo(Long idOrigem,Long versaoProblema,List<Integer> apresentadas,String motivo) {}
    record Retorno(UUID id,long revisao,EstadoFluxo estado,int ordem,String mensagem,String instrucao,Resumo resumo,Integer nota) {}
    private record Registro(UUID id,Long origem,Long versao,EstadoFluxo estado,int ordem,long revisao,String motivo) {
        boolean encerrado() { return estado==EstadoFluxo.RESOLVIDO || estado==EstadoFluxo.TECNICO; }
    }

    private UUID titular(HttpSession sessao) {
        synchronized (sessao) {
            String chave="atendimento.titular";
            if (sessao.getAttribute(chave)==null) sessao.setAttribute(chave,UUID.randomUUID());
            return (UUID)sessao.getAttribute(chave);
        }
    }

    public UUID abrir(HttpSession sessao,Candidato candidato,boolean tecnico) {
        UUID id=UUID.randomUUID();
        String motivo=tecnico?(candidato==null?"SEM_DIAGNOSTICO_SEGURO":"PROCEDIMENTO_BLOQUEADO"):null;
        db.update("""
            insert into atendimentos(id,titular,id_origem,versao_problema,estado,motivo,encerrado_em)
            values(?,?,?,?,?,?,case when ? then now() end)
            """,id,titular(sessao),candidato==null?null:candidato.idOrigem(),candidato==null?null:candidato.versao(),
            tecnico?"TECNICO":"INICIAL",motivo,tecnico);
        registrar(id,"DIAGNOSTICO");
        return id;
    }

    private void registrar(UUID id,String acao) {
        db.update("""
            insert into etapas_atendimento(atendimento_id,revisao,acao,ordem,estado)
            select id,revisao,?,ordem,estado from atendimentos where id=?
            """,acao,id);
    }

    private Registro obter(HttpSession sessao,UUID id) {
        return db.query("""
            select id_origem,versao_problema,estado,ordem,revisao,motivo from atendimentos
            where id=? and titular=? for update
            """,(rs,n)->new Registro(id,rs.getObject(1,Long.class),rs.getObject(2,Long.class),
                EstadoFluxo.valueOf(rs.getString(3)),rs.getInt(4),rs.getLong(5),rs.getString(6)),
            id,titular(sessao)).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    Retorno avaliar(HttpSession sessao,UUID id,int nota) {
        var r=obter(sessao,id);
        if (!r.encerrado()) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (db.update("insert into avaliacoes(atendimento_id,nota) values(?,?) on conflict do nothing",id,nota)!=1)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        return resposta(r,null);
    }

    Retorno consultar(HttpSession sessao,UUID id) {
        var r=obter(sessao,id);
        if (r.encerrado() || r.estado()==EstadoFluxo.INICIAL) return resposta(r,null);
        var etapa=base.etapaSegura(r.origem(),r.versao(),r.ordem());
        if (etapa.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Base alterada. Solicite um técnico.");
        return resposta(r,etapa.get());
    }

    Retorno agir(HttpSession sessao,UUID id,long revisao,Acao acao) {
        var r=obter(sessao,id);
        if (r.encerrado() || r.revisao()!=revisao) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (acao==Acao.TECNICO) return encaminhar(r,acao,"SOLICITADO");
        if (r.estado()==EstadoFluxo.AUTORIZACAO && acao==Acao.RECUSAR)
            return encaminhar(r,acao,"AUTORIZACAO_RECUSADA");
        boolean permitido=switch(r.estado()) {
            case INICIAL -> acao==Acao.INICIAR;
            case AUTORIZACAO -> acao==Acao.AUTORIZAR;
            case ETAPA -> acao==Acao.RESOLVIDO || acao==Acao.CONTINUAR;
            default -> false;
        };
        if (!permitido) throw new ResponseStatusException(HttpStatus.CONFLICT);
        int ordem=Math.max(1,r.ordem());
        var atual=base.etapaSegura(r.origem(),r.versao(),ordem).orElse(null);
        if (atual==null) return encaminhar(r,acao,"BASE_ALTERADA_OU_BLOQUEADA");
        if (acao==Acao.RESOLVIDO) return salvar(r,acao,EstadoFluxo.RESOLVIDO,null,null);
        if (acao==Acao.CONTINUAR) {
            if (atual.ultima()) return encaminhar(r,acao,"ETAPAS_ESGOTADAS");
            atual=base.etapaSegura(r.origem(),r.versao(),ordem+1).orElse(null);
            if (atual==null) return encaminhar(r,acao,"BASE_ALTERADA_OU_BLOQUEADA");
        }
        boolean pedir=atual.risco().equals("MODERADO") && acao!=Acao.AUTORIZAR;
        return salvar(r,acao,pedir?EstadoFluxo.AUTORIZACAO:EstadoFluxo.ETAPA,atual,null);
    }

    private Retorno encaminhar(Registro r,Acao acao,String motivo) {
        return salvar(r,acao,EstadoFluxo.TECNICO,null,motivo);
    }

    private Retorno salvar(Registro r,Acao acao,EstadoFluxo estado,Etapa etapa,String motivo) {
        var novo=new Registro(r.id(),r.origem(),r.versao(),estado,etapa==null?r.ordem():etapa.ordem(),r.revisao()+1,motivo);
        db.update("""
            update atendimentos set estado=?,ordem=?,revisao=?,motivo=?,encerrado_em=case when ? then now() end
            where id=?
            """,estado.name(),novo.ordem(),novo.revisao(),motivo,novo.encerrado(),r.id());
        registrar(r.id(),acao.name());
        return resposta(novo,etapa);
    }

    private Retorno resposta(Registro r,Etapa etapa) {
        String mensagem=switch(r.estado()) {
            case INICIAL -> "Deseja iniciar o atendimento?";
            case AUTORIZACAO -> "A próxima etapa tem risco moderado. Você tem autorização para prosseguir?";
            case ETAPA -> "Esta etapa resolveu o problema?";
            case RESOLVIDO -> "Problema resolvido. Atendimento encerrado.";
            case TECNICO -> "Procure o atendimento técnico e apresente este resumo.";
        };
        Resumo resumo=null;
        if (r.estado()==EstadoFluxo.TECNICO) {
            var exibidas=db.queryForList("""
                select ordem from etapas_atendimento where atendimento_id=? and estado='ETAPA' order by revisao
                """,Integer.class,r.id());
            resumo=new Resumo(r.origem(),r.versao(),exibidas,r.motivo());
        }
        Integer nota=r.encerrado()?db.queryForObject(
            "select (select nota from avaliacoes where atendimento_id=?)",Integer.class,r.id()):null;
        return new Retorno(r.id(),r.revisao(),r.estado(),r.ordem(),mensagem,
            r.estado()==EstadoFluxo.ETAPA?etapa.instrucao():null,resumo,nota);
    }
}
