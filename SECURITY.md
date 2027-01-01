# Segurança

## Reportando uma vulnerabilidade

Encontrou um problema de segurança? Não abra uma issue pública. Envie um e-mail para
o mantenedor (ver `ADMIN_EMAIL` configurado no projeto, ou contato no perfil do
GitHub) descrevendo o problema e, se possível, um passo a passo para reproduzir.
Responderemos e coordenaremos a correção antes de qualquer divulgação pública.

## Ciclo de vida do JWT + Refresh Token

```mermaid
sequenceDiagram
    participant F as Frontend
    participant API as Backend (/api/auth)
    participant DB as refresh_tokens
    F->>API: POST /auth/login { email, password }
    alt sem 2FA
        API->>DB: apaga os refresh tokens do usuário e grava o novo (SHA-256)
        API-->>F: accessToken no corpo, cookie buruna_refresh
    else com 2FA
        API-->>F: { requires2FA: true, tempToken }
        F->>API: POST /auth/2fa/authenticate { tempToken, totpCode }
        API->>API: valida o tempToken e o código TOTP (força bruta e replay barrados no User) e confere de novo o status do usuário
        API->>DB: apaga os refresh tokens do usuário e grava o novo
        API-->>F: accessToken no corpo, cookie buruna_refresh
    end
    F->>API: demais chamadas com Authorization: Bearer accessToken
    F->>API: POST /auth/refresh, sem corpo (o token vem do cookie)
    API->>DB: busca pelo hash, confere expires_at e se o usuário está ACTIVE
    API->>DB: apaga o token usado e grava um novo
    API-->>F: { accessToken, expiresIn } e o cookie regravado
    Note over F,API: sem cookie, ou com token desconhecido ou vencido, o refresh responde 401
    Note over F,API: dois pedidos com o mesmo token ao mesmo tempo (refresh e refresh, ou refresh e logout): vale quem apagar primeiro, e o outro refresh responde 401
    F->>API: POST /auth/logout
    API->>DB: apaga o token do cookie, se houver
    API-->>F: cookie zerado (Max-Age=0), idempotente
```

- **accessToken:** JWT assinado com `JWT_SECRET`, claim `typ=access`, com `userId` e `role`.
  Expira em `JWT_EXPIRATION` segundos (padrão 3600, 1 h). Vai em
  `Authorization: Bearer <token>` e fica só em memória no frontend.
- **refreshToken:** 256 bits aleatórios. Expira em `REFRESH_TOKEN_EXPIRATION` segundos
  (padrão 604800, 7 dias). Viaja só no cookie `buruna_refresh` (`HttpOnly; Secure;
  SameSite=Strict; Path=/api/auth`), nunca no corpo JSON nem visível ao JavaScript. A tabela
  `refresh_tokens` guarda o SHA-256 hex do token, o `user_id` e o `expires_at`: o banco nunca
  vê o valor em claro.
- **tempToken (2FA):** JWT com a claim `"purpose":"2fa"` e sem `"typ":"access"`, então não
  serve de Bearer em nenhum endpoint. Expira em 5 min.
- **Quando um refresh token deixa de valer:** ao ser usado (rotação), no logout, quando o
  usuário entra de novo (login novo apaga os anteriores: uma sessão por usuário), e quando a
  senha é redefinida ou a conta é apagada (todos os do usuário).

