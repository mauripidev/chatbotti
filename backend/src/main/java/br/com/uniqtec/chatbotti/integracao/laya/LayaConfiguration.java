package br.com.uniqtec.chatbotti.integracao.laya;

import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration
class LayaConfiguration {
    @Bean
    LayaClient layaClient(@Value("${laya.base-url}") URI base,
                          @Value("${laya.api-key:}") String apiKey,
                          @Value("${laya.connect-timeout}") Duration connect,
                          @Value("${laya.read-timeout}") Duration read) {
        var http=java.net.http.HttpClient.newBuilder().connectTimeout(connect).build();
        var factory=new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(read);
        var builder=RestClient.builder().baseUrl(base.toString()).requestFactory(factory);
        if (!apiKey.isBlank()) builder.defaultHeaders(h -> h.setBearerAuth(apiKey));
        return HttpServiceProxyFactory.builderFor(RestClientAdapter.create(builder.build()))
            .build().createClient(LayaClient.class);
    }
}
