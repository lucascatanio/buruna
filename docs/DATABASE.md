# Banco de dados

> PostgreSQL, migrations via Flyway. Para infraestrutura de onde o banco roda, veja
> [DEPLOYMENT.md](DEPLOYMENT.md). Vocabulário de domínio (o que cada campo/enum
> significa): [`docs/glossario-dominio.md`](glossario-dominio.md).

## 1. Diagrama de entidades

Tirado do schema com todas as migrations aplicadas (V1–V37). Cada coluna traz o tipo e,
quando é o caso, `PK`, `FK` ou `UK` (UNIQUE de uma coluna só); "opcional" é coluna que
aceita nulo. UNIQUE composto, índices e `CHECK` estão no §2.

```mermaid
erDiagram
    users ||--o{ refresh_tokens : "user_id"
    users ||--o{ password_reset_tokens : "user_id"
    users ||--o{ works : "owner_id"
    users |o--o{ works : "reviewed_by"
    users ||--o{ volumes : "uploaded_by"
    works ||--o{ volumes : "work_id"
    users ||--o{ chapters : "uploaded_by"
    works ||--o{ chapters : "work_id"
    chapters ||--o{ chapter_pages : "chapter_id"
    tag_categories ||--o{ tags : "category_id"
    tags ||--o{ work_tags : "tag_id"
    works ||--o{ work_tags : "work_id"
    chapters |o--o{ reading_progress : "chapter_id"
    users ||--o{ reading_progress : "user_id"
    volumes |o--o{ reading_progress : "volume_id"
    chapters |o--o{ reading_history : "chapter_id"
    users ||--o{ reading_history : "user_id"
    volumes |o--o{ reading_history : "volume_id"
    users ||--o{ ratings : "user_id"
    works ||--o{ ratings : "work_id"
    users ||--o{ reading_list : "user_id"
    works ||--o{ reading_list : "work_id"
    users ||--o{ tracked_works : "created_by"
    works ||--o{ tracked_works : "work_id"
    tracked_works ||--o{ tracked_work_languages : "tracked_work_id"
    tracked_works ||--o{ tracked_work_ignored_groups : "tracked_work_id"
    chapters |o--o{ source_chapters : "chapter_id"
    chapters |o--o{ source_chapters : "replaces_chapter_id"
    tracked_works ||--o{ source_chapters : "tracked_work_id"

    users {
        uuid id PK
        varchar email UK
        varchar username UK
        varchar password_hash
        varchar avatar_url "opcional"
        text presentation_message
        user_role role
        user_status status
        numeric quota_gb
        timestamptz last_access_at "opcional"
        timestamptz created_at
        timestamptz updated_at
        varchar totp_secret "opcional"
        boolean totp_enabled
        bigint totp_last_used_step "opcional"
        integer totp_failed_attempts
        timestamptz totp_locked_until "opcional"
    }
    refresh_tokens {
        uuid id PK
        varchar token UK
        uuid user_id FK
        timestamptz expires_at
        timestamptz created_at
    }
    password_reset_tokens {
        uuid id PK
        uuid user_id FK
        varchar token UK
        timestamptz expires_at
        timestamptz used_at "opcional"
        timestamptz created_at
    }
    works {
        uuid id PK
        varchar slug UK
        varchar title
        text alternative_titles "opcional"
        text synopsis "opcional"
        varchar cover_url "opcional"
        work_format format
        varchar origin_country "opcional"
        work_status_origin status_origin
        work_status_site status_site
        integer year "opcional"
        text content_warnings "opcional"
        numeric avg_rating
        integer rating_count
        integer view_count
        boolean is_public
        uuid owner_id FK
        timestamptz created_at
        timestamptz updated_at
        work_submission_status submission_status "opcional"
        text rejection_reason "opcional"
        timestamptz submitted_at "opcional"
        uuid reviewed_by FK
        timestamptz reviewed_at "opcional"
        integer anilist_id "opcional"
    }
    volumes {
        uuid id PK
        uuid work_id FK
        integer volume_number
        varchar file_url
        varchar file_hash
        bigint file_size_bytes
        uuid uploaded_by FK
        timestamptz created_at
    }
    chapters {
        uuid id PK
        uuid work_id FK
        varchar language
        numeric number "opcional"
        varchar label "opcional"
        varchar title "opcional"
        varchar scanlation_group "opcional"
        chapter_kind kind
        chapter_status status
        text failure_reason "opcional"
        uuid uploaded_by FK
        timestamptz published_at "opcional"
        timestamptz created_at
        timestamptz updated_at
        varchar source_object_name "opcional"
        bigint source_size_bytes "opcional"
        varchar file_object_name "opcional"
        chapter_file_format file_format "opcional"
        bigint file_size_bytes "opcional"
        integer file_page_count "opcional"
    }
    chapter_pages {
        uuid chapter_id PK, FK
        integer page_index PK
        varchar object_name
        varchar data_saver_object_name "opcional"
        integer width
        integer height
        bigint size_bytes
    }
    tags {
        uuid id PK
        varchar name
        varchar slug UK
        uuid category_id FK
        timestamptz created_at
        timestamptz deleted_at "opcional"
    }
    tag_categories {
        uuid id PK
        varchar name UK
        timestamptz created_at
    }
    work_tags {
        uuid work_id PK, FK
        uuid tag_id PK, FK
    }
    reading_progress {
        uuid id PK
        uuid user_id FK
        uuid volume_id FK
        integer current_page
        timestamptz updated_at
        integer total_pages "opcional"
        uuid chapter_id FK
        text position "opcional"
        numeric percent "opcional"
    }
    reading_history {
        uuid id PK
        uuid user_id FK
        uuid volume_id FK
        timestamptz read_at
        uuid chapter_id FK
    }
    ratings {
        uuid id PK
        uuid user_id FK
        uuid work_id FK
        integer score
        timestamptz created_at
    }
    reading_list {
        uuid id PK
        uuid user_id FK
        uuid work_id FK
        reading_list_status status
        timestamptz updated_at
    }
    tracked_works {
        uuid id PK
        uuid work_id FK
        external_source source
        varchar external_id
        tracked_work_status status
        timestamptz last_checked_at "opcional"
        timestamptz last_success_at "opcional"
        integer consecutive_failures
        text last_error "opcional"
        uuid created_by FK
        timestamptz created_at
        timestamptz updated_at
        boolean listing_requested
        timestamptz paused_at "opcional"
        text paused_reason "opcional"
        text listing_notice "opcional"
    }
    tracked_work_languages {
        uuid tracked_work_id PK, FK
        varchar language PK
        varchar preferred_group_id "opcional"
        varchar preferred_group_name "opcional"
        varchar source_language "opcional"
    }
    tracked_work_ignored_groups {
        uuid tracked_work_id PK, FK
        varchar group_id PK
        varchar group_name "opcional"
    }
    source_chapters {
        uuid id PK
        uuid tracked_work_id FK
        varchar external_id
        varchar language
        varchar number "opcional"
        varchar volume "opcional"
        varchar title "opcional"
        varchar group_ids "opcional"
        varchar group_names "opcional"
        integer page_count
        timestamptz published_at "opcional"
        timestamptz external_updated_at "opcional"
        source_chapter_state state
        uuid chapter_id FK
        text last_error "opcional"
        timestamptz created_at
        timestamptz updated_at
        integer attempts
        timestamptz failed_at "opcional"
        timestamptz removed_at_source "opcional"
        timestamptz source_update_detected_at "opcional"
        uuid replaces_chapter_id FK
    }
    source_leases {
        external_source source PK
        varchar holder "opcional"
        timestamptz locked_until "opcional"
        timestamptz last_digest_at "opcional"
    }
```

