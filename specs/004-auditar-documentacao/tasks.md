---
description: "Tarefas da auditoria da documentação contra o código"
---

# Tasks: Auditar a documentação contra o código

**Input**: [spec.md](spec.md), [plan.md](plan.md), [research.md](research.md),
[data-model.md](data-model.md), [quickstart.md](quickstart.md)

**Issue**: [#176](https://github.com/lucascatanio/buruna/issues/176)

**Tests**: não há teste automatizado novo. A feature não muda código de aplicação
(FR-006). Os checkpoints mostram o `git diff --stat origin/dev...HEAD` (prova de que
`backend/` e `frontend/` não mudaram) e a saída dos verificadores de doc. O
`./mvnw clean test` e o `npm run build` rodam uma vez, em T057, com a saída mostrada. A
exceção está no *Complexity Tracking* do [plan.md](plan.md).

**Organização:** a US1 (conteúdo dos docs de referência) e a US4 (decisões do mantenedor)
andam juntas na Fase 3, porque um doc só fica `auditado` depois das decisões dele (R7,
data-model). A US2 (diagramas) vem na Fase 4 e usa as divergências de diagrama que a Fase 3
registrou. Os desenhos em texto **não** são editados na Fase 3: a correção vai direto no
Mermaid (R5). A US3 (docs de entrada) vem na Fase 5. O `/speckit-implement` termina na
Fase 6. Push, PR e merge estão na seção **Entrega**, que roda depois do
`/speckit-converge` e do `/validar-quickstart` (constituição, fases 3 e 4).

**Caminhos:** relativos à raiz do worktree `/home/lucascatanio/Projects/buruna-wt-004`
(branch `docs/004-auditar-documentacao`). `$SCRATCH` é o diretório de arquivos temporários
da sessão que implementa. Nada de `$SCRATCH` é commitado (R8).

**Regras que valem em toda tarefa:**
- Nenhum arquivo fora dos 13 docs do escopo e de `specs/004-auditar-documentacao/` é
  alterado (FR-006). Em especial: `backend/`, `frontend/`, `scripts/`,
  `.github/workflows/`, `.specify/memory/constitution.md`, `.env.example` e
  `docker-compose.yml` só são lidos.
- Divergência sem evidência (caminho com linha, ou comando e saída) não entra no
  `auditoria.md` (R4).
- Divergência `código suspeito` entra como `aguardando decisão`, e o trecho do doc não muda
  até o mantenedor decidir (FR-005, SC-007).
- Texto novo em pt-BR, em frases curtas e diretas como as dos docs atuais, sem repetir
  regra da constituição: aponta para ela (FR-014).
- Nenhum `gcloud` que altere produção. Fato de produção sem evidência no repositório vai ao
  mantenedor com o comando `describe` para ele rodar (R9).
- Commits no padrão `tipo(escopo): descrição`, sem `Co-Authored-By` de IA e sem rodapé de
  IA. PR também sem rodapé de IA.
- Subagentes de varredura: `model: "sonnet"`, só leitura, prompt de T007. A revisão do que
  eles trazem e todas as edições ficam na sessão principal.
- **Formulário de decisão** (tarefas `[US4]`): os `código suspeito` do doc vão ao
  mantenedor num formulário curto (AskUserQuestion), uma pergunta por divergência, com o
  trecho do doc, o do código e as opções (a), (b) e (c) da R7. A decisão é aplicada no doc,
  gravada em "Decisões do mantenedor" do `auditoria.md`, e as issues a abrir ficam anotadas
  para T059 (não abrir antes). Sem `código suspeito` no doc, a tarefa só registra "nenhum"
  e faz o commit.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: pode rodar em paralelo (arquivos diferentes, sem dependência pendente)
- **[Story]**: US1, US2, US3 ou US4 da spec

---

## Phase 1: Setup

**Purpose**: worktree, pasta da feature e registro da auditoria.

- [X] T001 Criar o worktree: `git fetch origin && git worktree add /home/lucascatanio/Projects/buruna-wt-004 -b docs/004-auditar-documentacao origin/dev`. Conferir antes com `git worktree list` que o caminho está livre
- [X] T002 Copiar `specs/004-auditar-documentacao/` do checkout principal (`/home/lucascatanio/Projects/buruna`) para o worktree, com `checklists/`. Gravar `.specify/feature.json` no worktree com `{"feature_directory": "specs/004-auditar-documentacao"}`. Só depois do commit de T003, apagar a pasta do checkout principal (ela não está no git lá, então conferir com `git -C /home/lucascatanio/Projects/buruna status --short specs/004-auditar-documentacao` que só ela sai)
- [X] T003 Commit da pasta da spec: `git add specs/004-auditar-documentacao && git commit -m "docs(specs): spec, plano e tarefas da auditoria da documentação"`
- [X] T004 Criar `specs/004-auditar-documentacao/auditoria.md` no formato do [data-model.md](data-model.md#formato-do-auditoriamd): **Base** com o `git rev-parse --short origin/dev` e a data; tabela "Andamento" com os 13 docs do data-model em `pendente`; tabelas "Divergências" e "Diagramas" vazias, e a D-01: `docs/DEPLOYMENT.md` §1 lista "contextos: identity · work · reading · engagement · admin", e `ls backend/src/main/java/com/buruna` mostra também `sourcing`; tipo `doc desatualizado`; destino em branco até a Fase 3

---

## Phase 2: Foundational

**Purpose**: o schema real, os verificadores de uso único e o prompt de varredura. Tudo em
`$SCRATCH`, nada commitado.

**⚠️ CRITICAL**: a DATABASE (T017, T029–T032) depende de T005. Os checkpoints dependem de
T006. As varreduras dependem de T007.

- [X] T005 [P] Extrair o schema aplicado (R3): `docker run -d --name buruna-schema-004 -e POSTGRES_PASSWORD=x -p 5434:5432 postgres:16`; esperar o `pg_isready`; aplicar `backend/src/main/resources/db/migration/V*.sql` em ordem de versão (`ls | sort -V`) com `psql -v ON_ERROR_STOP=1`; gravar em `$SCRATCH/schema.txt` o `\d+` de cada tabela de `public` (menos `flyway_schema_history`) e em `$SCRATCH/enums.txt` o `\dT+`. Conferir que são 19 tabelas. Derrubar o container (`docker rm -f buruna-schema-004`). Se alguma migration falhar no `psql` puro, parar e registrar o motivo antes de seguir
- [X] T006 [P] Escrever os verificadores em `$SCRATCH`: (a) `check-links.py`, que recebe a lista dos docs do escopo, resolve cada link relativo e confere arquivo e âncora (slug de título do GitHub: minúsculas, acentos mantidos, espaço vira `-`, pontuação sai; ou `<a id>` explícito); (b) `check-ascii.sh`, com o `grep` do passo 2 do quickstart; (c) `check-mermaid.sh`, que extrai cada bloco ` ```mermaid ` dos docs para `$SCRATCH/mmd/<doc>-<n>.mmd` e renderiza cada um com `docker run --rm -u "$(id -u)" -v "$SCRATCH/mmd":/data minlag/mermaid-cli -i /data/<f>.mmd -o /data/<f>.svg`, falhando se algum der erro. Rodar os três uma vez na `dev` e guardar a saída como linha de base (o `check-ascii.sh` deve achar os 9 desenhos do research)
- [X] T007 [P] Escrever o prompt de varredura em `$SCRATCH/prompt-varredura.md`: recebe o caminho do doc e a lista do que conferir; lê o doc seção por seção; confere cada afirmação verificável da FR-003 (contextos e pacotes, classes e casos de uso, endpoints, tabelas, colunas e migrations, variáveis de ambiente, comandos e scripts, serviços e jobs, versões, fluxos, links internos) no repositório; devolve só linhas da tabela "Divergências" do data-model (sem ID), cada uma com evidência obrigatória e o tipo (`doc desatualizado`, `código suspeito`, `link quebrado` ou `regra repetida`); marca à parte o que só dá para conferir em produção. Proibido editar arquivo, commitar ou rodar `gcloud`. Termina com a contagem de afirmações conferidas por seção

**Checkpoint**: `$SCRATCH/schema.txt` com 19 tabelas; os três verificadores rodam e acham a
linha de base esperada.

---

## Phase 3: User Story 1 + User Story 4 — docs de referência descrevem o código (P1) 🎯 MVP

**Goal**: os 7 docs de referência descrevem a `dev` como ela é, e cada divergência de
código suspeito tem a decisão do mantenedor.

**Independent Test**: as afirmações de cada doc de referência batem com o repositório
(quickstart 7, só para os docs de referência), e o `auditoria.md` mostra os 7 em
`auditado`, sem divergência em `aguardando decisão` (quickstart 1).

**Para cada doc, a sequência é:** varredura (subagente) → `[US1]` revisão dos achados,
registro no `auditoria.md` com ID `D-NN` e correção do texto nos `doc desatualizado`,
`link quebrado` e `regra repetida` (fora dos desenhos em texto, R5) → `[US4]` formulário
de decisão → doc em `auditado` → commit `docs(<doc>): ...`.

### Varreduras (só leitura, em paralelo)

- [X] T008 [P] [US1] Varredura de `docs/ARCHITECTURE.md` com o prompt de T007. Conferir em especial: a tabela de contextos da §2 contra os pacotes em `backend/src/main/java/com/buruna/`; as camadas e exceções da §3; as regras da §4 contra `backend/src/test/java/**/ArchitectureTest.java`; os diretórios da §5 contra `frontend/src/`; em cada fluxo da §6, os use cases, controllers, endpoints e a ordem das chamadas, incluindo os desenhos em texto (divergência dentro de desenho é registrada com "corrigir no Mermaid, T033–T042"); na §7, só os links e as âncoras `#adr-nn` (o texto das decisões é histórico e não é reescrito)
- [X] T009 [P] [US1] Varredura de `docs/DATABASE.md` (depois de T005). Conferir: o desenho da §1 contra `$SCRATCH/schema.txt` (registrar como "corrigir no erDiagram, T029–T032"); cada linha da §2 contra o `\d+` da tabela; a §3 contra `ls backend/src/main/resources/db/migration` (37 arquivos, V1–V37, e a descrição de cada uma contra o SQL); a §4 contra o schema e as entidades JPA
- [X] T010 [P] [US1] Varredura de `docs/DEVELOPMENT.md`. Conferir: pré-requisitos e versões; cada comando e script (`scripts/dev-env.sh` e seus subcomandos, Maven, npm); cada variável de ambiente contra `.env.example`, `docker-compose.yml` e os `backend/src/main/resources/application*.yml`; as portas. Registrar a relação com a issue #169 (chave de exemplo do Resend no `.env.example`) quando o doc tocar nisso: o doc é corrigido se estiver errado e a correção de código fica na #169
- [X] T011 [P] [US1] Varredura de `docs/TESTING.md`. Conferir: a pirâmide e os tipos de teste contra o que existe em `backend/src/test/java/` (contagem por tipo: JUnit puro, Mockito, `@DataJpaTest`, `@WebMvcTest`, `@SpringBootTest`); nomes e versões de ferramentas contra `backend/pom.xml` e `frontend/package.json`; comandos
- [X] T012 [P] [US1] Varredura de `docs/DEPLOYMENT.md`. Conferir: o desenho da §1 (registrar como "corrigir no flowchart, T043"), a §2 e a §5 contra `.github/workflows/deploy.yml`, `frontend/nginx.conf` e os Dockerfiles; a §6 (versão e tag) contra a prática atual (`frontend/package.json`, `git tag --list 'v*'`); a §7 e a §8. Separar a lista de fatos só de produção (serviços, Job, Scheduler, buckets, CORS do bucket, segredos) com o `gcloud ... describe` de cada um, para T019
- [X] T013 [P] [US1] Varredura de `SECURITY.md`. Conferir: o ciclo do JWT + refresh (desenho, registrar como "corrigir no sequenceDiagram, T044") contra `identity.application.authentication` (`AuthenticationService`, `TokenService`, `TotpService`) e o controller; os atributos do cookie de refresh; os limites de taxa contra o `RateLimitFilter`; o hCaptcha; o CSP contra `frontend/nginx.conf`; a validação por magic bytes e os limites de arquivo; os tempos de expiração de URL assinada
- [X] T014 [P] [US1] Varredura de `docs/glossario-dominio.md`. Conferir cada termo contra a classe, o enum ou o valor de enum que ele nomeia (por exemplo `WorkSubmissionStatus`, `ChapterKind`, `TrackedWorkStatus`, `SourceChapterState`) e os estados e transições descritos contra os métodos do agregado

### Correção e decisões, um doc por vez

- [X] T015 [US1] ARCHITECTURE: registrar os achados de T008 no `specs/004-auditar-documentacao/auditoria.md` com `D-NN`, corrigir em `docs/ARCHITECTURE.md` os que não são `código suspeito` nem estão dentro de desenho, e marcar o destino de cada um
- [X] T016 [US4] ARCHITECTURE: formulário de decisão dos `código suspeito` de T015, aplicado em `docs/ARCHITECTURE.md`. Doc em `auditado`. Commit `docs(architecture): alinha o texto ao código`
- [X] T017 [US1] DATABASE: registrar os achados de T009 e corrigir `docs/DATABASE.md` §3 e §4. A §1 e a reestruturação da §2 (R2) ficam para T029–T032
- [X] T018 [US4] DATABASE: formulário de decisão dos `código suspeito` de T017, aplicado em `docs/DATABASE.md`. Doc em `auditado` só depois de T032. Commit `docs(database): alinha migrations e convenções ao código`
- [X] T019 [US1] DEPLOYMENT: registrar os achados de T012 (incluindo a D-01) e corrigir `docs/DEPLOYMENT.md`, fora do desenho da §1. Mandar ao mantenedor, numa única mensagem, a lista de fatos só de produção com o `gcloud ... describe` de cada um. Registrar o que ele confirmar como `confirmado pelo mantenedor` e corrigir o que ele disser que diverge
- [X] T020 [US4] DEPLOYMENT: formulário de decisão dos `código suspeito` de T019, aplicado em `docs/DEPLOYMENT.md`. Doc em `auditado` só depois de T043. Commit `docs(deployment): alinha o texto ao código e à produção`
- [X] T021 [US1] DEVELOPMENT: registrar os achados de T010 e corrigir `docs/DEVELOPMENT.md`. O teste de ponta a ponta (SC-006) fica para T054
- [X] T022 [US4] DEVELOPMENT: formulário de decisão dos `código suspeito` de T021, aplicado em `docs/DEVELOPMENT.md`. Doc em `auditado`. Commit `docs(development): alinha setup e variáveis ao código`
- [X] T023 [US1] TESTING: registrar os achados de T011 e corrigir `docs/TESTING.md`
- [X] T024 [US4] TESTING: formulário de decisão dos `código suspeito` de T023 (por exemplo teste fora do padrão do princípio V), aplicado em `docs/TESTING.md`. Doc em `auditado`. Commit `docs(testing): alinha a pirâmide aos testes que existem`
- [X] T025 [US1] SECURITY: registrar os achados de T013 e corrigir `SECURITY.md`, fora do desenho do ciclo do JWT
- [X] T026 [US4] SECURITY: formulário de decisão dos `código suspeito` de T025, aplicado em `SECURITY.md`. Doc em `auditado` só depois de T044. Commit `docs(security): alinha o texto ao código`
- [X] T027 [US1] Glossário: registrar os achados de T014 e corrigir `docs/glossario-dominio.md`
- [X] T028 [US4] Glossário: formulário de decisão dos `código suspeito` de T027, aplicado em `docs/glossario-dominio.md`. Doc em `auditado`. Commit `docs(glossario): alinha termos ao código`

**Checkpoint**: rodar e mostrar a saída de `python3 $SCRATCH/check-links.py` (só docs de
referência) e de `git diff --stat origin/dev...HEAD` (só docs do escopo e a pasta da
feature). Nenhuma divergência da Fase 3 em `aguardando decisão`. ARCHITECTURE, TESTING,
DEVELOPMENT e glossário em `auditado`. DATABASE, DEPLOYMENT e SECURITY esperam os diagramas
da Fase 4.

---

## Phase 4: User Story 2 — diagramas legíveis no lugar dos desenhos em texto (P2)

**Goal**: os 9 desenhos em texto viram Mermaid, com as correções da Fase 3 já aplicadas, e
os 5 fluxos da ARCHITECTURE §6 que não tinham diagrama ganham um.

**Independent Test**: quickstart 2 (nenhum desenho em texto), 3 (todo fluxo da §6 com
`sequenceDiagram`, ou apontando para o da SECURITY no caso da §6.2), 4 (todos os blocos
Mermaid renderizam) e 5 (`erDiagram` igual ao schema).

**Regras de todo diagrama** (data-model, "Diagrama"): só `sequenceDiagram`, `erDiagram` ou
`flowchart`, sem tipo beta (R1); rótulos em pt-BR e nomes de código como estão no código;
nada do desenho antigo se perde, a menos que uma divergência registrada diga que saiu do
código (FR-012), e o detalhe que não cabe vai para o texto ao lado; cada diagrama entra na
tabela "Diagramas" do `auditoria.md` e passa no `check-mermaid.sh` antes de seguir.

### Diagrama de entidades (depois de T018)

- [X] T029 [P] [US2] Escrever o `erDiagram` da DATABASE §1 em `$SCRATCH/mmd/er.mmd` a partir de `$SCRATCH/schema.txt` (depois de T018; em paralelo com T033–T044, que mexem em outros arquivos): as 19 tabelas, todas as colunas com o tipo, `PK`/`FK`/`UK` em cada coluna em que se aplicam e um relacionamento com cardinalidade para cada FK (rótulo = nome da coluna FK). Incluir as relações do desenho antigo que não são FK (por exemplo o `chapter_id` de `source_chapters` e as referências por UUID entre contextos sem FK, ADR-44), marcadas no rótulo como "sem FK"
- [X] T030 [US2] Renderizar `$SCRATCH/mmd/er.mmd` em PNG com o `mermaid-cli` (`-o er.png -w 2400`) e abrir a imagem para conferir a legibilidade. Se as 19 tabelas com colunas ficarem ilegíveis, parar e levar o caso ao mantenedor antes de dividir por contexto (R2)
- [X] T031 [US2] Conferir o diagrama de T029 contra o desenho antigo da §1 de `docs/DATABASE.md` (FR-012): toda entidade e relação de lá está no diagrama ou tem divergência registrada dizendo que saiu do código. As anotações do desenho antigo que não são coluna (por exemplo "legado, até a migração para capítulos", "uma versão por grupo") vão para o texto abaixo do diagrama
- [X] T032 [US2] Trocar o desenho da §1 de `docs/DATABASE.md` pelo bloco ` ```mermaid ` de T029 e reestruturar a §2 pela R2: sai a linha que só lista colunas novas (como as de V17, V20, V21 e V31), e ficam `INDEX`, `CHECK`, PK composta e a coluna de observação. Conferir a §2 restante contra os índices e `CHECK` de `$SCRATCH/schema.txt`. Rodar `check-mermaid.sh`. Fechar as divergências da §1 de T017, DATABASE em `auditado`. Commit `docs(database): diagrama de entidades em Mermaid com as colunas`

### ARCHITECTURE (depois de T016)

- [X] T033 [US2] §3 Camadas e regra de dependência: trocar o desenho por um `flowchart` com `domain`, `application`, `persistence` e `web` e o sentido das dependências, mais as exceções que o texto da §3 cita, em `docs/ARCHITECTURE.md`
- [X] T034 [US2] §6.1 Cadastro e aprovação: trocar o desenho por um `sequenceDiagram` (participantes Visitante, Navegador, Backend (identity), Admin, e o envio de e-mail), com as correções da Fase 3, em `docs/ARCHITECTURE.md`
- [X] T035 [US2] §6.3 Leitura de obra: trocar o desenho por um `sequenceDiagram` (Navegador, Backend, GCS), incluindo a renovação da URL assinada quando expira (403), em `docs/ARCHITECTURE.md`
- [X] T036 [US2] §6.3.1 Leitura de capítulo: trocar o desenho por um `sequenceDiagram` com as chamadas de `work` e `reading` que o fluxo faz, em `docs/ARCHITECTURE.md`
- [X] T037 [US2] §6.4.1 Upload de capítulo: trocar o desenho por um `sequenceDiagram` com as duas fases, o disparo do Job `buruna-ingest` depois do commit e o caminho do profile `local` (na requisição), em `docs/ARCHITECTURE.md`
- [X] T038 [US2] §6.4.2 Importação do MangaDex: trocar o desenho por um `sequenceDiagram` com o Backend, o Job, o MangaDex e o GCS, em `docs/ARCHITECTURE.md`
- [X] T039 [US2] §6.4 Upload de volume público (novo): `sequenceDiagram` das duas fases (`upload-url` → PUT no GCS em `pending/` → `finalize` com a validação do `objectName` e a movida para `volumes/`), a partir de `GeneratePublicVolumeUploadUrlUseCase`, `FinalizePublicVolumeUseCase` e `VolumeController`, em `docs/ARCHITECTURE.md`
- [X] T040 [US2] §6.5 Upload privado + submissão/promoção (novo): `sequenceDiagram` com os dois caminhos (promoção direta e submissão → revisão do admin), a partir de `PrivateWorkController`, `SubmitForApprovalUseCase`, `AdminSubmissionController`, `ReviewSubmissionUseCase` e `PromoteWorkUseCase`, em `docs/ARCHITECTURE.md`
- [X] T041 [US2] §6.6 Inatividade automática e §6.6.1 Arquivos órfãos de volumes (novos): um `sequenceDiagram` para cada (Cloud Scheduler → `JobController` com `X-Job-Secret` → use case → e-mail ou storage), incluindo o `dryRun` e a trava do §6.6.1, em `docs/ARCHITECTURE.md`
- [X] T042 [US2] §6.7 Deleção de conta (novo): `sequenceDiagram` dos quatro passos de `DeleteAccountUseCase`, com o 403 na falha de senha ou TOTP e a remoção best-effort dos arquivos, em `docs/ARCHITECTURE.md`. Conferir que a §6.2 aponta para o diagrama da SECURITY (FR-008, caso de borda da spec). Rodar `check-mermaid.sh` e `check-ascii.sh` para a ARCHITECTURE, conferir FR-012 em cada diagrama substituído, registrar os 11 diagramas da ARCHITECTURE (o `flowchart` da §3 e 10 `sequenceDiagram` da §6) no `auditoria.md`. Commit `docs(architecture): fluxos e camadas em Mermaid`

### DEPLOYMENT e SECURITY

- [X] T043 [P] [US2] DEPLOYMENT §1 (depois de T020): trocar o desenho de `docs/DEPLOYMENT.md` por um `flowchart` com `subgraph` para o navegador, o Cloud Run (`buruna-frontend`, `buruna-backend` e o Job `buruna-ingest`), a VM com o PostgreSQL, o GCS, o Pub/Sub, o Secret Manager e o Cloud Scheduler, com o que cada aresta leva (HTTPS, VPC egress, URL assinada) e as correções de T019. O que estava no desenho e não cabe nas caixas (regiões, prazos das URLs assinadas, caminhos de objeto) vai para uma lista logo abaixo. Rodar `check-mermaid.sh`, fechar as divergências do desenho, DEPLOYMENT em `auditado`. Commit `docs(deployment): infraestrutura em Mermaid`
- [X] T044 [P] [US2] SECURITY, ciclo de vida do JWT + refresh (depois de T026): trocar o desenho de `SECURITY.md` por um `sequenceDiagram` com o login (com e sem 2FA), o uso do access token, o refresh com rotação, o logout e o reset de senha, com as correções de T025. Conferir que a âncora para a qual a ARCHITECTURE §6.2 aponta continua válida. Rodar `check-mermaid.sh`, SECURITY em `auditado`. Commit `docs(security): ciclo do JWT em Mermaid`

**Checkpoint**: mostrar a saída de `check-ascii.sh` (nenhum desenho em texto nos docs de
referência), de `check-mermaid.sh` (todos renderizam), de `check-links.py` e de
`git diff --stat origin/dev...HEAD`. Os 7 docs de referência em `auditado`.

---

## Phase 5: User Story 3 — docs de entrada corretos para quem chega (P3)

**Goal**: README, CONTRIBUTING, CLAUDE.md e os templates batem com o repositório e
apontam para os lugares certos.

**Independent Test**: quickstart 6 (links) e 9 (versões e portões) nos docs de entrada.

- [X] T045 [P] [US3] Varredura de `README.md`: descrição do projeto, versões da stack contra `backend/pom.xml` e `frontend/package.json`, comandos de início, links
- [X] T046 [P] [US3] Varredura de `CONTRIBUTING.md`: branch, título e commits, squash, os portões do PR contra `.github/workflows/ci.yml`, `.github/workflows/spec-check.yml` e `scripts/check-spec.sh`, o fluxo do Spec Kit contra os skills em `.claude/skills/`, links
- [X] T047 [P] [US3] Varredura de `CLAUDE.md`: cada linha da tabela "Onde está cada coisa" aponta para um arquivo que existe e tem aquele conteúdo; os comandos de verificação funcionam como descritos; a lista de comandos do fluxo do Spec Kit bate com os skills em `.claude/skills/`
- [X] T048 [P] [US3] Varredura de `.github/pull_request_template.md`, `.github/ISSUE_TEMPLATE/bug_report.md` e `.github/ISSUE_TEMPLATE/feature_request.md`: o checklist do PR pede o que o CI e a revisão cobram (regra 9 da constituição), sem item que não existe mais; os templates de issue pedem o que a spec precisa (regra 1)
- [X] T049 [US3] Registrar os achados de T045–T048 no `auditoria.md` e corrigir `README.md`, `CONTRIBUTING.md`, `CLAUDE.md` e os templates em `.github/`. Versão no README que diverge da constituição: corrige-se o README. Constituição que diverge do código vai para o mantenedor (FR-006)
- [X] T050 [US4] Docs de entrada: formulário de decisão dos `código suspeito` de T049, aplicado no arquivo correspondente. Os 6 docs de entrada em `auditado`. Commit `docs(entrada): alinha README, CONTRIBUTING, CLAUDE.md e templates ao repositório`

**Checkpoint**: mostrar a saída de `check-links.py` e `check-ascii.sh` sobre os 13 docs e de
`git diff --stat origin/dev...HEAD`.

---

## Phase 6: Polish & fechamento local

**Purpose**: o roteiro do quickstart (passos 1–10), as issues e a revisão. O
`/speckit-implement` termina aqui.

- [X] T051 Conferir se a `dev` andou desde a **Base** do `specs/004-auditar-documentacao/auditoria.md` (`git fetch && git log --oneline <base>..origin/dev -- docs README.md CONTRIBUTING.md CLAUDE.md SECURITY.md .github backend/src/main frontend/src scripts`). Se andou, `git rebase origin/dev`, auditar de novo os docs afetados pelas mudanças e atualizar a **Base**
- [X] T052 Quickstart 1–4: registro completo, nenhum desenho em texto, todo fluxo da §6 com diagrama, todos os blocos Mermaid renderizam. Mostrar a saída de cada comando
- [X] T053 Quickstart 5: refazer T005 na base atual e comparar o `\d+` de cada tabela com o `erDiagram` e a §2 da `docs/DATABASE.md`
- [X] T054 Quickstart 8 (SC-006): conferir as portas 5433, 8080 e 5173 com `scripts/dev-env.sh status`. Se outra sessão estiver usando, perguntar ao mantenedor quando rodar. Num worktree limpo da branch, seguir só a `docs/DEVELOPMENT.md` até o app abrir e o login de admin funcionar. Passo faltando ou errado vira divergência e é corrigido em `docs/DEVELOPMENT.md`. Derrubar tudo no fim (`scripts/dev-env.sh down`)
- [X] T055 Quickstart 6 e 9: links e versões e portões dos docs de entrada
- [X] T056 Quickstart 7 (SC-002, FR-014): sortear 20 afirmações verificáveis dos 13 docs (pelo menos uma por doc de referência) e passar para um subagente Sonnet que não fez varredura nem correção daqueles docs, com o pedido de conferir cada uma no repositório e devolver evidência, e de apontar texto reescrito fora do pt-BR, prolixo ou que repete regra da constituição. Uma falha volta o doc para `em auditoria` e repete o ciclo da Fase 3
- [X] T057 Quickstart 10 (FR-006 e *Complexity Tracking* do plano): `git diff --stat origin/dev...HEAD` só com arquivos do escopo e a pasta da feature; depois `./mvnw clean test` em `backend/` (Docker ligado) e `npm run build` em `frontend/`, mostrando a saída dos três. Vermelho em qualquer um: parar e investigar antes de seguir
- [X] T058 Revisar o `specs/004-auditar-documentacao/auditoria.md` do começo ao fim: toda divergência com evidência e destino, nenhum `aguardando decisão`, toda decisão do mantenedor registrada, tabela "Diagramas" com os 14 diagramas (1 na DATABASE, 11 na ARCHITECTURE, 1 na DEPLOYMENT e 1 na SECURITY)
- [X] T059 Mostrar ao mantenedor a lista das issues a abrir (das decisões (a) e (b) da R7 e de bugs achados), com título e corpo de cada uma, e abrir só as que ele confirmar (`gh issue create`). Gravar os números nos destinos do `auditoria.md`
- [X] T060 Issue da feature (constituição, regra 1): pedir ao mantenedor o número da issue desta auditoria e gravá-lo no campo **Issue** de `specs/004-auditar-documentacao/spec.md` e deste `tasks.md`. Sem o número, parar aqui: a Entrega não começa
- [X] T061 Rodar `/engineering:code-review` no diff contra a `dev` (`git diff origin/dev...HEAD`) e tratar os achados. Commit `docs(specs): registro da auditoria (#<issue>)`

**Checkpoint**: saída de T052–T057 mostrada, `auditoria.md` fechado, issue da feature na
spec. Daqui seguem `/speckit-converge` e `/validar-quickstart`.

---

## Entrega (depois do `/speckit-converge` e do `/validar-quickstart`)

Não faz parte do `/speckit-implement`. Roda só com o converge sem lacuna e o
`validation.md` em `**Resultado**: APROVADA` com os passos 1–10 do quickstart
(constituição, fase 4).

1. Push da branch `docs/004-auditar-documentacao` e PR para `dev` com título
   `docs(auditoria): alinha a documentação ao código (#<issue>)` e corpo com o resumo do
   `auditoria.md` (divergências por tipo e por doc, diagramas trocados e novos, issues
   abertas), a citação do code review de T061 e a issue. Sem rodapé de IA.
2. Quickstart 11 e 12 no PR: na aba "Files changed", abrir cada doc com diagrama na
   visualização renderizada e conferir que nenhum mostra "Unable to render" e que o
   `erDiagram` fica legível com o zoom; acompanhar o CI até ficar verde. Gravar os dois
   passos na seção "Depois do push" do `validation.md`, commit e push.
3. Merge na `dev` (squash) depois do CI verde.
4. Remover o worktree: `git worktree remove /home/lucascatanio/Projects/buruna-wt-004` e
   apagar a branch local.

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Fase 1)**: T001 → T002 → T003 → T004
- **Foundational (Fase 2)**: depende de T001. T005, T006 e T007 em paralelo
- **US1 + US4 (Fase 3)**: depende de T004 e T007. A varredura da DATABASE (T009) depende de
  T005
- **US2 (Fase 4)**: cada diagrama depende da decisão do seu doc na Fase 3 (T029–T032 ←
  T018; T033–T042 ← T016; T043 ← T020; T044 ← T026)
- **US3 (Fase 5)**: depende da Fase 3, porque os docs de entrada apontam para os de
  referência. Pode rodar em paralelo com a Fase 4
- **Polish (Fase 6)**: depende das Fases 3, 4 e 5. T061 depende de T060
- **Entrega**: depende do `/speckit-converge` e do `/validar-quickstart`

### User Story Dependencies

- **US1 (P1)**: começa depois da Fase 2. É o MVP
- **US4 (P2)**: anda dentro das Fases 3 e 5, uma tarefa por doc. Sem ela, nenhum doc chega
  a `auditado`
- **US2 (P2)**: depende da US1 e da US4 só nos docs que têm diagrama, por causa da R5
- **US3 (P3)**: depende da US1 (links e referências para os docs de referência)

### Within Each Doc

- Varredura → `[US1]` registro e correção → `[US4]` formulário → `auditado` → commit
- Um commit por doc na Fase 3 e outro para os diagramas daquele doc na Fase 4. O squash no
  merge junta tudo num commit na `dev`

### Parallel Opportunities

- T005, T006 e T007
- As 7 varreduras T008–T014 (só leitura, cada uma num subagente; T009 espera T005)
- As 4 varreduras T045–T048
- T029–T031 (ER, em `$SCRATCH`) em paralelo com T033–T042 (ARCHITECTURE), T043 e T044:
  arquivos diferentes
- A Fase 5 em paralelo com a Fase 4

---

## Parallel Example: Fase 3

```text
# Sete subagentes Sonnet, só leitura, cada um com $SCRATCH/prompt-varredura.md:
Agent: "Varredura de docs/ARCHITECTURE.md" (T008)
Agent: "Varredura de docs/DATABASE.md com $SCRATCH/schema.txt" (T009)
Agent: "Varredura de docs/DEVELOPMENT.md" (T010)
Agent: "Varredura de docs/TESTING.md" (T011)
Agent: "Varredura de docs/DEPLOYMENT.md" (T012)
Agent: "Varredura de SECURITY.md" (T013)
Agent: "Varredura de docs/glossario-dominio.md" (T014)

# Depois, na sessão principal, um doc por vez: T015/T016, T017/T018, T019/T020, ...
```

---

## Implementation Strategy

### MVP (US1 + US4)

1. Fases 1 e 2.
2. Fase 3: os 7 docs de referência com o texto alinhado ao código e as decisões tomadas.
3. **Parar e validar**: checkpoint da Fase 3. Se o mantenedor preferir entregar os
   diagramas num segundo PR, a Fase 6 e a Entrega rodam só sobre a Fase 3.

### Incremental

1. MVP → os docs de referência dizem a verdade.
2. Fase 4 → os diagramas viram Mermaid.
3. Fase 5 → os docs de entrada.
4. Fase 6 → validação local, issues e revisão.
5. Converge, `/validar-quickstart` e Entrega.

---

## Notes

- Os commits ficam por doc, nesta ordem, para a revisão do PR andar doc a doc.
- A pasta da feature não tem `contracts/`: a feature não expõe interface.
- Se a `dev` andar durante o trabalho, T051 cobre a reauditoria antes do PR.

## Phase 7: Convergence

- [X] T062 Sortear uma nova amostra de 20 afirmações verificáveis dos 13 docs (pelo menos uma por doc de referência, semente diferente da T056), conferir com um subagente que não participou das correções e confirmar 20 de 20; falha volta o doc para `em auditoria`, per SC-002 (partial)
