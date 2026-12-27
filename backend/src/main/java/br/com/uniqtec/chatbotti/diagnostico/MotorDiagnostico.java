package br.com.uniqtec.chatbotti.diagnostico;

import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas;
import br.com.uniqtec.chatbotti.conhecimento.BuscaProblemas.Candidato;
import br.com.uniqtec.chatbotti.integracao.laya.ClassificadorLaya;
import br.com.uniqtec.chatbotti.integracao.laya.ClassificadorLaya.Situacao;
import java.util.LinkedHashMap;
import org.springframework.stereotype.Service;

@Service
class MotorDiagnostico {
    enum Acao { DETALHAR, CONFIRMAR, IDENTIFICADO, TECNICO }
    record Decisao(Acao acao,Candidato candidato) {}

    private final BuscaProblemas busca;
    private final ClassificadorLaya laya;

    MotorDiagnostico(BuscaProblemas busca,ClassificadorLaya laya) {
        this.busca=busca;
        this.laya=laya;
    }

    Decisao analisar(String relato) {
        var candidatos=busca.selecionar(relato);
        if (candidatos.isEmpty()) return new Decisao(Acao.DETALHAR,null);
        var opcoes=new LinkedHashMap<Long,String>();
        candidatos.forEach(c->opcoes.put(c.idOrigem(),c.descricao()));
        var resultado=laya.classificar(relato,opcoes);
        // Uma única retentativa, somente se for possível reduzir a pergunta.
        if (resultado.situacao()==Situacao.TRUNCADO && opcoes.size()>2) {
            while (opcoes.size()>2) opcoes.pollLastEntry();
            resultado=laya.classificar(relato,opcoes);
        }
        return switch (resultado.situacao()) {
            case INCERTO -> new Decisao(Acao.DETALHAR,null);
            case OUTRO, INVALIDO, INDISPONIVEL, TRUNCADO -> new Decisao(Acao.TECNICO,null);
            case CANDIDATO -> {
                Long id=resultado.idOrigem();
                if (!opcoes.containsKey(id)) yield new Decisao(Acao.TECNICO,null);
                if (resultado.confianca()<0.55 || resultado.margem()<0.15)
                    yield new Decisao(Acao.DETALHAR,null);
                var candidato=candidatos.stream().filter(c->id.equals(c.idOrigem())).findFirst().orElseThrow();
                if (resultado.confianca()<0.80) yield new Decisao(Acao.CONFIRMAR,candidato);
                yield concluir(candidato);
            }
        };
    }

    Decisao concluir(Candidato candidato) {
        return switch (busca.verificar(candidato.idOrigem(),candidato.versao())) {
            case ALTERADO -> new Decisao(Acao.DETALHAR,null);
            case TECNICO -> new Decisao(Acao.TECNICO,candidato);
            case REVISADO -> new Decisao(Acao.IDENTIFICADO,candidato);
        };
    }
}
