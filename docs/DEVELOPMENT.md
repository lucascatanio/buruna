# Desenvolvimento local

> Esta seção é a fonte única de verdade sobre setup local — validada empiricamente.
> Não invente comandos ou valores novos sem antes verificar contra o código
> (`application.yml`, `application-local.yml`, `docker-compose.yml`).

## Pré-requisitos

- Java 21, Docker (Docker Compose), Node 22+.
- `bsdtar` (pacote `libarchive-tools` no Debian/Ubuntu, `libarchive` no Arch) só para enviar
  capítulo em **CBR** localmente; CBZ e PDF não precisam. Na imagem Docker ele já vem.
- `manga-downloader` (binário da [release](https://github.com/elboletaire/manga-downloader/releases),
  no `PATH` ou em `APP_SOURCING_MANGA_DOWNLOADER_BINARY`) só para importar de sites (ADR-54).
  Sem ele, o resto sobe normalmente, e a listagem e o import de site respondem que não deu para
  rodar o manga-downloader. Use a v25.0.0 ou mais nova: é a primeira com o subcomando `list`.

O backend exige **Java 21** (`<java.version>21</java.version>` no `pom.xml`), e não há
toolchain configurado: o Maven usa o `java` que estiver no `PATH`. Se o seu for outro,
o build falha com `error: release version 21 not supported` e é preciso apontar o
`JAVA_HOME` explicitamente:

```
JAVA_HOME=/usr/lib/jvm/java-21-openjdk ./mvnw clean test
```

(o caminho varia por distribuição — confira com `ls /usr/lib/jvm/`.)

## Criar o `.env`

Na raiz, a partir do exemplo:

```
cp .env.example .env
```

Os valores de banco do exemplo servem para o dev local. Deixe a `RESEND_API_KEY` vazia: com
o valor de exemplo, o envio de e-mail falha (ver as notas no fim desta página). O
`docker compose` e o `scripts/dev-env.sh` leem esse arquivo.

## Subir o Postgres

```
docker compose up -d postgres
```
Exposto em `localhost:5433`, ou na porta da variável `DB_PORT` (mapeada do `5432` do
container — ver `docker-compose.yml`).
As credenciais/nome do banco vêm do `.env` na raiz (`DB_NAME`/`DB_USER`/`DB_PASSWORD`,
lidos pelo `docker compose` automaticamente).

Cada worktree tem os próprios containers e volumes, porque o Compose os nomeia pelo projeto
(por padrão, o nome da pasta). Para um segundo worktree subir o Postgres junto com o primeiro,
defina outra porta no `.env` dele (ou no ambiente):

```
DB_PORT=5434
```

Só a porta do Postgres é configurável. O backend (8080), o Vite (5173) e o nginx (80) têm
porta fixa, então só um worktree roda cada um deles por vez. Com o backend de um worktree no
ar, o `scripts/dev-env.sh up` de outro o reaproveita, e ele usa o banco do primeiro.

## Rodar o backend local

Variáveis **obrigatórias** (sem default em `application.yml`) — só estas 8:
`DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `GCS_BUCKET_NAME`,
`GCS_CREDENTIALS_PATH`, `ADMIN_EMAIL`, `APP_JOBS_SECRET`.

- `GCS_BUCKET_NAME`/`GCS_CREDENTIALS_PATH` **não são usados** no profile `local`
  (`GcsConfig` é `@Profile("!local")`, o bean real de GCS não sobe) — mas precisam de
  **qualquer valor** (ex.: `dummy`) porque `AppProperties` (`@ConfigurationProperties`)
  faz bind **eager** de todo `app.*`, inclusive o que não é usado no profile ativo.
- `APP_JOBS_SECRET` não tem mais default (`dev-secret-change-me` foi removido):
  sem ele o `/admin/jobs/inactivity` seria disparável por qualquer um em
  produção. Local, qualquer valor serve (ex.: `dev-secret`).
- Demais variáveis de `application.yml` têm default e são **opcionais** para rodar
  local: `JWT_EXPIRATION`, `REFRESH_TOKEN_EXPIRATION`, `MAX_FILE_SIZE_MB`,
  `RATE_LIMIT_REGISTER_PER_HOUR`/`LOGIN_PER_HOUR`/`FEEDBACK_PER_HOUR`/`FORGOT_PASSWORD_PER_HOUR`,
  `RESEND_API_KEY`, `APP_FRONTEND_URL`, `APP_CORS_ALLOWED_ORIGIN`,
  `APP_MAIL_FROM`, `SWAGGER_ENABLED` (default `false` — defina `true` local para ver o
  Swagger UI), `APP_TRUSTED_PROXY_HOPS` (default `1` — quantos
  proxies confiáveis da própria infra precedem o IP do cliente no
  `X-Forwarded-For`, ver [DEPLOYMENT.md](DEPLOYMENT.md)), `APP_AUTH_COOKIE_SECURE`
  (default `true` — atributo `Secure` do cookie httpOnly de refresh token;
  `application-local.yml` já sobrescreve para `false`, então não precisa mexer nela
  rodando local, mesmo fora do Docker), `PORT`, `RATE_LIMIT_DELETE_ACCOUNT_PER_HOUR`,
  `APP_PROXY_SECRET` (vazio desliga a checagem do `X-Proxy-Secret`, com um WARN no log) e
  os limites do ingest e do manga-downloader (`APP_INGEST_*`, `APP_SOURCING_*`, ver
  [DEPLOYMENT.md §7](DEPLOYMENT.md#7-pré-requisitos-de-infraestrutura)).
- `HCAPTCHA_SECRET` tem default vazio, mas o bypass só é aceito com o profile `local`
  ativo (`CaptchaService` falha no startup fora dele). Local, deixe vazio
  para captcha desligado.
- `APP_PUBSUB_PASSWORD_RESET_TOPIC`, `APP_PUBSUB_PUSH_AUDIENCE` e
  `APP_PUBSUB_PUSH_SERVICE_ACCOUNT` também têm default vazio e, pelo mesmo motivo do
  hCaptcha, só têm o bypass aceito com o profile `local` ativo: local não tem Pub/Sub, e
  `POST /auth/password/forgot` processa o pedido na própria requisição
  (`InlinePasswordResetRequests`, `@Profile("local")`) em vez de publicar — ver
  [ADR-42](ARCHITECTURE.md#adr-42).

O profile `local` ativa `LocalStorageClient` (`LocalStorageConfig`, `@Profile("local")`),
que usa `app.storage.local.path` e `app.storage.local.base-url`. Os defaults em
`application-local.yml` valem para o `docker-compose`, não para o host:

- `path` (`/app/storage`) é o caminho **dentro do container** e não existe no host;
- `base-url` (`http://localhost`) é a porta 80 do nginx do compose. O backend monta com
  ela as URLs de upload e de leitura dos volumes (`<base-url>/api/local-storage/...`);
  fora do Docker ninguém escuta na 80, e upload e leitor falham. Aponte para o Vite
  (`http://localhost:5173`), que já faz proxy de `/api` para o backend.

Rodando fora do Docker, sobrescreva os dois via argumento:

```
DB_URL=jdbc:postgresql://localhost:<DB_PORT do .env, ou 5433>/<DB_NAME do .env> \
DB_USER=<DB_USER do .env> \
DB_PASSWORD=<DB_PASSWORD do .env> \
JWT_SECRET=<qualquer-string-para-dev> \
ADMIN_EMAIL=<email-do-admin-seed> \
GCS_BUCKET_NAME=dummy \
GCS_CREDENTIALS_PATH=dummy \
APP_JOBS_SECRET=<qualquer-string-para-dev> \
./mvnw spring-boot:run \
  -Dspring-boot.run.profiles=local \
  "-Dspring-boot.run.arguments=--app.storage.local.path=/tmp/buruna-storage --app.storage.local.base-url=http://localhost:5173"
```

## Subir tudo de uma vez

`scripts/dev-env.sh up` faz os três passos desta página (Postgres do docker compose, backend
no profile `local` com o storage em `.dev-env/storage` e o `base-url` do Vite, e o Vite) e
espera cada um responder. O que já estiver rodando nas portas 5433 (ou `DB_PORT`), 8080 e 5173 é
reaproveitado. Exporta o `.env` da raiz inteiro para o backend (`DB_NAME`, `DB_USER` e
`DB_PASSWORD` são obrigatórios; sem `JWT_SECRET`, `ADMIN_EMAIL` ou `APP_JOBS_SECRET`, usa um
valor só de desenvolvimento) e força o hCaptcha desligado no backend e no Vite. Qualquer
outra variável do `.env`, como a `RESEND_API_KEY`, chega ao backend como está.

- `scripts/dev-env.sh admin [email senha]`: cadastra a conta e a promove a ADMIN ativa pelo
  banco (não existe seed de ADMIN). Sem argumentos, gera e-mail e senha na primeira vez e
  os guarda em `.dev-env/admin.env` (fora do git), que as próximas chamadas reaproveitam.
- `scripts/dev-env.sh status` e `scripts/dev-env.sh down` (derruba só o que o `up` subiu).

Logs em `.dev-env/backend.log` e `.dev-env/frontend.log`. É o que o `/validar-quickstart`
usa para testar uma feature no navegador.

## Rodar o frontend local

```
npm install && npm run dev
```
(dentro de `frontend/`). O `vite.config.ts` já tem proxy `/api` → `http://localhost:8080`
— nenhuma variável de ambiente extra é necessária para falar com o backend local.

O `postinstall` copia o worker e os cmaps do pdf.js para `public/`. Num worktree em que o
`npm install` não rodou, o leitor de PDF fica em branco com "Setting up fake worker": rode
`npm install` (ou copie `node_modules/pdfjs-dist/build/pdf.worker.min.mjs` para `public/`).

## Rodar os testes

- Backend: `./mvnw clean test` (dentro de `backend/`; sobe Testcontainers/Postgres —
  Docker precisa estar rodando).
- Frontend: `npm run build` (typecheck + build via `tsc -b && vite build`).

Convenções de teste (pirâmide, AAA, nomenclatura): [TESTING.md](TESTING.md).

## Notas de dev local

- E-mail sai dentro da própria requisição (`EmailService`, sem `@Async` — ver ADR-03). Com a
  `RESEND_API_KEY` vazia, `ResendEmailSender` só loga `[EMAIL SKIP]` e retorna, sem bloquear
  o fluxo (registro, aprovação, reset de senha). O `.env.example` traz um valor de exemplo
  (`SUA_API_KEY_DO_RESEND`): com ele, o envio chama a API do Resend, recebe 401 e o reset de
  senha responde 500 (issue #169). No `.env` local, deixe a variável vazia.
- Upload de volume depende de storage: `GcsStorageClient` em prod, `LocalStorageClient`
  em `local` (arquivos servidos via `/local-storage/**`, `permitAll` só em dev). O fluxo
  de upload em 2 fases (URL de upload → PUT → finalize) e a leitura do volume no leitor
  foram verificados localmente fora do Docker com o `base-url` acima.
- **Sem Cloud Run Job no local.** O que em produção roda no Job `buruna-ingest` (ADR-48) roda
  na própria requisição, depois do commit (`InlineChapterIngestTrigger`,
  `InlineSourcingTrigger`): enviar um capítulo devolve a resposta já com as páginas extraídas,
  e importar do MangaDex só responde depois de baixar os capítulos. Obra longa segura a
  requisição por minutos; para testar, prefira um oneshot.
- **O import fala com o MangaDex de verdade** no local (não há fonte simulada fora dos testes).
  Respeite o limite deles: importe pouco, e não rode imports em laço. O report de imagens ao
  MangaDex@Home pode falhar (o endpoint às vezes fica fora); isso só gera um aviso no log.
- **Rodar o Job como em produção**, para depurar o modo `ingest`: suba o jar com
  `-Dspring-boot.run.profiles=local,ingest` e o argumento do modo, por exemplo
  `--sourcing.run=true` (rodada), `--sourcing.sync=true` (sync) ou
  `--ingest.chapter-id=<id>` (capítulo enviado). O processo faz o trabalho e encerra. O
  profile `ingest` não roda o Flyway, então o banco já tem que estar migrado: suba o backend
  normal uma vez antes.
