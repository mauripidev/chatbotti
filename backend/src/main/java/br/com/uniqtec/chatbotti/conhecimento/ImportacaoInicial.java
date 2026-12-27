package br.com.uniqtec.chatbotti.conhecimento;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;

@Configuration
class ImportacaoInicial {
    @Bean
    ApplicationRunner importarBase(ProblemaRepository repo, Importador importador,
        @Value("${chatbotti.importacao.enabled}") boolean enabled,
        @Value("${chatbotti.importacao.arquivo}") Resource arquivo) {
        return args -> {
            if (enabled && repo.count()==0 && importador.executar(arquivo,true).rejeitados()>0)
                throw new IllegalStateException("Importação inicial rejeitada");
        };
    }
}
