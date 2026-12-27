# UniqTec Chatbot TI — instruções do projeto

## Antes de trabalhar
- Leia `CONTEXTO_PROJETO.md`, `README.md`, os arquivos atuais do repositório e instruções adicionais aplicáveis.
- A raiz esperada no Windows é `C:\projetos\chatbotti`. Trabalhe no código existente: não gere outro projeto, não descarte alterações locais e não sobrescreva migrações já aplicadas.
- Inspecione o estado do Git (se já configurado), dependências, testes e configuração local. O código atual tem precedência sobre o estado histórico do documento de continuidade.
- Responda e documente em português brasileiro. Nomes de domínio em PT-BR; bibliotecas e padrões técnicos podem usar seus nomes originais.
- Execute uma fase coerente de cada vez, informe decisões, testes executados, falhas e pendências. Atualize `CONTEXTO_PROJETO.md` ao final de cada etapa, com evidências e próxima tarefa. Não marque uma fase como concluída sem validação.

## Arquitetura e restrições acertadas
- Sistema web de autoatendimento de problemas de informática: UniqTec Chatbot TI.
- Pacote Java obrigatório: `br.com.uniqtec.chatbotti`; groupId `br.com.uniqtec`; artifactId `chatbotti`.
- Java 25 LTS (Temurin recomendado), Spring Boot 4.2.1, Spring Framework 7.1, Spring Modulith 2.2.0. Utilize versões estáveis compatíveis e dependências gerenciadas pelo BOM. Não troque a versão principal do Java, frameworks ou tecnologias sem aprovação.
- Monólito modular por domínio; Vue 3, TypeScript e PrimeVue; PostgreSQL; Spring Data JPA; Flyway; Apache POI; Maven Wrapper; Actuator/Micrometer. Docker Compose local; Nginx para implantação futura.
- Spring MVC com Virtual Threads; HTTP Service Clients (`@HttpExchange`) + `RestClient`; records para DTOs; Bean Validation; ProblemDetail; constructor injection; Jakarta EE; evite APIs depreciadas e recursos preview.
- Laya local é o motor não generativo escolhido; **não usar Jev, LLM generativo, banco vetorial ou RAG no MVP**. Não instalar outra instância do Laya por padrão.
- Fonte exclusiva dos procedimentos: aba `Problemas e Soluções` da planilha `Issues.xlsx`. Não invente procedimentos, não acesse as outras abas como conhecimento, não tente solucionar problemas não encontrados com conhecimento externo.
- Não execute comandos ou intervenções na máquina do usuário automaticamente. Soluções devem ser aprovadas tecnicamente; risco alto deve ser encaminhado a atendimento humano, independentemente da classificação. Nunca solicitar senhas, chaves de recuperação, tokens ou credenciais. Não armazenar segredos ou conteúdo sensível em logs.
- A fase inicial é local apenas. Manter PostgreSQL e API no loopback até implementar autenticação, autorização e demais proteções. Não disponibilizar o catálogo ou procedimentos corporativos na Internet sem aprovação.
- Configurações externas no mesmo `application.properties`, com variáveis de ambiente e valores de desenvolvimento quando cabíveis. Produção deve exigir credenciais válidas, sem defaults inseguros.
- Não destruir dados, executar `docker compose down -v`, recriar schema, remover alterações do usuário ou publicar/commitar código sem autorização explícita.

## Verificação local (Windows / PowerShell)
Na raiz, `docker compose up -d` (apenas PostgreSQL, se necessário). O Laya já roda em `http://localhost:8000`.
- Back-end: `cd backend`; `.\mvnw.cmd test`; `.\mvnw.cmd spring-boot:run` (porta 8081).
- Front-end: `cd frontend`; `npm ci`; `npm run build`; `npm run dev` (5173).
- Smoke tests: `GET http://127.0.0.1:8081/actuator/health`, `GET /api/conhecimento`, `GET /api/laya/status`. Verifique também `GET http://localhost:8000/health`.
- Registre o comando, resultado e limitação de cada teste. Não confunda mocks ou builds com testes ponta a ponta.
