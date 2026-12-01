# Testes

> Como testar no Burūna, na prática. As regras (pirâmide, AAA, nomenclatura, rede de
> segurança antes de refatorar) estão na
> [constituição, princípio V](../.specify/memory/constitution.md#v-teste-antes-de-mudar-comportamento).

## Pirâmide

| Camada | Ferramenta | O que cobre |
|---|---|---|
| **Domínio** | JUnit 5 puro, sem Spring | Invariantes de agregado, Value Objects e o domain service `InactivityPolicy`. Roda em milissegundos |
| **Application** | JUnit 5 + Mockito | Use cases com repositórios, storage e e-mail mockados |
| **Clientes HTTP** | `MockRestServiceServer` | MangaDex, AniList, Resend, Pub/Sub e disparo do Cloud Run Job: a requisição montada e a resposta tratada, sem rede |
| **Integração** | `@SpringBootTest` + Testcontainers + MockMvc | Fluxos ponta a ponta contra Postgres real, passando pelo controller: validação de request, `@PreAuthorize`, mapeamento de exceção para `ErrorResponse` e as queries do fluxo. Dependências externas substituídas por `@MockitoBean` (`StorageClient`, `EmailService`, `ExternalSource`) ou por fakes em `@TestConfiguration` (ex.: `fakeEmailSender()` em `IdentityIntegrationTest`) |
| **Arquitetura** | ArchUnit (`ArchitectureTest`) | Regra de dependência entre contextos e camadas. Ver [ARCHITECTURE.md §4](ARCHITECTURE.md#4-archunit-como-guarda-de-arquitetura) |

O projeto não tem `@WebMvcTest` nem `@DataJpaTest`: controllers e queries são testados
dentro dos fluxos de integração.

Rodar tudo: `./mvnw clean test` (dentro de `backend/`) — sobe Testcontainers, então
Docker precisa estar rodando.

## Padrões dos testes de capítulo, Job e import

- **Profiles `local` + `test`:** o que em produção roda no Cloud Run Job roda na própria
  requisição, depois do commit (`InlineChapterIngestTrigger`, `InlineSourcingTrigger`). Por
  isso o teste faz o `POST` e já confere o resultado final, sem esperar nada.
- **Fonte externa mockada:** `@MockitoBean ExternalSource`; a listagem pode vir de uma lista
  mutável do teste, para simular capítulo novo ou removido entre um sync e outro
  (`SourcingSyncIntegrationTest`).
- **Relógio do teste:** um `Clock` mutável num `@TestConfiguration` com `@Primary`, para datas
  de aviso e o e-mail diário serem previsíveis.
- **Lease:** `app.sourcing.lease-wait=PT0S` no `application-test.yml`, para uma rodada que
  encontra o lease ocupado desistir na hora.
- **Fixtures binárias** (RAR4/RAR5 da suíte do libarchive) ficam em
  `backend/src/test/resources/media/`, com a origem no `README.md` de lá. CBZ, PDF e EPUB
  são gerados no próprio teste. Os testes de CBR precisam do `bsdtar` instalado
  (`libarchive-tools`); sem ele, são pulados. O CI instala.
- **Concorrência:** `RegisterChapterIntegrationTest` corre duas transações reais em paralelo
  e falha se o lock na obra sair (ADR-53).

## Frontend

`npm run build` (dentro de `frontend/`) — typecheck (`tsc -b`) + build (`vite build`).
Sem suíte de testes automatizados de UI no momento.

O teste no navegador de cada feature é o `/validar-quickstart`: ele sobe o app com
`scripts/dev-env.sh`, segue o `quickstart.md` da spec pelo Playwright MCP e grava o
resultado em `validation.md` (constituição, fluxo de desenvolvimento, fase 4).

Mudança em leitor, upload ou tela nova é testada no navegador antes do PR, de preferência
com o CSP de produção: um `vite preview` com o header `Content-Security-Policy` copiado do
`nginx.conf` (num config temporário, fora do commit) e o backend local. O `vite dev` não
aplica o CSP, e foi assim que o isolamento do EPUB (ADR-51) foi verificado.
