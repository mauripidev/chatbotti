# UniqTec Chatbot TI — fase 2

Projeto inicial Java 25 LTS, Spring Boot 4.2.1, Spring Modulith 2.2, PostgreSQL, Vue 3, TypeScript e PrimeVue. Pacote: `br.com.uniqtec.chatbotti`.

## O que está incluído

- Monólito modular inicial: conhecimento e integração/Laya.
- Flyway com tabela de problemas; importação inicial via Apache POI somente da aba **Problemas e Soluções** do arquivo fornecido.
- A planilha original foi mantida intacta. Os 256 registros originais recebem ID de origem único e solução integral. Todos estão pendentes de revisão; a API de catálogo não expõe os procedimentos.
- Catálogo navegável com pesquisa, categoria, paginação e indicador de revisão.
- Cliente HTTP declarativo para consultar `GET /health` do Laya existente e painel de disponibilidade.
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
4. Acesse http://localhost:5173. A API roda em http://127.0.0.1:8081 para não conflitar com o Laya em 8000.

Linux/macOS: utilize `./mvnw spring-boot:run` no lugar de `.\mvnw.cmd`.

## Verificações

```powershell
cd backend
.\mvnw.cmd test
Invoke-RestMethod http://127.0.0.1:8081/api/conhecimento
Invoke-RestMethod http://127.0.0.1:8081/api/laya/status
```

O primeiro startup importa automaticamente a planilha em um banco vazio. Para apontar para uma cópia autorizada, defina `IMPORTACAO_ARQUIVO=file:/caminho/Issues.xlsx`. Em um banco já populado, a V2 normaliza os dados existentes e o bootstrap não reimporta. Use o painel para reimportar explicitamente. O teste de integração requer Docker Desktop e cria PostgreSQL 17 temporário com Testcontainers.

O frontend usa o proxy do Vite para a porta 8081. Se modificar a porta da API, ajuste o proxy. Para alterar a URL do Laya, defina `LAYA_BASE_URL`; se configurou bearer token no Laya, defina `LAYA_API_KEY` no terminal do back-end. Não grave tokens no Git.

## Limites de segurança e escopo

A aplicação é destinada ao desenvolvimento **local** (API e PostgreSQL vinculados ao loopback por padrão). Não publicar na internet. As credenciais padrão são estritamente locais. Não há geração de procedimentos, diagnóstico automático, abertura de chamados nem execução de comandos nesta versão. O painel de disponibilidade do Laya confirma apenas saúde.

## Revisão técnica e importações

Por padrão a administração fica desativada. Para habilitar, forneça ao processo Spring a variável de ambiente `CHATBOTTI_ADMIN_TOKEN` com um segredo aleatório exclusivo de pelo menos 32 caracteres, gerado em um gerenciador de senhas. Não o grave em arquivos, histórico de comandos ou variáveis VITE. Reinicie o backend. Abra “Revisão técnica e importações” no painel local e autentique-se com essa credencial. Use “Sair” ao terminar. O cliente mantém a chave em memória. A API exige Bearer em /api/admin. A credencial única representa o papel técnico local e não identifica pessoas.

O painel permite ativar ou desativar problemas, classificar cada etapa, manter pendências e consultar os últimos 20 lotes. Risco alto bloqueia o autoatendimento. Risco moderado exigirá autorização no fluxo futuro. O catálogo público não inclui instruções. A edição de conteúdo ocorre exclusivamente pela reimportação da planilha configurada. O arquivo embutido requer recompilação para refletir mudanças. Não altere o original.

Cada solução deve começar na etapa 1 e seguir em ordem, uma numeração por linha. Falha de leitura rejeita o arquivo inteiro (um arquivo rejeitado). Falha de integridade na gravação reverte o lote e contabiliza suas linhas. Ausências não desativam registros. Mudanças reiniciam todas as revisões daquele problema. A versão também muda nas operações de revisão e ativação. Em caso de conflito, reabra o problema.

## Próxima fase

Integração de classificação do Laya com `POST /v1/systemone`, testes de contrato e validação das respostas.

## Validação realizada durante a criação

- JDK Temurin 25.0.5.1: compilação de back-end e 4 testes JUnit aprovados (importação real, 256 IDs/17 categorias, arquitetura Spring Modulith, status Laya disponível e indisponível com cliente simulado).
- Node 24: `npm run build` aprovado, incluindo verificação TypeScript. O bundler alerta sobre o tamanho de um chunk JavaScript; otimização de carregamento fica para fase posterior.
- A planilha embutida foi comparada byte a byte com a fornecida.
- Não foi executado o fluxo ponta a ponta com PostgreSQL real e Laya do usuário neste ambiente. O teste de navegador também não foi realizado por indisponibilidade do executável Chromium; faça a verificação visual local.
