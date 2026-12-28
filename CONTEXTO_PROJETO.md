# UniqTec Chatbot TI — histórico, arquitetura e continuidade

Data do checkpoint: 26/12/2026. Este documento resume o contexto funcional/técnico discutido no ChatGPT e a fase inicial implementada. Leia também AGENTS.md e README.md. O estado local poderá ter evoluído; confira antes de modificar.

## 1. Objetivo e requisitos
Construir chatbot web de autoatendimento em PT-BR, para que pessoas sem conhecimentos técnicos descrevam sintomas de informática em linguagem natural. Identificar o problema da base, fazer perguntas complementares quando houver ambiguidade, apresentar exclusivamente procedimentos aprovados da planilha (uma etapa por vez), perguntar se resolveu, registrar atendimento, permitir avaliação e encaminhar a técnico quando não houver solução adequada. Não inventar respostas nem tomar decisão de alto risco por confiança do modelo.
Interface responsiva Vue/PrimeVue: chat com texto livre, opções de assistência/confirmar diagnóstico, botões “resolvido”, “continuar”, “preciso de técnico”; painel administrativo para gerenciar categorias/problemas/soluções e revisão, importações, histórico e relatórios.
As decisões fixas de stack, segurança e nomenclatura estão em AGENTS.md.

## 2. Base real e modelagem
Arquivo fornecido: Issues.xlsx; cópia original no projeto da Fase 1 em backend/src/main/resources/base/Issues.xlsx.
Aba EXCLUSIVA: «Problemas e Soluções», colunas ID, Categoria, Problema, Solução.
- 256 registros (IDs 1 a 256, únicos), 17 categorias, nenhum campo obrigatório vazio, nenhuma descrição exatamente duplicada. 1.556 etapas numeradas detectadas; média de 6,1 etapas por solução. Pode haver sobreposição semântica entre descrições. Preserve original integral, Unicode, ID de origem, categoria e ordem das etapas.
- Outras abas: Instruções e Resumo por Categoria. Não usar como fonte dos problemas/soluções.
- Categorias e contagens: Sistema Operacional 81; Notebook 33; Internet / Roteador 24; Hardware - Placa-mãe / Fonte 20; Hardware - GPU / Display 15; Hardware - Armazenamento 13; Periféricos - Impressora 10; Periféricos - Áudio 10; Hardware - RAM 8; Periféricos - Monitor 8; Hardware - CPU 7; Periféricos - Teclado/Mouse 7; Hardware 5; Periféricos 5; Periféricos - Webcam 4; Rede Local / Cabo 3; Segurança / Malware 3.
- Proposta de agrupamento: Sistema Operacional 81, Hardware 68, Periféricos 44, Notebook 33, Internet/Roteador 24, Rede Local/Cabo 3, Segurança/Malware 3. Preservar categorias originais.
- Registro real ID 150: categoria Periféricos - Impressora; relato “Impressora aparece offline mesmo ligada e conectada.”. O ID fictício PROB_001 usado no teste de Laya **não é** o ID real da planilha.
- Modelagem proposta: grupos_categoria, categorias, problemas (id, id_origem unique, categoria_id, descricao, solucao_original, ativo, revisão), etapas_solucao (problema_id, ordem, instrucao, risco, revisão), atendimentos, mensagens, diagnosticos, etapas_atendimento, usuarios, perfis_acesso, avaliacoes, importacoes_planilha, registros_auditoria. Ajustar ao código existente antes de criar novas entidades. Preservar dados em novas migrações Flyway.
- Níveis de risco a revisar tecnicamente: baixo (verificações simples), moderado (serviços/drivers, confirmar autorização), alto (BIOS, TPM, formatar, partições, firewall, componentes físicos e afins). Todos os procedimentos importados começam pendentes de revisão; não considerar apenas palavras-chave como aprovação.

## 3. Laya — instância e contrato real
Repo: https://github.com/NandhaKishorM/laya
Usuário já executou Laya Serve em CPU local, http://localhost:8000. Não confundir localhost do Windows com o ambiente remoto.
OpenAPI em http://localhost:8000/openapi.json, OpenAPI 3.1.0, título laya-serve, info.version 0.1.0 (versão da API declarada, não prova da versão do pacote ou modelo). Endpoints confirmados no contrato: GET /health; POST /v1/route; POST /v1/systemone; POST /v1/systemone/batch. Authorization opcional na especificação; bearer token se configurado. Schemas do corpo de inferência não são declarados no OpenAPI.
Resposta real de health: status ok, device cpu, loaded inicialmente vazio, revisions/checkpoint_devices/cpu_fallbacks objetos, device_is_preference true.
A requisição testada pelo usuário no PowerShell:

```json
{
  "state": {"relato": "Minha impressora aparece offline"},
  "questions": {
    "problema": {
      "type": "choice",
      "instructions": "Identifique o problema de TI relatado.",
      "criteria": {
        "PROB_001": "Impressora offline",
        "PROB_002": "Impressora sem papel",
        "PROB_003": "Computador lento",
        "PROB_004": "Falha de internet",
        "OUTRO": "Nenhuma das alternativas"
      }
    }
  }
}
```

