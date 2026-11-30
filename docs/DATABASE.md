# Banco de dados

> PostgreSQL, migrations via Flyway. Para infraestrutura de onde o banco roda, veja
> [DEPLOYMENT.md](DEPLOYMENT.md). Vocabulário de domínio (o que cada campo/enum
> significa): [`docs/glossario-dominio.md`](glossario-dominio.md).

## 1. Diagrama de entidades

```
User ──────────────────< Work (owner_id)
                         │
                         ├──< Volume (legado, até a migração para capítulos)
                         │     └── file_url (objectName no GCS)
                         │         file_hash (MD5 via metadados GCS)
                         │
                         ├──< Chapter (work_id, sem FK de agregado: ADR-44)
                         │     ├── language, number?, label?, kind (PAGES | FILE), status
                         │     ├── file_* (só no livro: PDF ou EPUB inteiro)
                         │     └──< ChapterPage (chapter_pages: posição, objectName, versão leve?, largura, altura)
                         │
                         ├──< TrackedWork (sourcing: obra acompanhada no MangaDex)
                         │     ├──< TrackedLanguage (idioma + grupo preferido)
                         │     ├──< IgnoredGroup
                         │     └──< SourceChapter (uma versão por grupo; chapter_id → Chapter)
                         │
                         └──>──< Tag (via WorkTag)
                                  └──> TagCategory

Tag >──────────────────── TagCategory

SourceLease (uma linha por fonte: executor único, último e-mail diário)

User ──< ReadingProgress >────── Volume | Chapter
User ──< ReadingHistory  >────── Volume | Chapter
User ──< ReadingList     >────── Work
User ──< Rating          >────── Work
User ──< RefreshToken
User ──< PasswordResetToken
```

## 2. Constraints e índices relevantes

| Tabela                | Constraint / Índice                          | Observação                          |
|-----------------------|------------------------------------------------|--------------------------------------|
| users                 | UNIQUE(email), UNIQUE(username)                |                                       |
| works                 | UNIQUE(slug)                                   | Slug gerado com sufixo em conflito   |
| volumes               | UNIQUE(work_id, volume_number)                 | Por obra, não global                 |
| volumes               | INDEX(file_hash)                               | Busca por duplicata no promote       |
| work_tags             | PK(work_id, tag_id)                            | Composite PK                         |
| reading_progress      | UNIQUE(user_id, volume_id)                     | Upsert de progresso                  |
| reading_list          | UNIQUE(user_id, work_id)                       |                                       |
| ratings               | UNIQUE(user_id, work_id)                       | Uma avaliação por usuário por obra   |
| refresh_tokens        | INDEX(user_id)                                 | Lookup de tokens por usuário         |
| reading_history       | INDEX(user_id), INDEX(volume_id)               | V16 adicionou index em volume_id     |
| users                 | totp_secret, totp_enabled                      | V17 — colunas para 2FA TOTP          |
| password_reset_tokens | UNIQUE(token), INDEX(user_id), INDEX(token)    | V18 — tokens de reset de senha       |
| works                 | submission_status, rejection_reason, submitted_at, reviewed_by, reviewed_at | V20 — fluxo de submissão/revisão |
| users                 | totp_last_used_step, totp_failed_attempts, totp_locked_until | V21 — força bruta e replay de TOTP |
| refresh_tokens        | token VARCHAR(64)                              | V22 — SHA-256 hex do token, não mais o valor em claro |
| reading_progress      | total_pages, CHECK(current_page <= total_pages) | V23 — total de páginas do volume (nulo até o leitor informar) |
| chapters              | INDEX(work_id, language, number), CHECK(number OR label) | V28 — sem UNIQUE: número único por obra e idioma é regra da aplicação, sob lock na obra ([ADR-53](ARCHITECTURE.md#adr-53)) |
| chapter_pages         | PK(chapter_id, page_index)                     | V28 — páginas de um capítulo de imagens |
| reading_progress      | UNIQUE(user_id, chapter_id), CHECK(volume_id XOR chapter_id) | V30 — progresso por capítulo, convivendo com o de volume |
| reading_history       | INDEX(chapter_id), CHECK(volume_id XOR chapter_id) | V30 |
| reading_progress      | position, percent CHECK(0..1)                  | V31 — posição (CFI) e andamento do EPUB |
| tracked_works         | INDEX(source, external_id), INDEX(work_id)     | V32 — sem UNIQUE: uma obra por id externo, checado sob lock no lease (ADR-53) |
| source_chapters       | INDEX(tracked_work_id, external_id), INDEX(state, tracked_work_id) | V32 — sem UNIQUE: uma versão por id externo, checada sob lock na obra acompanhada |
| tracked_work_languages | PK(tracked_work_id, language)                 | V32 |
| tracked_work_ignored_groups | PK(tracked_work_id, group_id)            | V33 |
| source_leases         | PK(source)                                     | V32 — linha do MANGADEX semeada na migration; a do MANGA_DOWNLOADER na V35 |

Por que só 7 índices manuais em vez de indexar toda FK: [ADR-09](ARCHITECTURE.md#adr-09).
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
