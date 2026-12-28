package br.com.uniqtec.chatbotti.integracao.laya;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClientException;
import br.com.uniqtec.chatbotti.integracao.laya.LayaClient.*;

@Service
public class ClassificadorLaya {
    private final LayaClient cliente;

    ClassificadorLaya(LayaClient cliente) {
        this.cliente=cliente;
    }

    public enum Situacao { CANDIDATO, INCERTO, OUTRO, TRUNCADO, INVALIDO, INDISPONIVEL }
    public record Resultado(Situacao situacao, Long idOrigem, Double confianca, Double margem) {
        static Resultado semCandidato(Situacao situacao) {
            return new Resultado(situacao,null,null,null);
        }
    }

    /** Recebe somente IDs de origem ativos e descrições selecionados pelo módulo de diagnóstico. */
    public Resultado classificar(String relato, Map<Long,String> candidatos) {
        if (relato==null || relato.isBlank() || candidatos==null || candidatos.isEmpty() || candidatos.size()>5)
            throw new IllegalArgumentException("Relato ou quantidade de candidatos inválida");
        var criterios=new LinkedHashMap<String,String>();
        // Posição fixa para OUTRO. Preservar a ordem de relevância enviada pelo chamador.
        criterios.put("OUTRO","Nenhuma das alternativas");
        candidatos.forEach((id,descricao)->{
            if (id==null || id<=0 || descricao==null || descricao.isBlank())
                throw new IllegalArgumentException("Candidato inválido");
            criterios.put("PROB_"+id,descricao);
        });
        var pergunta=new Pergunta("choice","Identifique o problema de TI relatado.",criterios);
        var consulta=new Consulta(new Estado(relato),Map.of("problema",pergunta));
        for(int tentativa=0;tentativa<2;tentativa++) {
            try {
                return validar(cliente.classificar(consulta),criterios.keySet());
            } catch (HttpServerErrorException ex) {
                if(tentativa!=0 || ex.getStatusCode().value()!=503 || !aguardarRetry(ex))
                    return Resultado.semCandidato(Situacao.INDISPONIVEL);
            } catch (RestClientException ex) {
                return Resultado.semCandidato(Situacao.INDISPONIVEL);
            }
        }
        return Resultado.semCandidato(Situacao.INDISPONIVEL);
    }

    private boolean aguardarRetry(HttpServerErrorException ex) {
        String valor=ex.getResponseHeaders().getFirst("Retry-After");
        if(valor==null) return false;
        try {
            long segundos=Long.parseLong(valor.trim());
            if(segundos<0 || segundos>2) return false;
            if(segundos>0) Thread.sleep(segundos*1000);
            return true;
        } catch (NumberFormatException erro) {
            return false;
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static boolean probabilidade(Double valor) {
        return valor!=null && valor>=0 && valor<=1;
    }

    private Resultado validar(Resposta resposta, Set<String> opcoes) {
        var invalido=Resultado.semCandidato(Situacao.INVALIDO);
        if (resposta==null || resposta.usage()==null || resposta.answers()==null) return invalido;
        var uso=resposta.usage();
        if (uso.truncated()==null || uso.perguntasTruncadas()==null ||
                uso.descartados()==null || uso.descartados()<0) return invalido;
        if (uso.truncated() || uso.descartados()>0 || !uso.perguntasTruncadas().isEmpty())
            return Resultado.semCandidato(Situacao.TRUNCADO);
        var escolha=resposta.answers().get("problema");
        if (escolha==null || !"choice".equals(escolha.type()) || !opcoes.contains(escolha.choice())
                || !probabilidade(escolha.confiancaResposta())) return invalido;
        var valores=escolha.probabilities();
        if (valores==null || !opcoes.equals(valores.keySet())
                || !valores.values().stream().allMatch(ClassificadorLaya::probabilidade)) return invalido;
        // O Laya arredonda as probabilidades para quatro casas.
        double soma=valores.values().stream().mapToDouble(Double::doubleValue).sum();
        double selecionada=valores.get(escolha.choice());
        if (Math.abs(soma-1)>0.001 || Math.abs(selecionada-escolha.confiancaResposta())>0.001)
            return invalido;
        double segunda=valores.entrySet().stream().filter(e->!e.getKey().equals(escolha.choice()))
                .mapToDouble(Map.Entry::getValue).max().orElseThrow();
        if (segunda>selecionada) return invalido;
        if ("OUTRO".equals(escolha.choice())) return Resultado.semCandidato(Situacao.OUTRO);
        if (escolha.confiancaResposta()<0.55 || selecionada==segunda)
            return new Resultado(Situacao.INCERTO,null,escolha.confiancaResposta(),selecionada-segunda);
        return new Resultado(Situacao.CANDIDATO,Long.valueOf(escolha.choice().substring(5)),
                escolha.confiancaResposta(),selecionada-segunda);
    }
}