Resposta observada (campos relevantes):
```json
{
  "model": "laya-rl-agent",
  "answers": {
    "problema": {
      "type": "choice",
      "choice": "PROB_001",
      "probabilities": {"PROB_002": 0.0397, "OUTRO": 0.039, "PROB_004": 0.1191, "PROB_001": 0.6947, "PROB_003": 0.1075},
      "confidence": 0.3781,
      "answer_confidence": 0.6947,
      "action": {"act_probability": 1.0},
      "x_jev_confidence": 0.6184
    }
  },
  "usage": {
    "input_tokens": 80,
    "output_tokens": 0,
    "state_tokens": 11,
    "state_tokens_dropped": 0,
    "truncated": false,
    "truncated_questions": []
  },
  "routing": {
    "model": "multilingual",
    "repo": "convaiinnovations/laya/multilingual",
    "reason": "Latin script, language not identified and no non-English letters; using default (multilingual)",
    "detection": {"script":"latin","script_profile":{"latin":1.0},"language":null,"is_english":true,"language_decided":true,"diacritic_rate":0.0,"non_latin_fraction":0.0,"mixed_segment":null},
    "workflow": null
  }
}
```
A resposta real não tem route, abstain ou prediction_set. Não dependa desses campos; routing identifica modelo, não decisão de atendimento. Usar answer_confidence para avaliar classificação, verificar validade do ID, margem entre candidatos e truncamento. Não confundir confidence com answer_confidence ou act_probability. Usar probabilidade como heurística, não garantia.
Para testar em PowerShell, construir corpo via ConvertTo-Json -Depth 10 e Invoke-RestMethod -Method Post -Uri http://localhost:8000/v1/systemone -ContentType application/json -Body ([System.Text.Encoding]::UTF8.GetBytes($body)); use dados reais autorizados e sem credenciais.
Estratégia: seleção textual de candidatos (PostgreSQL full-text search e similaridade, com fallback global), classificação hierárquica por grupos quando útil; enviar apenas shortlist pequena com IDs reais + OUTRO. Nunca enviar os 256 itens em uma pergunta. A quantidade de opções e tokens depende do modelo/versão, validar com instância local. Não usar limite do Jev. Se base ou Laya mudar, medir novamente em PT-BR.
Limiares provisórios propostos (não calibrados): >=0,80 apresenta solução somente após validar risco/revisão e evidência; >=0,55 e <0,80 confirma diagnóstico; <0,55 pergunta mais detalhes; OUTRO, identificador inválido, baixa margem, truncamento ou indisponibilidade encaminham/reprocessam conforme o caso. Não expor score ao usuário como certeza. Em baixa confiança, não adivinhar. Após cada etapa, perguntar se resolveu; não apresentar procedimento arriscado sem técnico.
Laya configurável via LAYA_BASE_URL (default http://localhost:8000), LAYA_API_KEY, LAYA_CONNECT_TIMEOUT, LAYA_READ_TIMEOUT. Se back-end em Docker e Laya no host Windows, configurar conectividade entre container e host em vez de localhost. Não expor tokens.

## 4. Estado entregue da fase inicial
Arquivo ZIP da Fase 1 foi disponibilizado ao usuário. Espera-se que tenha sido extraído na raiz C:\projetos\chatbotti, mas inspecione antes de assumir.
- backend/pom.xml, pacote br.com.uniqtec.chatbotti, Spring Boot 4.2.1, Java 25, Spring Modulith 2.2, wrappers para Windows/Linux.
- src/main/java/.../ChatbotApplication.java, módulos conhecimento (Problema, ProblemaRepository, LeitorPlanilha, ImportacaoInicial, CatalogoController) e integracao/laya (LayaClient, LayaConfiguration, LayaStatusController).
- Flyway V1__base_conhecimento.sql: tabela inicial problemas, id interno gerado, id_origem único, categoria string, descricao, solucao_original, revisado boolean default false. Não sobrescrever V1 se aplicada.
- ImportacaoInicial lê a aba correta via Apache POI, valida cabeçalho/campos/IDs e importa transacionalmente em banco vazio; se já populado ignora (a reimportação real ainda falta). Soluções preservadas; catálogo não retorna conteúdo de procedimentos.
- API: GET /api/conhecimento (total, categorias, itens, filtros busca/categoria); GET /api/laya/status (disponivel/dispositivo com falhas tratadas); actuator health.
- Frontend Vue/TypeScript/PrimeVue: painel de catálogo filtrável, paginado, situação de revisão e status Laya; não há conversa ou diagnóstico real ainda. Porta dev 5173, proxy /api para 8081; backend vinculado 127.0.0.1 (8081), PostgreSQL 5432 local.
- compose.yaml postgres:17, volume persistente e portas loopback. .env.example e README.md.
- Verificações feitas no ambiente remoto: Temurin 25.0.5.1 e Maven 3.10.2 compilaram Java; 4 testes aprovados (LeitorPlanilhaTest, ArquiteturaTest, dois de status com cliente simulado); npm run build aprovado (Vue/TS/Vite, aviso de chunk JS grande); planilha comparada byte a byte com original. Não houve teste com PostgreSQL real, chamada do backend ao Laya do Windows ou teste visual no navegador (binário indisponível). Não confundir resultado original do teste manual do Laya com integração completa.
- Nem autenticação, reimportação verdadeira, modelo normalizado, classificação POST, conversa, auditoria, revisão por etapa, deploy nem fluxo ponta a ponta foram concluídos. Não publicar aplicação atual.

## 5. Roadmap e tarefa imediata

Fase 1: Fundação e infraestrutura — implementada; primeiro validar no Windows: JDK, Docker Compose, API, frontend, Laya, leitura 256/17 e testes.
Fase 2: Base de conhecimento — parcialmente iniciada; completar a seguir:
1. Inspecionar código, Git, dados e V1 existente. Validar execução local. Se falhar, corrigir antes de avançar.
2. Criar migração nova e entidades para grupos/categorias, problemas, etapas numeradas com ID original, ordem, texto e status de revisão/risco. Migrar sem perder dados.
3. Implementar importação idempotente/versionada: comparar ID de origem/conteúdo, relatório de inseridos/atualizados/inalterados/rejeitados, transação, persistência de histórico, não apagar registros por ausência sem regra/confirmacão, invalidar aprovação quando conteúdo muda. Validar arquivo/aba/cabeçalho/duplicações e preservar texto original. Não executar instruções da planilha.
4. Implementar manutenção e revisão controladas, sem publicar procedimentos pendentes. Para endpoints administrativos com mutação, adicionar autenticação/autorização apropriadas antes de expô-los; manter escopo local. Revisão por etapa e risco com intervenção humana.
5. Atualizar catálogo, filtros e visualização administrativa; não retornar conteúdo restrito a usuário não autorizado.
6. Testar importação duplicada, alterações, erro de dados, rollback, migração em base existente, segurança da publicação e contagem de 256 problemas/17 categorias/1.556 etapas esperadas no arquivo original. Adicionar teste de integração PostgreSQL com Testcontainers se Docker disponível.
7. Registrar documentação e resultados neste arquivo.

Fase 3: integração completa Laya (DTOs reais Choice/usage/routing, HTTP Service Client, POST /v1/systemone, timeouts, validações e testes de contrato com mock/instância real).
Fase 4: diagnóstico (shortlist, classificação, critérios calibrados, perguntas complementares, validação/retentativa controlada, fallback manual).
Fase 5: motor de atendimento (etapas aprovadas, confirmação, status, segurança, sessão, resumo para técnico).
Fase 6: chatbot conversacional Vue/PrimeVue, acessibilidade e responsividade.
Fase 7: painel administrativo completo.
Fase 8: segurança e autenticação completas (proteção básica desde as primeiras fases).
Fase 9: relatórios (taxa de resolução, problemas recorrentes, satisfação, tempo, encaminhamentos).
Fase 10: calibração e testes (dataset PT-BR real/autorizado, separado treino/validação, precisão/cobertura/rejeição por categoria e risco, integração real, carga e erros).
Fase 11: deploy e observabilidade (Docker, Nginx, segredos, HTTPS, backup/restore, métricas e documentação).

## 6. Critérios de continuidade
Ao final de cada sessão, atualizar este checkpoint com fase concluída/parcial/pendente, arquivos alterados, comandos e resultados, problemas em aberto, decisões novas e próximo passo. Não substituir história verificada por presunções. Se já houver alterações locais ou arquivos de instrução, reconciliar; não sobrescrever.

## 7. Validação local da Fase 1
Em 26/12/2026, Docker Compose saudável em 127.0.0.1:5433 (5432 ocupada). SQL confirmou 256 problemas, 17 categorias, 1.556 marcadores e zero revisados. mvnw.cmd test passou nos 4 testes em Zulu 25.0.2 e 26.0.1 (padrão da máquina). npm.cmd run build passou com Node 22.14 e dependências instaladas, aviso de chunk de 731 kB. Vite 5173 HTTP 200, proxy do catálogo 256/17, actuator 8081 UP, Laya /health ok e /api/laya/status disponível em CPU. Serviços existentes, Spring em Java 26. Sem inferência ou teste visual nesta etapa. Próximo passo: Fase 2.

## 8. Fase 2 — checkpoint de 26/12/2026

Implementada e validada no banco e na API. Validação visual pendente. Este checkpoint atualiza o estado histórico das seções 4 e 5.

- V2__normalizacao.sql aplicada com Flyway sobre a V1 populada, preservando IDs, categoria textual, solução integral e revisão anterior. Tabelas grupos_categoria, categorias, etapas_solucao, importacoes_planilha e registros_auditoria. Problema ganhou vínculo normalizado, estado e versão. Entidades Categoria, GrupoCategoria e EtapaSolucao. Agrupamento por prefixos Hardware e Periféricos, demais nomes originais. SQL local após a migração confirmou 7 grupos, 17 categorias, 256 problemas e 1.556 etapas, todas pendentes. V1 e Issues.xlsx intactos.
- LeitorPlanilha, ImportacaoInicial e Importador usam a aba exclusiva e o arquivo configurado. Reimportação explícita com JdbcTemplate e TransactionTemplate no módulo conhecimento, serialização das escritas, versão por problema, histórico de lotes e auditoria de mudanças. Arquivo inválido conta como uma rejeição, falha de integridade rejeita o lote. Não há exclusão por ausência. Mudanças invalidam a revisão e recriam as etapas. Histórico de eventos e versões, sem cópias integrais de cada versão passada. A migração da base preexistente não cria lote retroativo.
- CatalogoController e App.vue filtram grupo e revisão, omitem inativos e instruções. AdministracaoController, AcessoTecnico, application.properties e Administracao.vue implementam /api/admin, reimportação, histórico, ativação e revisão humana com controle de versão. Risco alto impede liberação. A edição do conteúdo é exclusiva via planilha. README atualizado. Administração desativada sem CHATBOTTI_ADMIN_TOKEN de pelo menos 32 caracteres. Bearer técnico local único, sem identidade individual. Não publicar. Autorização para risco moderado e encaminhamento efetivo ao técnico pertencem ao motor futuro.
- pom.xml e BasePostgresTest com Testcontainers PostgreSQL 17. Após limpar classes incompatíveis e concluir gravação das entidades, mvnw.cmd clean test passou. Suíte ampliada com mvnw.cmd test em Zulu 25.0.2 passou nos 5 testes, zero falhas e omissões. Integração cobre migração da V1 com planilha real, 256 inalterados, ID duplicado, rollback após erro na segunda linha, inserção, alteração, ausência, invalidação, HTTP real com acesso negado e permitido, revisão e conflito 409. Mutações de teste só no banco descartável.
- Corrigido erro TypeScript no tratamento de resposta vazia. npm.cmd run build passou (chunk 736 kB). git diff --check sem erros. Processos anteriores 8081/5173 preservados. Verificação temporária com SERVER_PORT=8082 e mvnw.cmd spring-boot:run em Java 25, Vite 5174 com proxy 8082. Actuator UP, catálogo 256 com grupo, Laya CPU disponível, componente Vue HTTP 200 e administração sem configuração 403. Portas padrão continuam 8081/5173 e exigem reinício do backend antigo. O acesso automatizado ao navegador estava indisponível.

Próximo passo: conferir visualmente os filtros e a área técnica em ambiente de teste, sem aprovar a base real. Depois iniciar Fase 3 conforme seção 3. Continuam pendentes revisão técnica humana, autenticação individual, testes de interface, otimização de bundle e demais fases. Nenhum POST de classificação realizado nesta etapa.

## 9. Fase 3 — integração Laya validada em 26/12/2026

Partida no commit e9aab49. Laya em localhost:8000 respondeu ok em /health. OpenAPI laya-serve 0.1.0 confirmou /v1/systemone. Mantidos cliente declarativo, RestClient, timeouts e Bearer opcionais da configuração existente. LayaClient.java passou a representar a consulta e respostas choice, usage e routing com records. ClassificadorLaya.java é o serviço interno exportado por integracao :: laya via package-info.java. Sem rota pública de inferência, mudanças no banco, exposição de soluções ou interação com procedimentos. README atualizado. Processos Spring anteriores não reiniciados.

O chamador da Fase 4 deve obter IDs reais ativos e descrições do catálogo em ordem de relevância estável. Limite inicial de 1 a 5 candidatos mais OUTRO, sem inferir limite do modelo. O serviço valida escolha, conjunto e distribuição das probabilidades, answer_confidence, descarte de tokens e truncamento. Calcula margem contra a melhor alternativa. Em empate ou abaixo de 0,55 retorna INCERTO sem ID. OUTRO, falha HTTP, timeout, truncamento e contrato inválido também não produzem candidato. Um candidato nunca equivale a autorização para mostrar etapas.

Evidência com “Minha impressora aparece offline”, IDs reais 150 e 149, 76 tokens de entrada no teste direto. A primeira suíte com chamada real falhou ao esperar 150 e receber 149. POSTs controlados via Invoke-RestMethod reproduziram sensibilidade à ordem:

| Ordem | Escolha | answer_confidence |
|---|---|---|
| 150, 149, OUTRO | 149 | 0,4595 |
| 149, 150, OUTRO | 150 | 0,4099 |
| OUTRO, 150, 149 | 150 | 0,6375 |

Fixado OUTRO primeiro e preservada a ordem de entrada dos demais. No último cenário confidence foi 0,1761 e margem 0,4431. Teste de regressão para o erro com 0,4595. Esta amostra não comprova precisão ou superioridade de uma ordem.

Em backend com Zulu 25.0.2, **mvnw.cmd -o test "-Dlaya.real=true"** passou em 11 testes, zero falhas ou omissões, incluindo arquitetura, Testcontainers PostgreSQL 17, leitor, status, servidor HTTP simulado e chamada Java real (150). O modo offline vale para dependências Maven. ClassificadorLayaTest cobre também Bearer, UTF-8, erros, timeout, limites, OUTRO e truncamento. LayaStatusControllerTest adaptado ao cliente ampliado. Acesso ao navegador ainda indisponível, validação visual da Fase 2 pendente.

Próximo passo: Fase 4, seleção textual PostgreSQL de problemas ativos, desempate determinístico, fallback global, política de margem e confirmação. Avaliar variações de ordem, quantidade e truncamento com amostras PT-BR autorizadas. Manter revisão humana pendente e bloqueio de procedimentos. Sem diagnóstico automático no painel nesta fase.

## 10. Fase 4 — motor de diagnóstico local

Partida no commit 7025c06. V3__busca_diagnostico.sql habilita unaccent e pg_trgm, preenche texto_busca e mantém a normalização por trigger. BuscaProblemas usa full-text em português nos ativos e word_similarity global se nenhum documento reunir os termos. Limiar experimental de similaridade 0,35. Retorna até cinco candidatos por nota e ID de origem, sem instruções. Em base maior, medir custo da varredura de similaridade. V1, V2 e planilha preservadas.

MotorDiagnostico e DiagnosticoController no módulo diagnostico. POST /api/diagnostico recebe relato de até 500 caracteres. DETALHAR pede novo relato quando não há evidência, confiança suficiente (0,55) ou margem (0,15). CONFIRMAR para confiança intermediária, verificação direta a partir de 0,80. Em truncamento com mais de dois candidatos, uma retentativa com os dois primeiros. OUTRO, falha, resposta inválida ou truncamento persistente orientam TECNICO. Valores provisórios, sem calibração de precisão.

POST /api/diagnostico/confirmacao exige mesma sessão, referência descartável de cinco minutos e booleano confirmado. A sessão guarda apenas a proposta e validade, sem relato. Rejeição ou versão alterada pede detalhes. IDENTIFICADO exige problema ativo na versão consultada, revisão integral e etapas de risco baixo/moderado. Alto risco ou falta de revisão exige técnico. Nenhuma rota devolve instruções, probabilidades ou abre chamado. README contém exemplos. O painel Vue ainda não chama essas rotas.

Validação em 26/12/2026. BasePostgresTest ampliado com migração, pesquisa, erro de digitação, inativos, versão e validação HTTP. MotorDiagnosticoTest cobre políticas, confirmação, sessão, reuso, falha e retentativa. Após a verificação isolada, mvnw.cmd -o spring-boot:run com SERVER_PORT=8083 em Zulu 25.0.2 aplicou V3 no banco local. SQL via docker compose exec confirmou 256 descrições normalizadas, zero revisados e 1.556 etapas pendentes. Portas 8081/8082 anteriores preservadas. Actuator UP e Laya disponível. POST real “Minha impressora aparece offline” em 4,12 s retornou CONFIRMAR com ID 150, confirmação positiva retornou TECNICO, repetição HTTP 409. Primeiro teste real da suíte retornou INDISPONIVEL em 30,87 s durante inicialização simultânea do Spring. Manter timeout e monitorar latência sob carga.

Reexecução de mvnw.cmd -o test "-Dlaya.real=true" sem inicialização concorrente passou em 2 min 21 s, 15 testes, zero falhas e omissões, inclusive Testcontainers e Laya real. Fase 4 validada no escopo local da API. Continuam pendentes validação visual do painel, calibração em PT-BR, revisão técnica humana e testes de carga. Próximo passo: Fase 5, persistir atendimento, controlar uma etapa aprovada por vez, obter autorização para risco moderado, bloquear risco alto, perguntar se resolveu e preparar resumo para técnico. Revalidar conteúdo e versão antes de cada etapa.

## 11. Fase 5 — motor de atendimento

Partida no commit 5d35d44. A V4__atendimentos.sql acrescenta atendimentos e etapas_atendimento. O módulo atendimento (Atendimentos, AtendimentoController) registra a decisão final do diagnóstico, o ID de origem e a versão quando disponíveis, estados, ações, ordens, horários e motivo do encaminhamento. Sem gravar no histórico relato, texto de procedimento, credenciais ou cookie. Um identificador aleatório associado à sessão restringe o acesso. O registro persiste após expiração da sessão, mas a retomada em outra sessão não está disponível. A conversa anterior à decisão final não é persistida.

DiagnosticoController e MotorDiagnostico retornam atendimentoId nas decisões IDENTIFICADO e TECNICO. GET /api/atendimentos/{id} consulta o estado. POST /api/atendimentos/{id}/acoes exige revisao e acao. Estado inicial com revisão 0. Transações com bloqueio de linha e revisão impedem avanço duplicado. Outra sessão recebe 404. Conflitos retornam 409. BuscaProblemas.etapaSegura bloqueia a versão durante a consulta, verifica atividade e revisão de todo o procedimento e só permite baixo/moderado. Conteúdo alterado ou não aprovado bloqueia a exibição. Na próxima ação válida, encaminha ao técnico. Respostas de atendimento usam Cache-Control no-store.

INICIAR mostra apenas a primeira etapa elegível ou solicita autorização moderada. AUTORIZAR vale para a etapa atual e é autodeclaração, sem validação de perfil corporativo. RECUSAR encaminha ao técnico. A cada etapa o motor pergunta se resolveu. RESOLVIDO encerra e CONTINUAR avança ou encaminha após esgotamento. TECNICO pode ser solicitado a qualquer momento durante o fluxo ativo. Resumo com motivo, ID, versão e números das etapas apresentadas, sem presumir execução. Não abre chamado externo.

Em 26/12/2026, Zulu 25.0.2, mvnw.cmd -o test "-Dlaya.real=true" passou em 2 min 46 s nos 15 testes sem falhas ou omissões. BasePostgresTest executa FluxoAtendimento com PostgreSQL 17 descartável, Spring real, cliente HTTP com cookies e Laya simulado. Cobertura de pendências, resolução, autorização e recusa, isolamento, ações inválidas, reuso, esgotamento, mudança de versão e risco alto. Aprovações simuladas só no contêiner. Teste separado contra Laya real aprovado. MotorDiagnosticoTest adaptado. README atualizado.

Fase 5 validada no escopo da API local. Reiniciada a instância de teste em 8083 com SERVER_PORT=8083 e mvnw.cmd -o spring-boot:run. Actuator UP e Laya disponível. POST de impressora offline resultou em CONFIRMAR 150. Confirmação positiva criou um atendimento de teste real em TECNICO com motivo PROCEDIMENTO_BLOQUEADO, nenhuma etapa apresentada e instrução nula. GET em outra sessão retornou 404. SQL via docker compose exec confirmou o registro DIAGNOSTICO na ordem 0, Flyway 4, 256 problemas sem revisão e 1.556 etapas pendentes. O registro de teste foi preservado. As instâncias 8081/8082 continuam anteriores. O proxy Vue padrão aponta para 8081.

Próximo passo: Fase 6, chat Vue/PrimeVue responsivo e acessível, com sessão, relato, confirmação, autorização, uma etapa por vez, resolução e resumo. Apontar o proxy para a API atual durante os testes ou reiniciar a versão padrão. Pendentes validação visual, revisão humana da base, avaliação do usuário, calibração PT-BR, política de retenção e autenticação individual. Não liberar a base pendente ou publicar na Internet.

## 12. Fase 6 — conversa Vue/PrimeVue, 27/12/2026

Partida no commit 5b7b54a. App.vue abre Conversa.vue e carrega Catalogo.vue sob demanda, preservando administração e status do Laya. atendimento.ts centraliza as chamadas relativas /api com sessão, revisão, bloqueio de envio duplicado e recuperação por consulta após falha. conversa.css e main.ts organizam apresentação responsiva, foco, navegação por teclado e redução de movimento. Exemplos editáveis, limite de 500 caracteres, confirmação ou recusa, autorização moderada, uma instrução por vez, resolução, encaminhamento e resumo sem envio automático. A conversa fica em memória e as instruções anteriores não são adicionadas ao histórico. Ao voltar do catálogo o atendimento ativo é consultado novamente. Recarregar a página perde a conversa da tela. Não há avaliação nesta fase.

vite.config.ts aceita CHATBOTTI_API_PORT, padrão 8081. O arquivo local frontend/.env, ignorado pelo Git, aponta para 8083 nesta máquina. Usar http://127.0.0.1:5173/ para o chat e /#catalogo para administração. A instância legada 5174 não é a referência. Backend, migrações e aprovações sem alterações. README, package.json e lock atualizados.

Validação funcional: npm.cmd test em frontend passou nos cinco testes de tests/conversa.spec.ts com Vitest, Vue Test Utils e jsdom, incluindo confirmação, recusa, reenvio, risco moderado, resolução, falha de rede, conflito e expiração. npm.cmd run build passou na verificação TypeScript e no Vite, 324,10 kB JS inicial e 429,02 kB para catálogo sob demanda. Node local 22.14 apresentou avisos de compatibilidade de dependências transitivas (nopt e abbrev) e depreciação durante instalação. Preferir Node 24 LTS atualizado. git diff --check sem erros.

Vite respondeu HTTP 200. Invoke-RestMethod no proxy 5173 com sessão, Spring 8083 e Laya real: primeira tentativa retornou SEM_DIAGNOSTICO_SEGURO. Na segunda, impressora offline retornou CONFIRMAR 150, depois TECNICO e PROCEDIMENTO_BLOQUEADO sem instrução, e 404 em outra sessão. Estes dois atendimentos de teste permanecem no banco. Não houve aprovação da base. Os testes de componente usam respostas simuladas. O host de automação do navegador estava indisponível, portanto a inspeção visual em computador e celular e o teste completo no navegador seguem pendentes. Não foi repetida a suíte Maven nesta fase exclusivamente frontend.

Próximo passo: validar visualmente a conversa quando houver navegador disponível e iniciar a Fase 7, painel administrativo completo, mantendo acesso técnico protegido. Pendentes revisão humana, avaliação, calibração PT-BR, autenticação individual e retenção. Não publicar externamente.

## 13. Fase 7 — painel administrativo, 27/12/2026

Partida no commit c167e41. Acesso em http://127.0.0.1:5173/#administracao. App.vue separa o painel do catálogo e da conversa. Catalogo.vue mantém o atalho. Administracao.vue, Historico.vue e painel.ts incluem contadores, filtros de revisão, últimas 50 alterações por problema, agrupamento de categorias, lotes paginados com alterações, histórico por estado, período de início em Brasília, problema ou UUID e consulta às transições dos encaminhamentos. A chave técnica fica em memória até sair ou desmontar o painel. Não há abertura de chamado nem envio externo. A fonte exclusiva de procedimentos continua sendo a aba autorizada da planilha.

AcessoTecnico aplica a verificação Bearer e no-store a /api/admin e subrotas. AdministracaoController fornece informações de revisão, auditoria, lotes e grupos. PUT /api/admin/categorias/{id}/grupo exige versão, grupo existente e registra a mudança em transação sem alterar o texto da categoria. HistoricoController no módulo atendimento expõe GET /api/admin/atendimentos e /{id} com projeções sem titular, instruções ou relatos. Listagens de atendimentos e lotes em páginas de 20. V5__painel_tecnico.sql adiciona versão de categoria, historico_grupos e índices. Migrações anteriores preservadas.

Validação funcional: em backend com Zulu 25.0.2, mvnw.cmd -o test "-Dlaya.real=true" passou em 2 min 26 s, 15 testes, zero falhas e omissões. BasePostgresTest ampliado com HTTP autenticado e sem chave, no-store, filtros, detalhes, datas inválidas, troca de grupo, conflito de versão e auditoria no Testcontainers. Laya real em teste separado. Em frontend, npm.cmd run build aprovado. Primeira execução de npm.cmd test falhou pela ausência de matchMedia no jsdom. Após simular essa API apenas em tests/painel.spec.ts, 8 testes passaram, incluindo três do painel. Respostas simuladas nos testes Vue. Inspeção visual em navegador real permanece pendente.

Reiniciada somente a instância de teste Spring em 8083 com mvnw.cmd -o spring-boot:run. Actuator UP, Flyway V5 confirmada. Pelo Vite 5173, administração sem chave retornou 403 em atendimentos, categorias, problemas e importações. Componente Vue HTTP 200, catálogo 256. Administração local continua desativada sem CHATBOTTI_ADMIN_TOKEN. SQL confirmou 17 categorias, 256 problemas sem aprovação, 1.556 etapas pendentes e zero reagrupamentos locais. README atualizado.

Próximo passo: Fase 8, autenticação individual e autorização por perfil, auditoria identificada, proteção e expiração de sessões, política de retenção e testes de acesso. Permanecem pendentes validação visual, revisão humana da base, avaliação e calibração. Manter loopback e não publicar.

## 14. Fase 8 — acesso individual e sessões locais, 27/12/2026

Partida no commit c48a2a5. A V6 acrescenta usuarios e eventos_acesso, autoria em registros_auditoria, historico_grupos e importacoes_planilha e índice para revisão de retenção. Eventos anteriores preservados sem inventar autoria. No pom.xml entrou o starter Spring Security gerenciado pelo BOM. Seguranca e ContasController no módulo seguranca substituem AcessoTecnico e a antiga chave compartilhada. Rotas do painel exigem sessão administrativa, salvo consulta de sessão e autenticação. Proteção CSRF em métodos de escrita. Login via formulário, logout explícito, PBKDF2, cookies HttpOnly e SameSite Strict, timeout HTTP padrão 20 min. Chat e catálogo continuam locais sem login. A sessão do chat pode continuar após logout administrativo.

Perfis iniciais definidos nesta fase: AUDITOR consulta atendimentos e lotes sem instruções, TECNICO também lê problemas e revisa etapas, ADMIN também administra contas, grupos, estados e reimportações. Mudanças de versão ou desativação de conta invalidam a autenticação na próxima requisição protegida. O administrador não pode editar a própria conta. Configuração inicial só com tabela vazia via CHATBOTTI_ADMIN_LOGIN e CHATBOTTI_ADMIN_SENHA fornecidos ao processo Spring por canal protegido. Remover essas variáveis após inicialização e reiniciar. Nunca fornecer segredos no chat ou no frontend Vite. CHATBOTTI_ADMIN_TOKEN não é usado nesta versão. Consulte README.

Administracao.vue e Usuarios.vue exibem ações por perfil, eventos, gestão de contas e contagem de atendimentos encerrados que ultrapassaram RETENCAO_DIAS. Prazo inicial de 180 dias para análise, sem exclusão automática ou definição de prazo legal. AdministracaoController e Importador registram autoria. A troca de tela desmonta o painel e conserva a autenticação de servidor até logout ou expiração.

Testes: Zulu 25.0.2 e mvnw.cmd -o test "-Dlaya.real=true" executaram 15 testes. BasePostgresTest validou autenticação, acesso anônimo, CSRF, perfis, revogação, logout, autoria e migração em PostgreSQL descartável. Uma falha na chamada ao Laya após 30 s. Reexecução isolada de mvnw.cmd -o test "-Dtest=ClassificadorLayaTest" "-Dlaya.real=true" passou nos seis testes inclusive a instância real, mantendo timeout. npm.cmd test passou nos nove testes Vue simulados, npm.cmd run build passou com TypeScript e Vite.

Validação local: reiniciada somente a instância de teste em 8083. SQL confirmou Flyway V6, zero contas e 1.556 etapas pendentes. Actuator UP. Vite 5173 retornou configurado=false e 401 para usuários, problemas administrativos e atendimentos sem login. Catálogo 256, Laya disponível e relato sem termos retornou DETALHAR. Instâncias antigas 8081 e 8082 não foram atualizadas. Usar a porta 8083 com o proxy 5173 para esta versão. Nenhuma conta real criada. Inspeção visual e testes de expiração por tempo real pendentes.

Próximo passo: Fase 9, avaliação do atendimento e relatórios de resolução, recorrência, satisfação, duração e encaminhamentos. Antes de implantação, revisar retenção, recuperação de acesso, limites de tentativas, sessões, credenciais de produção e HTTPS. Manter ambiente local sem publicação. A revisão das soluções e a calibração PT-BR continuam pendentes.

## 15. Fase 9 — avaliações e relatórios, 27/12/2026

Partida no commit 2f454db. V7__avaliacoes.sql adiciona uma nota inteira de 1 a 5 por atendimento, com data e chave primária vinculada ao atendimento. AtendimentoController e Atendimentos validam a sessão de origem e o estado encerrado. POST /api/atendimentos/{id}/avaliacao exige JSON com nota. HTTP 400 para nota inválida, 404 para sessão diferente e 409 para atendimento aberto ou já avaliado. A nota pode ser consultada pela sessão de origem. Não altera a revisão nem o horário de encerramento. Sem texto livre. Conversa.vue, atendimento.ts e conversa.css oferecem seleção opcional, confirmação explícita de envio, recuperação da nota já gravada e nova conversa sem avaliar.

RelatoriosController, Seguranca, Administracao.vue e Relatorios.vue implementam GET /api/admin/relatorios e a seção Relatórios para ADMIN, TECNICO e AUDITOR. Visão agregada sem relatos, procedimentos ou identificadores de sessão. Intervalo inclusivo pela abertura em America/Sao_Paulo, últimos 30 dias por padrão, com estados e avaliações atuais. Resolução, encaminhamento e participação usam encerrados como denominador. Duração média da abertura ao encerramento inclui encaminhamentos imediatos, sem contar diagnóstico prévio ou suporte humano posterior. Satisfação usa só notas recebidas. Gráficos de notas e motivos, ranking dos dez problemas por ID de origem e descrição atual, abertos e casos sem ID separados. Registros locais de teste também entram nas estatísticas.

Validação: em backend com Zulu 25.0.2, mvnw.cmd -o test "-Dlaya.real=true" passou nos 15 testes sem falhas ou omissões em 4 min 10 s. FluxoAtendimento e BasePostgresTest exercitaram HTTP com PostgreSQL descartável, notas válidas e inválidas, duplicidade, sessão, estados, acesso anônimo e perfis, totais e médias, períodos vazios e limite do dia em Brasília. Laya real testado separadamente dentro da suíte. Em frontend, npm.cmd test passou nos 12 testes (conversa.spec.ts e painel.spec.ts) com respostas simuladas. npm.cmd run build aprovado. README atualizado.

Instância local de teste reiniciada em 8083, Flyway V7 confirmada por SQL, zero contas, zero avaliações locais e todas as 1.556 etapas pendentes. Actuator UP. Proxy Vite 5173 retornou 401 para o relatório sem autenticação, catálogo 256, Laya disponível e DETALHAR para relato sem termos. Componentes HTTP 200 e git diff --check aprovado. Painel autenticado validado com contas descartáveis na API e dados simulados no Vue, sem inspeção visual no navegador. Nenhuma avaliação fictícia gravada no banco local.

## 16. Fase 10 — avaliação e calibração (em andamento), 28/12/2026

Foi preparado em `BasePostgresTest` um avaliador sintético de recuperação usando os 256 títulos da aba `Problemas e Soluções` como rótulos: consulta exata, retirada dos acentos e remoção de um caractere de uma palavra longa. Mede recall@5 e MRR@5; exige 100% nos cenários exato e sem acento e um piso de 90% no cenário de erro unitário. Resultado medido em PostgreSQL 17 descartável: 256/256 nos três cenários, recall@5 de 100% e MRR@5 tipográfico de 1,0000. As consultas sintéticas derivadas dos títulos não representam relatos reais, não avaliam classificação/limiares do Laya e não validam segurança, cobertura de linguagem natural ou desempenho em atendimento.

Verificações em 28/12/2026: o Maven Wrapper falhou em `icm`/`Invoke-Command` no PowerShell. Com Maven 3.9.9 e Zulu 25.0.2, `mvn -f backend/pom.xml test` passou: 15 testes, zero falhas/erros e 1 ignorado; incluiu PostgreSQL 17 descartável, 7 migrações, importação, API, arquitetura e os 256 casos sintéticos. `mvn -o -f backend/pom.xml -Dtest=ClassificadorLayaTest "-Dlaya.real=true" test` executou 6 testes e falhou apenas no teste real: após timeout de 30 s, classificação retornou INDISPONIVEL em vez de CANDIDATO. `GET http://localhost:8000/health` respondeu `status=ok`, porém `loaded=[]`; logo, a saúde HTTP não demonstra que há modelo carregado. A chamada real também confirma que a inferência ainda não está operacional nesta instância. A falha não foi contornada nem o Laya reconfigurado.

Revalidação em 28/12/2026 às 09:07: `GET /health` e `GET /openapi.json` responderam, e o contêiner existente `laya-laya-1` está saudável no Docker, publicado somente em 127.0.0.1:8000. Durante a nova execução do teste real, `/health` chegou a anunciar `multilingual`, mas o teste continuou retornando INDISPONIVEL após 30 s (6 testes, 1 falha; 56,1 s no método real). Uma chamada HTTP direta também recebeu conexão fechada sem resposta. Estado atual depois dessa tentativa: `/health` retorna `status=ok` e `loaded=[]`; OpenAPI retorna 200. `docker inspect` informa contêiner running/healthy, `restarts=0`, `oom=false`. Portanto o endpoint HTTP está ativo, mas a classificação não está validada nem operacional de forma estável. Nenhuma ação de reinício, configuração ou troca de modelo foi feita.

Diagnóstico e ação autorizada: o contêiner usa `laya:local`, cache montado em `/home/laya/.cache/huggingface` com 21 arquivos (648 MiB), e ambiente CPU. O código instalado (Laya 0.7.0) define `LAYA_PRELOAD` como booleano (somente `1/true/yes/on` habilitam) e `LAYA_MODELS` como lista de modelos. A primeira alteração de `LAYA_PRELOAD` para `multilingual` foi ineficaz por ser texto não booleano e o ambiente do host ainda fornecia `0`. Corrigido o Compose externo `C:\projetos\laya\compose.yaml` para `LAYA_PRELOAD: "1"` e `LAYA_MODELS: multilingual`; `docker compose config` confirmou os valores efetivos. Após autorização do usuário, somente o serviço existente `laya` foi recriado com `--no-deps --force-recreate`; não houve build, download manual, alteração dos demais serviços nem remoção do volume de cache. O README local do Laya informa que pesos podem ser baixados na primeira inferência.

Após a recriação, o processo consumiu CPU e memória durante a inicialização (observado até cerca de 593 MiB no contêiner e 2,5 GiB no processo VMMEM), mas não chegou a reportar modelo carregado. O healthcheck permaneceu `starting`; posteriormente `http://127.0.0.1:8000/health` expirou em 3–5 s e consultas ao daemon Docker também passaram a travar. Contagens sanitizadas dos logs não mostraram traceback, falha de download, falha de preload ou OOM; as linhas de log não foram exibidas. Naquele momento, a inferência não foi repetida por falta de readiness.

Reteste posterior em 28/12/2026: com `LAYA_PRELOAD=1` e `LAYA_MODELS=multilingual`, `/health` confirmou `loaded=["multilingual"]`, dispositivo CPU e estado healthy do contêiner, sem reinícios. `mvn -o -f backend/pom.xml -Dtest=ClassificadorLayaTest "-Dlaya.real=true" test` passou nos 6 testes, incluindo a inferência real. `mvn -o -f backend/pom.xml test "-Dlaya.real=true"` passou nos 15 testes, zero falhas/erros e zero ignorados; incluiu PostgreSQL 17 descartável, sete migrações, benchmark sintético e Laya real. Health consultado novamente após a suíte manteve `multilingual` carregado. Isso valida uma chamada conhecida e o contrato de integração; não calibra precisão/cobertura em relatos naturais.

Não existe neste repositório conjunto PT-BR de relatos reais autorizados e rotulados, separado para calibração e validação. A Fase 10 continua pendente: preparar a instância Laya já existente para servir o modelo previsto (sem instalar outra), confirmar inferência; obter conjunto autorizado e desidentificado, separado antes da análise; avaliar Laya por precisão, cobertura, rejeição, risco, categoria, latência e falhas; ajustar limiares só com evidência; registrar resultados e limitações. Não utilizar atendimentos de teste como dado de avaliação. Manter loopback e revisão humana obrigatória.

Próximo passo: obter um conjunto PT-BR autorizado, desidentificado e rotulado, separado para validação; medir classificação, cobertura, rejeição, risco, categoria, latência e falhas, e calibrar limiares somente com esses resultados. Manter Laya em loopback e revisão humana.

## 16. Fase 10 — calibração do classificador, 28/12/2026

Escopo autorizado: foram considerados todos os 256 registros da aba `Problemas e Soluções` de `Issues.xlsx`, sem consultar outras abas. Cada descrição foi usada como entrada de avaliação e seu próprio ID como referência esperada. A divisão determinística por categoria reservou 200 entradas para CALIBRACAO e 56 para VALIDACAO. São descrições do catálogo, não relatos independentes redigidos por usuários; os resultados não demonstram desempenho em linguagem espontânea.

O benchmark inicial com Laya real terminou os 256 casos, mas falhou no gate de erros técnicos. Resultado agregado: 78 candidatos aceitos e corretos (30,5% de cobertura), 178 rejeições (69,5%) e precisão de 100% entre os aceitos. Houve 177 falhas técnicas contabilizadas pelo teste; média de confiança 0,787, margem 0,573, latência média 2.965 ms e p95 30.010 ms. CALIBRACAO: 57/200 corretos (28,5% cobertura), 142 falhas técnicas, latência média 2.910 ms e p95 30.008 ms. VALIDACAO: 21/56 (37,5%), 35 falhas técnicas, média 3.164 ms e p95 30.033 ms. As categorias tiveram cobertura desigual, com baixa cobertura em Sistema Operacional (8/81, 9,9%) e Notebook (4/33, 12,1%). As 256 entradas permanecem com risco PENDENTE; não se pode usar essa avaliação para liberar procedimentos.

Nos logs da execução foram observadas 240 chamadas HTTP: 79 respostas 200 e 161 respostas 503. O Laya informou saturação (`server busy, try again later`) e `Retry-After: 1`. ClassificadorLaya passou a fazer uma única retentativa somente para HTTP 503 com Retry-After numérico de até dois segundos; erros diferentes não são repetidos. `ClassificadorLayaTest` aprovou a regra com servidor simulado (7 testes, 0 falhas, 0 erros, 1 ignorado sem `-Dlaya.real=true`). Isso não comprova que o Laya real se recupera sob carga.

A repetição do benchmark completo não iniciou: Testcontainers não conseguiu acessar o daemon Docker, que retornou HTTP 500 em `dockerDesktopLinuxEngine/v1.49/info`. Um teste isolado contra o Laya real após a alteração terminou com INDISPONIVEL após 38,49 s. Na verificação mais recente, `GET http://localhost:8000/health` excedeu o timeout de 5 s. Portanto, o estado atual do Laya é não confirmado. `git diff --check` não encontrou erros; apenas avisos de conversão LF/CRLF.

Arquivos alterados nesta etapa: `backend/src/test/java/br/com/uniqtec/chatbotti/conhecimento/BasePostgresTest.java` contém a avaliação completa e agregada; `ClassificadorLaya.java` contém retentativa limitada; `ClassificadorLayaTest.java` cobre a retentativa simulada; este documento e README registram evidências e limites. Nenhum procedimento da planilha foi alterado, aprovado ou exposto.

Fase 10 permanece em andamento e não validada. Próximo passo: restaurar e confirmar o daemon Docker e a saúde do Laya; então repetir a avaliação dos 256 registros, registrar distribuição de estados e latências após a retentativa e investigar as falhas restantes. Não ajustar limiares nem liberar soluções com base na precisão condicional dos 78 aceitos. Depois, avaliar relatos naturais autorizados/rotulados, caso sejam fornecidos, além de medir carga e rever os procedimentos e riscos por técnico.

### Reavaliação integral após habilitar o acesso do Testcontainers — 28/12/2026

Docker Desktop foi consultado com acesso ao pipe: versão 28.1.1; `docker compose ps` não listou serviços ativos do projeto. A primeira execução Maven sem elevação não conseguiu acessar `npipe:////./pipe/docker_engine`; repetir o mesmo teste com acesso ao pipe permitiu iniciar PostgreSQL 17 descartável pelo Testcontainers. As sete migrações foram aplicadas no banco de teste, sem alterar o PostgreSQL local persistente.

Comando: `mvn -o -f backend/pom.xml -Dtest=BasePostgresTest test -Dlaya.real=true` (Java Zulu 25.0.2). O teste percorreu os 256 registros autorizados em 25 min 18 s e terminou **falhando intencionalmente no gate** que exige zero falhas técnicas. Busca sintética: recall@5 100% para títulos exatos, sem acentos e com erro tipográfico unitário; MRR@5 tipográfico 1,0000.

Classificação com a retentativa limitada ativa: 242/256 candidatos aceitos e todos correspondentes ao ID de referência; precisão entre aceitos 100%, cobertura 94,5%, rejeições 14/256 (5,5%). Estados: CANDIDATO=242, INCERTO=5, INDISPONIVEL=5, OUTRO=4. Assim, são cinco indisponibilidades técnicas e nove rejeições de classificação (cinco incertos e quatro OUTRO), não 14 falhas técnicas. Média de confiança 0,767, margem 0,535, latência média 4.595 ms e p95 8.654 ms; houve outliers de aproximadamente 30 s em categorias pequenas.

CALIBRACAO: n=200, 190 corretos aceitos (95,0% cobertura), quatro indisponibilidades, confiança média 0,767, margem 0,535, latência média 4.608 ms, p95 6.425 ms. VALIDACAO: n=56, 52 corretos aceitos (92,9%), uma indisponibilidade, confiança 0,768, margem 0,535, média 4.550 ms, p95 12.765 ms. Risco segue PENDENTE nos 256 registros. Cobertura por categoria: Hardware 4/5 (80%, uma indisponibilidade); Armazenamento 13/13; CPU 7/7; GPU/Display 15/15; Placa-mãe/Fonte 20/20; RAM 8/8; Internet/Roteador 20/24 (quatro indisponibilidades); Notebook 32/33; Periféricos 5/5; Impressora 10/10; Monitor 8/8; Teclado/Mouse 7/7; Webcam 4/4; Áudio 10/10; Rede Local/Cabo 3/3; Segurança/Malware 3/3; Sistema Operacional 73/81. As frações são cobertura (acertos aceitos / total), não comprovação de segurança do procedimento.

Após a carga, `GET http://localhost:8000/health` respondeu `status=ok`; `multilingual` e `english` carregados em CPU. `mvn -o -f backend/pom.xml -Dtest=ClassificadorLayaTest test` passou: 7 testes, zero falhas/erros e 1 ignorado porque a inferência real não foi habilitada nesse comando. Nenhum threshold foi alterado. A retentativa fica mantida: reduz falhas neste ensaio, mas não elimina indisponibilidade nem resolve latências elevadas.

Interpretação: a melhora de cobertura frente à primeira execução (30,5%) ocorreu sob a retentativa habilitada e com comportamento variável do serviço; são apenas duas execuções, sem controle de carga, e não demonstram causalidade nem generalização. Além disso, a avaliação usa os próprios títulos da base como consulta e referência, não relatos naturais independentes. A Fase 10 continua parcial: gate técnico reprovado por cinco indisponibilidades, risco não revisado e desempenho com caudas longas. Próximo passo: investigar saturação/latência do Laya com ensaio de carga controlado e repetível; obter relatos espontâneos autorizados/rotulados quando disponíveis; então reavaliar sem mudar thresholds até haver evidência suficiente. Não liberar procedimentos da base pendente.

Verificação complementar: `docker ps -a --filter name=laya` mostrou `laya-laya-1` como `Up (healthy)`. Consulta aos últimos 200 logs não encontrou linhas correspondentes a 503, busy, timeout, erro ou carregamento; os logs disponíveis não explicam as cinco indisponibilidades do benchmark. Após a avaliação, `mvn -o -f backend/pom.xml -Dtest=ClassificadorLayaTest test -Dlaya.real=true` passou nos 7 testes, zero falhas/erros/ignorados, confirmando inferência real isolada no estado atual do serviço. Isso não elimina a falha do gate no ensaio de 256 nem valida carga sustentada.