- `volumes` é o modelo legado, até a migração para capítulos (#127). O `file_hash` é o MD5
  que o GCS calcula no upload, lido dos metadados do objeto no finalize.
- `chapters.work_id` tem FK no banco, mas o agregado `Chapter` guarda só o `workId` (UUID),
  sem associação JPA com `Work` ([ADR-44](ARCHITECTURE.md#adr-44)).
- `reading_progress` e `reading_history` apontam para um volume **ou** um capítulo, nunca
  os dois (`CHECK` no §2).
- `source_chapters` guarda uma versão por grupo de cada capítulo da fonte; `chapter_id`
  aponta para o capítulo criado, e `replaces_chapter_id` para o que a versão nova substitui.
- `source_leases` tem uma linha por fonte: o executor da rodada e o último e-mail diário.

## 2. Constraints e índices relevantes

| Tabela                | Constraint / Índice                          | Observação                          |
|-----------------------|------------------------------------------------|--------------------------------------|
| users                 | UNIQUE(email), UNIQUE(username)                |                                       |
| works                 | UNIQUE(slug)                                   | Slug gerado com sufixo em conflito   |
| works                 | INDEX(owner_id)                                | Coleção privada por dono             |
| works                 | INDEX(anilist_id)                              | V36 — sem UNIQUE: o import de site acha por ele a obra que já existe ([ADR-53](ARCHITECTURE.md#adr-53), [ADR-54](ARCHITECTURE.md#adr-54)) |
| volumes               | UNIQUE(work_id, volume_number)                 | Por obra, não global                 |
| volumes               | INDEX(work_id), INDEX(file_hash)               | `file_hash`: busca por duplicata no promote |
| chapters              | INDEX(work_id, language, number), CHECK(number OR label) | V28 — sem UNIQUE: número único por obra e idioma é regra da aplicação, sob lock na obra ([ADR-53](ARCHITECTURE.md#adr-53)) |
| chapter_pages         | PK(chapter_id, page_index)                     | V28 — páginas de um capítulo de imagens |
| tags                  | UNIQUE(slug)                                   |                                       |
| tag_categories        | UNIQUE(name)                                   |                                       |
| work_tags             | PK(work_id, tag_id), INDEX(tag_id)             | Composite PK; o índice serve o filtro por tag |
| reading_progress      | UNIQUE(user_id, volume_id), UNIQUE(user_id, chapter_id) | Upsert de progresso; a de capítulo veio na V30 |
| reading_progress      | CHECK(volume_id XOR chapter_id)                | V30 — progresso por capítulo, convivendo com o de volume |
| reading_progress      | CHECK(total_pages nulo ou ≥ 1, e current_page ≤ total_pages) | V23 — `total_pages` fica nulo até o leitor informar |
| reading_progress      | CHECK(percent nulo ou entre 0 e 1)             | V31 — andamento do EPUB              |
| reading_history       | INDEX(user_id), INDEX(volume_id), INDEX(chapter_id), CHECK(volume_id XOR chapter_id) | V16 (volume_id) e V30 (chapter_id) |
| reading_list          | UNIQUE(user_id, work_id)                       |                                       |
| ratings               | UNIQUE(user_id, work_id), INDEX(work_id), CHECK(score 1–5) | Uma avaliação por usuário por obra   |
| refresh_tokens        | UNIQUE(token), INDEX(user_id)                  | V22 — `token` é o SHA-256 hex, não o valor em claro |
| password_reset_tokens | UNIQUE(token), INDEX(user_id), INDEX(token)    | V18 — o INDEX(token) repete o índice do UNIQUE |
| tracked_works         | INDEX(source, external_id), INDEX(work_id)     | V32 — sem UNIQUE: uma obra por id externo, checado sob lock no lease (ADR-53) |
| source_chapters       | INDEX(tracked_work_id, external_id), INDEX(state, tracked_work_id) | V32 — sem UNIQUE: uma versão por id externo, checada sob lock na obra acompanhada |
| tracked_work_languages | PK(tracked_work_id, language)                 | V32 |
| tracked_work_ignored_groups | PK(tracked_work_id, group_id)            | V33 |
| source_leases         | PK(source)                                     | Linha do MANGADEX semeada na V32; a do MANGA_DOWNLOADER na V35 |

`ON DELETE` das FKs: `CASCADE` do pai para os filhos (`works` → volumes, capítulos,
avaliações, lista, tags da obra e obras acompanhadas; `users` → tokens de refresh,
progresso, histórico, lista e avaliações; `chapters` e `volumes` → progresso e histórico, e `chapters` → páginas;
`tracked_works` → idiomas, grupos ignorados e versões). `RESTRICT` onde a linha guarda autoria
ou classificação: `works.owner_id`, `volumes.uploaded_by`, `chapters.uploaded_by`,
`tracked_works.created_by`, `tags.category_id` e `work_tags.tag_id`. `SET NULL` em
`source_chapters.chapter_id` e `replaces_chapter_id`. Sem ação (`NO ACTION`) em
`works.reviewed_by` e `password_reset_tokens.user_id`.

Por que nem toda FK tem índice: [ADR-09](ARCHITECTURE.md#adr-09).
Por que `volumes` não tem mais `UNIQUE(file_hash)` global: [ADR-17](ARCHITECTURE.md#adr-17)
e [ADR-18](ARCHITECTURE.md#adr-18).

## 3. Migrations Flyway (V1–V37)

> Verificado em `backend/src/main/resources/db/migration/` — atualize esta tabela ao
> adicionar uma migration nova.

| Versão | Descrição                                                        |
|--------|-------------------------------------------------------------------|
| V1     | Tabela users (enums role, status)                                  |
| V2     | Tabela refresh_tokens                                              |
| V3     | Tabela tag_categories                                              |
| V4     | Tabela tags (soft delete com deleted_at)                           |
| V5     | Tabela mangas (enums format, status_origin, status_site)           |
| V6     | Tabela manga_tags (junction)                                       |
| V7     | Tabela volumes                                                     |
| V8     | Tabela reading_progress                                            |
| V9     | Tabela reading_history                                             |
| V10    | Tabela reading_list (enum status)                                  |
| V11    | Tabela ratings (check score 1–5)                                   |
| V12    | Seed: categorias de tags                                           |
| V13    | Seed: 52 tags iniciais                                             |
| V14    | Adicionou UNIQUE(file_hash) em volumes                             |
| V15    | Removeu UNIQUE(file_hash) — mangás privados podem ter mesmo hash   |
| V16    | Adicionou INDEX(volume_id) em reading_history                      |
| V17    | Adicionou colunas totp_secret e totp_enabled em users              |
| V18    | Tabela password_reset_tokens (reset de senha)                      |
| V19    | Adicionou valor `LIVRO` ao enum manga_format                       |
| V20    | Enum manga_submission_status (PENDING, REJECTED) e colunas de submissão/revisão em mangas (submission_status, rejection_reason, submitted_at, reviewed_by, reviewed_at) |
| V21    | Colunas totp_last_used_step, totp_failed_attempts, totp_locked_until em users (força bruta e replay de TOTP) |
| V22    | Apaga refresh_tokens e password_reset_tokens (valores em claro descartados) e encolhe refresh_tokens.token para VARCHAR(64) — os dois passam a guardar SHA-256 hex (ADR-41) |
| V23    | Coluna total_pages em reading_progress (nula para progressos antigos) e CHECK de página dentro do total |
| V24    | Adicionou valor `APPROVED` ao enum manga_submission_status                         |
| V25    | Backfill: aprovados antigos (público + reviewed_at, status nulo) → `APPROVED`; público com `PENDING`/`REJECTED` (promovido com submissão aberta) → status e motivo nulos |
| V26    | Adicionou valor `DELETED` ao enum user_status (conta anonimizada)                  |
| V27    | Renomeia mangas → works, manga_tags → work_tags, colunas manga_id → work_id, tipos enum manga_* → work_* e constraints/índices ([ADR-45](ARCHITECTURE.md#adr-45)) |
| V28    | Tabelas chapters e chapter_pages, enums chapter_kind e chapter_status ([ADR-44](ARCHITECTURE.md#adr-44)) |
| V29    | Colunas source_object_name e source_size_bytes em chapters: arquivo enviado guardado até a extração das páginas ([ADR-48](ARCHITECTURE.md#adr-48)) |
| V30    | reading_progress e reading_history ganham chapter_id (volume_id passa a ser opcional; CHECK de exatamente um dos dois) e UNIQUE(user_id, chapter_id) no progresso ([ADR-21](ARCHITECTURE.md#adr-21), atualização) |
| V31    | Capítulo-arquivo (livro): chapters.file_object_name, file_format (enum chapter_file_format: PDF, EPUB), file_size_bytes, file_page_count; reading_progress.position (CFI) e percent (0 a 1) para EPUB ([ADR-44](ARCHITECTURE.md#adr-44), [ADR-21](ARCHITECTURE.md#adr-21)) |
| V32    | Contexto sourcing: tracked_works (enum external_source, tracked_work_status), tracked_work_languages, source_chapters (enum source_chapter_state), source_leases com a linha do MANGADEX ([ADR-47](ARCHITECTURE.md#adr-47)). Sem UNIQUE em (fonte, id externo) (ADR-53) |
| V33    | Sync (ADR-49): tracked_works.listing_requested, paused_at, paused_reason; tracked_work_ignored_groups; source_chapters.attempts, failed_at, removed_at_source, source_update_detected_at, replaces_chapter_id; source_leases.last_digest_at |
| V34    | Fonte MANGA_DOWNLOADER no enum external_source ([ADR-54](ARCHITECTURE.md#adr-54)); tracked_works.external_id e source_chapters.external_id sobem para 500 (a URL da série e o id do capítulo no site); tracked_work_languages.source_language (código do idioma no site) |
| V35    | Linha do MANGA_DOWNLOADER em source_leases (migration própria: o valor novo do enum não pode ser usado na transação que o cria) |
| V36    | works.anilist_id com índice comum, sem UNIQUE (ADR-53): o import de site acha por ele a obra que já existe (ADR-54) |
| V37    | tracked_works.listing_notice: aviso da última listagem, quando um idioma acompanhado volta sem capítulos e o site lista outros (#142) |

> Valores de enum novos (`ALTER TYPE ... ADD VALUE`) não podem ser usados na mesma
> transação em que foram criados, e o Flyway roda cada migration numa transação: um backfill
> que use o valor novo vai numa migration separada (ex.: V24 + V25).

## 4. Convenções de schema

As regras de schema (IDs, timestamps, soft delete, nome e imutabilidade das migrations)
estão na [constituição, padrões técnicos](../.specify/memory/constitution.md#padrões-técnicos).
Como o schema está hoje:

- IDs `UUID` com default `gen_random_uuid()`. As tabelas de junção (`work_tags`,
  `chapter_pages`, `tracked_work_languages`, `tracked_work_ignored_groups`) e
  `source_leases` usam chave natural.
- `created_at` e `updated_at` nos agregados que mudam: `users`, `works`, `chapters`,
  `tracked_works` e `source_chapters`. As tabelas mais antigas têm só uma das duas:
  `tags`, `tag_categories`, `ratings`, `volumes`, `refresh_tokens` e
  `password_reset_tokens` só `created_at`; `reading_list` e `reading_progress` só
  `updated_at`; `reading_history` só `read_at`.
- Soft delete só em `tags` (`deleted_at`). Conta removida pelo dono não é apagada: é
  anonimizada e fica com `UserStatus.DELETED`.
- Enums do domínio guardados como `ENUM` nativo do Postgres, não como string livre.
- `alternative_titles` e `content_warnings` em `works` são `TEXT` com JSON serializado,
  não `TEXT[]` nativo — ver [ADR-11](ARCHITECTURE.md#adr-11).
