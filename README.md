# UniqTec Chatbot TI — fase 9

Projeto inicial Java 25 LTS, Spring Boot 4.2.1, Spring Modulith 2.2, PostgreSQL, Vue 3, TypeScript e PrimeVue. Pacote: `br.com.uniqtec.chatbotti`.

## O que está incluído

- Monólito modular com conhecimento, integração/Laya, diagnóstico e atendimento.
- Conversa Vue/PrimeVue em PT-BR, com confirmação, autorização, etapas e resumo para o técnico.
- Flyway com tabela de problemas; importação inicial via Apache POI somente da aba **Problemas e Soluções** do arquivo fornecido.
- A planilha original foi mantida intacta. Os 256 registros originais recebem ID de origem único e solução integral. Todos estão pendentes de revisão; a API de catálogo não expõe os procedimentos.
- Catálogo navegável com pesquisa, categoria, paginação e indicador de revisão.
- Cliente HTTP declarativo para consultar `GET /health` e classificar candidatos via `POST /v1/systemone` no Laya existente. O painel consulta apenas a disponibilidade.
- Testes de importação e arquitetura modular.
- PostgreSQL local em Docker Compose. Não instala outra instância do Laya.

## Pré-requisitos

JDK 25 (Temurin recomendado), Docker Desktop/Compose, Node.js 24 LTS e npm. O Maven Wrapper acompanha o projeto. Mantenha o Laya rodando no host na porta 8000.

## Executar no Windows (PowerShell)

1. Na raiz do projeto, inicie o PostgreSQL. O backend usa por padrão a porta 5433 em 127.0.0.1, mapeada para a porta 5432 do contêiner.
   ```powershell
   docker compose up -d
   docker compose ps
   ```