Cada chamada a `/auth/refresh` invalida o token usado e emite um novo — se um refresh
token vazar, a janela de exploração cai de 7 dias para um único ciclo. Detalhe e
tradeoff: [ADR-28](docs/ARCHITECTURE.md#adr-28). O cookie httpOnly (em vez
de `localStorage`) e o hash do token no banco (em vez do valor em claro) são
[ADR-41](docs/ARCHITECTURE.md#adr-41) — inclusive por que
`SameSite=Strict` dispensa um token CSRF dedicado nesse fluxo.

## Deleção de conta

`DELETE /auth/account` exige a senha atual e, com 2FA ativo, o código TOTP (falhas contam
para o bloqueio de 2FA). Confirmação errada responde `403`, não `401`, para o frontend não
tentar refresh e reenviar. A conta é **anonimizada**, não apagada: e-mail e username viram
placeholders, a senha deixa de conferir, o 2FA é desligado e o status vira `DELETED`. A
coleção privada e seus arquivos são apagados; mangás públicos e volumes enviados ao catálogo
continuam, referenciando a conta anonimizada. Detalhe em
[ARCHITECTURE.md §6.7](docs/ARCHITECTURE.md#67-deleção-de-conta). Na interface, fica em
Segurança → "Excluir conta".

## Senhas

BCrypt via `PasswordEncoder` do Spring Security — hashing adaptativo com salt
automático, deliberadamente mais lento que SHA-256 para dificultar brute force.
Decisão: [ADR-06](docs/ARCHITECTURE.md#adr-06).

O link de reset leva o token no fragmento (`/reset-password#token=`), e a página o manda sempre no
corpo de um `POST`. Na URL, ele iria para o log de requisições do Cloud Run, direto ou pelo
`Referer`. O token vale 1 hora, serve uma vez, e o banco guarda só o SHA-256 dele.

## 2FA (TOTP)

Compatível com Google Authenticator, Authy e qualquer app RFC 6238. Quando habilitado,
é exigido tanto no login quanto no reset de senha. Sem recovery code — perda do
dispositivo exige intervenção manual de um admin. Decisão: [ADR-30](docs/ARCHITECTURE.md#adr-30).

## RBAC (controle de acesso por role)

| Ação                                     | Visitante | READER | COLLABORATOR | ADMIN |
|------------------------------------------|-----------|--------|--------------|-------|
| Registro e login                         | ✅        | —      | —            | —     |
| Biblioteca (listagem, detalhes)          | ❌        | ✅     | ✅           | ✅    |
| Leitor de PDF (público)                  | ❌        | ✅     | ✅           | ✅    |
| Lista de leitura e avaliações            | ❌        | ✅     | ✅           | ✅    |
| Coleção privada (criar, editar, deletar) | ❌        | ✅     | ✅           | ✅    |
| Criar mangá público                      | ❌        | ❌     | ✅           | ✅    |
| Upload de volume público                 | ❌        | ❌     | ✅           | ✅    |
| Promover privado → público               | ❌        | ❌     | ✅           | ✅    |
| Painel admin (usuários, dashboard)       | ❌        | ❌     | ❌           | ✅    |
| Gerenciar tags e categorias              | ❌        | ❌     | ❌           | ✅    |
| Alterar role/status/cota de usuários     | ❌        | ❌     | ❌           | ✅    |
| Enviar feedback (`POST /feedback`)       | ❌        | ✅     | ✅           | ✅    |

Usuários `PENDING` ou `INACTIVE` são recusados no login com a mensagem do status. Conta
`DELETED` cai no erro de credencial: a anonimização troca o hash da senha por um valor que
nunca confere. RBAC é aplicado
na borda (`@PreAuthorize` no controller); ownership (posse de um recurso) é uma regra
de `application`, verificada por `actorId` — nunca no domínio de outro contexto. Ver
[ADR-35](docs/ARCHITECTURE.md#adr-35).

## Rate limiting

`RateLimitFilter` (in-memory `ConcurrentHashMap`), IP detectado via
`X-Forwarded-For` (compatível com Cloud Run):

| Endpoint                    | Limite padrão | Variável de env                      |
|------------------------------|----------------|----------------------------------------|
| POST /auth/register          | 5 req/hora     | RATE_LIMIT_REGISTER_PER_HOUR          |
| POST /auth/login             | 10 req/hora    | RATE_LIMIT_LOGIN_PER_HOUR             |
| POST /auth/password/forgot   | 3 req/hora     | RATE_LIMIT_FORGOT_PASSWORD_PER_HOUR   |
| DELETE /auth/account         | 5 req/hora     | RATE_LIMIT_DELETE_ACCOUNT_PER_HOUR    |
| POST /feedback               | 3 req/hora     | RATE_LIMIT_FEEDBACK_PER_HOUR          |

Retorna `429 Too Many Requests` quando o limite é excedido. Entradas expiradas são
limpas pelo próprio filtro, dentro de uma requisição, no máximo uma vez por hora.

## hCaptcha

`POST /auth/register` exige um token `captchaToken` validado contra
`https://api.hcaptcha.com/siteverify`. Sem `HCAPTCHA_SECRET`, a validação é pulada só no
profile `local`; fora dele, o `CaptchaService` impede o backend de subir. O login não tem
captcha. Rate limit +
hCaptcha combinados: [ADR-10](docs/ARCHITECTURE.md#adr-10).

## Arquivos (GCS)

Bucket privado; acesso só via URLs assinadas V4 de expiração curta (PDF de volume:
30 min; capa: 1 h; páginas de capítulo: janela de 1 h; upload PUT: 15 min). Detalhe completo
em
[DEPLOYMENT.md](docs/DEPLOYMENT.md#3-urls-assinadas-do-gcs-v4).

## Arquivos enviados e fontes externas

- **Upload de capítulo (CBZ, CBR, PDF, EPUB):** o arquivo vai direto ao GCS por URL assinada
  presa à obra (`pending/chapters/{workId}/...`, ADR-40) e só é aberto no Cloud Run Job. A
  extração tem teto de páginas, de tamanho total e por página (`APP_INGEST_MAX_*`, contra zip
  bomb), recusa caminho com `..` e link simbólico (path traversal) e confere o tipo da imagem
  pelos bytes, não pela extensão. O XML do EPUB é lido sem DTD nem entidade externa (XXE).
- **Upload de volume (PDF, legado):** também vai direto ao GCS por URL assinada presa à obra
  (`pending/volumes/{workId}/...`), mas o finalize só confere o MD5 e o tamanho guardados
  pelo GCS. O PDF do volume não passa pela checagem de magic bytes do capítulo; o leitor o
  abre no pdf.js. O volume sai com a migração para capítulos (#127).
- **EPUB no leitor (ADR-51):** o livro abre num iframe `blob:` que herda o CSP da página, sem
  `'unsafe-inline'` nem `blob:` em `script-src`, então script do livro não roda. Antes da carga,
  o XHTML/SVG perde `script`, `iframe`, `object`, `form`, atributos `on*` e URLs `javascript:`.
  No CSP do nginx, `blob:` aparece em `frame-src`, `style-src` e `font-src` (para o livro),
  também em `img-src` e `worker-src`, e nunca em `script-src`. Quem mexer no CSP
  precisa ler o ADR-51.
- **MangaDex:** a URL das imagens vem da resposta da fonte, e o Job roda dentro da
  VPC. O adaptador só baixa de `https` com nome de host público (sem IP literal, `localhost`,
  `.internal` ou userinfo) e não segue redirect, para um endereço adulterado não alcançar a
  rede interna nem o servidor de metadados do GCP. O proxy de capa da busca
  (`/admin/sourcing/cover`, só ADMIN) só aceita `https://uploads.mangadex.org/covers/`.
- **Disparo do Job:** o backend e o Cloud Scheduler disparam o Job com a conta
  `buruna-backend@`, que tem só `roles/run.jobsExecutorWithOverrides` no Job.

## Headers do site

O `frontend/nginx.conf` manda estes headers em toda resposta, inclusive nos assets e no `/api/`:

| Header | Valor | Para quê |
|---|---|---|
| `Content-Security-Policy` | ver o arquivo | barra script inline e de origem não listada |
| `Strict-Transport-Security` | `max-age=31536000; includeSubDomains` | depois da primeira visita, o navegador só usa HTTPS. Vale para todo subdomínio de `buruna.com.br` |
| `X-Content-Type-Options` | `nosniff` | o navegador não adivinha o tipo do arquivo |
| `Referrer-Policy` | `strict-origin-when-cross-origin` | outro site recebe só a origem, sem caminho nem query |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=()` | desliga recursos que o site não usa |

O redirect de `http://` para `https://` é um 302 do Cloud Run, fora do nginx.

## Rotas sem JWT

Três entradas aceitam requisição sem token de usuário, cada uma com a sua própria checagem:

- **Tráfego do frontend:** o nginx manda o header `X-Proxy-Secret`, e o `ProxySecretFilter`
  recusa com 403, antes do rate limit, o que chega ao backend sem ele. Isso impede que alguém
  fale direto com a URL do Cloud Run e forje o `X-Forwarded-For` (ADR-43). Detalhe em
  [DEPLOYMENT.md §7](docs/DEPLOYMENT.md#7-pré-requisitos-de-infraestrutura).
- **`/admin/jobs/**`:** chamado pelo Cloud Scheduler com o header `X-Job-Secret`, comparado
  em tempo constante (`MessageDigest.isEqual`) com o `APP_JOBS_SECRET`.
- **`/internal/pubsub/**`:** push do Pub/Sub, autenticado pelo token OIDC da conta de serviço
  do push (`PubSubPushAuthenticator`, ADR-42).

## Exceções de domínio

Nunca vazam detalhes internos — são tipos puros (`DomainErrorType`) traduzidos para
`ErrorResponse {status, error, message, path, timestamp}` só no
`GlobalExceptionHandler`. Ver [ARCHITECTURE.md §3](docs/ARCHITECTURE.md#exceções).
