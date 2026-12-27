package br.com.uniqtec.chatbotti;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ArquiteturaTest {
    @Test void verificaModulos() {
        ApplicationModules.of(ChatbotApplication.class).verify();
    }
}
