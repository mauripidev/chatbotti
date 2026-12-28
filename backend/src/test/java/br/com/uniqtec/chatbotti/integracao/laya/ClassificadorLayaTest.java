package br.com.uniqtec.chatbotti.integracao.laya;

import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;
import static br.com.uniqtec.chatbotti.integracao.laya.ClassificadorLaya.Situacao.*;
import static java.nio.charset.StandardCharsets.UTF_8;

class ClassificadorLayaTest {
    private static final String RELATO="Minha impressora aparece offline";
    private static final Map<Long,String> OPCOES=new LinkedHashMap<>();
    static {
        OPCOES.put(150L,"Impressora aparece offline mesmo ligada e conectada.");
        OPCOES.put(149L,"Som do PC sai com atraso (latency) em relação ao vídeo.");
    }
    private static final String JSON="""
        {"model":"laya-rl-agent","answers":{"problema":{"type":"choice","choice":"PROB_150",
        "probabilities":{"OUTRO":0.1944,"PROB_150":0.6375,"PROB_149":0.1681},
        "confidence":0.1761,"answer_confidence":0.6375,"action":{"act_probability":1}}},
        "usage":{"state_tokens_dropped":0,"truncated":false,"truncated_questions":[]},
        "routing":{"model":"multilingual","detection":{"script":"latin"}}}
        """;
    private HttpServer servidor;
    private final AtomicReference<String> corpo=new AtomicReference<>();
    private volatile String retorno=JSON;
    private volatile int codigo=200;

