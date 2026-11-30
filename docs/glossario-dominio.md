# Glossário de Domínio — Burūna

> Linguagem ubíqua extraída do código real (agregados, Value Objects, enums, exceções de
> domínio e use cases), Fonte da verdade:
> `backend/src/main/java/com/buruna/{identity,work,reading,engagement,sourcing,admin}`.
> Ordenado por contexto; termos cross-contexto no topo.

---

## 1. Bounded Contexts

| Termo | Contexto | Definição |
|---|---|---|
| **Identity & Access** (`identity`) | — | Fusão de `auth`+`user`. Dono do agregado `User`, autenticação (JWT+refresh, TOTP), aprovação e política de inatividade. |
| **Catalog & Collection** (`work`) | — | Core domain. Um único agregado `Work` (VO `isPublic`) cobre catálogo público e coleção privada; `Chapter` é agregado próprio (a unidade de leitura), mais `Volume` (legado), `Tag`/`TagCategory`. |
| **Reading** (`reading`) | — | Supporting. Manifesto do capítulo, progresso por capítulo (página ou CFI), histórico e URL assinada de volume e livro. |
| **Sourcing** (`sourcing`) | — | Supporting. Import do MangaDex e dos sites do manga-downloader (ADR-54), sync do MangaDex: obras acompanhadas, versões de capítulo, lease do executor (§5.1). |
| **Engagement** (`engagement`) | — | Supporting. Avaliações (`Rating`) e lista de leitura (`ReadingList`). |
| **Administration** (`admin`) | — | Casca/orquestração, sem domínio próprio — controllers chamam use cases públicos dos outros contextos. |
| **Feedback** (`feedback`) | — | Módulo utilitário sem camadas: `POST /feedback` manda a mensagem do usuário por e-mail. |

---

## 2. Contexto `identity`

| Termo | Definição |
|---|---|
| **User** (agregado raiz) | Usuário da plataforma. Mutação só por método de negócio: `approve()`, `reject()`, `deactivate()`, `changeStatus()`, `anonymize()`, `changeRole()`, `changeQuota()`, `changePassword()`, `assignAvatar()`, `recordLogin()`, `startTotpSetup()`/`enableTotp()`/`disableTotp()`. |
| **UserStatus** (enum) | `PENDING` (aguardando aprovação) → `ACTIVE` (aprovado, uso normal) → `INACTIVE` (desativado por inatividade). `DELETED`: conta removida pelo dono e anonimizada (`anonymize()`); estado final, `changeStatus()` recusa sair dele. |
| **Role** (enum) | `READER` (leitor comum) < `COLLABORATOR` (cria obras no catálogo e edita ou remove as suas, com volumes e capítulos; promove obra da coleção privada) < `ADMIN` (edita qualquer obra, aprova usuários, revisa submissões e gerencia tags). Qualquer usuário autenticado, inclusive `READER`, tem coleção privada e pode submetê-la à revisão. |
| **Email** (VO) | E-mail validado por regex (`^[^@\s]+@[^@\s]+\.[^@\s]+$`) na construção; lança `InvalidEmailException` se inválido. |
| **Username** (VO) | Nome de usuário validado na construção; lança `InvalidUsernameException` se inválido. |
| **Quota** (VO, `identity`) | Cota de armazenamento em GB (`BigDecimal`), com `canFit(usedBytes, additionalBytes)`/`remaining(usedBytes)` em bytes (1 GiB = 1024³). Persistida como atributo do `User`; passada como primitivo para o contexto `work` (ADR-35) — **não** é o mesmo VO de `work.domain.Quota` (ver §3). |
| **RefreshToken** | Token de renovação de sessão; rotacionado a cada uso. Login novo apaga os anteriores (uma sessão por usuário), e reset de senha e deleção de conta apagam todos. |
| **PasswordResetToken** | Token de reset de senha, com expiração. |
| **InactivityPolicy** (domain service puro) | `decide(lastAccessAt, now) → NONE\|WARN\|DEACTIVATE`. Testável sem Spring. Limiares: **> 75 dias** sem acesso → `WARN`; **> 90 dias** → `DEACTIVATE` (exatamente 75 dias → `NONE`; exatamente 90 dias → `WARN`). `lastAccessAt` nulo → `NONE`, mas o `RunInactivityUseCase` passa o `createdAt` de quem nunca entrou, então essa pessoa também recebe aviso e desativação. |
| **InactivityDecision** (enum) | Resultado da `InactivityPolicy`: `NONE`, `WARN`, `DEACTIVATE`. |
| **2FA / TOTP** | Segundo fator via TOTP; `startTotpSetup`/`enableTotp`/`disableTotp` no agregado `User`. |
| **Captcha** | hCaptcha no registro (o login não tem); desligado quando `app.hcaptcha.secret` está vazio, o que só é aceito no profile `local`. |

