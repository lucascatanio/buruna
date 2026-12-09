# Constituição do Burūna

Regras que valem para todo código, spec e plano do projeto. O `/speckit-plan` confere cada
plano contra esta constituição (seção *Constitution Check*) e o `/speckit-analyze` aponta
conflitos. Quando esta constituição e outro documento discordam, vale a constituição, e o
outro documento é corrigido.

Os números `ADR-NN` citados são as decisões de origem, resumidas em
[docs/ARCHITECTURE.md §7](../../docs/ARCHITECTURE.md#7-registro-de-decisões). As decisões da
v3 vêm do [docs/REDESIGN.md](../../docs/REDESIGN.md), citado como `REDESIGN §N`.

## Transição para a v3

A versão 2.0.0 descreve a v3: backend em C# (.NET), frontend React + TanStack e Cloudflare na
borda e nos arquivos (REDESIGN). Até o corte para produção, as duas gerações convivem no
repositório:

- `server/` e `web/` (v3) seguem **esta versão**.
- `backend/` e `frontend/` (Java e React atuais, em produção) seguem a
  [versão 1.2.1](https://github.com/lucascatanio/buruna/blob/8b43000a7caa89a934073e493262b945bdf81e58/.specify/memory/constitution.md)
  e estão **congelados**: só correção de bug, correção de segurança e bump de dependência.
  Feature nova nasce só na v3.
- `docs/ARCHITECTURE.md`, `docs/DATABASE.md`, `docs/DEPLOYMENT.md`, `docs/DEVELOPMENT.md` e
  `SECURITY.md` continuam descrevendo o sistema em produção. A v3 é descrita pelo REDESIGN e
  pelas specs até o corte, quando esses documentos são reescritos.
- Esta seção sai por emenda PATCH depois do corte e de uma semana estável em produção.

## Princípios

### I. Clean Architecture por módulo

O backend é um monolito modular em .NET (ADR-01) com cinco módulos: `Identity`, `Catalog`,
`Reading`, `Engagement` e `Sourcing` (REDESIGN §4.1). Fora deles ficam `Buruna.Shared` (só o
que mais de um módulo usa: storage, e-mail, disparo do Job, extração de mídia, Pub/Sub) e
`Buruna.Feedback` (utilitário sem camadas). Os hosts `Buruna.Api` e `Buruna.Ingest` só
compõem os módulos.

- Cada módulo tem quatro projetos: `Domain`, `Application`, `Infrastructure` e `Api`. As
  referências apontam só para dentro: `Application → Domain`, `Infrastructure → Application`
  e `Domain`, `Api → Application`. O `Domain` não referencia nenhum outro projeto nem pacote
  de infraestrutura (EF Core, ASP.NET Core, SDKs).
- **Repositório é interface no `Domain`**, uma por agregado raiz, com métodos que dizem a
  intenção (`GetForUpdateAsync`, `Add`, `FindBySlugAsync`). Não expõe `IQueryable` nem
  `DbSet`. A implementação com EF Core fica na `Infrastructure`. Isso substitui o ADR-37.
- A gravação passa por um `IUnitOfWork` do módulo (interface na `Application`, implementada
  pelo `DbContext`). O `DbContext` nunca sai da `Infrastructure`.
- Adaptador externo (R2, MangaDex, AniList, manga-downloader, Google, disparo do Job) é
  interface na `Application` que o usa, ou em `Buruna.Shared` quando mais de um módulo usa, e
  implementação na `Infrastructure`. Toda a importação mora em `Sourcing`.
- DTO que um use case recebe ou devolve mora na `Application`. A `Api` é Minimal API, um
  `MapGroup` por módulo com `TypedResults`, e só traduz HTTP.
- Não existe módulo `admin`. Cada módulo expõe as próprias rotas `/admin/...`; o dashboard é
  um endpoint do host que compõe consultas públicas dos módulos.
- Módulo quase-CRUD pode ter um único application service. Proporcionalidade vale mais que
  simetria.

### II. Fronteiras entre módulos são testadas, não combinadas

A referência entre projetos e o `Buruna.Architecture.Tests` (ArchUnitNET) falham o build
quando uma destas regras é quebrada:

- `Domain`, `Application` e `Infrastructure` de um módulo **não** referenciam `Domain`,
  `Infrastructure` nem `Api` de outro. Cross-módulo **só** pela `Application` pública do
  outro (ADR-35, ADR-39).
- O que não é contrato do módulo é `internal`. A superfície pública de cada `Application` é
  explícita.
- Referência a outro módulo é por **`Guid`** (`actorId`, `ownerId`, `workId`), nunca a
  entidade dele. Comando que cruza a fronteira usa tipos simples.
- **Um `DbContext` por módulo, cada um no seu schema Postgres**, sem FK entre schemas.
  Consulta nunca cita tabela de outro schema. SQL cru só como `FromSql` interpolado
  (parametrizado), na `Infrastructure` e para lock pessimista. O ArchUnitNET não vê o texto
  da consulta, e a revisão de PR cobra.
- Endpoint obtém o `actorId` das claims do token, por helper de `Buruna.Shared`. Nenhum
  módulo importa o `User` do `Identity`, nem na `Api`.

### III. Domínio rico

- Regra de negócio é método com invariante no agregado (`work.RegisterChapter(...)`,
  `user.Approve()`), não propriedade alterada de fora. Propriedade com invariante tem
  `private set`, e o EF usa um construtor privado sem parâmetros (ADR-32).
- Uma classe por agregado, mapeada pelo EF Core com configuração Fluent na `Infrastructure`.
  Sem atributo de EF no `Domain` e sem entidade de persistência separada da de domínio.
- Value Object só onde há regra de verdade (`Slug`, `Score`, `Language`, `ChapterNumber`,
  `ChapterObjectName`, ...). Não embrulhe toda string (ADR-34).
- Domain service só quando a lógica não pertence a nenhuma entidade (`SlugAllocator`). Ele
  pode usar interfaces de repositório do próprio `Domain`. Não crie por padrão.
- Exceção de domínio é pura: estende `DomainException` com um `DomainErrorType`, sem status
  HTTP. A tradução para HTTP acontece só no `IExceptionHandler` do host (ADR-33).
- Tempo vem de `TimeProvider` injetado, nunca de `DateTime.Now`/`UtcNow` solto (ADR-36).
- **Exceção declarada:** o `User` do `Identity` herda de `IdentityUser<Guid>`, que tem
  setters públicos. As regras dele também são métodos (`Approve()`, `Anonymize()`), e a
  revisão de PR cobra que nada altere o usuário por fora (REDESIGN §4.3).

### IV. Segurança por padrão

- **RBAC na borda** (`RequireAuthorization(policy)` no grupo ou endpoint). **Posse na
  `Application`**, por `actorId`. O agregado nunca recebe o usuário de outro módulo (ADR-35).
- Arquivo nunca é público. O bucket R2 é privado, o acesso é por URL pré-assinada com
  expiração curta e o nome do objeto é ofuscado por UUID (ADR-07).
- O caminho de um objeto vem do backend, vinculado ao recurso, e é validado por VO com regex
  ancorada no finalize. Nunca confie num `objectName` vindo do cliente (ADR-40). O PUT
  pré-assinado leva `Content-Length` assinado, e o finalize confere tamanho e ETag com `HEAD`.
- Token de autenticação é guardado só como hash. O refresh vive em cookie `httpOnly`,
  `SameSite=Strict`, `Path=/api/auth`, e o access token fica só em memória no front (ADR-41).
  Senha usa o hasher do ASP.NET Core Identity; hash BCrypt só existe como legado migrado e é
  regravado no primeiro login. TOTP vale para conta com senha; login Google conta com o 2FA
  do Google.
- Arquivo enviado ou baixado é tratado como hostil: tipo pelos magic bytes, limites sobre os
  bytes lidos, EPUB isolado pelo CSP (ADR-48, ADR-51). O CSP mora em `web/public/_headers`, e
  quem mexe nele lê a [SECURITY.md](../../SECURITY.md) antes.
- A API só atende requisição com o `X-Proxy-Secret`, que a Pages Function de `/api` injeta.
  Ficam de fora o push do Pub/Sub (OIDC), os jobs (segredo próprio) e o `/health` (ADR-43).
- Anti-abuso na borda: Turnstile no cadastro, no login e no reset; regra de rate limit do WAF
  em `/api/auth/*`; lockout de senha do Identity.
- Segredo só por variável de ambiente, Secret Manager ou secret da Cloudflare. Nunca no
  código nem no repositório.

### V. Teste antes de mudar comportamento

- O teste é exigido pelo resultado que prova, e a ferramenta é livre. Todo PR que:
  - cria ou altera política de autorização num endpoint traz teste que prova o 403 para o
    papel logo abaixo do mínimo;
  - cria ou altera consulta de repositório com condição não trivial (datas, mais de um
    filtro, nulo, `OR`, subconsulta) traz teste com os casos de borda contra Postgres real.
- Pirâmide de referência (ADR-38, REDESIGN §4.3): domínio em xUnit puro (a maioria); use
  case com NSubstitute nos repositórios e adaptadores; implementação de repositório contra
  Postgres do Testcontainers; poucos testes de integração com `WebApplicationFactory` e
  Testcontainers nos fluxos críticos.
- Estilo AAA. Nome `Should[Resultado]_When[Condicao]`. Um arquivo de teste por classe
  testada.
- **Rede de segurança:** antes de refatorar um fluxo, já existe teste automatizado cobrindo o
  comportamento atual. Nunca refatore sem cobertura.
- Teste de regra de negócio que precisa de banco ou de host é sinal de regra no lugar errado.
- Toda mudança de comportamento entra com teste equivalente. Concorrência relevante (lock,
  corrida) tem teste com transações reais em paralelo.
- Testes do front: princípio VIII.

### VI. Simplicidade antes de abstração

- A solução mais simples que resolve. Abstração entra quando existe um motivo concreto hoje,
  não um hipotético (ADR-29).
- Antes de adicionar infraestrutura (fila, broker, serviço novo, produto pago da Cloudflare),
  justifique por que o que já existe não serve. O projeto roda no free tier do GCP e da
  Cloudflare, e custo fixo novo precisa de motivo (ADR-03, ADR-22, ADR-23).
- O código é legível para quem chega de fora: o projeto recebe contribuições da comunidade.
- Plano que precisa quebrar um princípio registra o porquê na tabela *Complexity Tracking*
  do `plan.md`. Sem isso, a violação não passa.

### VII. Trabalho longo fora da requisição e consistência explícita

- No Cloud Run a CPU é estrangulada fora da requisição, então a API não tem
  `IHostedService`, `BackgroundService` nem `Task.Run` sem espera (ADR-03).
- Trabalho longo (extrair páginas, baixar capítulos) vai para o Cloud Run Job do
  `Buruna.Ingest`, disparado **depois do commit**: só depois que o `SaveChangesAsync` ou o
  `CommitAsync` retornou com sucesso, nunca dentro da transação. Agendamento é pelo Cloud
  Scheduler. No ambiente local, o mesmo trabalho roda na própria requisição (ADR-48).
- Processamento idempotente: reexecutar não duplica nem corrompe (ADR-48).
- Unicidade em código novo fica na aplicação, com lock pessimista (`FOR UPDATE`) na linha dona
  e consulta, sem `UNIQUE` no banco. O lock cobre só o passo final, nunca download ou
  conversão. Continuam com `UNIQUE`: e-mail e username (índices do Identity), slug e
  progresso (ADR-53).

### VIII. Frontend com estrutura imposta

O front é uma SPA em React + TanStack servida pelo Cloudflare Pages (REDESIGN §5). A estrutura
é cobrada por lint que falha o CI, não por convenção.

- Pastas `routes/ → features/ → shared/`, com os leitores em `readers/`. `readers` só importa
  `shared`; `shared` não importa nada de cima. Uma feature importa outra só pelo `index.ts`
  dela. O `eslint-plugin-boundaries` cobra as três regras.
- Rota é fina: valida params e search com zod, protege com `beforeLoad`, pré-carrega com
  `ensureQueryData` e renderiza componentes da feature.
- Estado do servidor só no TanStack Query, com query keys da fábrica da feature. Nada de
  `fetch` em `useEffect` nem de copiar resposta da API para store. Zustand só para a sessão
  (access token em memória) e as preferências do leitor.
- O contrato é gerado do OpenAPI da API (openapi-typescript + openapi-fetch) e versionado. O
  CI gera de novo e falha se houver diff. Tipo que espelhe DTO escrito à mão é proibido.
- Erro tem um formato só: o cliente converte ProblemDetails em `ApiError`, e o código decide
  pelo `code`, nunca pelo texto. Erro de campo vai para o formulário, erro de mutation vira
  toast e erro de loader cai no `errorComponent` da rota.
- Formulário é react-hook-form com schema zod.
- Um componente por arquivo. Componente de apresentação não busca dado; lógica com estado vai
  para um hook. O lint avisa acima de 200 linhas por arquivo.
- O motor de cada leitor (paginação, prefetch, zoom, progresso, renovação de URL) é TS puro,
  sem React, e o componente só monta e desmonta. A rota do leitor é lazy.
- Tailwind e os tokens do shadcn; sem `style` inline. TypeScript `strict`, `any` é erro de
  lint, e `as` não serve para calar tipo vindo da API.
- Testes: Vitest no motor dos leitores, nos hooks e nos schemas; Testing Library + MSW em
  componente com comportamento; Playwright em login, leitura e upload. Feature com lógica
  entra com teste.

## Padrões técnicos

**Stack:** C# com .NET 10 LTS, ASP.NET Core (Minimal API), EF Core 10 + Npgsql, ASP.NET Core
Identity (com login Google), PostgreSQL 16, xUnit, NSubstitute, Testcontainers e ArchUnitNET
no backend. React 19, TypeScript, Vite, TanStack Router e Query, shadcn/ui, Tailwind,
react-hook-form, zod, openapi-fetch e Vitest no frontend. No GCP: Cloud Run (serviço e Job),
Postgres em Docker numa GCE e2-micro, Pub/Sub, Secret Manager e Cloud Scheduler. Na
Cloudflare: Pages (com Functions), R2, Turnstile, WAF e DNS. Docker e GitHub Actions no
build. Versão nova de uma dependência principal é decisão de plano, não de passagem.

**Regras obrigatórias:**

- Endpoint não tem lógica de negócio.
- Use case nunca devolve entidade, sempre DTO.
- Injeção sempre pelo construtor (construtor primário vale).
- `<Nullable>enable</Nullable>` e warnings como erro. Busca que pode não achar devolve `T?` e
  se chama `Find...`; busca que exige o resultado se chama `Get...` e lança exceção de domínio.
- Assíncrono de ponta a ponta, com `CancellationToken` repassado.
- IDs `Guid` (`Guid.CreateVersion7()`). `created_at`/`updated_at`. Soft delete (`deleted_at`)
  onde se aplica. Colunas e tabelas em snake_case.
- Paginação offset/page (ADR-05). Enums em inglês, serializados como string.
- Migrations do EF Core, uma pasta por módulo. Migration publicada nunca é editada.
- Erro HTTP sempre em ProblemDetails (RFC 9457) com a extensão `code` (o `DomainErrorType`);
  erro de validação traz `errors` por campo.
- Código pronto para produção: sem TODO nem stub.

## Fluxo de desenvolvimento

O fluxo de uma feature tem quatro fases. Cada uma entrega um arquivo que a seguinte usa.

**A quem se aplica.** O fluxo spec-driven é obrigatório para o time do projeto (quem tem
acesso de escrita ao repositório). Contribuição de fora é bem-vinda sem spec: a pessoa abre
o PR como em qualquer projeto, e a revisão confere as regras desta constituição no código.
Se a mudança pedir uma spec, quem é do time a escreve, junto ou depois. O Spec Kit fica
disponível para quem quiser usar.

**Verificação** (o que "verde" quer dizer nas fases abaixo):

- v3: `dotnet test` em `server/` (sobe Testcontainers, então o Docker precisa estar rodando)
  e `npm run lint && npm run test && npm run build` em `web/`.
- Código congelado, enquanto existir: `./mvnw clean test` em `backend/` e `npm run build` em
  `frontend/`.

1. **Definir.** Toda mudança nasce de uma issue no GitHub. Mudança de comportamento vira spec:
   `/speckit-specify` (o quê e o porquê, sem tecnologia) e `/speckit-clarify` quando houver
   decisão em aberto. A pasta fica em `specs/NNN-nome/` e cita a issue.
2. **Planejar.** `/speckit-plan` (o como, conferido contra esta constituição),
   `/speckit-tasks` e `/speckit-analyze`. Achado do analyze é corrigido no arquivo de origem
   (spec, plano ou tarefas) e o analyze roda de novo antes de implementar.
   - O `quickstart.md` do plano é um **roteiro verificável**: cada passo tem ação e resultado
     esperado, cita o requisito ou cenário que cobre (FR, SC, user story) e fica numa seção
     "depois do deploy" quando só vale em produção.
3. **Construir.** `/speckit-implement` segue o `tasks.md` e **para em cada checkpoint**: só
   passa para a próxima fase com a verificação verde do que mudou, mostrando a saída do
   comando. Afirmar que passou não conta. Depois, `/speckit-converge` compara o código com a
   spec, o plano e esta constituição, e o que faltar volta para o implement, até o converge
   não achar lacuna.
4. **Validar e entregar.** `/validar-quickstart` sobe o app local (`scripts/dev-env.sh`),
   segue o roteiro no navegador pelo Playwright MCP (`.mcp.json`) e grava
   `specs/NNN-nome/validation.md`. O PR com o código da feature só abre com o
   `validation.md` em **APROVADA**. Falha volta para a fase 3.

Regras que valem em todas as fases:

5. **Sem spec:** correção de uma linha, bump de dependência sem mudança de API, mudança só
   em teste e ajuste de texto ou doc vão direto para PR, com a label `sem-spec` quando tocam
   código de aplicação. Na dúvida, escreva a spec.
6. **Decisões:** a decisão de uma feature fica no `research.md` dela. Se virar regra para o
   projeto todo, entra aqui (emenda) ou como linha nova em
   [ARCHITECTURE.md §7](../../docs/ARCHITECTURE.md#7-registro-de-decisões). Não existem mais
   ADRs avulsos.
7. **Docs de referência acompanham o código.** Mudou fluxo, schema, deploy, setup ou
   segurança? O mesmo PR atualiza `docs/ARCHITECTURE.md`, `docs/DATABASE.md`,
   `docs/DEPLOYMENT.md`, `docs/DEVELOPMENT.md` ou `SECURITY.md` (durante a transição, o
   REDESIGN quando a mudança é da v3). Esses documentos descrevem o sistema como ele é hoje.
   Regra não é repetida neles: eles apontam para cá.
8. **Branch e PR:** branch a partir de `dev`, PR para `dev`, título e commits em
   `tipo(escopo): descrição`. Um commit por unidade lógica, squash no merge (detalhes no
   [CONTRIBUTING.md](../../CONTRIBUTING.md)).
9. **Portões do PR**, cobrados pelo CI (`.github/workflows/ci.yml` e `spec-check.yml`):
   - verificação verde de tudo que o PR toca (inclui `Buruna.Architecture.Tests`, o lint de
     fronteiras e a checagem do contrato gerado);
   - PR que muda código de aplicação (`server/src/`, `web/src/` ou, enquanto existirem,
     `backend/src/main/` e `frontend/src/`) traz uma pasta em `specs/`, ou tem a label
     `sem-spec` (regra 5). PR de fora do time e do Dependabot são isentos;
   - toda pasta de `specs/` num PR com código de aplicação tem `validation.md` com
     `**Resultado**: APROVADA`;
   - o checklist do template de PR marcado (este a revisão confere).

## Governança

- Esta constituição é a fonte única das regras. `CLAUDE.md`, `CONTRIBUTING.md` e os docs de
  referência apontam para ela em vez de repetir.
- Emenda é um PR que muda este arquivo, explica o motivo e ajusta o que deixou de cumprir a
  regra (ou abre issue para isso).
- Versão semântica: MAJOR quando um princípio é removido ou redefinido, MINOR quando um
  princípio ou seção entra ou cresce, PATCH para redação.
- A revisão de todo PR confere conformidade. Exceção aceita fica registrada no
  *Complexity Tracking* do plano da feature.

**Versão**: 2.0.0 | **Ratificada**: 2026-11-15 | **Última emenda**: 2026-12-04
