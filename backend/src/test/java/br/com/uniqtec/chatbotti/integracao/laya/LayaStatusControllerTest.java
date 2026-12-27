package br.com.uniqtec.chatbotti.integracao.laya;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClientException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LayaStatusControllerTest {
    @Test void statusDisponivel() {
        var client = mock(LayaClient.class);
        when(client.health()).thenReturn(Map.of("status","ok","device","cpu"));
        var status = new LayaStatusController(client).status();
        assertTrue(status.disponivel());
        assertEquals("cpu",status.dispositivo());
    }
    @Test void statusIndisponivelSemExporDetalhes() {
        var client = mock(LayaClient.class);
        when(client.health()).thenThrow(new RestClientException("Falha privada"));
        assertFalse(new LayaStatusController(client).status().disponivel());
    }
}
