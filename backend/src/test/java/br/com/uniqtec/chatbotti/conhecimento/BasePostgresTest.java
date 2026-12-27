package br.com.uniqtec.chatbotti.conhecimento;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import java.net.http.*;
import java.net.URI;
import org.springframework.boot.SpringApplication;
import br.com.uniqtec.chatbotti.ChatbotApplication;

class BasePostgresTest {
    @Test void migrarBase() throws Exception {
        try (var pg = new PostgreSQLContainer("postgres:17")) {
            pg.start();
            var ds = new DriverManagerDataSource(pg.getJdbcUrl(),pg.getUsername(),pg.getPassword());
            var db = new JdbcTemplate(ds);
            Flyway.configure().dataSource(ds).target("1").load().migrate();
            var base = LeitorPlanilha.ler(getClass().getResourceAsStream("/base/Issues.xlsx"));
            db.batchUpdate("insert into problemas(id_origem,categoria,descricao,solucao_original) values(?,?,?,?)",
                base.stream().map(p -> new Object[]{p.getIdOrigem(),p.getCategoria(),p.getDescricao(),p.getSolucaoOriginal()}).toList());
            Flyway.configure().dataSource(ds).load().migrate();
            assertEquals(1556,db.queryForObject("select count(*) from etapas_solucao",Integer.class));
            assertEquals(17,db.queryForObject("select count(*) from categorias",Integer.class));
            assertEquals(7,db.queryForObject("select count(*) from grupos_categoria",Integer.class));
            var busca=new BuscaProblemas(db);
            var impressora=busca.selecionar("Minha impressora aparece offline").getFirst();
            assertEquals(150L,impressora.idOrigem());
            assertEquals(150L,busca.selecionar("impresora ofline").getFirst().idOrigem());
            assertTrue(busca.selecionar("notebook").size()<=5);
            assertTrue(busca.selecionar("a de e o").isEmpty());
            assertEquals(BuscaProblemas.Estado.TECNICO,busca.verificar(150,impressora.versao()));
            assertEquals(BuscaProblemas.Estado.ALTERADO,busca.verificar(150,impressora.versao()+1));
            db.update("update problemas set ativo=false where id_origem=150");
            assertTrue(busca.selecionar("impressora offline").stream().noneMatch(c->c.idOrigem()==150));
            db.update("update problemas set ativo=true where id_origem=150");
            var importador=new Importador(db,new TransactionTemplate(new DataSourceTransactionManager(ds)));
            assertEquals(256,importador.executar(new org.springframework.core.io.ClassPathResource("base/Issues.xlsx"),false).inalterados());
            var p=base.getFirst();
            db.update("update problemas set revisado=true where id_origem=1");
            assertEquals(1,importador.executar(arquivo(p,1,1),false).rejeitados());
            assertEquals(2,importador.executar(arquivo(p,1,-300),false).rejeitados());
            assertTrue(db.queryForObject("select revisado from problemas where id_origem=1",Boolean.class));
            var resultado=importador.executar(arquivo(p,1,300),false);
            assertEquals(1,resultado.inseridos());
            assertEquals(1,resultado.atualizados());
            assertFalse(db.queryForObject("select revisado from problemas where id_origem=1",Boolean.class));
            assertEquals(257,db.queryForObject("select count(*) from problemas",Integer.class));
            testarApi(pg);
        }
    }

    private ByteArrayResource arquivo(Problema p,int... ids) throws Exception {
        try (var x=new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            var aba=x.createSheet("Problemas e Soluções");
            int n=0;
            var cab=aba.createRow(0);
            for (var titulo:java.util.List.of("ID","Categoria","Problema","Solução")) cab.createCell(n++).setCellValue(titulo);
            n=0;
            for (int id:ids) {
                var linha=aba.createRow(++n);
                linha.createCell(0).setCellValue(Math.abs(id));
                linha.createCell(1).setCellValue(p.getCategoria());
                linha.createCell(2).setCellValue(p.getDescricao()+" "+n);
                linha.createCell(3).setCellValue(id<0?"3. inválido":p.getSolucaoOriginal());
            }
            var out=new java.io.ByteArrayOutputStream();
            x.write(out);
            return new ByteArrayResource(out.toByteArray());
        }
    }

