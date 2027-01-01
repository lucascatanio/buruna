# Deploy (GCP)

> Infraestrutura de produção. Para arquitetura de código, veja [ARCHITECTURE.md](ARCHITECTURE.md);
> para rodar localmente, [DEVELOPMENT.md](DEVELOPMENT.md).

## 1. Visão geral

```mermaid
flowchart TB
    browser["Navegador<br/>SPA React"]
    gh["GitHub Actions<br/>push na main"]
    subgraph gcp["GCP"]
        subgraph run["Cloud Run, us-east1"]
            fe["buruna-frontend<br/>nginx: estático e proxy de /api/"]
            be["buruna-backend<br/>Spring Boot, profile prod"]
            job["Job buruna-ingest<br/>profiles prod,ingest"]
        end
        vm[("VM buruna-db, e2-micro<br/>PostgreSQL 16 em Docker")]
        gcs[("GCS buruna-files-catanio<br/>southamerica-east1, privado")]
        sched["Cloud Scheduler"]
        pubsub["Pub/Sub<br/>password-reset-requests"]
        secrets["Secret Manager"]
        registry["Artifact Registry"]
    end
    fontes["MangaDex, sites do manga-downloader, AniList"]
    resend["Resend"]
    hcaptcha["hCaptcha"]

    browser -->|"HTTPS, buruna.com.br"| fe
    fe -->|"/api/* com X-Proxy-Secret"| be
    browser -->|"URL assinada: GET leitura, PUT upload"| gcs
    be -->|"Direct VPC egress"| vm
    job -->|"Direct VPC egress"| vm
    be -->|"assina URLs, move e apaga objetos"| gcs
    job -->|"lê o arquivo enviado, grava as páginas"| gcs
    be -->|"jobs.run depois do commit"| job
    sched -->|"inactivity e storage-orphans, com X-Job-Secret"| be
    sched -->|"sourcing-sync, a cada 3 h"| job
    be -->|publica| pubsub
    pubsub -->|"push com OIDC"| be
    be -->|"busca e metadados"| fontes
    job -->|"download de capítulos"| fontes
    be -->|e-mails| resend
    job -->|"e-mail diário aos ADMs"| resend
    be -->|"valida o cadastro"| hcaptcha
    secrets -.->|"segredos ligados ao serviço e ao Job"| be
    secrets -.-> job
    gh -->|"build e push das imagens"| registry
    gh -->|"deploy do backend, update do Job, deploy do frontend"| run
```

O que o diagrama não detalha:

- **Backend:** monolito modular com os contextos `identity`, `work`, `reading`,
  `engagement`, `sourcing` e `admin`, mais `feedback` e `shared`
  ([ARCHITECTURE.md](ARCHITECTURE.md)). Filtros, na ordem: `ProxySecretFilter` →
  `RateLimitFilter` → `JwtFilter`. O nginx repassa qualquer método em `/api/`.
- **Job `buruna-ingest`:** imagem própria (alvo `ingest` do Dockerfile, com o Chromium do
  manga-downloader), 1 CPU e 4 GiB, até 24 h por execução, 1 nova tentativa, mesma rede e
  mesma conta do backend.
- **Caminhos no bucket:** `volumes/{workId}/{uuid}.pdf`, `chapters/{chapterId}/...` (páginas),
  `chapter-sources/...` (arquivo enviado até a extração), `covers/{uuid}.{ext}` e
  `pending/volumes/` e `pending/chapters/` (uploads ainda sem finalize, apagados em 1 dia).
- **URLs assinadas:** PDF de volume 30 min, capa 1 h, páginas de capítulo por janela de 1 h,
  upload 15 min (§3).
- **Cloud Scheduler:** `buruna-inactivity` (`0 2 * * *` UTC, `POST /api/admin/jobs/inactivity`),
  `buruna-storage-orphans` (`0 3 * * 0` UTC, `POST /api/admin/jobs/storage-orphans`) e
  `buruna-sourcing-sync` (`0 */3 * * *`, chama a API do Cloud Run Jobs com a conta
  `buruna-backend@`).
- **Pub/Sub:** subscription push `password-reset-push`, autenticada por OIDC com
  `pubsub-push-invoker@buruna.iam.gserviceaccount.com`, para
  `/api/internal/pubsub/password-reset` (`ProcessPasswordResetRequestUseCase`, ADR-42); ack
  de 30 s e retenção de 1 h.
- **Deploy:** o GitHub Actions entra por Workload Identity Federation, builda o backend (alvo
  `service`), o `buruna-ingest` (alvo `ingest`) e o frontend (com o build-arg
  `VITE_HCAPTCHA_SITE_KEY`), manda as imagens para o Artifact Registry (us-east1), faz o
  `gcloud run deploy` do backend, o `gcloud run jobs update` do Job e, por último, o deploy
  do frontend. Cada push publica só o que mudou (ver "O que cada push publica", abaixo).
- **Segredos:** `DB_PASSWORD`, `JWT_SECRET`, `APP_JOBS_SECRET`, `HCAPTCHA_SECRET`,
  `RESEND_API_KEY` e `APP_PROXY_SECRET` vêm do Secret Manager, e a chave do GCS é montada
  como arquivo em `/secrets/gcs-sa-key.json`. Eles são ligados ao serviço e ao Job uma vez
  (§7); o deploy só troca a imagem e preserva o que já está ligado. As demais variáveis são
  valores comuns do serviço.

### O que cada push publica

O `deploy.yml` compara o push com o commit anterior da `main` (`scripts/changed-parts.sh`):

| Mudou | Publica |
|---|---|
| `backend/` | serviço do backend e imagem do Job de ingest |
| `frontend/` | frontend |
| `ops/db-backup/` | imagem do Job de backup |
| `deploy.yml` ou `changed-parts.sh` | tudo |
| o resto (docs, `specs/`) | nada |

O frontend sobe depois do backend. Se o deploy do backend falhar, o frontend não sobe; o backup
não depende de nenhum dos dois. Se a detecção falhar, publica tudo.

