# Redesenho do Burūna (v3)

> **Status:** aprovado como base da [constituição 2.0.0](../.specify/memory/constitution.md)
> (2026-12-04), saído de uma entrevista de design. As regras valem pela constituição, não por
> este documento. Até o corte, a v3 é descrita aqui e nas specs, e o
> [ARCHITECTURE.md](ARCHITECTURE.md) continua descrevendo o sistema em produção.

## 1. Por que redesenhar

- **O domínio ficou embolado.** Volume legado convive com capítulo (#127). O contexto `work`
  acumula catálogo, coleção privada, quota, submissão, promoção e processamento de upload. A
  importação está espalhada entre `sourcing`, `shared/source`, `shared/media` e `shared/jobs`.
- **Parte do escopo deixou de fazer sentido.** Coleção privada, quota, submissão com arquivo e
  inatividade automática saem.
- **Stack.** O backend sai do Java para C#, alinhado ao portfólio (C# e Go). O front atual
  (87 arquivos, 11 mil linhas, nenhum teste, telas de 400 a 960 linhas) vai ser reescrito.
- **Infra.** A Cloudflare entra na borda e nos arquivos.

## 2. Requisitos

### 2.1 Funcionais

| Fica | Sai |
|---|---|
| Cadastro com e-mail confirmado e aprovação do ADMIN, **ou** por convite; login com senha ou Google | Coleção privada e quota |
| 2FA por TOTP (só conta com senha), com códigos de recuperação, e reset de senha | Submissão de obra com arquivo e promoção |
| Papéis `USER`, `COLLABORATOR`, `ADMIN` | Volume (PDF inteiro) como unidade de leitura |
| Catálogo: obra, capítulo (`PAGES` ou `FILE`), tags, idiomas | Inatividade automática (75/90 dias) |
| Upload de capítulo (CBZ, CBR, PDF) e de livro (PDF, EPUB) por COLLABORATOR e ADMIN | Contexto `admin` como módulo |
| Importação: MangaDex (import + sync a cada 3 h), sites do manga-downloader, metadados do AniList | |
| **Novo:** usuário sugere uma obra (link do MangaDex, do AniList ou do site), e o ADMIN importa ou recusa | |
| Leitor de páginas, PDF e EPUB; progresso por capítulo; histórico | |
| Avaliação (nota) e lista de leitura | |
| Feedback | |
| Exclusão da conta com anonimização (o conteúdo público fica) | |

### 2.2 Não funcionais

| Requisito | Alvo |
|---|---|
| Escala | Menos de 100 usuários ativos em 1 a 2 anos. Poucos leitores simultâneos |
| Custo | Perto de zero. Free tier do GCP + free tier da Cloudflare |
| Disponibilidade | Melhor esforço. Um projeto pessoal pode ficar fora por horas sem dano |
| Segurança | Mesmo nível de hoje: bucket privado, URL assinada, token só como hash, arquivo tratado como hostil, CSP do EPUB |
| Legibilidade | O projeto recebe contribuição da comunidade. Estrutura previsível vale mais que esperteza |
| Restrição de runtime | Cloud Run estrangula a CPU fora da requisição: nada de trabalho em background na API (ADR-03 continua) |

### 2.3 Restrições decididas

- Backend **todo em C#** (.NET 10 LTS). O manga-downloader continua como binário externo em
  Go, chamado por processo; não é código do projeto.
- Computação continua no **Cloud Run** (API e Job). **Postgres continua self-hosted na
  e2-micro.**
- Cloudflare: **Pages** (SPA e, por uma Pages Function, o proxy de `/api`), **R2**
  (arquivos), DNS/CDN, **Turnstile** e **WAF**. O nginx sai.
- Frontend reescrito em **React + TypeScript + TanStack** (Router e Query), com regras de
  arquitetura próprias (§5).
- Erro da API em **ProblemDetails** (RFC 9457) com extensão `code`.
- Monolito modular com **Clean Architecture por contexto**, guardado por teste.
- Mesmo repositório, **corte único** para produção.

## 3. Visão geral

```mermaid
flowchart LR
    U[Navegador] -->|HTTPS| CF[Cloudflare<br/>DNS, CDN, WAF, Turnstile]
    CF --> P[Pages<br/>SPA estática + _headers com CSP]
    P -->|Pages Function /api<br/>+ X-Proxy-Secret| API[Cloud Run: API .NET]
    U -->|URL pré-assinada GET/PUT| R2[(R2<br/>bucket privado)]
    API --> DB[(Postgres 16<br/>GCE e2-micro)]
    API --> R2
    API -->|depois do commit| JOB[Cloud Run Job: ingest .NET<br/>+ manga-downloader + Chromium]
    SCH[Cloud Scheduler] -->|sync 3 h| JOB
    SCH -->|órfãos, semanal| API
    JOB --> DB
    JOB --> R2
    JOB --> EXT[MangaDex, sites, AniList]
    API -->|reset de senha| PS[Pub/Sub] -->|push OIDC| API
    API --> RS[Resend]
```

O desenho é o mesmo de hoje em três pontos: monolito no Cloud Run, Job para o trabalho longo e
Postgres na VM. Mudam a linguagem, o recorte do domínio, os arquivos (GCS → R2) e a borda
(nginx → Cloudflare).

## 4. Backend .NET

### 4.1 Módulos

| Módulo | Responsabilidade | Agregados |
|---|---|---|
| **Identity** | Cadastro por aprovação ou convite, login com senha e Google, sessões, 2FA, papéis, desativação manual, reset de senha, exclusão e anonimização | `User`, `Invitation`, `RefreshToken` |
| **Catalog** | Obra, capítulo e seu ciclo `PROCESSING → PUBLISHED / FAILED / UNPUBLISHED`, tags, idiomas, upload em duas fases | `Work`, `Chapter`, `Tag` |
| **Reading** | Manifesto do capítulo com URLs assinadas, progresso (página ou CFI), histórico | `ReadingProgress`, `ReadingHistory` |
| **Engagement** | Avaliação e lista de leitura | `Rating`, `ReadingListEntry` |
| **Sourcing** | MangaDex, manga-downloader e AniList (adaptadores **dentro** do módulo), obras acompanhadas, sync, lease por fonte, sugestão de obra | `TrackedWork`, `SourceChapter`, `SourceLease`, `WorkSuggestion` |
| **Feedback** | `POST /feedback` → e-mail ao ADMIN. Sem camadas | — |

O que muda em relação a hoje:

- **`admin` deixa de ser módulo.** Cada módulo expõe as próprias rotas `/admin/...`, protegidas
  por política. O dashboard vira um endpoint no host que compõe consultas públicas dos
  módulos.
- **`Work` perde `isPublic`, quota e submissão.** Toda obra é do catálogo. Some a bifurcação
  público/privado que hoje atravessa agregado, rotas e telas.
- **`Volume` some.** Só capítulo é lido. Volume legado vira capítulo na migração (§9).
- **Importação fica toda em Sourcing.** `ExternalSource`, `ChapterSource`, `WorkMetadataSource`
  e os adaptadores saem de `shared/` e vão para `Sourcing.Infrastructure`. Em `Shared` fica só
  o que mais de um módulo usa de verdade.
- **`WorkSuggestion`** (`PENDING → ACCEPTED | REJECTED`) mora em Sourcing porque aceitar uma
  sugestão é começar uma importação.

### 4.2 Estrutura da solução

```
server/
  Buruna.sln
  src/
    Buruna.Api/                    host: Program.cs, composição, dashboard, ProblemDetails/erros
    Buruna.Ingest/                 host do Job (console): só Catalog, Sourcing e Shared
    Buruna.Shared/                 Storage (R2), Email, Jobs, MediaExtraction, PubSub
    Modules/
      Identity/
        Buruna.Identity.Domain/           agregados, VOs, exceções, interfaces de repositório
        Buruna.Identity.Application/      use cases, DTOs, IUnitOfWork, interfaces de adaptadores
        Buruna.Identity.Infrastructure/   DbContext, config Fluent, repositórios EF, Google, hasher
        Buruna.Identity.Api/              endpoints Minimal API (MapGroup + TypedResults)
      Catalog/ ...  Reading/ ...  Engagement/ ...  Sourcing/ ...
    Buruna.Feedback/
  tests/
    Buruna.Architecture.Tests/     ArchUnitNET: fronteiras entre módulos e camadas
    Buruna.<Módulo>.Domain.Tests/  xUnit puro
    Buruna.<Módulo>.Application.Tests/
    Buruna.Integration.Tests/      WebApplicationFactory + Testcontainers (Postgres)
```

Um projeto por camada torna a regra de dependência **um erro de compilação**: `Domain` não
referencia nada, `Application` referencia só `Domain` do próprio módulo e o `Application`
público dos outros, `Infrastructure` implementa as interfaces de `Domain` e `Application`. O
ArchUnitNET cobre o que referência de projeto não pega (tipo de outro módulo que devia ser
`internal`, uso de `DbContext` fora da `Infrastructure`).

**O host do Job sobe só o que usa.** O `Program.cs` do `Buruna.Ingest` registra Catalog,
Sourcing e Shared, sem Kestrel, sem rodar migração (quem migra é o deploy da API) e com um pool
de 1 ou 2 conexões. Na v2, cada execução do Job subia o backend inteiro, com Tomcat, Flyway e
um pool de 10 conexões. Em 15/11/2026, sete execuções simultâneas esgotaram as conexões da
e2-micro e duas falharam com `too many clients already`; a #205 tirou o Tomcat e o
Flyway do profile `ingest` e baixou o pool para 2. A imagem do Job continua levando o
manga-downloader e o Chromium. O spike (#192) prova o host enxuto.

### 4.3 Regras que atravessam da constituição atual

| Hoje (Java) | v3 (.NET) |
|---|---|
| `domain → application → persistence → web`, repositório sem porta (ADR-37) | `Application → Domain`, `Infrastructure → Application/Domain`, `Api → Application`. **Repositório é interface no `Domain`** (uma por agregado raiz), implementada com EF Core na `Infrastructure`; gravação por `IUnitOfWork`. Reverte o ADR-37 |
| ArchUnit | Referência entre projetos + ArchUnitNET |
| Agregado JPA rico, sem setter público | Agregado EF Core rico: `private set`, construtor privado para o EF, invariante em método |
| Referência a outro contexto por UUID | Igual. **Um `DbContext` por módulo, cada um no seu schema Postgres** (`identity`, `catalog`, ...), sem FK entre schemas |
| `Clock` injetado | `TimeProvider` (nativo do .NET) |
| `DomainException` + `GlobalExceptionHandler` → `ErrorResponse` | `DomainException` com `DomainErrorType` + `IExceptionHandler` no host → **ProblemDetails** com `code` (o `DomainErrorType` em SCREAMING_SNAKE). Validação devolve `errors` por campo |
| Sem `@Async`/`@Scheduled` | Sem `IHostedService`/`BackgroundService` na API. Trabalho longo no Job, disparado depois do commit |
| Lock pessimista para unicidade (ADR-53) | Igual: `SELECT ... FOR UPDATE` via EF na linha dona |
| Testes JUnit/Mockito/Testcontainers | xUnit; use case com NSubstitute nos repositórios; repositório EF contra Testcontainers; `WebApplicationFactory` nos fluxos críticos |

**Tensão conhecida:** o `IdentityUser` do ASP.NET Identity é anêmico, com setters públicos.
O módulo Identity é a exceção declarada ao domínio rico: `User : IdentityUser<Guid>` ganha os
métodos de regra (`Approve()`, `Anonymize()`), e a regra "só altera por método" fica
garantida por revisão. A outra saída, escrever o Identity à mão, custa mais do que vale.

### 4.4 Stack

.NET 10 LTS, ASP.NET Core, EF Core 10 + Npgsql (migrations do EF, uma pasta por módulo),
ASP.NET Core Identity + `AddGoogle()`, JWT próprio de acesso + refresh em cookie (o modelo do
ADR-41 continua), AWSSDK.S3 apontado para o R2, SharpCompress (CBZ/CBR), uma lib de PDFium
para rasterizar PDF (escolha no spike), xUnit, Testcontainers, ArchUnitNET.

## 5. Frontend

**Stack:** React 19, TypeScript `strict`, Vite, TanStack Router (rotas por arquivo, params e
search tipados), TanStack Query, shadcn/ui + Tailwind, react-hook-form + zod,
openapi-typescript + openapi-fetch, Vitest + Testing Library + MSW, Playwright. Build estático
no Cloudflare Pages.

Na emenda 2.0.0 da constituição, esta seção substitui o "frontend leve" do princípio I.

### 5.1 Estrutura

```
web/
  functions/api/[[path]].ts   proxy /api/* → Cloud Run com X-Proxy-Secret (o papel do nginx)
  public/_headers             CSP (inclusive o do EPUB, ADR-51), HSTS e demais cabeçalhos
  src/
    app/                      providers (QueryClient, Router), layout raiz
    routes/                   arquivos de rota do TanStack Router: só composição
    features/
      identity/ catalog/ reading/ engagement/ sourcing/ feedback/
        index.ts              API pública da feature
        api.ts                chamadas com o cliente gerado
        queries.ts            fábrica de query keys, queryOptions e mutations
        schemas.ts            schemas zod dos formulários
        components/  hooks/
    readers/
      pages/ pdf/ epub/       motor em TS puro + componente React fino
    shared/
      api/                    cliente openapi-fetch, middleware de auth, tipos gerados, ApiError
      ui/                     componentes shadcn
      lib/                    utilitários sem regra de negócio
```

As features espelham os módulos do backend. A tela de admin fica na feature do módulo dono:
aprovar usuário e convidar em `identity`, fila de sugestões e importação em `sourcing`, tags em
`catalog`.

### 5.2 Regras

**Dependência**, cobrada pelo `eslint-plugin-boundaries` (o CI falha):

- `routes → features → shared`. `readers` só importa `shared`. `shared` não importa nada de
  cima.
- Uma feature importa outra só pelo `index.ts` dela, nunca por caminho interno.

**Código:**

1. **Rota é fina.** Valida params e search com zod (`validateSearch`), protege com
   `beforeLoad` (sessão e papel), pré-carrega com `queryClient.ensureQueryData` e renderiza
   componentes da feature. Regra de negócio e JSX extenso não moram na rota.
2. **Estado do servidor só no TanStack Query.** Nada de `fetch` em `useEffect` nem de copiar
   resposta da API para store. Query keys vêm da fábrica da feature
   (`catalogKeys.chapters(workId, language)`), e cada mutation invalida pelas chaves.
3. **Estado global de cliente é exceção.** Zustand fica só para a sessão (access token em
   memória, ADR-41) e preferências do leitor.
4. **Contrato gerado, nunca escrito à mão.** `npm run gen:api` gera os tipos a partir do
   OpenAPI da API, e o arquivo gerado é versionado. O CI gera de novo e falha se houver diff.
   É proibido escrever tipo que espelhe DTO.
5. **Erro tem um formato só.** O middleware do cliente converte ProblemDetails em
   `ApiError {status, code, detail, fieldErrors}`. O código decide pelo `code`, nunca pelo
   texto. Erro de campo vai para o `setError` do formulário, erro de mutation vira toast e erro
   de loader cai no `errorComponent` da rota. Um 401 dispara o refresh no middleware, com fila
   única (ADR-28).
6. **Formulário** é react-hook-form com o schema zod da feature.
7. **Componente:** um por arquivo, `PascalCase.tsx`. Componente de apresentação não busca
   dado; lógica com estado vai para um hook `useAlgo`. O lint avisa acima de 200 linhas por
   arquivo, e arquivo acima disso se divide.
8. **Leitores:** o motor (paginação, prefetch, zoom, progresso, renovação de URL vencida) é TS
   puro, sem React, e testado com Vitest. O componente React só monta, repassa eventos e
   desmonta. A rota do leitor é lazy, então pdf.js e foliate-js só baixam quando alguém abre um
   capítulo.
9. **Estilo:** Tailwind e os tokens do shadcn em variáveis CSS. Sem `style` inline nem CSS
   solto por componente. Texto de UI em pt-BR.
10. **Tipos:** `strict`, `any` é erro de lint, e `as` não serve para calar tipo vindo da API.

**Testes:** Vitest no motor dos leitores, nos hooks e nos schemas; Testing Library + MSW em
componente com comportamento; Playwright em login, leitura e upload. Feature com lógica entra
com teste (o front de hoje não tem nenhum).

**CI do front:** `npm run lint`, `npm run test`, `npm run build` e a checagem do contrato
gerado.

## 6. Fluxos que mudam

### 6.1 Entrada de usuário

As regras completas estão na [spec do Identity](../specs/006-modulo-identity/spec.md) (#196).
Aqui fica o desenho.

```mermaid
sequenceDiagram
    actor V as Visitante
    participant API as API (Identity)
    actor A as ADMIN
    alt com convite
        A->>API: POST /admin/invitations {email?}
        API-->>A: link, mostrado uma vez (token guardado só como hash)
        opt com e-mail
            API-)V: e-mail com o link
        end
        V->>API: cadastro (senha ou Google) com o token
        API->>API: User ACTIVE, convite consumido
    else sem convite, com senha
        V->>API: cadastro (senha + Turnstile)
        API-)V: e-mail com link de confirmação (24 h)
        V->>API: confirma o e-mail
        API->>API: User PENDING
    else sem convite, com Google
        V->>API: login Google de e-mail desconhecido
        V->>API: completa o cadastro (nome e apresentação)
        API->>API: User PENDING
    end
    opt User PENDING
        API-)A: e-mail aos ADMINs
        A->>API: POST /admin/users/{id}/approve
        API->>API: User ACTIVE
    end
```

O `email` do convite só serve para a entrega: entra quem usar o link primeiro, com o e-mail que
quiser.

**Google em conta que já existe.** Uma conta pode ter os dois métodos. O primeiro login com
Google com o e-mail de uma conta existente vincula as duas:

| Conta existente | O que pede para vincular |
|---|---|
| E-mail confirmado, sem 2FA | nada |
| E-mail confirmado, com 2FA | o código, uma vez |
| E-mail não confirmado (toda conta da v2) | a senha, e o código se houver 2FA |

Sem essa diferença, quem cadastrou uma senha com o e-mail de outra pessoa continuaria entrando na
conta dela, e a conta Google contornaria o 2FA que o reset de senha exige.

**2FA.** TOTP vale só para login com senha; quem entra por um Google já vinculado conta com o 2FA
do Google. Ao ligar o 2FA, a pessoa recebe códigos de recuperação de uso único. Isso substitui, na
v3, a parte do ADR-30 que dispensa esses códigos. Quem só usa Google cria a primeira senha pelo
link de reset.

**Sessões.** Hoje o login apaga os refresh tokens do usuário, então só vale uma sessão por
vez. Na v3 cada dispositivo tem a sua (celular e PC ao mesmo tempo), e o usuário vê as sessões
ativas e pode revogá-las. A rotação tem de aguentar duas abas do mesmo navegador renovando
juntas, porque elas dividem o cookie: o token recém-substituído vale por alguns segundos, em
vez de a segunda renovação responder 500 ou deslogar. O access token dura 15 minutos (1 hora na
v2), e a renovação confere a conta: é o prazo máximo para valer uma mudança de papel, uma
desativação ou uma sessão revogada.

**Desativação.** A automática, por inatividade, sai. O ADMIN continua podendo desativar e
reativar uma conta à mão (`ACTIVE ⇄ INACTIVE`).

### 6.2 Sugestão de obra

`POST /suggestions {url, note}` aceita link do MangaDex, do AniList ou de um site suportado
pelo manga-downloader (a validação do link é do domínio). O ADMIN vê a fila em
`/admin/suggestions`. Aceitar abre a tela de importação já preenchida, e a sugestão fica
`ACCEPTED` quando o import é criado. Recusar pede motivo, e o usuário recebe e-mail nos dois
casos.

### 6.3 Upload de capítulo e ingest

Mesmo desenho em duas fases de hoje (ADR-24, ADR-40, ADR-48), com R2 no lugar do GCS:

1. `POST /works/{id}/chapters/upload-url {fileName, size}` → o backend gera
   `pending/chapters/{workId}/{uuid}.{ext}` e assina um PUT com **`Content-Length` assinado**.
   O R2 não aceita POST policy, então o `x-goog-content-length-range` de hoje vira tamanho
   exato declarado antes, conferido contra o limite.
2. O navegador faz o PUT direto no R2.
3. `POST .../finalize` → `ChapterObjectName.ParsePending`, `HEAD` no objeto (tamanho, ETag),
   capítulo nasce `PROCESSING` sob lock na obra, objeto movido para `chapter-sources/`.
4. Depois do commit, a API dispara o Job. O Job extrai as páginas para
   `chapters/{id}/{n}.{ext}` e marca `PUBLISHED` ou `FAILED`.

A regra de lifecycle do R2 apaga `pending/` depois de 1 dia, como hoje.

### 6.4 Leitura

Igual a hoje. O manifesto traz URLs pré-assinadas do R2 por janela de 1 h
(`WindowedSignedUrls`), para o cache do navegador funcionar. O download sai do R2 sem custo de
egress. Hoje cada página lida é egress pago do GCS acima da franquia.

## 7. Infraestrutura

| Peça | Hoje | v3 |
|---|---|---|
| SPA | Cloud Run + nginx | **Cloudflare Pages** (estático) |
| Proxy `/api` + `X-Proxy-Secret` | nginx | **Pages Function** (`web/functions/api/[[path]].ts`). Mesmo domínio: sem CORS, cookie `Path=/api/auth` igual. Free tier de 100 mil requisições/dia |
| CSP, HSTS, cabeçalhos | `nginx.conf` | `_headers` do Pages. O CSP do EPUB (ADR-51) é portado sem afrouxar |
| API | Cloud Run (Java) | Cloud Run (.NET) |
| Trabalho longo | Cloud Run Job `buruna-ingest` | Igual, imagem .NET + manga-downloader + Chromium |
| Banco | Postgres 16 na e2-micro | Mesma instância, um banco novo (ex.: `buruna_v3`) com schema por módulo; o atual fica intacto até o fim do rollback |
| Arquivos | GCS São Paulo | **R2** (bucket privado) |
| Agendamento | Scheduler: inatividade, órfãos, sync | Scheduler: órfãos (semanal, agora sobre `chapters/`) e sync. Inatividade sai |
| E-mail | Resend; reset por Pub/Sub | Igual |
| Captcha | hCaptcha | **Turnstile** |
| Rate limit | Em memória, por IP, na API | **Regra de rate limit do WAF** na borda + lockout do ASP.NET Identity no login |
| Monitoramento | UptimeRobot no `/health` fixo; logs da aplicação sem severidade; nenhum alerta além do UptimeRobot; front sem relato de erro | Ver *Observabilidade*, abaixo |

**A "1 regra" do WAF.** O plano free da Cloudflare dá **uma** regra de rate limiting: uma
expressão de casamento (por exemplo, `starts_with(http.request.uri.path, "/api/auth/")`, que
cobre login, cadastro e reset juntos), contada por IP, com janela de 10 s e bloqueio de 10 s.
Ela segura rajadas (força bruta, robô), mas não faz limite de janela longa como os "5 cadastros
por hora" de hoje. Esse papel passa para o Turnstile, para a aprovação do ADMIN e para o lockout
de senha do Identity. Os números exatos do plano devem ser conferidos no painel na hora de
configurar.

### Observabilidade

Decidido em 2026-12-05, depois de conferir a produção. Os logs da v2 saem em texto puro, e o
Cloud Logging os grava sem severidade. A consulta `severity>=ERROR` não enxerga erro da
aplicação, então não dá para criar alerta por log. O `/health` responde `UP` fixo, e o
UptimeRobot fica verde com o banco fora do ar. Nada avisa falha de Job, e um erro de
renderização no front vira tela branca sem relato. A v2 fica como está (código congelado), e a
v3 nasce com:

| Peça | v3 |
|---|---|
| Logs | JSON no stdout com o campo `severity` e a exceção inteira numa entrada só, na API e no Job (formatter de console JSON do .NET, ajustado aos campos que o Cloud Logging lê) |
| Health | `/health` raso continua como probe do Cloud Run (olhar o banco ali derrubaria instâncias numa oscilação do Postgres); `/health/deep`, com `SELECT 1`, é o que o UptimeRobot consulta |
| Alertas (Cloud Monitoring, free tier) | erro da aplicação (`severity>=ERROR`); execução com falha do Job de ingest e do backup; pico de 5xx; orçamento do projeto |
| Erros do front | ErrorBoundary na raiz e `window.onerror`/`unhandledrejection` mandando para `POST /api/client-errors`, que registra em WARNING com rota, versão e mensagem, sem dado pessoal e com limite por IP |

Fica de fora, por não pagar o custo nesta escala: tracing distribuído (é um monolito), métricas
de aplicação além das do Cloud Run e APM pago. Sentry é a alternativa se o endpoint próprio de
erros do front não bastar. Os logs e o `/health/deep` entram no spike (#192), os alertas
precisam existir antes do corte (#201), e o relato de erro do front nasce com o esqueleto do
`web/`.

## 8. Modelo de dados

Um schema por módulo, sem FK entre schemas. A referência a outro módulo é um `uuid` simples
(`owner_id`, `work_id`, `user_id`).

| Schema | Tabelas |
|---|---|
| `identity` | `users`, `user_logins` (Google), `user_tokens` (TOTP), `roles`, `user_roles`, `invitations`, `refresh_tokens`, `password_reset_tokens` |
| `catalog` | `works`, `chapters`, `chapter_pages`, `tags`, `tag_categories`, `work_tags` |
| `reading` | `reading_progress`, `reading_history` |
| `engagement` | `ratings`, `reading_list` |
| `sourcing` | `tracked_works`, `tracked_work_languages`, `tracked_work_ignored_groups`, `source_chapters`, `source_leases`, `work_suggestions` |
| `feedback` | nenhuma (só e-mail) |

Saem: `volumes`, colunas de visibilidade, quota e submissão em `works`, e `volume_id` em
progresso e histórico. As tabelas do Identity usam nomes em snake_case configurados no EF, não
os `AspNet*` padrão.

A FK `works.owner_id → users RESTRICT` de hoje deixa de existir. A proteção que ela dava (não
apagar usuário com conteúdo) já vem da anonimização, que nunca apaga a linha.

Faltam na tabela do `identity` o pedido à espera de confirmação do e-mail e os códigos de
recuperação do 2FA. O plano da #196 decide onde cada um fica. O token do link de
confirmação e os códigos são guardados só como hash.

## 9. Migração (mesmo repositório, corte único)

1. **Emenda MAJOR da constituição** (2.0.0): stack .NET, módulos novos, regras da §4.3. Sem
   ela o Spec Kit barra os planos.
2. **Spike de infraestrutura** (antes de qualquer feature): API .NET mínima no Cloud Run
   atrás da Cloudflare, Pages com `_headers` e a Pages Function de `/api`, PUT pré-assinado no R2 com `Content-Length`,
   login Google, Job com Chromium. Valida as incertezas da §10.
3. **Construção por módulo**, uma spec por módulo em `specs/`, código em `server/` e `web/`,
   ao lado de `backend/` e `frontend/`, que seguem em produção.
4. **Script de migração de dados** (testado contra cópia do banco de produção):
   - usuários: o hash BCrypt vai como está. Um `IPasswordHasher` próprio confere BCrypt e
     devolve `SuccessRehashNeeded`, e o Identity regrava em PBKDF2 no primeiro login;
   - TOTP: a chave base32 de hoje (SHA-1, 6 dígitos, 30 s) é a mesma que o autenticador do
     Identity usa e vai para `user_tokens`;
   - refresh tokens não migram: todo mundo faz login de novo;
   - papel e situação: `READER` vira `USER`, e `INACTIVE` volta `ACTIVE`, inclusive quem foi
     desativado à mão, porque a v2 não guarda o motivo;
   - e-mail: toda conta chega como não confirmada, o que muda o vínculo com o Google (§6.1);
   - e-mail ou nome que só difere em maiúsculas: a v2 aceita, a v3 não. O script lista os pares
     antes do corte, sem descartar nenhum;
   - volume → capítulo: cada volume vira um capítulo `PAGES` com rótulo "Vol. N", com as
     páginas extraídas pelo Job, e o progresso do volume vira progresso do capítulo (página
     do PDF = página extraída);
   - arquivos GCS → R2: cópia única (Super Slurper da Cloudflare aceita GCS como origem).
5. **Janela de corte:** congela escrita, dump, migração, troca o DNS para Pages + API .NET.
6. **Rollback:** DNS de volta para o Java, que continua de pé com o banco antigo intacto
   (a v3 usa banco novo). Escrita feita na v3 depois do corte se perde no rollback, risco
   aceito pela escala.
7. Depois de uma semana estável: apaga `backend/`, `frontend/`, o bucket GCS e os serviços
   antigos, e reescreve ARCHITECTURE, DATABASE, DEPLOYMENT e DEVELOPMENT.

## 10. Trade-offs e riscos

| Item | Trade-off ou risco | Mitigação |
|---|---|---|
| R2 longe do Brasil | O R2 não tem location hint na América do Sul (conferir). Leitor no Brasil paga uns 100 ms a mais por página que no GCS de São Paulo | Prefetch do leitor já existe. Se incomodar: Worker na frente do R2 com Cache API (revisitar) |
| Egress GCP → R2 | O Job no Cloud Run grava páginas no R2: isso é egress pago do GCP acima de 1 GB/mês (algo como US$ 0,08–0,12/GB) | Na escala atual são centavos a poucos dólares. Medir no primeiro mês |
| Cópia GCS → R2 | Egress único do GCS, pago por GB | Medir o tamanho do bucket antes e decidir a janela |
| PUT com tamanho exato | Perde o intervalo de tamanho do GCS; o cliente declara o tamanho antes | `HEAD` no finalize confere de novo. Validar no spike que o R2 respeita o `Content-Length` assinado |
| PDF → imagem em .NET | Não há equivalente direto e maduro do PDFBox. PDFium via wrapper tem binário nativo na imagem | Escolher no spike. Plano B: `pdftoppm`/`mutool` por processo, como o `bsdtar` de hoje |
| Identity anêmico | Quebra o domínio rico no módulo Identity | Exceção declarada na constituição (§4.3) |
| React sem estrutura imposta | O front atual degringolou por isso: o React não impõe forma | As regras da §5.2 viram lint que falha o CI (boundaries, `max-lines`, `any`, contrato gerado), não só convenção |
| Pages Function em TypeScript | Um pedaço de borda fora do C# | Mora em `web/`, tem umas 15 linhas e nenhuma regra de negócio. Ali o projeto já é TypeScript |
| Contrato gerado do OpenAPI | O front depende de a API publicar um OpenAPI fiel (enums, nulos, ProblemDetails) | Spike gera o cliente cedo; DTO com tipo ambíguo é corrigido na API, não remendado no front |
| Postgres na e2-micro | Ponto único de falha | Já é assim hoje. Dump diário cifrado para o R2 pelo Job `buruna-db-backup` desde a #202 |
| Corte único | Big bang com rollback que perde escrita | Escala pequena, janela curta, banco antigo intacto |
| Reescrita total | Back e front ao mesmo tempo é muito trabalho antes do primeiro valor | Spike primeiro; módulos na ordem Identity → Catalog → Reading → Engagement → Sourcing |

## 11. O que revisitar se o Burūna crescer

- **Worker na frente do R2** para servir páginas com cache de CDN e sem URL assinada por página.
- **Banco gerenciado** (Neon, Supabase) quando a e2-micro ou o backup por Job virarem dor.
- **Cloudflare Queues + Containers** se a ideia de sair do GCP voltar; o recorte por módulo e o
  Job isolado já deixam essa troca localizada.
- **Rate limit de janela longa** (plano pago do WAF ou de volta na API) se aparecer abuso que o
  Turnstile não segura.
- **Redis: não por enquanto** (avaliado em 2026-12-05). Refresh token fica no Postgres: são
  poucas linhas, a consulta por hash indexado é barata e a revogação precisa ser durável. O
  access token é um JWT validado sem consulta. Limite por usuário logado (feedback, sugestão) é
  regra de domínio, contada no banco. O Redis entra se o rate limit de janela longa nas rotas
  anônimas voltar para a API (item acima) com mais de uma instância, ou se um cache medido
  mostrar ganho. Na e2-micro ele caberia (uns 10 MB), mas é mais um processo para manter.
