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
import br.com.uniqtec.chatbotti.integracao.laya.ClassificadorLaya;
import java.text.Normalizer;
import java.util.*;
import java.util.stream.Collectors;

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
            avaliarBuscaSintetica(base,busca);
            avaliarClassificadorAutorizado(base,pg);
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

    private void avaliarBuscaSintetica(java.util.List<Problema> base,BuscaProblemas busca) {
        var exatas=medir(base,busca,Problema::getDescricao);
        var semAcentos=medir(base,busca,p->Normalizer.normalize(p.getDescricao(),Normalizer.Form.NFD)
            .replaceAll("\\p{M}+",""));
        var erros=medir(base,busca,BasePostgresTest::erroTipograficoSintetico);
        System.out.printf(Locale.ROOT,
            "Busca sintética da planilha, 256 rótulos: recall@5 exato %.2f%%, sem acentos %.2f%%, typo unitário %.2f%%; MRR@5 typo %.4f%n",
            100*exatas.recall(),100*semAcentos.recall(),100*erros.recall(),erros.mrr());
        assertEquals(256,exatas.total());
        assertEquals(256,semAcentos.total());
        assertEquals(256,erros.total());
        assertEquals(1.0,exatas.recall(),"Consulta pelo título deve recuperar o próprio ID");
        assertEquals(1.0,semAcentos.recall(),"Busca deve normalizar acentos");
        assertTrue(erros.recall()>=0.90,"Analisar regressão de recuperação com erro tipográfico");
    }

    private ResultadoBusca medir(java.util.List<Problema> base,BuscaProblemas busca,
            java.util.function.Function<Problema,String> consulta) {
        int encontrados=0;
        double mrr=0;
        for(var problema:base) {
            var candidatos=busca.selecionar(consulta.apply(problema));
            int posicao=1;
            for(var candidato:candidatos) {
                if(candidato.idOrigem()==problema.getIdOrigem()) {
                    encontrados++;
                    mrr+=1.0/posicao;
                    break;
                }
                posicao++;
            }
        }
        return new ResultadoBusca(base.size(),(double)encontrados/base.size(),mrr/base.size());
    }

    private record ResultadoBusca(int total,double recall,double mrr) {}

    private static String erroTipograficoSintetico(Problema problema) {
        String descricao=Normalizer.normalize(problema.getDescricao(),Normalizer.Form.NFD)
            .replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT);
        var palavras=new java.util.ArrayList<>(java.util.List.of(descricao.split(" ")));
        for(int i=palavras.size()-1;i>=0;i--) {
            String palavra=palavras.get(i).replaceAll("[^a-z0-9]","");
            if(palavra.length()<6) continue;
            int indice=palavras.get(i).indexOf(palavra.charAt(palavra.length()/2));
            if(indice>=0) {
                String original=palavras.get(i);
                palavras.set(i,original.substring(0,indice)+original.substring(indice+1));
                return String.join(" ",palavras);
            }
        }
        return descricao;
    }

    private void avaliarClassificadorAutorizado(List<Problema> base,PostgreSQLContainer pg) {
        if (!Boolean.getBoolean("laya.real")) return;
        assertEquals(256,base.size(),"Conjunto autorizado da aba Problemas e Soluções");
        var validacao=new HashSet<Long>();
        var categorias=base.stream().collect(Collectors.groupingBy(Problema::getCategoria));
        for(var itens:categorias.values()) {
            itens.sort(Comparator.comparing(Problema::getIdOrigem));
            for(int i=0;i<itens.size();i++)
                if(itens.size()>1 && i%5==0) validacao.add(itens.get(i).getIdOrigem());
        }
        var argumentos=new String[]{
            "--spring.main.web-application-type=servlet","--spring.main.banner-mode=off",
            "--server.address=127.0.0.1","--server.port=0",
            "--spring.datasource.url="+pg.getJdbcUrl(),"--spring.datasource.username="+pg.getUsername(),
            "--spring.datasource.password="+pg.getPassword(),"--laya.base-url=http://127.0.0.1:8000",
            "--laya.api-key="+System.getenv().getOrDefault("LAYA_API_KEY",""),
            "--chatbotti.admin.inicial=benchmark",
            "--chatbotti.admin.senha-inicial="+UUID.randomUUID()
        };
        try(var contexto=SpringApplication.run(ChatbotApplication.class,argumentos)) {
            var busca=contexto.getBean(BuscaProblemas.class);
            var classificador=contexto.getBean(ClassificadorLaya.class);
            var riscos=mapaRiscos(contexto.getBean(JdbcTemplate.class));
            var resultados=new ArrayList<ResultadoClassificacao>(base.size());
            for(int i=0;i<base.size();i++) {
                var problema=base.get(i);
                var candidatos=busca.selecionar(problema.getDescricao());
                var opcoes=new LinkedHashMap<Long,String>();
                candidatos.forEach(c->opcoes.put(c.idOrigem(),c.descricao()));
                long inicio=System.nanoTime();
                var resultado=opcoes.isEmpty()?null:classificador.classificar(problema.getDescricao(),opcoes);
                double ms=(System.nanoTime()-inicio)/1_000_000.0;
                String situacao=resultado==null?"SEM_CANDIDATO":resultado.situacao().name();
                boolean correto=resultado!=null && resultado.situacao()==ClassificadorLaya.Situacao.CANDIDATO &&
                    Objects.equals(resultado.idOrigem(),problema.getIdOrigem());
                String divisao=validacao.contains(problema.getIdOrigem())?"VALIDACAO":"CALIBRACAO";
                resultados.add(new ResultadoClassificacao(problema.getCategoria(),
                    riscos.getOrDefault(problema.getIdOrigem(),"PENDENTE"),divisao,situacao,correto,
                    resultado==null?null:resultado.confianca(),resultado==null?null:resultado.margem(),ms));
                if((i+1)%32==0 || i+1==base.size()) {
                    long aceitos=resultados.stream().filter(r->r.situacao().equals("CANDIDATO")).count();
                    System.out.printf(Locale.ROOT,"Laya autorizados %d/%d: candidatos=%d rejeicoes=%d%n",
                        i+1,base.size(),aceitos,resultados.size()-aceitos);
                }
            }
            var estados=resultados.stream().collect(Collectors.groupingBy(
                ResultadoClassificacao::situacao,TreeMap::new,Collectors.counting()));
            System.out.println("Laya estados autorizados "+estados);
            imprimirResumoClassificacao("TOTAL",resultados);
            for(String divisao:List.of("CALIBRACAO","VALIDACAO"))
                imprimirResumoClassificacao(divisao,resultados.stream().filter(r->r.divisao().equals(divisao)).toList());
            for(var entrada:new TreeMap<>(resultados.stream().collect(Collectors.groupingBy(
                    ResultadoClassificacao::categoria))).entrySet())
                imprimirResumoClassificacao("CATEGORIA "+entrada.getKey(),entrada.getValue());
            for(String risco:List.of("ALTO","MODERADO","BAIXO","PENDENTE")) {
                var itens=resultados.stream().filter(r->r.risco().equals(risco)).toList();
                if(!itens.isEmpty()) imprimirResumoClassificacao("RISCO "+risco,itens);
            }
            long falhas=resultados.stream().filter(r->List.of("INVALIDO","INDISPONIVEL","SEM_CANDIDATO")
                .contains(r.situacao())).count();
            assertEquals(0,falhas,"Falhas técnicas na classificação do conjunto autorizado");
            assertEquals(base.size(),resultados.size());
        }
    }

    private Map<Long,String> mapaRiscos(JdbcTemplate db) {
        var itens=db.query("""
            select p.id_origem,case coalesce(max(case e.risco when 'ALTO' then 3
                when 'MODERADO' then 2 when 'BAIXO' then 1 else 0 end),0)
              when 3 then 'ALTO' when 2 then 'MODERADO' when 1 then 'BAIXO' else 'PENDENTE' end
            from problemas p left join etapas_solucao e on e.problema_id=p.id group by p.id_origem
            """,(rs,n)->Map.entry(rs.getLong(1),rs.getString(2)));
        return itens.stream().collect(Collectors.toMap(Map.Entry::getKey,Map.Entry::getValue));
    }

    private void imprimirResumoClassificacao(String grupo,List<ResultadoClassificacao> itens) {
        if(itens.isEmpty()) return;
        long candidatos=itens.stream().filter(r->r.situacao().equals("CANDIDATO")).count();
        long corretos=itens.stream().filter(ResultadoClassificacao::correto).count();
        var tempos=itens.stream().map(ResultadoClassificacao::latenciaMs).sorted().toList();
        double media=tempos.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double p95=tempos.get((int)Math.ceil(tempos.size()*0.95)-1);
        long rejeicoes=itens.size()-candidatos;
        long falhas=itens.stream().filter(r->List.of("INVALIDO","INDISPONIVEL","SEM_CANDIDATO")
            .contains(r.situacao())).count();
        double precisao=candidatos==0?0:100.0*corretos/candidatos;
        var scored=itens.stream().filter(r->r.confianca()!=null).toList();
        double confianca=scored.stream().mapToDouble(ResultadoClassificacao::confianca).average().orElse(0);
        double margem=scored.stream().filter(r->r.margem()!=null)
            .mapToDouble(ResultadoClassificacao::margem).average().orElse(0);
        System.out.printf(Locale.ROOT,
            "Laya %s n=%d corretos=%d precisao=%.1f%% cobertura=%.1f%% rejeicao=%.1f%% falhas=%d confianca_media=%.3f margem_media=%.3f latencia_media=%.0fms p95=%.0fms%n",
            grupo,itens.size(),corretos,precisao,100.0*candidatos/itens.size(),
            100.0*rejeicoes/itens.size(),falhas,confianca,margem,media,p95);
    }

    private record ResultadoClassificacao(String categoria,String risco,String divisao,String situacao,
            boolean correto,Double confianca,Double margem,double latenciaMs) {}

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
                "--spring.datasource.password="+pg.getPassword(),"--chatbotti.admin.inicial=gestor","--chatbotti.admin.senha-inicial="+chave);
             var http=cliente()) {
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
            String csrf=entrar(http,api+"admin/","gestor",chave);
            assertTrue(http.send(detalhe.build(),resposta).body().contains("instrucao"));
            var put=HttpRequest.newBuilder(URI.create(api+"admin/problemas/300/etapas/1"))
                .header("Content-Type","application/json")
                .PUT(HttpRequest.BodyPublishers.ofString("{\"versao\":1,\"risco\":\"ALTO\",\"aprovado\":true}"));
            assertEquals(403,http.send(put.build(),resposta).statusCode());
            put.header("X-CSRF-TOKEN",csrf);
            assertEquals(200,http.send(put.build(),resposta).statusCode());
            assertEquals(409,http.send(put.build(),resposta).statusCode());
            assertFalse(ctx.getBean(JdbcTemplate.class).queryForObject("select revisado from problemas where id_origem=300",Boolean.class));
            new FluxoAtendimento(api,ctx.getBean(JdbcTemplate.class)).verificar();
            verificarPainel(http,api+"admin/",csrf,ctx.getBean(JdbcTemplate.class));
            perfis(http,api+"admin/",csrf,ctx.getBean(JdbcTemplate.class));
        } finally {
            laya.stop(0);
        }
    }

    private void verificarPainel(HttpClient http,String api,String csrf,JdbcTemplate db) throws Exception {
        var json=new tools.jackson.databind.ObjectMapper();
        var texto=HttpResponse.BodyHandlers.ofString();
        for (var rota:java.util.List.of("atendimentos","categorias","importacoes/1","problemas","relatorios")) {
            var req=HttpRequest.newBuilder(URI.create(api+rota));
            try (var anonimo=cliente()) { assertEquals(401,anonimo.send(req.build(),texto).statusCode()); }
            var res=http.send(req.build(),texto);
            assertEquals(200,res.statusCode());
            assertTrue(res.headers().firstValue("Cache-Control").orElseThrow().contains("no-store"));
        }
        var lista=HttpRequest.newBuilder(URI.create(api+"atendimentos?estado=TECNICO&origem=150"));
        var relatorio=HttpRequest.newBuilder(URI.create(api+"relatorios"));
        var dados=json.readTree(http.send(relatorio.build(),texto).body());
        assertEquals(6,dados.at("/indicadores/total").asInt());
        assertEquals(1,dados.at("/indicadores/resolvidos").asInt());
        assertEquals(5,dados.at("/indicadores/encaminhados").asInt());
        assertEquals(2,dados.at("/indicadores/avaliacoes").asInt());
        assertEquals(4.0,dados.at("/indicadores/notaMedia").asDouble());
        assertEquals(150,dados.at("/problemas/0/idOrigem").asInt());
        assertEquals(6,dados.at("/problemas/0/total").asInt());
        assertEquals(2,dados.get("notas").size());
        assertFalse(dados.toString().contains("titular"));
        db.update("""
            insert into atendimentos(id,titular,id_origem,versao_problema,estado,criado_em)
            values(gen_random_uuid(),gen_random_uuid(),150,1,'INICIAL','2025-06-02T02:59:59Z')
            """);
        String filtro=api+"relatorios?inicio=2025-06-01&fim=2025-06-01";
        var aberto=json.readTree(http.send(relatorio.uri(URI.create(filtro)).build(),texto).body());
        assertEquals(1,aberto.at("/indicadores/total").asInt());
        assertTrue(aberto.at("/indicadores/segundosMedios").isNull());
        assertTrue(aberto.at("/indicadores/notaMedia").isNull());
        var vazio=json.readTree(http.send(relatorio.uri(URI.create(filtro.replace("06-01","06-02"))).build(),texto).body());
        assertEquals(0,vazio.at("/indicadores/total").asInt());
        assertEquals(400,http.send(relatorio.uri(URI.create(api+"relatorios?inicio=2025-06-02&fim=2025-06-01")).build(),texto).statusCode());
        var res=http.send(lista.build(),texto);
        assertFalse(res.body().contains("titular"));
        assertFalse(res.body().contains("instrucao"));
        var pagina=json.readTree(res.body());
        assertTrue(pagina.get("total").asInt()>0);
        var item=pagina.at("/itens/0");
        assertEquals("TECNICO",item.get("estado").asString());
        var eventos=HttpRequest.newBuilder(URI.create(api+"atendimentos/"+item.get("id").asString()));
        try (var anonimo=cliente()) { assertEquals(401,anonimo.send(eventos.build(),texto).statusCode()); }
        assertTrue(http.send(eventos.build(),texto).body().contains("DIAGNOSTICO"));
        assertEquals(400,http.send(lista.uri(URI.create(api+"atendimentos?inicio=2026-02-01&fim=2026-01-01")).build(),texto).statusCode());
        long categoria=db.queryForObject("select min(id) from categorias",Long.class);
        long grupo=db.queryForObject("select min(id) from grupos_categoria where id<>(select grupo_id from categorias where id=?)",Long.class,categoria);
        var troca=HttpRequest.newBuilder(URI.create(api+"categorias/"+categoria+"/grupo"))
            .header("Content-Type","application/json")
            .PUT(HttpRequest.BodyPublishers.ofString("{\"versao\":1,\"grupo\":"+grupo+"}"));
        assertEquals(403,http.send(troca.build(),texto).statusCode());
        troca.header("X-CSRF-TOKEN",csrf);
        assertEquals(200,http.send(troca.build(),texto).statusCode());
        assertEquals(409,http.send(troca.build(),texto).statusCode());
        assertEquals(1,db.queryForObject("select count(*) from historico_grupos where categoria_id=?",Integer.class,categoria));
    }

    private HttpClient cliente() {
        return HttpClient.newBuilder().cookieHandler(new java.net.CookieManager()).build();
    }

    private String token(HttpClient http,String api) throws Exception {
        var res=http.send(HttpRequest.newBuilder(URI.create(api+"sessao")).build(),HttpResponse.BodyHandlers.ofString());
        assertEquals(200,res.statusCode());
        return new tools.jackson.databind.ObjectMapper().readTree(res.body()).get("csrf").asString();
    }

    private String entrar(HttpClient http,String api,String login,String senha) throws Exception {
        var req=HttpRequest.newBuilder(URI.create(api+"entrar")).header("X-CSRF-TOKEN",token(http,api))
            .header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString("username="+login+"&password="+senha)).build();
        assertEquals(204,http.send(req,HttpResponse.BodyHandlers.discarding()).statusCode());
        return token(http,api);
    }

    private void perfis(HttpClient admin,String api,String csrf,JdbcTemplate db) throws Exception {
        var texto=HttpResponse.BodyHandlers.ofString();
        assertEquals("gestor",db.queryForObject("select responsavel from historico_grupos",String.class));
        assertEquals("gestor",db.queryForObject("select responsavel from registros_auditoria where acao='REVISAR' limit 1",String.class));
        for (String perfil:java.util.List.of("TECNICO","AUDITOR")) {
            String senha=java.util.UUID.randomUUID().toString();
            String login=perfil.toLowerCase(java.util.Locale.ROOT);
            var contas=HttpRequest.newBuilder(URI.create(api+"usuarios"));
            var criar=HttpRequest.newBuilder(URI.create(api+"usuarios")).header("Content-Type","application/json")
                .header("X-CSRF-TOKEN",csrf).POST(HttpRequest.BodyPublishers.ofString(
                    "{\"login\":\""+login+"\",\"perfil\":\""+perfil+"\",\"senha\":\""+senha+"\"}")).build();
            assertEquals(200,admin.send(criar,texto).statusCode());
            var lista=admin.send(contas.build(),texto);
            assertEquals(200,lista.statusCode());
            assertFalse(lista.body().contains("senha_hash"));
            assertFalse(lista.body().contains(senha));
            try (var outro=cliente()) {
                String token=entrar(outro,api,login,senha);
                assertEquals(403,outro.send(contas.build(),texto).statusCode());
                var detalhes=HttpRequest.newBuilder(URI.create(api+"problemas/150")).build();
                assertEquals(perfil.equals("TECNICO")?200:403,outro.send(detalhes,texto).statusCode());
                var historico=HttpRequest.newBuilder(URI.create(api+"atendimentos")).build();
                assertEquals(200,outro.send(historico,texto).statusCode());
                assertEquals(200,outro.send(HttpRequest.newBuilder(URI.create(api+"relatorios")).build(),texto).statusCode());
                var importar=HttpRequest.newBuilder(URI.create(api+"importacoes")).header("X-CSRF-TOKEN",token)
                    .POST(HttpRequest.BodyPublishers.noBody()).build();
                assertEquals(403,outro.send(importar,texto).statusCode());
                var suspender=HttpRequest.newBuilder(URI.create(api+"usuarios/"+login)).header("X-CSRF-TOKEN",csrf)
                    .header("Content-Type","application/json").PUT(HttpRequest.BodyPublishers.ofString(
                        "{\"versao\":1,\"ativo\":false,\"perfil\":\""+perfil+"\"}")).build();
                assertEquals(200,admin.send(suspender,texto).statusCode());
                assertEquals(401,outro.send(historico,texto).statusCode());
            }
        }
        var sair=HttpRequest.newBuilder(URI.create(api+"sair")).header("X-CSRF-TOKEN",csrf)
            .POST(HttpRequest.BodyPublishers.noBody()).build();
        assertEquals(204,admin.send(sair,texto).statusCode());
        assertEquals(401,admin.send(HttpRequest.newBuilder(URI.create(api+"usuarios")).build(),texto).statusCode());
    }
}