2. Em um terminal:
   ```powershell
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
3. Em outro terminal, na raiz:
   ```powershell
   cd frontend
   npm ci
   npm run dev
   ```
4. Acesse http://127.0.0.1:5173. A API usa 127.0.0.1:8081 por padrão. Se o backend estiver em outra porta, configure o proxy conforme abaixo.

Linux/macOS: utilize `./mvnw spring-boot:run` no lugar de `.\mvnw.cmd`.

## Verificações

```powershell
cd backend
.\mvnw.cmd test
Invoke-RestMethod http://127.0.0.1:8081/api/conhecimento
Invoke-RestMethod http://127.0.0.1:8081/api/laya/status
```

O primeiro startup importa automaticamente a planilha em um banco vazio. Para apontar para uma cópia autorizada, defina `IMPORTACAO_ARQUIVO=file:/caminho/Issues.xlsx`. Em um banco já populado, a V2 normaliza os dados existentes e o bootstrap não reimporta. Use o painel para reimportar explicitamente. O teste de integração requer Docker Desktop e cria PostgreSQL 17 temporário com Testcontainers.

Para trocar a porta do proxy do Vite, configure `CHATBOTTI_API_PORT` em `frontend/.env` ou no terminal antes de iniciar o Vite. Neste ambiente de desenvolvimento foi usado `CHATBOTTI_API_PORT=8083`. Ao retornar para a API padrão, ajuste para 8081. O proxy sempre usa o loopback. Para alterar a URL do Laya, defina `LAYA_BASE_URL`; se configurou bearer token no Laya, defina `LAYA_API_KEY` no terminal do back-end. Não grave tokens no Git.

## Usar o chat

A página inicial abre o atendimento. Digite até 500 caracteres ou selecione um exemplo para editar antes de enviar. Enter envia e Shift+Enter insere uma quebra de linha. Não informe dados pessoais ou credenciais. Se forem solicitados detalhes, envie o relato completo novamente.

Confirme a descrição apenas se corresponder ao problema. Uma solução aprovada mostra uma etapa por vez. Para risco moderado, confirme apenas se tiver autorização. Ao terminar, escolha Resolvido, Continuar ou Preciso de técnico. No encaminhamento, apresente o resumo ao técnico. O sistema não envia o resumo automaticamente.

Use Base de conhecimento para abrir o catálogo e a área técnica. Voltar ao atendimento preserva a conversa em memória. Recarregar a página ou iniciar outra conversa remove o histórico da tela. As transições gravadas no banco permanecem. Em caso de falha após uma ação, use Consultar andamento antes de continuar.

Em `frontend`, execute `npm test` para os componentes Vue com Vitest e jsdom e `npm run build` para TypeScript e Vite. Os testes simulam respostas da API e não validam o layout em navegador real.

## Limites de segurança e escopo

A aplicação é destinada ao desenvolvimento **local** (API e PostgreSQL vinculados ao loopback por padrão). Não publicar na internet. As credenciais padrão são estritamente locais. Não há geração de procedimentos, abertura de chamados nem execução de comandos nesta versão. O painel de disponibilidade do Laya confirma apenas saúde.

## Administração técnica

A partir da V6, a chave compartilhada `CHATBOTTI_ADMIN_TOKEN` deixa de ser aceita pelo painel. O chat e o catálogo local continuam independentes do login. Sem contas, o painel permanece fechado.

### Primeira conta

Em uma inicialização do backend com a tabela de usuários vazia, forneça ao processo Spring as variáveis de ambiente `CHATBOTTI_ADMIN_LOGIN` e `CHATBOTTI_ADMIN_SENHA` por um gerenciador de segredos ou pela configuração protegida do ambiente local. O login começa por letra minúscula e aceita de 3 a 60 caracteres entre letras minúsculas sem acento, números, ponto, hífen e sublinhado. A senha deve ter de 15 a 128 caracteres. Não use arquivos do projeto, argumentos de linha de comando, variáveis VITE ou mensagens de chat para transmitir segredos.

Após criar a primeira conta ADMIN, remova as duas variáveis e reinicie o backend. Elas não redefinem usuários existentes. Abra [Administração](http://127.0.0.1:5173/#administracao). Recomenda-se uma segunda conta administrativa individual para recuperação. A gestão de contas impede alterar a própria conta. Use “Sair” para encerrar a sessão administrativa. Trocar de tela limpa o componente, mas não encerra o login no servidor.

| Perfil | Permissões |
|---|---|
| AUDITOR | Consultar relatórios, importações e histórico de atendimentos sem instruções |
| TECNICO | Permissões de auditor e revisão de etapas dos problemas |
| ADMIN | Permissões de técnico, gestão de usuários, ativação de problemas, agrupamento e reimportação |

O Spring Security usa sessão HTTP com proteção CSRF nas rotas administrativas e PBKDF2 para as senhas. O login usa POST /api/admin/entrar e o logout usa POST /api/admin/sair. O cliente obtém o token de GET /api/admin/sessao e o renova após autenticação. Alterar a conta invalida as sessões anteriores na próxima chamada protegida. O cookie usa HttpOnly e SameSite Strict. `SESSAO_TIMEOUT` configura a inatividade da sessão HTTP (20m por padrão). `COOKIE_SEGURO` é false para HTTP local e deve ser true sob HTTPS. Não publicar este ambiente.

Em Usuários, o administrador pode consultar os últimos 50 eventos de acesso e gestão. As revisões, trocas de grupo e importações manuais registram o responsável. Registros anteriores à V6 mantêm autoria desconhecida. `RETENCAO_DIAS` define o prazo de revisão dos atendimentos encerrados (180 dias por padrão, ajustável). O painel conta os registros que ultrapassaram o prazo. Não há exclusão automática.

- **Revisão** permite filtrar problemas por categoria, pendências, risco alto, liberação ou inatividade. Selecione o problema para consultar as últimas 50 mudanças, ativar ou desativar o registro e revisar uma etapa por vez. Risco alto bloqueia o autoatendimento. Risco moderado exige autorização por etapa.
- **Categorias** permite reorganizar as categorias nos grupos existentes. A V5 registra cada troca sem modificar os nomes da planilha ou aprovar procedimentos.
- **Importações** mostra lotes em páginas de 20, contagens e IDs inseridos ou alterados. A edição do conteúdo ocorre exclusivamente pela reimportação da planilha configurada. O arquivo embutido requer recompilação para refletir mudanças. Não altere o original.
- **Atendimentos** permite consultar históricos por período de início (horário de Brasília), estado, ID do problema ou identificador completo do atendimento. “Ver encaminhamentos” lista os registros em TECNICO. “Detalhes” exibe as transições e o motivo, sem texto dos procedimentos ou identificação da sessão. Um encaminhamento não abre chamado externo.

Cada solução deve começar na etapa 1 e seguir em ordem, uma numeração por linha. Falha de leitura rejeita o arquivo inteiro (um arquivo rejeitado). Falha de integridade na gravação reverte o lote e contabiliza suas linhas. Ausências não desativam registros. Mudanças reiniciam todas as revisões daquele problema. A versão também muda nas operações de revisão e ativação. Em caso de conflito, reabra o problema.

## Classificação interna pelo Laya

O serviço Java `ClassificadorLaya` recebe o relato e de um a cinco pares de ID de origem e descrição. O chamador deve usar apenas registros ativos do catálogo. O limite é provisório. O cliente acrescenta OUTRO e envia a pergunta em PT-BR. A integração não exige alterações no banco nem expõe nova rota pública.

O resultado distingue candidato, incerteza, OUTRO, truncamento, resposta inválida e indisponibilidade. Empate ou answer_confidence abaixo de 0,55 (provisório) não retorna ID. A margem compara a escolha com a alternativa mais provável entre as demais, incluindo OUTRO. A escolha não autoriza exibir soluções. Não enviar credenciais ou dados sensíveis no relato.

A ordem das alternativas influenciou a resposta no teste local. OUTRO ocupa a primeira posição. O chamador deve fornecer um LinkedHashMap por relevância, com desempate estável. Reavaliar a sensibilidade à ordem e calibrar os limiares antes de usar resultados em atendimento.

Com JDK 25 e o Laya em localhost:8000, execute em backend para incluir o teste da instância real:

```powershell
.\mvnw.cmd test "-Dlaya.real=true"
```

Sem a propriedade, o teste real é omitido e o contrato HTTP é testado com servidor local simulado. O teste real usa os IDs 149 e 150 e espera a impressora offline (150). Ele lê LAYA_API_KEY do ambiente, se configurada. A aplicação aceita LAYA_CONNECT_TIMEOUT e LAYA_READ_TIMEOUT (3s e 30s por padrão).

## Diagnóstico local

A V3 requer as extensões PostgreSQL `unaccent` e `pg_trgm`. Flyway as habilita no banco da aplicação. A busca usa apenas descrições de problemas ativos, com texto normalizado e pesquisa em português. Sem correspondência de todos os termos, tenta similaridade de palavras em toda a base ativa. O limite inicial é 0,35. A ordenação desempata pelo ID de origem.

No PowerShell, com a API em execução, envie apenas um relato sem informações confidenciais:

```powershell
$uri = 'http://127.0.0.1:8081/api/diagnostico'
$corpo = @{ relato = 'Minha impressora aparece offline' } | ConvertTo-Json
$resultado = Invoke-RestMethod -Method Post -Uri $uri -SessionVariable sessao -ContentType application/json -Body ([Text.Encoding]::UTF8.GetBytes($corpo))
$resultado
```

Se a ação for CONFIRMAR, confira a descrição e responda na mesma sessão. O exemplo abaixo rejeita a sugestão. Use `$true` somente se o problema corresponder ao relato.

```powershell
if ($resultado.acao -eq 'CONFIRMAR') {
    $decisao = @{ referencia = $resultado.referencia; confirmado = $false } | ConvertTo-Json
    Invoke-RestMethod -Method Post -Uri "$uri/confirmacao" -WebSession $sessao -ContentType application/json -Body $decisao
}
```

- DETALHAR solicita novo relato completo. Não há histórico de conversa nesta etapa.
- CONFIRMAR apresenta uma descrição. A referência vale por cinco minutos e uma utilização na mesma sessão. Confirmações vencidas ou inválidas retornam HTTP 409.
- TECNICO orienta procurar atendimento humano. Nenhum chamado é aberto.
- IDENTIFICADO requer problema ativo, mesma versão, revisão integral e ausência de risco alto. Nenhum procedimento é devolvido.

O relato aceita até 500 caracteres. O motor pede detalhes abaixo de 0,55 ou com margem abaixo de 0,15. Entre 0,55 e menos de 0,80 pede confirmação se a margem for suficiente. A partir de 0,80 verifica diretamente a elegibilidade. São valores experimentais. Em truncamento com mais de dois candidatos repete uma única vez com os dois primeiros. Sem decisão válida, orienta atendimento técnico.

## Atendimento por etapas

As decisões IDENTIFICADO e TECNICO, inclusive após confirmação, retornam `atendimentoId`. Use a mesma sessão HTTP do diagnóstico. Não forneça IDs de problemas para iniciar o fluxo. Com a base original pendente, o resultado esperado após confirmar um problema é TECNICO.

- `GET /api/atendimentos/{id}` consulta o estado e a revisão. Apenas ETAPA contém uma instrução. Respostas não devem ser armazenadas em cache.
- `POST /api/atendimentos/{id}/acoes` recebe JSON como `{"revisao":0,"acao":"INICIAR"}`. Use sempre a revisão mais recente. A ação aceita devolve o novo estado e incrementa a revisão.

| Estado | Ações disponíveis |
|---|---|
| INICIAL | INICIAR ou TECNICO |
| AUTORIZACAO | AUTORIZAR, RECUSAR ou TECNICO |
| ETAPA | RESOLVIDO, CONTINUAR ou TECNICO |
| RESOLVIDO ou TECNICO | Apenas consulta |

CONTINUAR indica que a etapa não resolveu. A última tentativa sem sucesso, a recusa de autorização, o bloqueio da base ou a solicitação explícita produzem resumo técnico com motivo, referência do problema quando disponível e números das etapas apresentadas. A autorização é uma declaração do usuário para uma única etapa moderada. Alto risco bloqueia todo o procedimento.

Outra sessão recebe 404. Revisão antiga, ação incompatível ou consulta de etapa invalidada retorna 409. Se uma revisão técnica alterar a base durante o atendimento, a próxima ação válida encaminha ao técnico. O histórico permanece no PostgreSQL após expirar a sessão, sem mecanismo de retomada por outra sessão. Não são persistidos relatos, textos de instrução no histórico ou cookies.

## Avaliações e relatórios

Ao concluir o autoatendimento ou receber um encaminhamento, a pessoa pode avaliar o chatbot de 1 (muito ruim) a 5 (excelente). A nota é opcional e só é gravada ao clicar em **Enviar avaliação**. O envio usa `POST /api/atendimentos/{id}/avaliacao` com um corpo como `{"nota":4}`. Cada atendimento encerrado aceita uma nota inteira na mesma sessão. Notas inválidas retornam 400, outra sessão recebe 404 e atendimentos abertos ou já avaliados retornam 409.

Em **Administração → Relatórios**, os três perfis autenticados podem consultar `GET /api/admin/relatorios?inicio=2026-12-01&fim=2026-12-31`. O filtro usa a data de abertura, incluindo ambos os dias no horário de Brasília. Por padrão, são os últimos 30 dias incluindo hoje. Os resultados consideram o estado e as notas disponíveis na consulta, mesmo quando o encerramento ou a avaliação ocorreu depois do intervalo.

| Indicador | Cálculo |
|---|---|
| Resolução e encaminhamento | Respectivos totais divididos pelo número de encerrados |
| Duração média | Média entre abertura e encerramento, incluindo encaminhamentos imediatos. Exclui diagnóstico inicial e trabalho humano posterior |
| Satisfação | Média das notas recebidas e distribuição de 1 a 5 |
| Participação | Atendimentos avaliados divididos pelo total encerrado |
| Recorrência | Dez IDs mais frequentes entre os atendimentos iniciados, com descrição atual. Casos sem ID são contados separadamente |
| Motivos | Quantidade e percentual sobre os encaminhamentos |

Sem denominador, o painel mostra um traço. Atendimentos locais de teste também entram nos totais. Não use esses valores como métricas de produção.

## Próxima fase

Fase 10 em andamento. A suíte do back-end passou com Laya real habilitado (15 testes, 0 falhas, 0 ignorados) e PostgreSQL 17 descartável. O benchmark sintético derivado dos 256 títulos teve recall@5 de 100% e MRR@5 tipográfico de 1,0000; ele não mede classificação ou calibração do Laya. A instância existente está em loopback com `LAYA_PRELOAD=1` e `LAYA_MODELS=multilingual`; `/health` confirma o modelo carregado e o teste de inferência real passa. Faltam relatos reais PT-BR autorizados e rotulados para calibrar o classificador. Consulte `CONTEXTO_PROJETO.md` para evidências, limites e próximo passo.

## Validação realizada durante a criação

- JDK Temurin 25.0.5.1: compilação de back-end e 4 testes JUnit aprovados (importação real, 256 IDs/17 categorias, arquitetura Spring Modulith, status Laya disponível e indisponível com cliente simulado).
- Node 24: `npm run build` aprovado, incluindo verificação TypeScript. O bundler alerta sobre o tamanho de um chunk JavaScript; otimização de carregamento fica para fase posterior.
- A planilha embutida foi comparada byte a byte com a fornecida.
- Não foi executado o fluxo ponta a ponta com PostgreSQL real e Laya do usuário neste ambiente. O teste de navegador também não foi realizado por indisponibilidade do executável Chromium; faça a verificação visual local.

### Atualização da Fase 10 — 28/12/2026

A avaliação contemplou todos os 256 registros autorizados da aba `Problemas e Soluções` (200 para calibração e 56 para validação). Como cada entrada é uma descrição do catálogo, isso não mede relatos espontâneos. Na execução completa inicial, 78/256 foram aceitos e corretos (30,5% de cobertura); a precisão entre aceitos foi 100%, mas ocorreram 177 falhas técnicas, 69,5% de rejeições e latência p95 de 30.010 ms. Os 256 registros continuam com risco PENDENTE.

Foi implementada uma retentativa única para HTTP 503 acompanhada de `Retry-After` de até dois segundos. O teste simulado da regra passou. A repetição dos 256 casos está bloqueada pelo daemon Docker (HTTP 500); um teste real isolado do classificador retornou INDISPONIVEL após 38,49 s. Na última verificação, o health do Laya excedeu cinco segundos, portanto sua saúde atual não está confirmada. A Fase 10 segue em andamento. Próximo passo: restaurar Docker e Laya, repetir a avaliação integral e investigar disponibilidade, latência e estados de falha antes de calibrar limiares. Detalhes e comandos estão em `CONTEXTO_PROJETO.md`.

### Resultado mais recente da Fase 10 — 28/12/2026

Com Testcontainers autorizado no pipe do Docker, a avaliação completa percorreu os 256 registros da aba `Problemas e Soluções`. Foram aceitos corretamente 242 (94,5% de cobertura, 100% de precisão entre aceitos); estados: 242 CANDIDATO, 5 INCERTO, 5 INDISPONIVEL e 4 OUTRO. O gate do teste falhou pelas cinco indisponibilidades técnicas. Latência média 4,595 s, p95 8,654 s, com alguns casos perto de 30 s. Os 256 riscos continuam PENDENTE e os títulos do catálogo não representam relatos espontâneos.

O Laya respondeu saudável após o benchmark, com `multilingual` e `english` carregados em CPU. O teste unitário do classificador passou (7 testes, um ignorado por não habilitar inferência real). A Fase 10 continua parcial; consultar `CONTEXTO_PROJETO.md` para resultados por divisão e categoria, comandos e próximo passo. Não liberar procedimentos pendentes.

Verificação adicional: o contêiner `laya-laya-1` está `healthy`; os últimos 200 logs não explicam as cinco indisponibilidades. O teste `ClassificadorLayaTest` com `-Dlaya.real=true` passou nos 7 testes, inclusive inferência real isolada. O gate da avaliação integral continua reprovado pelas cinco falhas técnicas observadas durante carga.