---

## 3. Contexto `work` (Catalog & Collection — core domain)

| Termo | Definição |
|---|---|
| **Work** (agregado raiz) | Obra. Um único agregado cobre **público** (catálogo) e **privado** (coleção do dono), distinguido por `isPublic`. Contém `Volume` por composição (cascade/orphanRemoval). Métodos de negócio: `submitForApproval()`, `approve(reviewerId)`, `reject(reviewerId, reason)`, `promoteToPublic()`. |
| **Volume** (entidade interna) | Arquivo (PDF ou imagem, conforme `WorkFormat`) de um número dentro de um `Work`. Identidade por (work, `VolumeNumber`); só mutável através do agregado `Work` (invariante de número único). |
| **Chapter** (agregado raiz) | Capítulo: a unidade de leitura (ADR-44). Referencia a `Work` por `workId`, sem carregá-la. Tem idioma, número opcional ou rótulo, tipo (`ChapterKind`) e status (`ChapterStatus`). Métodos: `register()` (nasce `PROCESSING`), `publishPages()` (páginas de 1 a N, sem buraco), `fail()`. Número único por (obra, idioma) é regra do `RegisterChapterUseCase`, sob lock na obra (ADR-53). Convive com `Volume` até a migração do legado. |
| **ChapterPage** (embutido) | Página de um capítulo de imagens: posição (a partir de 1), objeto no storage, variante opcional de economia de dados, largura e altura (para o leitor reservar espaço). |
| **ChapterKind** (enum) | `PAGES` (imagens por página: mangá, manhwa) e `FILE` (arquivo único: livro em PDF ou EPUB). O formato da obra decide (`Work.chapterKindFor`): `LIVRO` aceita PDF e EPUB como `FILE`; quadrinhos aceitam CBZ, CBR e PDF como `PAGES`. |
| **Edição de livro** | Um capítulo-arquivo (`FILE`) de uma obra `LIVRO`, sem número: o rótulo é o nome da edição (ex.: "Penguin, 2015") e o crédito é a tradução. Um idioma pode ter várias edições. |
| **ChapterFileFormat** (enum) | Formato de um capítulo-arquivo: `PDF` (lido por páginas, com o total vindo do servidor) ou `EPUB` (lido por posição, CFI + andamento). |
| **ChapterStatus** (enum) | `PROCESSING` (conteúdo sendo extraído ou baixado) → `PUBLISHED` (visível) ou `FAILED` (não ocupa o número; dá para tentar de novo). `UNPUBLISHED`: reservado para capítulo tirado do ar sem apagar; nenhum fluxo leva a ele ainda. |
| **ChapterNumber** (VO) | Número do capítulo: decimal >= 0 com até 2 casas (10.5 existe). 10 e 10.0 são o mesmo número. |
| **Language** (VO) | Idioma do capítulo como tag BCP 47 normalizada (`pt-br` → `pt-BR`). Códigos próprios de uma fonte externa são traduzidos por quem integra a fonte. |
| **Owner** | Usuário dono de um `Work` privado (referenciado por UUID — nunca a entidade `User`, ADR-35/ADR-39). |
| **Promote** | `COLLABORATOR`+ move o **próprio** `Work` privado direto para público via `promoteToPublic()` — caminho direto, sem revisão. |
| **Submission** | Qualquer usuário `ACTIVE` pede publicação via `submitForApproval()`; um `ADMIN` decide com `approve()`/`reject()`. Dois caminhos (promote × submit→approve) coexistem por decisão de domínio. |
| **WorkSubmissionStatus** (enum) | `PENDING` (aguardando revisão), `APPROVED` (aprovado por um `ADMIN`; a obra vira pública) e `REJECTED` (recusado, com `rejectionReason`). `null` = sem submissão: nunca submetido, ou promovido direto por `promoteToPublic()`, que encerra uma submissão aberta sem status. Obra pública tem sempre `APPROVED` ou `null`. `APPROVED` entrou na V24; a V25 marcou as aprovações anteriores (público + `reviewedAt` preenchido). |
| **WorkStatusOrigin** (enum) | Status da obra na fonte original: `ONGOING`, `COMPLETED`, `HIATUS`, `CANCELLED`. |
| **WorkStatusSite** (enum) | Status da publicação **no Burūna**: `COMPLETE` (todos os volumes disponíveis), `INCOMPLETE`. |
| **WorkFormat** (enum) | `MANGA`, `MANHWA`, `MANHUA`, `WEBTOON`, `ONESHOT`, `LIVRO`. |
| **Tag** / **TagCategory** | Reference data administrada por `ADMIN`; `Work` referencia `Tag` por id. |
| **Slug** (VO) | Identificador amigável de URL do `Work`, normalizado a partir do título; unicidade resolvida via callback do use case (`resolveSlugConflict`), sem domain service à parte. |
| **VolumeNumber** (VO) | Número de volume validado (`InvalidVolumeNumberException` se inválido); garante unicidade dentro do agregado `Work`. |
| **FileHash** (VO) | Hash do arquivo de um volume; usado para detectar duplicidade entre público e privado (`PublicVolumeConflictException`). |
| **Quota** (VO, `work`) | Cota de coleção privada em bytes: `Quota.of(limitGb, usedBytes)`, com `canFit(additionalBytes)`/`remaining()`. Limite chega como primitivo (`BigDecimal`) vindo do `User` de `identity`; consumo é somado das tabelas do próprio contexto `work`. Puro, testável em JUnit. Distinto do VO homônimo em `identity` (§2) — cada contexto modela sua própria cota, sem importar o domínio do outro. |
| **Signed URL** | URL temporária (GCS) para upload e leitura sem passar pelo backend. Upload: 15 min; PDF de volume: 30 min; capa: 1 h; páginas de capítulo: janela de 1 h (vale de 1 a 2 h). Ver [DEPLOYMENT.md §3](DEPLOYMENT.md#3-urls-assinadas-do-gcs-v4). |
| **Upload em 2 fases** | `GenerateVolumeUploadUrlUseCase` (URL assinada de PUT) → `FinalizeVolumeUseCase` (confirma e persiste metadados). Existe em par público/privado. |
| **Ingest** | Extração das páginas de um capítulo enviado (CBZ, CBR ou PDF; livro em PDF ou EPUB é guardado inteiro), fora da requisição, no Cloud Run Job `buruna-ingest` (ADR-48). O capítulo fica `PROCESSING` até virar `PUBLISHED` ou `FAILED` com o motivo. Falha transitória mantém o arquivo e permite retry; arquivo inválido o descarta. |
| **ChapterObjectName** (VO) | Nomes dos objetos de um capítulo no storage: `pending/chapters/{workId}/{uuid}.{cbz\|cbr\|pdf\|epub}` (upload), `chapter-sources/...` (arquivo guardado até a extração) e `chapters/{chapterId}/{posição}.{ext}` (páginas). Mesmo vínculo à obra do `VolumeObjectName` (ADR-40). |
| **Catálogo público** | Mangás com `isPublic = true`; listagem paginada, busca/filtro por tags (two-step). |
| **Coleção privada** | Mangás com `isPublic = false`, visíveis só ao `Owner`; sujeita a `Quota` e candidata a `promote`/`submit`. |

**Exceções de domínio notáveis:** `WorkAlreadyPublicException`, `WorkAlreadySubmittedException`, `SubmissionNotPendingException`, `PublicTitleConflictException`, `PublicVolumeConflictException`, `DuplicateVolumeException`, `InsufficientStorageQuotaException`.

**Use cases (recorte, `work/application/`):** `CreatePrivateWorkUseCase`, `CreatePublicWorkUseCase`, `CatalogQueryUseCase`, `SubmitForApprovalUseCase`, `ReviewSubmissionUseCase`, `PromoteWorkUseCase`, `GenerateVolumeUploadUrlUseCase`/`FinalizeVolumeUseCase` (privado) e equivalentes públicos, `DeletePrivateCollectionForUserUseCase` (em `application/maintenance`, consumido pelo job de inatividade de `identity` sem acoplamento reverso — ADR-35).

---

## 4. Contexto `reading` (simplificado)

| Termo | Definição |
|---|---|
| **ReadingProgress** (agregado raiz) | Página atual de um usuário num `Volume` (legado) ou num `Chapter`: exatamente um dos dois. Um registro por (user, volume) ou (user, chapter), com upsert. No capítulo, o total de páginas vem do servidor. |
| **ReadingHistory** | Registro de acesso de leitura (view count / histórico), gravado no mesmo fluxo da URL assinada. |
| **Signed URL de leitura** | `GET /reader/{volumeId}/url`; expira em 30 min; incrementa `view_count` e grava `ReadingHistory` no mesmo fluxo. |

---

## 5. Contexto `engagement` (simplificado)

| Termo | Definição |
|---|---|
| **Rating** (agregado raiz) | Avaliação 1–5 de um usuário sobre uma `Work` pública; um por (user, work); alimenta `avgRating`/`ratingCount` do `Work` (recálculo síncrono, cross-aggregate — ADR-34). |
| **Score** (VO) | Nota 1–5; lança `ScoreOutOfRangeException` fora do intervalo. |
| **ReadingList** (agregado raiz) | Item de lista de leitura de um usuário para um `Work`; um por (user, work). |
| **ReadingStatus** (enum) | `WANT_TO_READ`, `READING`, `COMPLETED`, `DROPPED`. |

---

## 5.1 Contexto `sourcing` (importação de fonte externa)

| Termo | Definição |
|---|---|
| **TrackedWork** (agregado raiz) | Obra do Burūna acompanhada numa fonte (`source` + `externalId`), com os idiomas acompanhados e o grupo preferido de cada um. `ACTIVE` ou `PAUSED` (à mão, ou sozinha depois de 8 falhas seguidas, `FAILURES_BEFORE_PAUSE`). Um por obra da fonte, checado sob lock (ADR-53). |
| **SourceChapter** (agregado raiz) | Uma versão de capítulo na fonte: o mesmo número pode ter uma por grupo. `PENDING` (escolhida, a baixar), `READY` (virou capítulo), `FAILED`, `IGNORED` (outra versão do número foi escolhida). |
| **ChapterSelection** | Regra de escolha da versão: grupo preferido, senão a publicada mais recentemente; sem número, concorrem as versões do mesmo volume e título; número com versão baixada não troca sozinho. |
| **SourceLease** | Um executor por fonte: quem segura o lease baixa dela, e o renova a cada capítulo. |
| **Rodada** | Uma execução do `SourcingRunner`: lista as obras novas e baixa as versões pendentes até não sobrar nada. |
| **Sync** | Rodada disparada pelo Scheduler a cada 3 h que verifica todas as obras ativas (ADR-49). |
| **Aviso** (`SourceAlert`) | O que pede decisão do ADM: versão que falhou de vez (depois de 3 tentativas, `SourceChapter.MAX_ATTEMPTS`), removida na fonte, páginas trocadas, versão do grupo preferido disponível. |
| **Grupo ignorado** | Grupo cujas versões não entram numa obra; ignorar apaga os capítulos que vieram dele. |
| **Troca de páginas** | Outra versão (ou a mesma, corrigida) substitui as páginas de um capítulo sem mudar o id, mantendo o progresso de quem lê. |

---

## 6. Conceitos transversais

| Termo | Definição |
|---|---|
| **actorId** | UUID do usuário autenticado, passado como primitivo para a `application` — nunca a entidade `User` de `identity` cruza para outro contexto (ADR-35/ADR-39). |
| **Ownership** | Regra "o recurso pertence ao actorId" verificada na `application` (não no `@PreAuthorize`, que cobre só RBAC). |
| **RBAC na borda** | `@PreAuthorize` no controller decide **papel** (`Role`); a `application` decide **posse** (ownership) via query/`actorId`. |
| **Exceção de domínio pura** | Estende `DomainException` com um `DomainErrorType`, sem `HttpStatus` (ADR-33); tradução para HTTP só no `GlobalExceptionHandler`. |
| **Domain service** | Só quando a lógica não pertence a uma entidade e precisa de I/O (ex.: `QuotaService`, `SlugAllocator` em `work/application` — a parte pura fica no VO/policy, a parte com repositório fica na `application`). |

---

## 7. Políticas de negócio nomeadas

| Política | Regra |
|---|---|
| **Inatividade** | > 75 dias sem acesso → aviso por e-mail; > 90 dias → desativação (`UserStatus.INACTIVE`) + apagar coleção privada (`DeletePrivateCollectionForUserUseCase`). Ver `InactivityPolicy` (§2). |
| **Promoção direta** | `COLLABORATOR`+ pode promover o próprio privado sem revisão (`promoteToPublic()`). |
| **Submissão com revisão** | Qualquer `ACTIVE` pode submeter; só `ADMIN` aprova/rejeita. Ambos os caminhos coexistem, por decisão de domínio. |
| **Conflito de publicação** | A promoção direta falha se já existe título público igual (`PublicTitleConflictException`) ou hash de arquivo já público (`PublicVolumeConflictException`). A aprovação de submissão não faz essa checagem: quem revisa decide. |
