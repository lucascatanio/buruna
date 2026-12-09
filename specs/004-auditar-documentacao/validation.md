# Validação: Auditar a documentação contra o código

**Data**: 2026-11-30 | **Commit**: b799d05 | **Branch**: docs/004-auditar-documentacao

**Resultado**: APROVADA

## Checagens automáticas

| Checagem | Resultado | Detalhe |
|---|---|---|
| `./mvnw clean test` | ✅ | 559 testes, 0 falhas, 0 erros, 0 pulados (`b799d05`) |
| `npm run build` | ✅ | `tsc -b && vite build` ok (`✓ built in 5.39s`); só o aviso de chunk acima de 500 kB, que já existia |

## Roteiro do quickstart

| # | Passo | Esperado | Observado | Resultado |
|---|---|---|---|---|
| 1 | Registro completo (SC-001, SC-007, FR-013) | 13 docs `auditado`, nada `aguardando decisão`, evidência em toda divergência, decisão para todo `código suspeito`, issues com número | `auditoria.md`: 13/13 `auditado`; 75 divergências, 0 aguardando, 0 "a corrigir"; 14 `código suspeito` e 14 decisões registradas; issues #177–#186 nos destinos | ✅ |
| 2 | Nenhum desenho em texto (SC-004, FR-007) | nenhuma linha de caixa ou seta em bloco de código | `check-ascii.sh` nos 13 docs: 0 linhas | ✅ |
| 3 | Fluxos da §6 com `sequenceDiagram` (SC-005, FR-008) | §6.1, 6.3, 6.3.1, 6.4, 6.4.1, 6.4.2, 6.5, 6.6, 6.6.1, 6.7 com diagrama; §6.2 aponta para a SECURITY | os 10 com `sequenceDiagram`; §6.2 com o link `SECURITY.md#ciclo-de-vida-do-jwt--refresh-token` | ✅ |
| 4 | Blocos Mermaid válidos (FR-007, FR-011) | todos geram SVG no `mermaid-cli` | 14 blocos, 0 com erro | ✅ |
| 5 | `erDiagram` igual ao schema (FR-009) | 19 tabelas, colunas, tipos, chaves e uma relação por FK | schema da base `327cdd4` (a `dev` não andou): `erDiagram` idêntico ao gerado do `\d+`; 19 tabelas, 29 relações para 29 FKs; §2 com os `INDEX` e `CHECK` | ✅ |
| 6 | Nenhum link interno quebrado (SC-003) | zero | `check-links.py` nos 13 docs: 0 | ✅ |
| 7 | Amostra de 20 afirmações (SC-002, FR-014) | 20 de 20, conferidas por quem não escreveu | T056: 19/20 (a falha virou a D-73, corrigida); T062, outra semente, subagente fora das correções: 20/20; a observação de texto virou a D-75, corrigida | ✅ |
| 8 | Ambiente só pela DEVELOPMENT (SC-006) | sobe sem passo fora do doc; app abre e o login de admin funciona | worktree limpo (T054): o `up` sem `.env` mostrou a falta do passo de criar o `.env` (D-72, corrigida). Nesta validação: `.env` do exemplo com `RESEND_API_KEY` vazia, `scripts/dev-env.sh up` pronto em `localhost:5173`; no navegador (Playwright), a tela de login abriu e o login de uma conta ADMIN levou à biblioteca com o link "Admin" | ✅ |
| 9 | Versões e portões dos docs de entrada (US3) | README e constituição batem com `pom.xml` e `package.json`; portões do CONTRIBUTING e do template batem com o CI | README: Java 21, Spring Boot 4.1.3, React 19 (`pom.xml`: 4.1.3; `package.json`: `^19.2.0`); CONTRIBUTING corrigido (D-69, D-70) | ✅ |
| 10 | Nada fora dos docs mudou (FR-006) | só arquivos do escopo e a pasta da feature; suíte e build verdes | `git diff --name-only origin/dev...HEAD`: 18 arquivos, 0 fora do escopo; suíte e build verdes (acima) | ✅ |
| 11 | Diagramas desenhados no GitHub (FR-007, US2) | todos aparecem como imagem no PR | depois do push | — não se aplica |
| 12 | CI verde | `ci.yml` e `spec-check.yml` verdes | depois do push | — não se aplica |

Notas do passo 8:

- O Postgres do teste foi o container `buruna_postgres` já existente, do checkout principal
  (decisão do mantenedor: o `container_name` fixo do compose impede um segundo, ver D-74 e
  #184). Por isso o `scripts/dev-env.sh admin` não achou o serviço no projeto do worktree, e
  a conta ADMIN foi criada com os mesmos passos dele (cadastro pela API e promoção por SQL).
  A conta foi apagada no fim e o container desligado de novo.
- Console do navegador: um 401 em `/api/auth/refresh` na primeira carga (sem cookie,
  esperado) e quatro 404 de capas em `/api/local-storage/files/covers/...`, porque o banco
  reaproveitado aponta para arquivos do storage local do checkout principal. Nenhum é da
  documentação.

## Falhas

Nenhuma.

## Não executados

Nenhum. Os passos 11 e 12 só existem com o PR aberto e ficam na seção abaixo.

## Depois do push

| # | Passo | Esperado | Observado | Resultado |
|---|---|---|---|---|
| 11 | Abrir cada doc com diagrama no GitHub, na branch do PR #187 (visualização renderizada) | nenhum "Unable to render"; o `erDiagram` legível com o zoom | 14 diagramas desenhados (ARCHITECTURE 11, DATABASE 1, DEPLOYMENT 1, SECURITY 1), nenhum "Unable to render"; o `erDiagram` fica pequeno na largura padrão e legível com o expandir e o zoom do GitHub | ✅ |
| 12 | Acompanhar os checks do PR | `ci.yml` e `spec-check.yml` verdes | PR #187: Backend tests (2m9s), Frontend build (47s), Spec e validação e GitGuardian, todos `pass` | ✅ |
