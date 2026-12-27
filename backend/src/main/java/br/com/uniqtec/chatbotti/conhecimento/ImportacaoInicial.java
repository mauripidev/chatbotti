package br.com.uniqtec.chatbotti.conhecimento;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
class ImportacaoInicial {
    @Bean
    ApplicationRunner importarBase(ProblemaRepository repo, TransactionTemplate transacao,
        @Value("${chatbotti.importacao.enabled:true}") boolean enabled,
        @Value("${chatbotti.importacao.arquivo}") Resource arquivo) {
        return args -> {
            if (!enabled || repo.count()!=0) return;
            var log=LoggerFactory.getLogger(ImportacaoInicial.class);
            try (var entrada=arquivo.getInputStream()) {
                var problemas=LeitorPlanilha.ler(entrada);
                transacao.executeWithoutResult(status -> {
                    if (repo.count()==0) repo.saveAll(problemas);
                });
                log.info("Base inicial importada: {} registros, pendentes de revisão.",problemas.size());
            }
        };
    }
}