**Deploy completo:** serve também para pegar atualização da imagem base sem mudança de código.
Na aba Actions, rode "Deploy to Cloud Run" escolhendo a branch `main`, ou:

```bash
gh workflow run deploy.yml --ref main
```

A branch padrão do repositório é a `dev`: sem escolher a `main`, os jobs de deploy são pulados e
nada é publicado.

**Deploy que falhou:** o push seguinte não publica o que ficou para trás se não mexer na mesma
parte. Rode de novo os jobs que falharam (`gh run rerun <id> --failed`). Se já houve outro
deploy depois, use o deploy completo, porque rodar de novo publica o código antigo.

## 2. Resumo dos serviços

| Serviço             | Produto GCP                          | Região             | Observação                          |
|---------------------|---------------------------------------|--------------------|-------------------------------------|
| Backend API         | Cloud Run                            | us-east1           | Stateless, 1 instância fixa (escalonamento manual), sem cold start |
| Frontend SPA        | Cloud Run                            | us-east1           | nginx + build estático React        |
| Banco de dados      | GCE e2-micro + Docker (PostgreSQL 16)| us-east1-b         | Free tier permanente                |
| Arquivos PDF/capas  | GCS `buruna-files-catanio`           | southamerica-east1 | Latência baixa para usuários BR     |
| Jobs agendados      | Cloud Scheduler                      | us-east1           | `buruna-inactivity` (diário, ADR-03), `buruna-storage-orphans` (semanal), `buruna-sourcing-sync` (a cada 3 h, ADR-49) e `buruna-db-backup` (diário) |
| Backup do banco     | Cloud Run Job `buruna-db-backup` + Cloudflare R2 `buruna-backups` | us-east1 / R2 | `pg_dump` diário cifrado com age; 14 dias em `daily/`, 90 dias em `monthly/`, travados contra exclusão pelo mesmo prazo (#202, §7) |
| Ingest de capítulos | Cloud Run Job `buruna-ingest`        | us-east1           | Imagem `buruna-ingest` (alvo `ingest` do Dockerfile: o backend mais o Chromium do manga-downloader), profiles `prod,ingest`; extrai as páginas dos capítulos enviados e baixa os importados (ADR-48, ADR-54) |
| Mensageria          | Pub/Sub                              | global             | Tópico `password-reset-requests` + push subscription `password-reset-push` (ADR-42) |
| Imagens Docker      | Artifact Registry                    | us-east1           | Pipeline de CI/deploy               |
| Secrets             | Secret Manager                       | us-east1           | Injetados no Cloud Run              |
| CI/CD               | GitHub Actions                       | —                  | Deploy automático no push para main, só do que mudou |
| E-mail              | Resend API                           | —                  | Domínio @buruna.com.br, DKIM/SPF/DMARC |
| Monitoramento       | UptimeRobot                          | —                  | Alerta de downtime por e-mail       |
| Domínio             | buruna.com.br (registro.br)          | —                  | TLS automático via Cloud Run        |
| Documentação API    | SpringDoc OpenAPI 3.1                 | —                  | Swagger UI em /api/swagger-ui.html  |

**Backend com instância fixa** ([ADR-22](ARCHITECTURE.md#adr-22)): o serviço `buruna-backend`
fica em escalonamento manual com 1 instância desde 2026-09-24, para a primeira requisição depois de um período
ocioso não esperar a subida do Spring. É custo fixo: a instância fica ligada o tempo todo,
mesmo sem tráfego. Nesse modo, o `maxScale` e o `minScale` da revisão não valem, e o
`gcloud run deploy` do `deploy.yml` preserva o modo. Com uma instância só, o rate limit em
memória (ADR-10) e o cache do `WindowedSignedUrls` (§3) valem para todo o tráfego. O frontend
continua escalando a zero. Para conferir: `gcloud run services describe buruna-backend
--region us-east1 --format='value(metadata.annotations)'` mostra `scalingMode=manual` e
`manualInstanceCount=1`.

**Memória do backend** (#217): a instância tem 512 MiB, e o `ENTRYPOINT` do alvo `service` no
`backend/Dockerfile` limita a memória nativa da JVM: `-XX:ReservedCodeCacheSize=96m` e
`-XX:MaxMetaspaceSize=160m`. O heap fica no padrão, 25% do contêiner (128 MB). Se o Metaspace
encher, o log mostra `OutOfMemoryError: Metaspace`. Se o code cache encher, a JVM descarta o
código menos usado ou avisa `CodeCache is full`. Nos dois casos, aumente o teto e confira se a
soma ainda cabe nos 512 MiB. O Job `buruna-ingest` não usa esses tetos.

Decisões e tradeoffs por trás de cada escolha de infra: Cloud Run separado por serviço
([ADR-22](ARCHITECTURE.md#adr-22)), PostgreSQL em GCE
([ADR-23](ARCHITECTURE.md#adr-23)), bucket em
southamerica-east1 x Cloud Run em us-east1 ([ADR-26](ARCHITECTURE.md#adr-26)),
UptimeRobot ([ADR-08](ARCHITECTURE.md#adr-08)), nginx como reverse
proxy ([ADR-04](ARCHITECTURE.md#adr-04)), `@Async`/`@Scheduled` internos
e a migração do job de inatividade para o Cloud Scheduler
([ADR-03](ARCHITECTURE.md#adr-03)), forgot password via Pub/Sub push
([ADR-42](ARCHITECTURE.md#adr-42)).

## 3. URLs assinadas do GCS (V4)

| Tipo                                   | Método HTTP | Expiração                    | Quem usa                         |
|----------------------------------------|-------------|------------------------------|-----------------------------------|
| Leitura de PDF de volume               | GET         | 30 min                       | Leitor no browser                 |
| Páginas e arquivo de capítulo          | GET         | janela de 1 h (vale 1 a 2 h) | Leitor no browser                 |
| Capa (pública ou privada)              | GET         | 1 hora                       | Listagens, detalhe, coleção       |
| Upload de volume ou de capítulo        | PUT         | 15 min                       | Frontend (PUT direto ao GCS)      |

As páginas de capítulo usam uma janela fixa (`WindowedSignedUrls`, ADR-07): quem reabre um
capítulo na mesma janela recebe a mesma URL, e o navegador usa o cache. A URL vale até o fim
da janela seguinte. O cache de URLs é por instância do Cloud Run.

- URLs geradas pelo backend com credenciais de service account; o browser acessa o GCS
  diretamente, sem passar pelo backend.
- Após expiração, o GCS retorna `403 Forbidden`.
- O header `Authorization` **não** deve ser enviado ao GCS — quebraria a assinatura.
- O PUT de upload assina `Content-Type` e `x-goog-content-length-range: 0,<limite>`: o
  frontend precisa mandar os dois headers com os mesmos valores, ou o GCS recusa.
- Decisão e tradeoffs: [ADR-07](ARCHITECTURE.md#adr-07) (bucket privado +
  URLs assinadas em vez de bucket público).

## 4. CORS

**Backend** (Spring Security, `SecurityConfig`):

| Origem permitida                                                | Métodos                                |
|------------------------------------------------------------------|-----------------------------------------|
| `http://localhost:5173` / `http://localhost:3000` (dev)          | GET, POST, PUT, PATCH, DELETE, OPTIONS |
| Valor de `APP_CORS_ALLOWED_ORIGIN` (produção: URL do Cloud Run)  | GET, POST, PUT, PATCH, DELETE, OPTIONS |

`allowCredentials: true` — necessário para o navegador mandar o cookie httpOnly do refresh token (`buruna_refresh`).

**GCS Bucket** (`gcs-cors.json`):

| Origem permitida                                          | Métodos        | Max-Age |
|-------------------------------------------------------------|-----------------|---------|
| `https://buruna.com.br`                                    | GET, PUT, HEAD | 3600s   |
| `https://buruna-frontend-922749062176.us-east1.run.app`    | GET, PUT, HEAD | 3600s   |

O `gcs-cors-dev.json`, do bucket de dev, libera `http://localhost` e
`http://192.168.100.192` para teste local.

PUT necessário para upload direto; GET/HEAD para leitura de PDF pelo browser.
`responseHeader` inclui `Range`/`Content-Range` (leitura parcial do PDF) e `x-goog-content-length-range`, que a Signed URL de upload
assina para limitar o tamanho do PUT ([ADR-40](ARCHITECTURE.md#adr-40)).

**GCS Bucket — lifecycle** (`gcs-lifecycle.json`): apaga objetos em `pending/` com
mais de 1 dia — uploads que nunca chegaram ao finalize ([ADR-40](ARCHITECTURE.md#adr-40)).
O GCS aplica a regra de forma assíncrona, então a remoção pode levar até mais um dia.

Aplicar ou atualizar as duas configurações (o bucket de dev usa `gcs-cors-dev.json`):

```bash
# o --lifecycle-file SUBSTITUI as regras existentes — confira antes se já há alguma
gcloud storage buckets describe gs://<bucket> --format="default(cors_config,lifecycle_config)"

gcloud storage buckets update gs://<bucket> --cors-file=gcs-cors.json
gcloud storage buckets update gs://<bucket> --lifecycle-file=gcs-lifecycle.json
```

## 5. Deploy manual (fallback)

Os mesmos passos do `deploy.yml`, com `<REG>` = `us-east1-docker.pkg.dev/<PROJECT_ID>/buruna`:

```bash
# Backend: o serviço e a imagem do Job saem do mesmo Dockerfile, com alvos diferentes
cd backend
docker build --target service -t <REG>/buruna-backend:latest .
docker push <REG>/buruna-backend:latest
docker build --target ingest -t <REG>/buruna-ingest:latest .
docker push <REG>/buruna-ingest:latest
gcloud run deploy buruna-backend --image <REG>/buruna-backend:latest --region us-east1
gcloud run jobs update buruna-ingest --image <REG>/buruna-ingest:latest --region us-east1

# Frontend: sem o build-arg, o captcha do cadastro sai sem chave
cd ../frontend
docker build --build-arg VITE_HCAPTCHA_SITE_KEY=<site key> -t <REG>/buruna-frontend:latest .
docker push <REG>/buruna-frontend:latest
gcloud run deploy buruna-frontend --image <REG>/buruna-frontend:latest --region us-east1
```

Em uso normal, o deploy é automático via GitHub Actions no push para `main` — o fluxo
acima é só para reproduzir manualmente em caso de incidente com o pipeline.

## 6. Versão e tag

Todo deploy na `main` sobe a versão. Ela fica em `frontend/package.json` e é a que o
frontend exibe (`v{__APP_VERSION__}` no `AuthLayout`, injetada pelo `vite.config.ts`); a
tag git `vX.Y.Z` marca o commit que foi para produção. O `backend/pom.xml` não é
versionado (`0.0.1-SNAPSHOT`).

Os PRs `dev` → `main` (release) e `main` → `dev` (sincronização) entram com **merge
commit**, nunca squash nem rebase: squash criaria na `main` um commit sem a história da `dev`
como ancestral, e as duas divergiriam para sempre. PRs de feature para `dev` usam squash
(ver [CONTRIBUTING.md](../CONTRIBUTING.md)).

1. No PR `dev` → `main`, escolha o número pelo semver a partir da última tag
   (`git tag --sort=-v:refname | head -1`): só correções → patch, feature nova → minor,
   quebra de contrato da API → major.
2. Suba a versão num commit do próprio PR, `chore: bump versão para X.Y.Z`:
   ```bash
   cd frontend && npm version X.Y.Z --no-git-tag-version   # atualiza package.json e package-lock.json
   ```
3. Depois do merge na `main` e do deploy verde (`/api/health` respondendo), crie a tag no
   commit de merge e publique:
   ```bash
   git fetch origin && git tag -a vX.Y.Z origin/main -m "vX.Y.Z" && git push origin vX.Y.Z
   ```
4. Crie a Release do GitHub para a tag. Sem ela, o "Latest" da página do repositório fica numa
   versão antiga (foi o que aconteceu da v1.5.1 à v2.1.0, criadas depois, em 2026-11-03). As
   notas seguem o formato das anteriores: seções "Funcionalidades", "Correções", "Segurança",
   "Interno" e "Migrations", só as que tiverem conteúdo, com o número do PR quando houver. Para
   montar, liste o que entrou desde a tag anterior:
   ```bash
   git log --no-merges --format='%s' vANTERIOR..vX.Y.Z                       # commits da versão
   git diff --name-only --diff-filter=A vANTERIOR vX.Y.Z -- backend/src/main/resources/db/migration
   gh release create vX.Y.Z --verify-tag --title vX.Y.Z --notes-file notas.md --latest
   ```
   A Release é pública. Numa sessão do Claude Code, o auto mode bloqueia o `gh release create`:
   o Claude escreve as notas e o comando, e quem roda é o mantenedor.
5. Sincronize a `main` de volta na `dev` com um PR `main` → `dev`
   (`gh pr create --base dev --head main`). O merge da release cria na `main` um commit que
   a `dev` não tem; sem esse PR as duas nunca se reencontram e o GitHub mostra a `dev`
   "atrás" da `main`. O auto-delete de branches do repositório não apaga `main` nem `dev`,
   que são protegidas.

## 7. Pré-requisitos de infraestrutura

- Bucket GCS criado, com `gcs-credentials.json` de uma Service Account com
  `roles/storage.objectAdmin`.
- Domínio próprio configurado (DKIM/SPF/DMARC) se for usar Resend para e-mail com
  domínio customizado — ver [ADR-29](ARCHITECTURE.md#adr-29).
- `APP_JOBS_SECRET` é **obrigatório** em produção (o backend não sobe sem ele).
  Sem essa variável, o job de inatividade (`/admin/jobs/inactivity`,
  `permitAll`) ficaria disparável por qualquer um.
- `HCAPTCHA_SECRET` também é **obrigatório** fora do profile `local`:
  sem ele o registro ficaria sem captcha algum.
- `APP_TRUSTED_PROXY_HOPS` define quantos proxies confiáveis da própria infra (o
  nginx do `buruna-frontend`, e qualquer outro salto que o Cloud Run acrescente ao
  `X-Forwarded-For`) precedem o IP real do cliente. O `ClientIpResolver`
  (`shared/security`) usa esse valor para o rate limit de login/registro/forgot não
  ser burlável forjando o header. Chamada direta ao `run.app` do backend não burla
  mais esse cálculo: o `ProxySecretFilter` (`APP_PROXY_SECRET`, abaixo) a recusa com 403
  antes do rate limit. Para calibrar o valor:
  1. Ligue o log do header: variável `LOGGING_LEVEL_COM_BURUNA_SHARED_SECURITY=DEBUG`
     no `buruna-backend` (nível de pacote: o Spring converte a variável para
     minúsculas, então o nome da classe não funcionaria).
  2. Descubra seu IP público (`curl -s https://ifconfig.me`) e faça uma tentativa de
     login passando pelo frontend, com um header forjado:
     `curl -X POST https://<frontend>/api/auth/login -H 'Content-Type: application/json' -H 'X-Forwarded-For: 6.6.6.6' -d '{"email":"calibracao@example.com","password":"x"}'`.
  3. Nos logs do backend, procure `X-Forwarded-For=`. O `6.6.6.6` forjado fica à
     esquerda; ache o seu IP real na lista. Com as entradas numeradas a partir de 0,
     `APP_TRUSTED_PROXY_HOPS = total de entradas − posição do seu IP`
     (ex.: `6.6.6.6, <seu IP>, <proxy>, <proxy>` → 4 − 1 = 3).
  4. Defina `APP_TRUSTED_PROXY_HOPS` e remova a variável de log: o log registra IPs
     de usuários e só deve ficar ligado durante a calibração.
- `APP_PROXY_SECRET` (backend) e `BACKEND_PROXY_SECRET` (frontend) são o **mesmo**
  segredo, vindo do Secret Manager (`buruna-proxy-secret`). O nginx do `buruna-frontend`
  envia `X-Proxy-Secret` em todo `/api/`; o `ProxySecretFilter` do backend responde 403 a
  qualquer requisição sem o header correto, o que impede chamar o `run.app` do backend
  direto para forjar o `X-Forwarded-For` e burlar o rate limit
  ([ADR-43](ARCHITECTURE.md#adr-43)). Sem `APP_PROXY_SECRET`
  o filtro fica desligado (dev local/testes) e o backend loga um WARN no startup. Sem
  `BACKEND_PROXY_SECRET`, o nginx sobe normalmente e manda o header vazio, então a imagem
  nova pode ir para produção antes de o segredo existir.
  Ficam isentos, por terem autenticação própria ou não passarem pelo nginx:
  `/internal/pubsub/**` (OIDC do Pub/Sub), `/admin/jobs/**` (`X-Job-Secret` do Cloud
  Scheduler) e `/health` (probe do Cloud Run; só devolve `{"status":"UP"}`).

  Criar o segredo e liberar as service accounts (substitua `<SA_BACKEND>` e `<SA_FRONTEND>`
  pelas contas de execução dos dois serviços):

  ```bash
  openssl rand -hex 32 | tr -d '\n' | gcloud secrets create buruna-proxy-secret --data-file=-
  gcloud secrets add-iam-policy-binding buruna-proxy-secret \
    --member="serviceAccount:<SA_BACKEND>" --role="roles/secretmanager.secretAccessor"
  gcloud secrets add-iam-policy-binding buruna-proxy-secret \
    --member="serviceAccount:<SA_FRONTEND>" --role="roles/secretmanager.secretAccessor"
  ```

  **Ordem de rollout** (inverter derruba o site, porque o nginx ainda não enviaria o
  header e o backend passaria a exigi-lo):

  1. Frontend primeiro. O backend ainda não tem a propriedade, então o filtro segue
     desligado e o header extra é ignorado:
     ```bash
     gcloud run services update buruna-frontend --region us-east1 \
       --update-secrets=BACKEND_PROXY_SECRET=buruna-proxy-secret:latest
     ```
  2. Confira que o site continua funcionando (login, biblioteca).
  3. Backend depois, ligando o filtro:
     ```bash
     gcloud run services update buruna-backend --region us-east1 \
       --update-secrets=APP_PROXY_SECRET=buruna-proxy-secret:latest
     ```
  4. Valide: `curl -i --json '{"token":"x"}' https://<backend>.run.app/api/auth/password/reset-info`
     responde 403 (o filtro recusa) e o mesmo caminho pelo frontend responde 401 (o token não existe).

  Rotação: crie uma versão nova do segredo e rode os dois `update-secrets` em seguida
  (há uma janela curta de 403 entre eles; o `:latest` só é lido ao subir a revisão).
  O `deploy.yml` não precisa mudar: `gcloud run deploy` preserva os segredos já ligados
  ao serviço.
- `SWAGGER_ENABLED` tem default `false`; defina `true` explicitamente se quiser
  expor `/api/swagger-ui.html` em algum ambiente.
- `APP_PUBSUB_PASSWORD_RESET_TOPIC`, `APP_PUBSUB_PUSH_AUDIENCE` e
  `APP_PUBSUB_PUSH_SERVICE_ACCOUNT` são **obrigatórios** fora do profile `local`
  (`PubSubPasswordResetRequests` e `PubSubPushAuthenticator` falham no startup sem eles) —
  ver [ADR-42](ARCHITECTURE.md#adr-42):
  - `APP_PUBSUB_PASSWORD_RESET_TOPIC`: o tópico no formato
    `projects/<projeto>/topics/password-reset-requests`, para onde `POST /auth/password/forgot`
    publica.
  - Subscription push `password-reset-push`, associada a esse tópico: entrega para
    `https://buruna-backend-922749062176.us-east1.run.app/api/internal/pubsub/password-reset`,
    autenticação OIDC com a conta de serviço
    `pubsub-push-invoker@buruna.iam.gserviceaccount.com`, ack deadline de 30 s e retenção
    de mensagem de 1 h (consistente com a expiração do token de reset).
  - `APP_PUBSUB_PUSH_AUDIENCE`: a audience esperada no token OIDC (normalmente a própria
    URL do endpoint de push). `APP_PUBSUB_PUSH_SERVICE_ACCOUNT`: o e-mail da conta de
    serviço acima — `PubSubPushAuthenticator` recusa qualquer token assinado por outra
    conta.
- Job do Cloud Scheduler `buruna-inactivity`: cron `0 2 * * *` (02:00 UTC),
  `POST /api/admin/jobs/inactivity`, header `X-Job-Secret: <APP_JOBS_SECRET>`. Substituiu o
  `@Scheduled` interno de `RunInactivityUseCase` — ver atualização de 2026-09-24 em
  [ADR-03](ARCHITECTURE.md#adr-03).

- Job do Cloud Scheduler `buruna-storage-orphans`: cron `0 3 * * 0` (domingo, 03:00 UTC),
  `POST /api/admin/jobs/storage-orphans`, header `X-Job-Secret: <APP_JOBS_SECRET>`, mesmo
  retry do `buruna-inactivity`. Criado em 2026-10-09, depois de um `?dryRun=true` em produção
  (674 analisados, 4 órfãos). Apaga de `volumes/` no GCS os arquivos sem linha em `volumes` e
  com mais de 7 dias (`DeleteOrphanVolumeFilesUseCase`). `?dryRun=true` só conta, sem apagar.
  Trava de segurança: se os órfãos passarem de 5 e de 10% do analisado, o job não apaga nada e
  loga ERROR, porque essa proporção indica descasamento entre o nome no bucket e o `file_url`
  do banco.

- Job do Cloud Scheduler `buruna-sourcing-sync` ([ADR-49](ARCHITECTURE.md#adr-49)):
  cron `0 */3 * * *` (a cada 3 h), chama a API do Cloud Run para rodar o Job `buruna-ingest`
  no modo sync. A conta de serviço do Scheduler precisa de `roles/run.jobsExecutorWithOverrides`
  no Job (a mesma role do backend):

  ```bash
  gcloud scheduler jobs create http buruna-sourcing-sync --location us-east1 \
    --schedule "0 */3 * * *" --time-zone "Etc/UTC" \
    --uri "https://run.googleapis.com/v2/projects/<projeto>/locations/us-east1/jobs/buruna-ingest:run" \
    --http-method POST \
    --headers "Content-Type=application/json" \
    --message-body '{"overrides":{"containerOverrides":[{"args":["--sourcing.sync=true"]}]}}' \
    --oauth-service-account-email <SA_SCHEDULER> \
    --oauth-token-scope "https://www.googleapis.com/auth/cloud-platform"
  gcloud run jobs add-iam-policy-binding buruna-ingest --region us-east1 \
    --member="serviceAccount:<SA_SCHEDULER>" --role="roles/run.jobsExecutorWithOverrides"
  ```

  O e-mail diário do sync sai pela mesma rodada (primeiro sync depois das 8 h de Brasília), sem
  job próprio.

- **Cloud Run Job `buruna-ingest`** ([ADR-48](ARCHITECTURE.md#adr-48)):
  precisa existir **antes** do deploy na `main` que traz o upload por capítulo, porque o
  `deploy.yml` atualiza a imagem dele e o backend o dispara. A imagem é a `buruna-ingest` (alvo
  `ingest` do Dockerfile: a do backend mais o Chromium do manga-downloader, ADR-54), com
  as **mesmas variáveis, segredos e rede** do serviço `buruna-backend` (o Job sobe a aplicação
  e acessa o banco), com `SPRING_PROFILES_ACTIVE=prod,ingest` (o backend usa `prod`):

  ```bash
  # copie --set-env-vars/--set-secrets/rede do serviço: gcloud run services describe buruna-backend --region us-east1
  gcloud run jobs create buruna-ingest --region us-east1 \
    --image <imagem atual do buruna-ingest> \
    --service-account <SA_BACKEND> \
    --memory 4Gi --cpu 1 --task-timeout 86400 --max-retries 1 \
    --network default --subnet default --network-tags buruna-backend --vpc-egress private-ranges-only \
    --set-env-vars '^;^SPRING_PROFILES_ACTIVE=prod,ingest;<mesmas variáveis do backend, separadas por ;>' \
    --set-secrets <mesmos segredos do backend>,/secrets/gcs-sa-key.json=buruna-gcs-sa-key:latest
  # o backend dispara o Job passando argumentos (override): precisa desta role no Job
  gcloud run jobs add-iam-policy-binding buruna-ingest --region us-east1 \
    --member="serviceAccount:<SA_BACKEND>" --role="roles/run.jobsExecutorWithOverrides"
  ```

  O Job também precisa do **arquivo** da chave do GCS, montado do segredo `buruna-gcs-sa-key` em
  `/secrets/gcs-sa-key.json` (o `GCS_CREDENTIALS_PATH`), como no backend: sem ele o
  `GcsStorageClient` não sobe ("GCS credentials must be ServiceAccountCredentials") e toda
  execução falha. Copiar só as variáveis e os segredos em variável não traz esse volume.

  O profile `ingest` (`application-ingest.yml`) sobe o Job sem Tomcat, sem Flyway e com pool
  de 2 conexões (#205). Várias execuções rodam ao mesmo tempo, e o Postgres da VM aceita
  `max_connections = 50` (conferido em 2026-12-08): com o pool padrão do Hikari (10), sete
  execuções já derrubavam a subida com `too many clients already`. Quem migra o banco é o
  serviço, e o `deploy.yml` faz o deploy do backend antes de atualizar a imagem do Job. Se
  essa ordem mudar, a migration nova pode chegar depois da imagem do Job que já depende dela.

  No backend (e no Job), `APP_INGEST_JOB_NAME=projects/<projeto>/locations/us-east1/jobs/buruna-ingest`
  é **obrigatório** fora do profile `local` (`IngestJobConfig` falha no startup sem ele).
  Limites opcionais do arquivo enviado (CBZ, CBR ou PDF): `APP_INGEST_MAX_PAGES` (1000),
  `APP_INGEST_MAX_TOTAL_MB` (1024), `APP_INGEST_MAX_PAGE_MB` (50). O Job usa 4 GiB porque, no
  Cloud Run, o `/tmp` fica em memória e um CBR é extraído para lá (ADR-48). O CBR é aberto pelo
  `bsdtar` (libarchive), instalado na imagem pelo Dockerfile; `APP_INGEST_BSDTAR_PATH` só é
  preciso se o binário estiver fora do `PATH`. O mesmo Job importa do MangaDex
  (`--sourcing.run=true`, ADR-48): uma obra longa leva horas, daí o `--task-timeout` de 24 h.
  `APP_SOURCING_USER_AGENT` é opcional (padrão `Buruna/1.0 (+https://github.com/lucascatanio/buruna)`).
  Os sites do manga-downloader (ADR-54) rodam no mesmo Job, com `--sourcing.source=MANGA_DOWNLOADER`,
  e a listagem da tela de import roda no serviço; as duas imagens trazem o binário. Opcionais, no
  serviço e no Job: `APP_SOURCING_MANGA_DOWNLOADER_CONCURRENCY_CHAPTERS` (1),
  `APP_SOURCING_MANGA_DOWNLOADER_CONCURRENCY_PAGES` (4), `APP_SOURCING_MANGA_DOWNLOADER_LIST_TIMEOUT`
  (`PT2M`) e `APP_SOURCING_MANGA_DOWNLOADER_DOWNLOAD_TIMEOUT` (`PT20M`, abaixo dos 30 min do lease). A conta de deploy do GitHub Actions precisa poder atualizar
  o Job (`run.jobs.update`, coberto por `roles/run.developer`).

- **Backup do banco: Cloud Run Job `buruna-db-backup`** (#202). Imagem em `ops/db-backup/`
  (`postgres:16-alpine`, `age` e `rclone`). O `backup.sh` faz o `pg_dump`, confere com
  `pg_restore --list` que o arquivo é legível, cifra com age e envia a
  `r2:buruna-backups/daily/buruna-AAAA-MM-DD.dump.age`; no dia 1 do mês, também a `monthly/`.
  O bucket lock não deixa sobrescrever o arquivo do dia: reexecutar no mesmo dia falha no
  envio e dispara o alerta. Para testar de novo no mesmo dia, mande para outro prefixo, que não
  tem lock nem ciclo de vida, e apague-o depois pelo painel:
  `gcloud run jobs execute buruna-db-backup --region us-east1 --wait --update-env-vars BACKUP_REMOTE=r2:buruna-backups/teste`.
  O `pg_dump` tem que ser da mesma versão principal do servidor: ao subir o Postgres da VM,
  suba a tag do `Dockerfile` junto.

  1. **Chave do age, na sua máquina:** `age-keygen -o buruna-backup.key`. A linha
     `# public key: age1...` é o `AGE_RECIPIENT` (não é segredo). As três linhas do arquivo vão
     para uma nota segura do gerenciador de senhas, nunca para o GCP nem para o repositório:
     sem a chave privada (`AGE-SECRET-KEY-...`) não há restauração, e com ela qualquer dump
     pode ser lido. O dump leva e-mails, hashes de senha e segredos de TOTP. Antes de apagar o
     arquivo, confira que a chave guardada gera a mesma chave pública:

     ```bash
     printf 'Chave privada (do gerenciador de senhas): '; read -rs K; echo
     printf '%s\n' "$K" | age-keygen -y; unset K   # tem que sair igual à linha de baixo
     age-keygen -y buruna-backup.key && shred -u buruna-backup.key
     ```

     Não abra o arquivo num editor com assistente de IA: o trecho selecionado vai junto para o
     assistente. Copiar a chave deixa uma cópia no histórico da área de transferência
     (no KDE, limpe o do Klipper).
  2. **R2, no painel da Cloudflare:** ative o R2, crie o bucket `buruna-backups` e, em
     *Settings*:
     - *Object lifecycle rules*: prefixo `daily/` apagado depois de 14 dias e prefixo
       `monthly/` depois de 90;
     - *Bucket lock rules*: prefixo `daily/` travado por 14 dias e `monthly/` por 90. O
       formulário vem com retenção indefinida: troque para dias. Com isso, nem um token vazado
       consegue apagar ou sobrescrever os dumps antes do prazo.

     Em *Manage R2 API tokens*, crie um token *Object Read & Write* restrito a esse bucket e
     guarde no gerenciador de senhas o Access Key ID, o Secret Access Key e o endpoint
     `https://<account_id>.r2.cloudflarestorage.com`. O painel só mostra esses valores uma vez.
  3. **Segredo e conta de serviço:**

     ```bash
     # o read não mostra o que você cola nem grava no histórico do shell; o printf não deixa
     # quebra de linha no fim do segredo, que estragaria a assinatura do R2
     printf 'Secret Access Key: '; read -rs R2_SECRET; echo
     printf '%s' "$R2_SECRET" | gcloud secrets create buruna-r2-backup-secret --data-file=-
     unset R2_SECRET
     gcloud iam service-accounts create buruna-db-backup --display-name "Backup do banco"
     for s in buruna-r2-backup-secret <segredo da senha do banco, o mesmo do DB_PASSWORD do backend>; do
       gcloud secrets add-iam-policy-binding "$s" \
         --member="serviceAccount:buruna-db-backup@<projeto>.iam.gserviceaccount.com" \
         --role="roles/secretmanager.secretAccessor"
     done
     ```

  4. **Primeira imagem e o Job** (depois disso o `deploy.yml` atualiza a imagem a cada deploy
     na `main`; enquanto o Job não existir, o passo só deixa um aviso). `PGHOST` é o host do
     `DB_URL` do backend (`gcloud run services describe buruna-backend --region us-east1`):

     ```bash
     docker build -t us-east1-docker.pkg.dev/<projeto>/buruna/buruna-db-backup:latest ops/db-backup
     docker push us-east1-docker.pkg.dev/<projeto>/buruna/buruna-db-backup:latest
     gcloud run jobs create buruna-db-backup --region us-east1 \
       --image us-east1-docker.pkg.dev/<projeto>/buruna/buruna-db-backup:latest \
       --service-account buruna-db-backup@<projeto>.iam.gserviceaccount.com \
       --memory 512Mi --cpu 1 --task-timeout 1800 --max-retries 2 \
       --network default --subnet default --network-tags buruna-backend --vpc-egress private-ranges-only \
       --set-env-vars '^;^PGHOST=<host do DB_URL>;PGPORT=5432;PGDATABASE=buruna;PGUSER=<DB_USER do backend>;AGE_RECIPIENT=<age1...>;BACKUP_REMOTE=r2:buruna-backups;RCLONE_CONFIG_R2_TYPE=s3;RCLONE_CONFIG_R2_PROVIDER=Cloudflare;RCLONE_CONFIG_R2_ENDPOINT=https://<account_id>.r2.cloudflarestorage.com;RCLONE_CONFIG_R2_ACCESS_KEY_ID=<Access Key ID do R2>' \
       --set-secrets PGPASSWORD=<segredo da senha do banco>:latest,RCLONE_CONFIG_R2_SECRET_ACCESS_KEY=buruna-r2-backup-secret:latest
     gcloud run jobs execute buruna-db-backup --region us-east1 --wait
     ```

     A execução manual tem que terminar com sucesso e deixar o arquivo do dia em `daily/` no
     painel do R2. Faça a restauração da §8 com ele antes de considerar o backup pronto.
     O `/tmp` do Cloud Run fica em memória, e o dump e a cópia cifrada coexistem nele: com
     512 MiB, o dump cabe até uns 200 MB (o log mostra `dump legível: N bytes`). Passando
     disso, suba o `--memory`.
  5. **Agendamento**, diário às 05:30 UTC (02:30 em Brasília). A conta do Scheduler é a mesma do
     `buruna-sourcing-sync`:

     ```bash
     gcloud scheduler jobs create http buruna-db-backup --location us-east1 \
       --schedule "30 5 * * *" --time-zone "Etc/UTC" \
       --uri "https://run.googleapis.com/v2/projects/<projeto>/locations/us-east1/jobs/buruna-db-backup:run" \
       --http-method POST \
       --oauth-service-account-email <SA_SCHEDULER> \
       --oauth-token-scope "https://www.googleapis.com/auth/cloud-platform"
     gcloud run jobs add-iam-policy-binding buruna-db-backup --region us-east1 \
       --member="serviceAccount:<SA_SCHEDULER>" --role="roles/run.invoker"
     ```

  6. **Alerta de falha:** em Cloud Monitoring → Alerting, uma política sobre a métrica
     `run.googleapis.com/job/completed_execution_count` filtrada por
     `job_name = buruna-db-backup` e `result = failed`, disparando acima de 0, com um canal de
     e-mail. Backup que falha em silêncio é o mesmo que não ter backup.

Não são necessários para rodar local — o profile `local` usa `LocalStorageClient`
(filesystem) em vez do GCS real. Ver [DEVELOPMENT.md](DEVELOPMENT.md).

## 8. Manutenção periódica

Uma rotina agendada abre no dia 1º de cada mês a issue "Manutenção mensal AAAA-MM", com
este checklist. Os itens marcados **(trimestral)** só entram em janeiro, abril, julho e
outubro, e o **(anual)** só em janeiro. O que der para automatizar sai do checklist: a
limpeza de imagens já é automática (abaixo).

### Custos

- Relatório de faturamento do mês (Console → Faturamento → Relatórios, projeto `buruna`):
  o que saiu do free tier e por quê, comparando com o mês anterior.
- Alerta de orçamento em Faturamento → Orçamentos e alertas. Em 2026-11-09, a API de
  Budgets nem estava ligada no projeto: se ainda não houver alerta, crie um.
- Artifact Registry: a política `manter-3-mais-recentes` do repositório `us-east1/buruna`
  mantém as 3 versões mais recentes de cada imagem e apaga o resto com mais de 7 dias. Se o
  tamanho crescer mês a mês, a política parou. O `describe` mostra o tamanho e as políticas:
  `gcloud artifacts repositories describe buruna --location=us-east1`.
- Cloud Logging: volume ingerido no mês (Logging → Armazenamento de logs). A cota grátis é
  de 50 GiB por mês. Log de DEBUG esquecido ligado é a causa mais comum de estouro (ver §7,
  calibração do `APP_TRUSTED_PROXY_HOPS`).
- Bucket: `gcloud storage du -s --readable-sizes gs://buruna-files-catanio`, comparando com o
  mês anterior (38,8 GiB em 2026-11-09).

### Saúde e desempenho

- Erros do mês no backend e no Job, agrupados por dia, origem e primeira linha da mensagem.
  São duas fontes, e a consulta junta as duas:
  - **aplicação:** os logs saem em texto puro e o Cloud Logging os grava **sem severidade**, então
    um filtro por `severity>=ERROR` não os enxerga. A busca é pelo texto ` ERROR ` no stdout, e o
    stack trace vem inteiro na mesma entrada;
  - **plataforma:** o Cloud Run grava com severidade os erros que a aplicação não vê. Exemplos:
    instância morta por falta de memória (`Memory limit of 512 MiB exceeded`, em `varlog/system`)
    e execução de Job com falha (`cloudaudit.googleapis.com/system_event`). Ficaram de fora da
    consulta só com stdout, e um estouro de memória em 2026-11-27 passou despercebido assim.

  ```bash
  gcloud logging read 'resource.type=("cloud_run_revision" OR "cloud_run_job") AND ((logName:"stdout" AND textPayload:" ERROR ") OR (severity>=ERROR AND NOT logName:"stdout" AND NOT logName:"stderr" AND NOT logName:"requests"))' \
    --freshness=30d --limit=500 --format=json | python3 -c '
  import json, sys, re, collections
  c = collections.Counter()
  for e in json.load(sys.stdin):
      text = e.get("textPayload") or e.get("protoPayload", {}).get("status", {}).get("message", "")
      msg = re.sub(r"^.*?ERROR \d+ --- \[[^]]*\] *", "", text.split("\n")[0])[:110]
      c[(e["timestamp"][:10], e["resource"]["type"].replace("cloud_run_", ""), msg)] += 1
  for (d, t, m), n in sorted(c.items(), reverse=True): print(n, d, t, m)'
  ```

  Erro que se repete vira issue. Os 5xx aparecem à parte, nos logs de requisição
  (`logName:"requests" AND severity>=ERROR`). Na v3 os logs saem em JSON com severidade, e
  isto vira alerta (REDESIGN, *Observabilidade*).
- Métricas do `buruna-backend` (Cloud Run → Métricas): latência p95, memória perto do
  limite e partidas a frio. Ajuste memória e CPU se faltar ou sobrar. Olhe a memória **por
  dia** no mês, não só o valor de agora: com a instância fixa, um crescimento lento só aparece
  na curva.
- Jobs do Cloud Scheduler (`buruna-inactivity`, `buruna-sourcing-sync`,
  `buruna-storage-orphans`, `buruna-db-backup`) ativos e sem erro na última tentativa:
  `gcloud scheduler jobs list --location=us-east1 --format="table(name.basename(),state,lastAttemptTime,status.code)"`.
- Execuções do `buruna-ingest` com falha:
  `gcloud run jobs executions list --job buruna-ingest --region us-east1 --limit 30`.
- `/admin/import`: obras acompanhadas pausadas, com falha ou com aviso de idioma.

### Banco (PostgreSQL na VM e2-micro, [ADR-23](ARCHITECTURE.md#adr-23))

- Disco livre da VM (`df -h` por SSH).
- Backup (§7): o arquivo mais recente em `daily/` do bucket `buruna-backups` tem no máximo um
  dia, e `monthly/` tem o do dia 1. O alerta pega a execução que falha, mas não o Scheduler
  parado.
- Tabelas que mais crescem e tuplas mortas (o autovacuum está dando conta?):
  `SELECT relname, pg_size_pretty(pg_total_relation_size(relid)), n_dead_tup FROM pg_stat_user_tables ORDER BY pg_total_relation_size(relid) DESC LIMIT 10;`
- **(trimestral)** Restaurar o último dump num Postgres local e subir o backend contra ele
  (backup que nunca foi restaurado não está comprovado). Baixe o arquivo do dia pelo painel do
  R2 (ele chega com o prefixo no nome: `daily_buruna-AAAA-MM-DD.dump.age`) e decifre com a
  chave privada copiada do gerenciador de senhas, sem gravá-la em arquivo:

  ```bash
  printf 'Chave privada do age: '; read -rs K; echo
  age --decrypt -i <(printf '%s\n' "$K") -o buruna.dump daily_buruna-AAAA-MM-DD.dump.age; unset K
  docker run -d --rm --name buruna-restore -e POSTGRES_PASSWORD=restore -p 5434:5432 postgres:16
  docker cp buruna.dump buruna-restore:/tmp/buruna.dump
  docker exec buruna-restore pg_restore -U postgres -d postgres --no-owner --no-privileges /tmp/buruna.dump
  ```

  Confira a contagem de `users` e `works` contra a produção, suba o backend apontando
  `DB_URL` para `localhost:5434` e apague o `buruna.dump` decifrado ao terminar.
- **(trimestral)** Patch do PostgreSQL 16 (imagem Docker) e atualização do sistema da VM.

### Dependências e segurança

- PRs abertos do Dependabot. Ele só acompanha a imagem do manga-downloader no Dockerfile do
  backend; as imagens base, o npm e o Maven ficam à mão, com `npm outdated` (em `frontend/`) e
  `./mvnw versions:display-dependency-updates` (em `backend/`).
- `npm audit --omit=dev` em `frontend/` e a aba Security do GitHub.
- **(trimestral)** Revisões antigas do Cloud Run: as que apontam para imagens já apagadas
  pela política não servem mais para rollback. Apague as que não recebem tráfego
  (`gcloud run revisions list --service <serviço> --region us-east1`).
- **(anual)** Avaliar a rotação de `buruna-jwt-secret`, `buruna-jobs-secret` e
  `buruna-proxy-secret`: nova versão no Secret Manager, deploy e só então desabilitar a
  antiga.