    private ClassificadorLaya local(Duration timeout) throws Exception {
        servidor=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        servidor.createContext("/v1/systemone",exchange->{
            try(exchange) {
                if (!"POST".equals(exchange.getRequestMethod()) ||
                    !"Bearer teste".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401,-1);
                    return;
                }
                corpo.set(new String(exchange.getRequestBody().readAllBytes(),UTF_8));
                byte[] bytes=retorno.getBytes(UTF_8);
                if (codigo==0) {
                    java.util.concurrent.locks.LockSupport.parkNanos(500_000_000);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(codigo,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        servidor.start();
        return new ClassificadorLaya(new LayaConfiguration().layaClient(
                URI.create("http://127.0.0.1:"+servidor.getAddress().getPort()),"teste",Duration.ofSeconds(3),timeout));
    }

    @AfterEach void fechar() {
        if (servidor!=null) servidor.stop(0);
    }

    @Test void contratoHttp() throws Exception {
        var servico=local(Duration.ofSeconds(5));
        var resultado=servico.classificar(RELATO,OPCOES);
        assertEquals(CANDIDATO,resultado.situacao());
        assertEquals(150L,resultado.idOrigem());
        assertEquals(0.6375,resultado.confianca(),0.00001);
        assertEquals(0.4431,resultado.margem(),0.00001);
        var json=new tools.jackson.databind.ObjectMapper().readTree(corpo.get());
        assertEquals(RELATO,json.at("/state/relato").asString());
        assertEquals("choice",json.at("/questions/problema/type").asString());
        var criterios=json.at("/questions/problema/criteria");
        assertEquals(3,criterios.size());
        assertTrue(criterios.has("OUTRO"));
        assertEquals(List.of("OUTRO","PROB_150","PROB_149"),List.copyOf(criterios.propertyNames()));
        assertEquals(OPCOES.get(149L),criterios.get("PROB_149").asString());
    }

    @Test void rejeitaRespostasInconsistentes() throws Exception {
        var servico=local(Duration.ofSeconds(5));
        for (String resposta:List.of("{}",JSON.replace("PROB_150","PROB_999"),
                JSON.replace("answer_confidence","outro_campo"),JSON.replace("0.1681","1.2"),
                JSON.replace("0.1944","0.29"),JSON.replace("choice","texto"))) {
            retorno=resposta;
            assertEquals(INVALIDO,servico.classificar(RELATO,OPCOES).situacao());
        }
        for (String resposta:List.of(JSON.replace("false","true"),JSON.replace("[]","[\"problema\"]"),
                JSON.replace("dropped\":0","dropped\":1"))) {
            retorno=resposta;
            assertEquals(TRUNCADO,servico.classificar(RELATO,OPCOES).situacao());
        }
        retorno=JSON.replace("OUTRO","TEMP").replace("PROB_150","OUTRO").replace("TEMP","PROB_150");
        assertEquals(OUTRO,servico.classificar(RELATO,OPCOES).situacao());
        codigo=503;
        assertEquals(INDISPONIVEL,servico.classificar(RELATO,OPCOES).situacao());
    }

    @Test void baixaConfiancaNaoDevolveIdMesmoQuandoHaVencedor() throws Exception {
        var servico=local(Duration.ofSeconds(5));
        retorno=JSON.replace("0.6375","0.2912").replace("0.1681","0.4595")
                .replace("0.1944","0.2492").replace("\"choice\":\"PROB_150\"","\"choice\":\"PROB_149\"")
                .replace("answer_confidence\":0.2912","answer_confidence\":0.4595");
        var resultado=servico.classificar(RELATO,OPCOES);
        assertEquals(INCERTO,resultado.situacao());
        assertNull(resultado.idOrigem());
    }

    @Test void limitaCandidatos() throws Exception {
        var servico=local(Duration.ofSeconds(1));
        assertThrows(IllegalArgumentException.class,()->servico.classificar(" ",OPCOES));
        assertThrows(IllegalArgumentException.class,()->servico.classificar(RELATO,Map.of(0L,"inválido")));
        var muitos=new HashMap<>(OPCOES);
        for(long i=1;i<=4;i++) muitos.put(i,"descrição");
        assertThrows(IllegalArgumentException.class,()->servico.classificar(RELATO,muitos));
        assertNull(corpo.get());
    }

    @Test void timeoutSemDiagnostico() throws Exception {
        codigo=0;
        var servico=local(Duration.ofMillis(100));
        assertEquals(INDISPONIVEL,servico.classificar(RELATO,OPCOES).situacao());
    }

    @Test void repeteUmaVezQuandoServicoInformaRetryAfter() throws Exception {
        var chamadas=new AtomicInteger();
        var servidorRetry=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        servidorRetry.createContext("/v1/systemone",exchange->{
            try(exchange) {
                exchange.getRequestBody().readAllBytes();
                if(chamadas.incrementAndGet()==1) {
                    exchange.getResponseHeaders().set("Retry-After","0");
                    exchange.sendResponseHeaders(503,-1);
                    return;
                }
                byte[] bytes=JSON.getBytes(UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(200,bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        servidorRetry.start();
        try {
            var cliente=new LayaConfiguration().layaClient(
                URI.create("http://127.0.0.1:"+servidorRetry.getAddress().getPort()),"teste",
                Duration.ofSeconds(3),Duration.ofSeconds(5));
            var resultado=new ClassificadorLaya(cliente).classificar(RELATO,OPCOES);
            assertEquals(CANDIDATO,resultado.situacao());
            assertEquals(150L,resultado.idOrigem());
            assertEquals(2, chamadas.get());
        } finally {
            servidorRetry.stop(0);
        }
    }

    @Test @EnabledIfSystemProperty(named="laya.real",matches="true")
    void instanciaReal() {
        var cliente=new LayaConfiguration().layaClient(URI.create("http://localhost:8000"),
                System.getenv().getOrDefault("LAYA_API_KEY",""),Duration.ofSeconds(3),Duration.ofSeconds(30));
        var resultado=new ClassificadorLaya(cliente).classificar(RELATO,OPCOES);
        assertEquals(CANDIDATO,resultado.situacao());
        assertEquals(150L,resultado.idOrigem());
    }
}