    private void testarApi(PostgreSQLContainer pg) throws Exception {
        String chave=java.util.UUID.randomUUID().toString();
        var laya=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        laya.createContext("/v1/systemone",exchange->{
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                var json="""
                    {"answers":{"problema":{"type":"choice","choice":"PROB_150","answer_confidence":0.91,
                    "probabilities":{"OUTRO":0.09,"PROB_150":0.91}}},"usage":{"truncated":false,
                    "state_tokens_dropped":0,"truncated_questions":[]}}
                    """.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(200,json.length);
                exchange.getResponseBody().write(json);
            }
        });
        laya.start();
        try (var ctx=SpringApplication.run(ChatbotApplication.class,"--server.port=0","--server.address=127.0.0.1",
                "--laya.base-url=http://127.0.0.1:"+laya.getAddress().getPort(),"--laya.api-key=",
                "--spring.datasource.url="+pg.getJdbcUrl(),"--spring.datasource.username="+pg.getUsername(),
                "--spring.datasource.password="+pg.getPassword(),"--chatbotti.admin.token="+chave);
             var http=HttpClient.newHttpClient()) {
            String api="http://127.0.0.1:"+ctx.getEnvironment().getProperty("local.server.port")+"/api/";
            var resposta=HttpResponse.BodyHandlers.ofString();
            var post=HttpRequest.newBuilder(URI.create(api+"diagnostico")).header("Content-Type","application/json");
            assertEquals(400,http.send(post.POST(HttpRequest.BodyPublishers.ofString("{\"relato\":\" \"}")).build(),resposta).statusCode());
            var semTermos=http.send(post.POST(HttpRequest.BodyPublishers.ofString("{\"relato\":\"de e o\"}")).build(),resposta);
            assertEquals(200,semTermos.statusCode());
            assertTrue(semTermos.body().contains("DETALHAR"));
            var catalogo=http.send(HttpRequest.newBuilder(URI.create(api+"conhecimento")).build(),resposta);
            assertEquals(200,catalogo.statusCode());
            assertFalse(catalogo.body().contains("instrucao"));
            assertFalse(catalogo.body().contains("solucao"));
            var detalhe=HttpRequest.newBuilder(URI.create(api+"admin/problemas/300"));
            assertEquals(401,http.send(detalhe.build(),resposta).statusCode());
            assertTrue(http.send(detalhe.header("Authorization","Bearer "+chave).build(),resposta).body().contains("instrucao"));
            var put=HttpRequest.newBuilder(URI.create(api+"admin/problemas/300/etapas/1"))
                .header("Content-Type","application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"versao\":1,\"risco\":\"ALTO\",\"aprovado\":true}"));
            assertEquals(401,http.send(put.build(),resposta).statusCode());
            put.header("Authorization","Bearer "+chave);
            assertEquals(200,http.send(put.build(),resposta).statusCode());
            assertEquals(409,http.send(put.build(),resposta).statusCode());
            assertFalse(ctx.getBean(JdbcTemplate.class).queryForObject("select revisado from problemas where id_origem=300",Boolean.class));
            new FluxoAtendimento(api,ctx.getBean(JdbcTemplate.class)).verificar();
            verificarPainel(http,api+"admin/",chave,ctx.getBean(JdbcTemplate.class));
        } finally {
            laya.stop(0);
        }
    }

    private void verificarPainel(HttpClient http,String api,String chave,JdbcTemplate db) throws Exception {
        var json=new tools.jackson.databind.ObjectMapper();
        var texto=HttpResponse.BodyHandlers.ofString();
        for (var rota:java.util.List.of("atendimentos","categorias","importacoes/1","problemas")) {
            var req=HttpRequest.newBuilder(URI.create(api+rota));
            assertEquals(401,http.send(req.build(),texto).statusCode());
            var res=http.send(req.header("Authorization","Bearer "+chave).build(),texto);
            assertEquals(200,res.statusCode());
            assertEquals("no-store",res.headers().firstValue("Cache-Control").orElseThrow());
        }
        var lista=HttpRequest.newBuilder(URI.create(api+"atendimentos?estado=TECNICO&origem=150"))
            .header("Authorization","Bearer "+chave);
        var res=http.send(lista.build(),texto);
        assertFalse(res.body().contains("titular"));
        assertFalse(res.body().contains("instrucao"));
        var pagina=json.readTree(res.body());
        assertTrue(pagina.get("total").asInt()>0);
        var item=pagina.at("/itens/0");
        assertEquals("TECNICO",item.get("estado").asString());
        var eventos=HttpRequest.newBuilder(URI.create(api+"atendimentos/"+item.get("id").asString()));
        assertEquals(401,http.send(eventos.build(),texto).statusCode());
        assertTrue(http.send(eventos.header("Authorization","Bearer "+chave).build(),texto).body().contains("DIAGNOSTICO"));
        assertEquals(400,http.send(lista.uri(URI.create(api+"atendimentos?inicio=2026-02-01&fim=2026-01-01")).build(),texto).statusCode());
        long categoria=db.queryForObject("select min(id) from categorias",Long.class);
        long grupo=db.queryForObject("select min(id) from grupos_categoria where id<>(select grupo_id from categorias where id=?)",Long.class,categoria);
        var troca=HttpRequest.newBuilder(URI.create(api+"categorias/"+categoria+"/grupo"))
            .header("Content-Type","application/json")
            .PUT(HttpRequest.BodyPublishers.ofString("{\"versao\":1,\"grupo\":"+grupo+"}"));
        assertEquals(401,http.send(troca.build(),texto).statusCode());
        troca.header("Authorization","Bearer "+chave);
        assertEquals(200,http.send(troca.build(),texto).statusCode());
        assertEquals(409,http.send(troca.build(),texto).statusCode());
        assertEquals(1,db.queryForObject("select count(*) from historico_grupos where categoria_id=?",Integer.class,categoria));
    }
}
