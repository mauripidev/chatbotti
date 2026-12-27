package br.com.uniqtec.chatbotti.integracao.laya;

import java.util.Map;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.HttpExchange;

@HttpExchange(accept="application/json")
interface LayaClient {
    @GetExchange("/health")
    Map<String,Object> health();
}
