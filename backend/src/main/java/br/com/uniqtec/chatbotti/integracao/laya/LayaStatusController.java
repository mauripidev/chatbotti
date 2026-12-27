package br.com.uniqtec.chatbotti.integracao.laya;

import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/laya")
class LayaStatusController {
    private final LayaClient client;
    LayaStatusController(LayaClient client){this.client=client;}
    @GetMapping("/status")
    Status status(){
        try {
            var health=client.health();
            if (health == null || !"ok".equals(health.get("status"))) return new Status(false,null);
            return new Status(true, String.valueOf(health.getOrDefault("device","não informado")));
        } catch (RestClientException ex) {return new Status(false,null);}
    }
    record Status(boolean disponivel,String dispositivo){}
}
