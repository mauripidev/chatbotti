package br.com.uniqtec.chatbotti.integracao.laya;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;
import static org.junit.jupiter.api.Assertions.*;

class LayaStatusControllerTest {
    @Test void statusDisponivel() {
        LayaClient client = () -> Map.of("status","ok","device","cpu");
        var status = new LayaStatusController(client).status();
        assertTrue(status.disponivel());
        assertEquals("cpu",status.dispositivo());
    }
    @Test void statusIndisponivelSemExporDetalhes() {
        LayaClient client = () -> { throw new RestClientException("Falha privada"); };
        assertFalse(new LayaStatusController(client).status().disponivel());
    }
}
