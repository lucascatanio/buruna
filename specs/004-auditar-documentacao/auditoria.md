# Auditoria da documentação

**Base**: `dev` em `327cdd4` (2026-11-30)

**Issue**: [#176](https://github.com/lucascatanio/buruna/issues/176)

## Andamento

| Doc | Estado | Divergências |
|---|---|---|
| `docs/ARCHITECTURE.md` | auditado | D-53 (§6.5), D-56 a D-65, D-73, D-75 |
| `docs/DATABASE.md` | auditado | D-16 a D-23 |
| `docs/DEVELOPMENT.md` | auditado | D-24 a D-29, D-72, D-74 |
| `docs/TESTING.md` | auditado | D-30, D-31, D-32, D-33 |
| `docs/DEPLOYMENT.md` | auditado | D-01 a D-15, D-66 |
| `SECURITY.md` | auditado | D-34 a D-43 |
| `docs/glossario-dominio.md` | auditado | D-44 a D-55 |
| `README.md` | auditado | D-67, D-68 |
| `CONTRIBUTING.md` | auditado | D-69, D-70 |
| `CLAUDE.md` | auditado | nenhuma |
| `.github/pull_request_template.md` | auditado | nenhuma |
| `.github/ISSUE_TEMPLATE/bug_report.md` | auditado | D-71 |
| D-72 | `docs/DEVELOPMENT.md` Subir o Postgres | "As credenciais … vêm do `.env` na raiz" (sem dizer como criá-lo) | teste do zero (T054): num worktree novo, `scripts/dev-env.sh up` responde "falta o .env na raiz: copie o .env.example e ajuste (docs/DEVELOPMENT.md)", e a DEVELOPMENT não tem esse passo | doc desatualizado | doc corrigido |
| D-73 | `docs/ARCHITECTURE.md` §3, l.86 | "`Work` raiz com `Volume`, um agregado por caso público/privado" | amostra de 20 (T056): um só agregado `Work` cobre público e privado pelo `isPublic` (`work/domain/Work.java`, glossário §1) | doc desatualizado | doc corrigido |
| D-74 | `docs/DEVELOPMENT.md` (ausente); `docker-compose.yml:4,21,65,71` | não cita | `container_name` fixo: dois checkouts ou worktrees não sobem o compose ao mesmo tempo (`Conflict. The container name "/buruna_postgres" is already in use`, T054) | código suspeito | decisão: issue para o compose; DEVELOPMENT avisa; doc corrigido; issue #184 |
| D-75 | `docs/ARCHITECTURE.md` §3 Cross-context | lista com as regras de fronteira, de `nativeQuery`/`JOIN` e de RBAC/posse | segunda amostra (T062): repete os princípios II e IV da constituição (`constitution.md:31-45,61-66`) | regra repetida | doc corrigido |
| `.github/ISSUE_TEMPLATE/feature_request.md` | auditado | nenhuma |

## Divergências

| ID | Doc e local | Doc diz | Código mostra | Tipo | Destino |
|---|---|---|---|---|---|
| D-01 | `docs/DEPLOYMENT.md` §1 (desenho) | "contextos: identity · work · reading · engagement · admin" | `ls backend/src/main/java/com/buruna` → também `sourcing` e `feedback` | doc desatualizado | doc corrigido |
| D-02 | `docs/DEPLOYMENT.md` §1 (desenho) | "RateLimitFilter → JwtFilter → Controllers" | `shared/security/SecurityConfig.java:73-75`: `ProxySecretFilter` antes do `RateLimitFilter` | doc desatualizado | doc corrigido |
| D-03 | `docs/DEPLOYMENT.md` §1 (desenho) | "POST /api/* → proxy_pass" | `frontend/nginx.conf:29-35`: `location /api/` sem filtro de método e com `X-Proxy-Secret` | doc desatualizado | doc corrigido |
| D-04 | `docs/DEPLOYMENT.md` §1 (desenho) | "volumes/{workId}/{uuid}.pdf", "/uuid-da-capa.jpg" | `StorageUploadHelper` + `WorkRequestApplier.java:56`: `covers/<uuid>.<ext>`; `ChapterObjectName.java:34,83`: `pending/chapters/`, `chapters/{chapterId}/`; `VolumeObjectName.java:42`: `pending/volumes/` | doc desatualizado | doc corrigido |
| D-05 | `docs/DEPLOYMENT.md` §1 (desenho) e §3 | três prazos de URL assinada | `WindowedSignedUrls.java:26` (páginas: janela de 1 h, vale de 1 a 2 h); toda capa 1 h (`WorkResponseMapper.java:19`, `ReadingService.java:163`); upload de capítulo e de volume público 15 min | doc desatualizado | doc corrigido |
| D-06 | `docs/DEPLOYMENT.md` §1 (desenho) | só o Scheduler `buruna-inactivity` | §2 e §7 do mesmo doc e `JobController`: também `buruna-storage-orphans`, `buruna-sourcing-sync` e o Job `buruna-ingest` | doc desatualizado | doc corrigido |
| D-07 | `docs/DEPLOYMENT.md` §1 (desenho) | "gcloud run deploy (buruna-backend / buruna-frontend)" | `.github/workflows/deploy.yml:41-63`: imagem `buruna-ingest` (`--target ingest`) e `gcloud run jobs update buruna-ingest`; front `needs: deploy-backend` | doc desatualizado | doc corrigido |
| D-08 | `docs/DEPLOYMENT.md` §1 (desenho) | "Secret Manager … injeta env vars no Cloud Run no deploy" | `deploy.yml:48-51,93-96` sem `--set-secrets`; §7 do doc: o deploy preserva os segredos já ligados | doc desatualizado | doc corrigido |
| D-09 | `docs/DEPLOYMENT.md` §2 | Job: "Mesma imagem do backend" | `backend/Dockerfile:28-35`: alvo `ingest` próprio (Chromium, Xvfb) | doc desatualizado | doc corrigido |
| D-10 | `docs/DEPLOYMENT.md` §2 | "SpringDoc OpenAPI 2.8" | `backend/pom.xml:139`: `3.1.1` | doc desatualizado | doc corrigido |
| D-11 | `docs/DEPLOYMENT.md` §3 | tabela com 3 tipos de URL | faltam upload de capítulo e de volume público, páginas (`WindowedSignedUrls`) e capas; o PUT assinado exige `x-goog-content-length-range` e `Content-Type` (`GcsStorageClient.java:83-108`) | doc desatualizado | doc corrigido |
| D-12 | `docs/DEPLOYMENT.md` §4 | "`allowCredentials: true` — necessário para Authorization header" | quem precisa é o cookie httpOnly do refresh (`AuthController.java:56-64`) | doc desatualizado | doc corrigido |
| D-13 | `docs/DEPLOYMENT.md` §4 | `gcs-cors.json` com `http://localhost` e `http://192.168.100.192` | essas origens estão em `gcs-cors-dev.json`; `gcs-cors.json` só tem as duas de produção | doc desatualizado | doc corrigido |
| D-14 | `docs/DEPLOYMENT.md` §5 | `docker build` sem argumentos | `deploy.yml:37,43,85-88`: `--target service`/`ingest`, imagem `buruna-ingest`, `jobs update`, `--build-arg VITE_HCAPTCHA_SITE_KEY` | doc desatualizado | doc corrigido |
| D-15 | `docs/DEPLOYMENT.md` §8 | "Dependabot só cobre a imagem Docker do backend" | `.github/dependabot.yml`: `allow: elboletaire/manga-downloader` (só ela) | doc desatualizado | doc corrigido |
| D-16 | `docs/DATABASE.md` §2 | "Por que só 7 índices manuais" | `schema.txt`: 17 índices btree fora de PK e UNIQUE | doc desatualizado | doc corrigido |
| D-17 | `docs/DATABASE.md` §2 | "CHECK(current_page <= total_pages)" | `chk_reading_progress_total_pages CHECK (total_pages IS NULL OR total_pages >= 1 AND current_page <= total_pages)` | doc desatualizado | doc corrigido |
| D-18 | `docs/DATABASE.md` §3 | V13 "54+ tags iniciais" | `grep -c 'INSERT INTO tags' V13__seed_tags.sql` → 52 | doc desatualizado | doc corrigido |
| D-19 | `docs/DATABASE.md` §3 | V20 só lista colunas | `V20__*.sql` também cria o enum `manga_submission_status` | doc desatualizado | doc corrigido |
| D-20 | `docs/DATABASE.md` §1 (desenho) | ChapterPage sem `size_bytes`; só `chapter_id` em SourceChapter; sem FKs `*_by` | `schema.txt`: `chapter_pages.size_bytes`, `source_chapters.replaces_chapter_id`, `uploaded_by`, `created_by`, `reviewed_by` → `users` | doc desatualizado | doc corrigido |
| D-21 | `docs/DATABASE.md` §4 | "`created_at`/`updated_at` em todas as tabelas de entidade" (constituição, padrões técnicos) | `schema.txt`: sem `updated_at` em tags, tag_categories, ratings, volumes, refresh_tokens, password_reset_tokens; sem `created_at` em reading_list, reading_progress | código suspeito | decisão: doc segue o código; issue para as colunas que fazem falta; doc corrigido; issue #179 |
| D-22 | `docs/DATABASE.md` §2 | password_reset_tokens: "UNIQUE(token), INDEX(user_id), INDEX(token)" | `idx_password_reset_tokens_token` duplica o índice de `password_reset_tokens_token_key` (V18) | código suspeito | decisão (b): issue de migration; issue #180 |
| D-23 | `docs/DATABASE.md` §4 | IDs UUID, timestamps, soft delete, nome de migration | repete os padrões técnicos da constituição | regra repetida | doc corrigido |
| D-24 | `docs/DEVELOPMENT.md` Notas, l.136-137 | "sem `RESEND_API_KEY`, `ResendEmailSender` só loga `[EMAIL SKIP]`" | `ResendEmailSender.java:54-57`: skip só com a chave vazia; o `.env.example:21` traz `SUA_API_KEY_DO_RESEND` e o reset dá 500 | doc desatualizado | doc corrigido; código na #169 |
| D-25 | `docs/DEVELOPMENT.md` l.102-104 | "Lê o `.env` da raiz (`DB_NAME`…)" | `scripts/dev-env.sh:31-34`: `set -a` exporta o `.env` inteiro para o backend | doc desatualizado | doc corrigido |
| D-26 | `docs/DEVELOPMENT.md` l.72 | "exige `app.storage.local.path` e `app.storage.local.base-url`" | `LocalStorageConfig.java:19-20`: `base-url` tem default `http://localhost` | doc desatualizado | doc corrigido |
| D-27 | `docs/DEVELOPMENT.md` l.50-60 | lista de opcionais | faltam `RATE_LIMIT_DELETE_ACCOUNT_PER_HOUR`, `APP_PROXY_SECRET`, `APP_INGEST_*`, `APP_SOURCING_*` (`application.yml`) | doc desatualizado | doc corrigido |
| D-28 | `docs/DEVELOPMENT.md` (profiles) | só `local` e `ingest` | `application-dev.yml` (show-sql) sem uso em script, compose, CI ou Dockerfile | código suspeito | decisão: issue para remover o arquivo; issue #182 |
| D-29 | `docs/DEVELOPMENT.md` l.54-57 | `SWAGGER_ENABLED`, `APP_TRUSTED_PROXY_HOPS` definíveis | `.env.example:38,44` traz as duas, mas `docker-compose.yml` não as repassa ao backend | código suspeito | decisão (b): issue para o compose; issue #183 |
| D-30 | `docs/TESTING.md` Pirâmide, l.12-13 | camadas `@DataJpaTest` e `@WebMvcTest` (constituição, princípio V) | `grep -rl '@DataJpaTest\|@WebMvcTest' backend/src/test/java` → 0; web e persistência testadas em 15 `@SpringBootTest` (12 com MockMvc) | código suspeito | decisão: TESTING segue o código; issues #185 (emenda) e #186 (retroativa); doc corrigido |
| D-31 | `docs/TESTING.md` l.11 | domain services `InactivityPolicy`, `QuotaService` em JUnit puro | `QuotaService` está em `work/application/` (`@Service`) e não tem teste próprio | doc desatualizado | doc corrigido |
| D-32 | constituição, princípio V (TESTING aponta) | nome `should[Resultado]_when[Condicao]` | 447 de 777 métodos com `_when`; ex.: `score_six_throwsScoreOutOfRangeException`, `returns401_whenNoToken` | código suspeito | decisão: regra vale para teste novo ou alterado; sem issue |
| D-33 | `docs/TESTING.md` fixtures RAR | não cita o requisito | `.github/workflows/ci.yml:26-28` instala `bsdtar`; sem ele os testes de CBR são pulados (`RarArchiveExtractorTest.java:30`) | doc desatualizado | doc corrigido |
| D-34 | `SECURITY.md` Rate limiting | 4 rotas | `RateLimitFilter.java:43`: também `POST /feedback` (`RATE_LIMIT_FEEDBACK_PER_HOUR`, 3/h) | doc desatualizado | doc corrigido |
| D-35 | `SECURITY.md` hCaptcha | "Em desenvolvimento, sem `HCAPTCHA_SECRET` … é pulada" | `CaptchaService.java:30-39`: só no profile `local`; fora dele falha no startup | doc desatualizado | doc corrigido |
| D-36 | `SECURITY.md` EPUB, l.140 | "`blob:` só em `frame-src`, `style-src` e `font-src`" | `frontend/nginx.conf:13`: também em `img-src` e `worker-src`; `script-src` sem `blob:` | doc desatualizado | doc corrigido |
| D-37 | `SECURITY.md` ciclo (desenho) | refresh invalidado "no logout OU ao ser usado" | `TokenService.java:79`: login novo apaga os anteriores (sessão única); `AccountService.java:156,274`: reset e deleção apagam todos | doc desatualizado | doc corrigido |
| D-38 | `SECURITY.md` RBAC, l.97 | `DELETED` "bloqueado no login" | `AuthenticationService.java:60-69` trata só PENDING/INACTIVE; `DELETED` cai em 401 porque `anonymize()` grava hash `!` | doc desatualizado | doc corrigido |
| D-39 | `SECURITY.md` Job, l.147-148 | backend e Scheduler disparam o Job "com a conta `buruna-backend@`" | `docs/DEPLOYMENT.md:337,347,374`: `<SA_SCHEDULER>` e `<SA_BACKEND>` | doc desatualizado | confirmado (gcloud): Scheduler e backend usam `buruna-backend@`; SECURITY certa, sem mudança |
| D-40 | `SECURITY.md` Arquivos (GCS) | "capa privada: 1h" | toda capa usa 1 h (`WorkResponseMapper.java:19`, `ReadingListService.java:25`) | doc desatualizado | doc corrigido |
| D-41 | `SECURITY.md` 2FA (desenho) | login bloqueia PENDING, INACTIVE e DELETED | `AuthenticationService.authenticate2FA` (l.82-94) não reconfere o status depois do `tempToken` (janela de 5 min) | código suspeito | decisão (b): doc fica; issue; issue #177 |
| D-42 | `SECURITY.md` Arquivos enviados; constituição IV | arquivo enviado é hostil: tipo pelos magic bytes | `FinalizePublicVolumeUseCase.java` e `FinalizeVolumeUseCase.java` só leem MD5 e tamanho do GCS; validação de PDF só no capítulo (`ProcessChapterSourceUseCase.java:153-155`) | código suspeito | decisão (c): doc segue o código (exceção do volume legado); doc corrigido |
| D-43 | `SECURITY.md` (ausente) | não descreve as defesas da borda | `ProxySecretFilter`, `X-Job-Secret` com `MessageDigest.isEqual` (`JobController`), OIDC do Pub/Sub (`PubSubPushAuthenticator`) | doc desatualizado | doc corrigido |
| D-44 | `docs/glossario-dominio.md` §2 InactivityPolicy | "exatamente 75/90 dias → decisão anterior, sem ação" | `InactivityPolicy.java:33-46`: exatamente 90 dias → `WARN` | doc desatualizado | doc corrigido |
| D-45 | `docs/glossario-dominio.md` §2 Role | "`COLLABORATOR` (pode ter coleção privada…)" | `PrivateWorkController.java:93`: `POST /my/works` sem `@PreAuthorize`; `SecurityConfig.java:69` só exige autenticado → `READER` cria coleção privada | código suspeito | decisão (c): doc segue o código; doc corrigido |
| D-46 | `docs/glossario-dominio.md` §2 Role | "`ADMIN` (… gerencia catálogo)" | `WorkController.java:87-109`, `VolumeController`, `ChapterController`: `COLLABORATOR` e `ADMIN`; só tags são de `ADMIN` | doc desatualizado | doc corrigido |
| D-47 | `docs/glossario-dominio.md` §2 Captcha | "hCaptcha na borda de registro/login" | só no registro (`AccountService.java:83`); `LoginRequest` sem captcha | doc desatualizado | doc corrigido |
| D-48 | `docs/glossario-dominio.md` §2 e §4 | "(R5)", "(R2)" | nenhuma regra R2/R5 existe em `docs/` nem na constituição | link quebrado | doc corrigido |
| D-49 | `docs/glossario-dominio.md` §3 Signed URL | "upload/leitura … expira em 30 min" | upload 15 min (`GenerateVolumeUploadUrlUseCase.java:20`); páginas por janela (`WindowedSignedUrls`) | doc desatualizado | doc corrigido |
| D-50 | `docs/glossario-dominio.md` §3 ChapterObjectName e Ingest | `{cbz\|cbr\|pdf}`; "capítulo enviado (CBZ)" | `ChapterObjectName.java:17-18` aceita `epub`; `ChapterSourceFormat`: CBZ, CBR, PDF, EPUB | doc desatualizado | doc corrigido |
| D-51 | `docs/glossario-dominio.md` §3 ChapterStatus | "`UNPUBLISHED`: tirado do ar sem apagar" | nenhum método do `Chapter` nem use case leva a `UNPUBLISHED` (só enum, `V28`, `RegisterChapterUseCase.java:31`) | código suspeito | decisão (c): doc diz "reservado"; doc corrigido |
| D-52 | `docs/glossario-dominio.md` §1 | sourcing: "Import e sync do MangaDex"; contextos sem `feedback` | `SourceName`: `MANGADEX`, `MANGA_DOWNLOADER` (ADR-54); pacote `feedback/` | doc desatualizado | doc corrigido |
| D-53 | `docs/glossario-dominio.md` §7 Conflito de publicação | "Promoção/aprovação falha se já existe título público igual … ou hash" | só `PromoteWorkUseCase.java:45,52` checa; `ReviewSubmissionUseCase.approve` (l.34-39) e `Work.approve()` não | código suspeito | decisão: doc segue o código; o fluxo de submissão vai sair (sem issue); doc corrigido |
| D-54 | constituição III (glossário cita os métodos) | tempo vem de `Clock` injetado, nunca de `now()` solto | `Work.java:261,272,282` (submissão, aprovação, rejeição) e `Tag.softDelete` (`Tag.java:53`) usam `OffsetDateTime.now()` em método de negócio | código suspeito | decisão (b): issue; issue #178 |
| D-55 | `docs/glossario-dominio.md` §5.1 | `TrackedWork` "`ACTIVE` ou `PAUSED`", sem dizer o que pausa | `TrackedWork.java:48`: `FAILURES_BEFORE_PAUSE = 8`; `SourceChapter.MAX_ATTEMPTS = 3` | doc desatualizado | doc corrigido |
| D-56 | `docs/ARCHITECTURE.md` §6.4.2 (desenho) | "GET /works/{id}/groups → grupos do idioma" | `sourcing/web/AdminSourcingController.java:81`: `GET /admin/sourcing/works/{externalId}/availability?language=` devolve `LanguageAvailability` com os grupos | doc desatualizado | doc corrigido |
| D-57 | `docs/ARCHITECTURE.md` §3 `domain/` | domain service "ex.: `QuotaService`, `SlugAllocator`" | os dois estão em `work/application/`; o único domain service em `*/domain` é `identity/domain/InactivityPolicy` | doc desatualizado | doc corrigido |
| D-58 | `docs/ARCHITECTURE.md` §6.6 | "Usuários `ACTIVE` são processados em páginas de 50 via `Pageable`" | `UserRepository.java:42` `findEligibleForInactivity` devolve `List` já filtrada pelo limiar de aviso; `RunInactivityUseCase.java:73` percorre a lista | doc desatualizado | doc corrigido |
| D-59 | `docs/ARCHITECTURE.md` §6.6 | "chamado diariamente pelo Cloud Scheduler (ADR-42)" | ADR-42 é o reset de senha pelo Pub/Sub; o agendamento é a ADR-03 (§7) | doc desatualizado | doc corrigido |
| D-60 | `docs/ARCHITECTURE.md` §6.7 passo 3 | "e-mail e username viram `removido-<id>`" | `User.java:151-153`: e-mail `removido-<id>@buruna.invalid` | doc desatualizado | doc corrigido |
| D-61 | `docs/ARCHITECTURE.md` §1 e §6.4.2 | Job "baixa os capítulos importados do MangaDex"; sync "lista todas as obras ativas" | o Job também baixa do manga-downloader (`MangaDownloaderChapterSource`); `SourcingRunner.java:98-104`: o sync só lista as obras do MangaDex (ADR-54) | doc desatualizado | doc corrigido |
| D-62 | `docs/ARCHITECTURE.md` §3 Exceções | "a tradução para resposta HTTP acontece só no `GlobalExceptionHandler`" | `work/web/WorkController.java:63-65` lança `ResponseStatusException(BAD_REQUEST)` para campo de ordenação inválido | código suspeito | decisão (b): doc fica; issue; issue #181 |
| D-63 | `docs/ARCHITECTURE.md` §5 | `types/`: "um arquivo por contexto" | `frontend/src/types/`: também `chapter.ts` e `common.ts`, sem `feedback.ts`; `api/volumeUpload.ts` fora da lista | doc desatualizado | doc corrigido |
| D-64 | `docs/ARCHITECTURE.md` §7 ADR-14 | "`client_max_body_size 600M` e `proxy_request_buffering off`" (Vigente) | `frontend/nginx.conf:5`: `512M`; sem `proxy_request_buffering` | doc desatualizado | doc corrigido |
| D-65 | `docs/ARCHITECTURE.md` §2 `shared/` | "config de segurança" | `shared/security` tem `RateLimitFilter`, `ProxySecretFilter`, `ClientIpResolver`, `PubSubPushAuthenticator`; `shared/messaging` não citado | doc desatualizado | doc corrigido |
| D-66 | `docs/DEPLOYMENT.md` §7, l.361 e 370 | Job com `SPRING_PROFILES_ACTIVE=ingest` | `gcloud run jobs describe buruna-ingest` → `prod,ingest`; backend `prod` (profile sem arquivo nem `@Profile`, inerte) | doc desatualizado | doc corrigido |
| D-67 | `README.md` Quickstart | `./mvnw spring-boot:run` sem variáveis; `cd frontend` a partir de `backend/` | `application.yml:3` (`DB_URL` sem default) e as 8 obrigatórias da DEVELOPMENT; o bloco não sobe o backend; `scripts/dev-env.sh up` faz tudo | doc desatualizado | doc corrigido |
| D-68 | `README.md` descrição e destaques | "obras importadas e acompanhadas do MangaDex" | import de sites pelo manga-downloader com metadados do AniList (ADR-54, `MangaDownloaderClient`) | doc desatualizado | doc corrigido |
| D-69 | `CONTRIBUTING.md` Fluxo de PR | CI "roda `./mvnw test` em todo PR" | `.github/workflows/ci.yml:3-7,36,38-57`: PR e push para `dev`/`main`, `./mvnw -B clean test` e o build do frontend | doc desatualizado | doc corrigido |
| D-70 | `CONTRIBUTING.md` checklist | `plan.md` no *Constitution Check* "(o CI confere)" | `scripts/check-spec.sh:48-54` só confere pasta em `specs/` e `validation.md`; o *Constitution Check* é da revisão (constituição, regra 9) | doc desatualizado | doc corrigido |
| D-71 | `.github/ISSUE_TEMPLATE/bug_report.md` l.20 | contextos `identity/manga/reading/engagement/admin` | não existe `manga`; faltam `work` e `sourcing` (`ls backend/src/main/java/com/buruna`) | doc desatualizado | doc corrigido |

## Diagramas

| Doc e seção | Tipo | Substitui | Conferido |
|---|---|---|---|
| `docs/DATABASE.md` §1 | `erDiagram` | desenho de entidades em texto | gerado do `\d+` das 19 tabelas; FR-012 conferido (anotações do desenho viraram a lista abaixo do diagrama) |
| `docs/ARCHITECTURE.md` §3 | `flowchart` | desenho das camadas | as portas passam a sair da `application` (quem usa `StorageClient` e `EmailSender`), e a exceção da `web` aparece pontilhada |
| `docs/ARCHITECTURE.md` §6.1 | `sequenceDiagram` | desenho do cadastro | acrescenta o e-mail já cadastrado (201 igual, aviso ao dono) |
| `docs/ARCHITECTURE.md` §6.3 | `sequenceDiagram` | desenho da leitura de obra | a assinatura V4 é local, sem chamada ao GCS; renovação no 403 em `opt` |
| `docs/ARCHITECTURE.md` §6.3.1 | `sequenceDiagram` | desenho da leitura de capítulo | igual ao desenho |
| `docs/ARCHITECTURE.md` §6.4 | `sequenceDiagram` | novo | `FinalizePublicVolumeUseCase`: parse, metadados, hash, move, grava; 201 |
| `docs/ARCHITECTURE.md` §6.4.1 | `sequenceDiagram` | desenho do upload de capítulo | `jobs.run` antes da resposta (no `afterCommit`); nota do profile `local` |
| `docs/ARCHITECTURE.md` §6.4.2 | `sequenceDiagram` | desenho da importação | D-56 corrigida (`/availability`) |
| `docs/ARCHITECTURE.md` §6.5 | `sequenceDiagram` | novo | promoção direta e submissão; rotas de `/admin/submissions` |
| `docs/ARCHITECTURE.md` §6.6 | `sequenceDiagram` | novo | avisos num lote só; desativação apaga coleção e arquivos |
| `docs/ARCHITECTURE.md` §6.6.1 | `sequenceDiagram` | novo | `dryRun` e trava |
| `docs/ARCHITECTURE.md` §6.7 | `sequenceDiagram` | novo | 403 na falha, 204 no sucesso |
| `docs/DEPLOYMENT.md` §1 | `flowchart` | desenho da visão geral (74 linhas) | D-01 a D-08 corrigidas; Job, os três Schedulers, Artifact Registry e as fontes externas entram; regiões, caminhos, prazos, horários e segredos vão para a lista abaixo do diagrama (FR-012); fatos de produção conferidos com `gcloud` |
| `SECURITY.md` ciclo do JWT | `sequenceDiagram` | árvore de atributos em texto | login com e sem 2FA, refresh e logout no diagrama; atributos dos tokens na lista abaixo (FR-012); D-37 corrigida; a âncora usada pela ARCHITECTURE §6.2 continua válida |

## Decisões do mantenedor

Formulários de 2026-11-30, quatro rodadas.

- D-45: (c). Qualquer usuário autenticado pode ter coleção privada; o glossário passa a dizer isso.
- D-42: (c). O volume é legado (#127); a SECURITY documenta que o PDF do volume não é validado pelos magic bytes.
- D-53: o glossário passa a dizer que só a promoção checa conflito. O mantenedor vai remover o fluxo de submissão e aprovação e deixar a publicação com ADMIN e COLLABORATOR; sem issue agora.
- D-41: (b). Issue para o `authenticate2FA` reconferir o status do usuário.
- D-54: (b). Issue para os métodos de negócio de `Work` e `Tag` receberem o instante de um `Clock`. Os `@PrePersist`/`@PreUpdate` ficam fora.
- D-32: a regra de nome vale para teste novo ou alterado; os antigos ficam.
- D-21: avaliado pelos métodos de cada entidade. Issue de migration: `updated_at` em `tags` (`rename`, `softDelete`) e `ratings` (`updateScore`); `created_at` em `reading_list` e `reading_progress`. `tag_categories`, `volumes`, `refresh_tokens` e `password_reset_tokens` não mudam depois de criados e ficam como estão. A DATABASE §4 descreve o que existe.
- D-51: (c). `UNPUBLISHED` fica documentado como reservado, sem transição.
- D-62: (b). Issue para trocar o `ResponseStatusException` do `WorkController` por exceção tratada no handler.
- D-22: (b). Issue de migration para remover `idx_password_reset_tokens_token`.
- D-28: issue para remover o `application-dev.yml`. Conferido que a produção usa os profiles `prod` (backend) e `prod,ingest` (Job), sem relação com `dev`.
- D-29: (b). Issue para o `docker-compose.yml` repassar `APP_TRUSTED_PROXY_HOPS`, `SWAGGER_ENABLED` e `APP_AUTH_COOKIE_SECURE`. Em produção o Cloud Run já define o que precisa.
- D-74 (T054): issue para tirar o `container_name` fixo do `docker-compose.yml`; até lá a DEVELOPMENT avisa da limitação.
- T054: o teste do zero reaproveitou o Postgres parado do checkout principal (decisão do mantenedor), com a conta de teste criada e apagada no fim e o container desligado de novo.
- D-30: a TESTING descreve a pirâmide real. Issue de emenda do princípio V com a regra por resultado (endpoint com `@PreAuthorize` prova o 403 do papel abaixo do mínimo; `@Query` com condição não trivial testa as bordas; ferramenta livre). Issue retroativa com os endpoints e queries descobertos.

## Fatos de produção conferidos

Com `gcloud` só de leitura, liberado pelo mantenedor em 2026-11-30 (só nomes de variáveis, nunca valores):

- Backend `buruna-backend`: conta `buruna-backend@`, profile `prod`, 20 variáveis (6 por Secret Manager), volume da chave do GCS.
- Job `buruna-ingest`: imagem `buruna-ingest`, 1 CPU e 4 GiB, timeout 86400 s, 1 retry, Direct VPC egress (`private-ranges-only`), profile `prod,ingest`, mesma conta; só `buruna-backend@` tem `run.jobsExecutorWithOverrides`.
- Scheduler: `buruna-inactivity` `0 2 * * *`, `buruna-storage-orphans` `0 3 * * 0`, `buruna-sourcing-sync` `0 */3 * * *` (chama a API do Job com a conta `buruna-backend@`).
- Bucket `buruna-files-catanio` em `southamerica-east1`, acesso público bloqueado, CORS só com as duas origens de produção, lifecycle apaga `pending/` com 1 dia.
- Pub/Sub `password-reset-push`: push para `/api/internal/pubsub/password-reset`, ack 30 s, retenção 1 h.
- Frontend: só `BACKEND_PROXY_SECRET`. VM `buruna-db` e2-micro em `us-east1-b`.

## Amostras de afirmações (SC-002)

- T056 (semente 20261130): 19 de 20; a que falhou virou a D-73, corrigida.
- T062 (semente 20261201), conferida por subagente que não participou das correções: 20 de 20. Observação de texto: regra repetida na ARCHITECTURE §3, registrada como D-75 e corrigida.
