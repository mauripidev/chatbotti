package br.com.uniqtec.chatbotti.integracao.laya;

import java.util.Map;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;
import org.springframework.web.bind.annotation.RequestBody;
import java.util.List;
import com.fasterxml.jackson.annotation.JsonProperty;

@HttpExchange(accept="application/json")
interface LayaClient {
    @GetExchange("/health")
    Map<String,Object> health();

    @PostExchange(url="/v1/systemone",contentType="application/json")
    Resposta classificar(@RequestBody Consulta consulta);

    record Consulta(Estado state, Map<String,Pergunta> questions) {}
    record Estado(String relato) {}
    record Pergunta(String type, String instructions, Map<String,String> criteria) {}
    record Resposta(String model, Map<String,Escolha> answers, Uso usage, Roteamento routing) {}
    record Escolha(String type, String choice, Map<String,Double> probabilities,
                   @JsonProperty("answer_confidence") Double confiancaResposta, Double confidence) {}
    record Uso(@JsonProperty("input_tokens") Integer entrada,
               @JsonProperty("output_tokens") Integer saida,
               @JsonProperty("state_tokens") Integer estado,
               @JsonProperty("state_tokens_dropped") Integer descartados,
               Boolean truncated, @JsonProperty("truncated_questions") List<String> perguntasTruncadas) {}
    record Roteamento(String model, String repo, String reason) {}
}
