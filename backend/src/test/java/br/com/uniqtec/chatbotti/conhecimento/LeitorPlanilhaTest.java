package br.com.uniqtec.chatbotti.conhecimento;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LeitorPlanilhaTest {
    @Test void importaApenasAbaDeProblemas() throws Exception {
        try (var is=getClass().getResourceAsStream("/base/Issues.xlsx")) {
            var problemas=LeitorPlanilha.ler(is);
            assertEquals(256,problemas.size());
            assertEquals(17,problemas.stream().map(Problema::getCategoria).distinct().count());
            assertEquals(256,problemas.stream().map(Problema::getIdOrigem).distinct().count());
            var impressora=problemas.stream().filter(p->p.getIdOrigem()==150L).findFirst().orElseThrow();
            assertTrue(impressora.getDescricao().contains("offline"));
            assertFalse(impressora.isRevisado());
        }
    }
}
