# UniqTec Chatbot TI — fase 1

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

O primeiro startup importa automaticamente a planilha em um banco vazio. Para utilizar outra fonte, defina `IMPORTACAO_ARQUIVO=file:/caminho/Issues.xlsx`. Em um banco já populado a importação inicial é ignorada; atualização/versionamento e revisão administrativa serão implementados na próxima fase. O bootstrap foi pensado para uma única instância local.

O frontend usa o proxy do Vite para a porta 8081. Se modificar a porta da API, ajuste o proxy. Para alterar a URL do Laya, defina `LAYA_BASE_URL`; se configurou bearer token no Laya, defina `LAYA_API_KEY` no terminal do back-end. Não grave tokens no Git.

## Limites de segurança e escopo

A aplicação é destinada ao desenvolvimento **local** (API e PostgreSQL vinculados ao loopback por padrão). Não publicar na internet: autenticação/autorização, auditoria, revisão por etapa, proteção da API e deploy serão fases posteriores. As credenciais padrão são estritamente locais; configure credenciais adequadas antes de qualquer implantação. Não há geração de procedimentos, diagnóstico automático, abertura de chamados nem execução de comandos nesta versão. O painel de disponibilidade do Laya confirma apenas saúde, não a precisão do diagnóstico.

## Próxima fase

Normalizar grupos/categorias, separar e versionar etapas de solução, validar risco e revisão técnica, implementar reimportação idempotente com auditoria. Depois: diagnóstico `POST /v1/systemone`, seleção limitada de candidatos e confirmação do usuário.

## Validação realizada durante a criação

- JDK Temurin 25.0.5.1: compilação de back-end e 4 testes JUnit aprovados (importação real, 256 IDs/17 categorias, arquitetura Spring Modulith, status Laya disponível e indisponível com cliente simulado).
- Node 24: `npm run build` aprovado, incluindo verificação TypeScript. O bundler alerta sobre o tamanho de um chunk JavaScript; otimização de carregamento fica para fase posterior.
- A planilha embutida foi comparada byte a byte com a fornecida.
- Não foi executado o fluxo ponta a ponta com PostgreSQL real e Laya do usuário neste ambiente. O teste de navegador também não foi realizado por indisponibilidade do executável Chromium; faça a verificação visual local.
