package br.com.uniqtec.chatbotti.conhecimento;

import java.net.*;
import java.net.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import static org.junit.jupiter.api.Assertions.*;

// Executado exclusivamente pelo BasePostgresTest no PostgreSQL descartável.
record FluxoAtendimento(String api,JdbcTemplate db) {
    private static final ObjectMapper JSON=new ObjectMapper();

    private JsonNode post(HttpClient http,String rota,String corpo,int esperado) throws Exception {
        var req=HttpRequest.newBuilder(URI.create(api+rota)).header("Content-Type","application/json")
                .POST(HttpRequest.BodyPublishers.ofString(corpo)).build();
        var res=http.send(req,HttpResponse.BodyHandlers.ofString());
        assertEquals(esperado,res.statusCode());
        return JSON.readTree(res.body());
    }

    private String abrir(HttpClient http,String acao) throws Exception {
        var res=post(http,"diagnostico","{\"relato\":\"Minha impressora aparece offline\"}",200);
        assertEquals(acao,res.get("acao").asString());
        return "atendimentos/"+res.get("atendimentoId").asString();
    }

    private JsonNode agir(HttpClient http,String rota,int revisao,String acao,int codigo) throws Exception {
        return post(http,rota+"/acoes","{\"revisao\":"+revisao+",\"acao\":\""+acao+"\"}",codigo);
    }

    private JsonNode ler(HttpClient http,String rota,int codigo) throws Exception {
        var res=http.send(HttpRequest.newBuilder(URI.create(api+rota)).build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(codigo,res.statusCode());
        if (codigo!=200) return null;
        assertEquals("no-store",res.headers().firstValue("Cache-Control").orElseThrow());
        return JSON.readTree(res.body());
    }

    void verificar() throws Exception {
        try (var http=HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
             var outro=HttpClient.newHttpClient()) {
            var bloqueado=abrir(http,"TECNICO");
            assertEquals("PROCEDIMENTO_BLOQUEADO",ler(http,bloqueado,200).at("/resumo/motivo").asString());
            agir(http,bloqueado,0,"INICIAR",409);
            String avaliacao=bloqueado+"/avaliacao";
            post(outro,avaliacao,"{\"nota\":3}",404);
            for (String valor:java.util.List.of("0","6","2.5","null")) {
                post(http,avaliacao,"{\"nota\":"+valor+"}",400);
            }
            assertEquals(3,post(http,avaliacao,"{\"nota\":3}",200).get("nota").asInt());
            post(http,avaliacao,"{\"nota\":4}",409);
            assertEquals(3,ler(http,bloqueado,200).get("nota").asInt());
            // Apenas neste contêiner, usar as etapas reais para simular aprovação técnica.
            var id=db.queryForObject("select id from problemas where id_origem=150",Long.class);
            db.update("update etapas_solucao set revisado=true,risco=case when ordem=2 then 'MODERADO' else 'BAIXO' end where problema_id=?",id);
            db.update("update problemas set revisado=true,versao=versao+1 where id=?",id);
            int total=db.queryForObject("select count(*) from etapas_solucao where problema_id=?",Integer.class,id);
            assertTrue(total>=2);
            String rota=abrir(http,"IDENTIFICADO");
            ler(outro,rota,404);
            agir(outro,rota,0,"INICIAR",404);
            agir(http,rota,0,"CONTINUAR",409);
            post(http,rota+"/avaliacao","{\"nota\":5}",409);
            assertEquals("INICIAL",ler(http,rota,200).get("estado").asString());
            var primeira=agir(http,rota,0,"INICIAR",200);
            assertEquals("ETAPA",primeira.get("estado").asString());
            assertTrue(primeira.get("instrucao").isString());
            agir(http,rota,0,"INICIAR",409);
            var moderada=agir(http,rota,1,"CONTINUAR",200);
            assertEquals("AUTORIZACAO",moderada.get("estado").asString());
            assertTrue(moderada.get("instrucao").isNull());
            assertTrue(ler(http,rota,200).get("instrucao").isNull());
            agir(http,rota,2,"CONTINUAR",409);
            var recusa=agir(http,rota,2,"RECUSAR",200);
            assertEquals("[1]",recusa.at("/resumo/apresentadas").toString());
            assertTrue(recusa.get("instrucao").isNull());
            agir(http,rota,3,"AUTORIZAR",409);

            rota=abrir(http,"IDENTIFICADO");
            agir(http,rota,0,"INICIAR",200);
            agir(http,rota,1,"CONTINUAR",200);
            var autorizada=agir(http,rota,2,"AUTORIZAR",200);
            assertTrue(autorizada.get("instrucao").isString());
            assertEquals(2,autorizada.get("ordem").asInt());
            assertEquals("RESOLVIDO",agir(http,rota,3,"RESOLVIDO",200).get("estado").asString());
            assertEquals(5,post(http,rota+"/avaliacao","{\"nota\":5}",200).get("nota").asInt());
            agir(http,rota,4,"CONTINUAR",409);

            rota=abrir(http,"IDENTIFICADO");
            agir(http,rota,0,"INICIAR",200);
            agir(http,rota,1,"CONTINUAR",200);
            agir(http,rota,2,"AUTORIZAR",200);
            for (int ordem=2;ordem<total;ordem++) agir(http,rota,ordem+1,"CONTINUAR",200);
            assertEquals("ETAPAS_ESGOTADAS",agir(http,rota,total+1,"CONTINUAR",200).at("/resumo/motivo").asString());

            rota=abrir(http,"IDENTIFICADO");
            agir(http,rota,0,"INICIAR",200);
            db.update("update problemas set versao=versao+1 where id=?",id);
            ler(http,rota,409);
            assertEquals("TECNICO",agir(http,rota,1,"CONTINUAR",200).get("estado").asString());
            rota=abrir(http,"IDENTIFICADO");
            db.update("update etapas_solucao set risco='ALTO' where problema_id=? and ordem=2",id);
            assertEquals("TECNICO",agir(http,rota,0,"INICIAR",200).get("estado").asString());
        }
    }
}
