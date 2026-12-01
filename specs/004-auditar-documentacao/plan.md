# Implementation Plan: Auditar a documentação contra o código

**Branch**: `docs/004-auditar-documentacao` | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `specs/004-auditar-documentacao/spec.md`

## Summary

Conferir, afirmação por afirmação, os 7 docs de referência e os 6 docs de entrada contra a
`dev`, corrigir no doc o que estiver desatualizado e levar ao mantenedor, em lote por doc,
os casos em que o código parece errado. No mesmo trabalho, os 9 desenhos em texto viram
diagramas Mermaid dentro dos próprios `.md`. Os fluxos da ARCHITECTURE §6 que hoje não têm
diagrama ganham um diagrama de sequência, e o modelo de dados vira um `erDiagram` com as 19
tabelas e todas as colunas, tiradas do schema aplicado num Postgres descartável. Cada
divergência fica registrada com evidência em `auditoria.md`. Nada muda em código, produção
ou constituição. Decisões em [research.md](research.md).

## Technical Context

**Language/Version**: Markdown no formato do GitHub, com blocos Mermaid (`sequenceDiagram`,
`erDiagram`, `flowchart`). Sem código de aplicação.

**Primary Dependencies**: o renderizador Mermaid do GitHub (referência de como o doc
aparece). Para verificar: `minlag/mermaid-cli` (Docker) e `postgres:16` (Docker), os dois
de uso único e fora do repositório (R3, R8).

**Storage**: N/A. O schema do Postgres é só lido, num container descartável na porta 5434.

**Testing**: o roteiro do [quickstart.md](quickstart.md): busca por desenho em texto, parse
dos blocos Mermaid, comparação do `erDiagram` com o `\d`, checagem de links, amostra de 20
afirmações, ambiente local seguindo só a DEVELOPMENT e a renderização no PR. O
`./mvnw clean test` e o `npm run build` não são afetados, porque nenhum arquivo de
`backend/` nem de `frontend/` muda (FR-006).

**Target Platform**: o visualizador de Markdown do GitHub.

**Project Type**: documentação de um web-service (monolito modular) com SPA.

**Performance Goals**: N/A.

**Constraints**: só sintaxe Mermaid que o GitHub desenha hoje, sem tipos beta (R1). Texto
em pt-BR, sem repetir regra da constituição (FR-014). Não executar `gcloud` que altere
produção (R9). Não usar as portas 5433, 8080 e 5173, que podem ser de outras sessões, fora
do passo 8 do quickstart combinado com o mantenedor.

**Scale/Scope**: 13 docs, cerca de 1.800 linhas. 9 diagramas em texto a substituir, 5
diagramas de sequência novos na ARCHITECTURE §6 e 1 `erDiagram` com 19 tabelas. O código a
conferir tem 404 arquivos Java em `src/main`, 21 controllers, 37 migrations e o frontend.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio / regra | Situação | Nota |
|---|---|---|
| I–III. Arquitetura, fronteiras, domínio rico | ✅ N/A | Nenhum código muda. Os docs passam a descrever essas regras como o código as cumpre e apontam para a constituição |
| IV. Segurança por padrão | ✅ | A SECURITY é auditada, não alterada em regra. Nenhum segredo vai para doc: a auditoria confere nomes de variáveis, nunca valores (R9) |
| V. Teste antes de mudar comportamento | ✅ N/A | Comportamento não muda. A verificação é o quickstart |
| Fluxo, fase 3 (`./mvnw clean test` verde em cada checkpoint) | ⚠️ justificado | Os checkpoints mostram o `git diff --stat` (prova que `backend/` e `frontend/` não mudaram) e os verificadores de doc. O `./mvnw clean test` e o `npm run build` rodam uma vez, com a saída mostrada, antes do converge. Ver *Complexity Tracking* |
| Fluxo, fases 3 e 4 (implement → converge → `/validar-quickstart` → PR) | ✅ | O `tasks.md` termina na validação local. Push, PR e merge ficam na seção "Entrega", depois do converge e do `/validar-quickstart` |
| VI. Simplicidade antes de abstração | ✅ | Mermaid inline, sem passo de geração (R1). Verificadores de uso único, sem CI novo (R8) |
| VII. Trabalho fora da requisição | ✅ N/A | Os diagramas do Job e do Scheduler descrevem o que existe |
| Fluxo, regra 5 (sem spec para ajuste de doc) | ✅ | O mantenedor escolheu o fluxo com spec pelo tamanho. Não há conflito: a regra dispensa a spec, não a proíbe |
| Fluxo, regra 6 (decisões no `research.md`) | ✅ | R1–R10. O registro de divergências fica separado, em `auditoria.md` (R6) |
| Fluxo, regra 7 (docs descrevem o sistema de hoje e não repetem regra) | ✅ | É o objetivo da feature (FR-004, FR-014) |
| Fluxo, regra 8 (branch de `dev`, `tipo(escopo)`) | ✅ | `docs/004-auditar-documentacao`, commits `docs(<doc>): ...` (R10) |
| Fluxo, regra 9 (portões do PR) | ✅ | Sem código de aplicação: o `check-spec.sh` sai em "spec não é exigida". Mesmo assim o PR só abre com o `validation.md` em APROVADA (fase 4), com os passos 1–10 do quickstart; os passos 11 e 12 só existem com o PR aberto e ficam numa seção "depois do push" |
| Fluxo, regra 1 (toda mudança nasce de uma issue) | ⚠️ pendente | O mantenedor abre a issue durante o trabalho. Ela é pré-requisito do PR: sem o número na spec, o PR não abre |
| Governança (constituição é fonte única) | ✅ | A constituição fica fora do escopo. Divergência com ela vai para o mantenedor (FR-005, FR-006) |

**Reavaliação depois da Fase 1:** o desenho (Mermaid inline, registro em `auditoria.md`,
verificações fora do repositório) não cria violação nova. A única exceção é a dos
checkpoints, registrada no *Complexity Tracking*.

## Project Structure

### Documentation (this feature)

```text
specs/004-auditar-documentacao/
├── spec.md
├── plan.md              # este arquivo
├── research.md          # decisões R1–R10 e levantamento inicial
├── data-model.md        # doc do escopo, divergência, diagrama, formato do auditoria.md
├── quickstart.md        # roteiro de validação
├── auditoria.md         # registro de divergências (criado no implement)
├── checklists/
│   └── requirements.md
└── tasks.md             # /speckit-tasks
```

Não há `contracts/`: a feature não expõe interface. O equivalente, o formato do registro e
as regras dos diagramas, está no [data-model.md](data-model.md).

### Arquivos que a feature altera (raiz do repositório)

```text
docs/
├── ARCHITECTURE.md      # §3 flowchart; §6.x sequenceDiagram (5 substituídos + 5 novos)
├── DATABASE.md          # §1 erDiagram completo; §2 enxugada (R2)
├── DEPLOYMENT.md        # §1 flowchart da infraestrutura
├── DEVELOPMENT.md
├── TESTING.md
└── glossario-dominio.md
SECURITY.md              # ciclo do JWT + refresh em sequenceDiagram
README.md
CONTRIBUTING.md
CLAUDE.md
.github/
├── pull_request_template.md
└── ISSUE_TEMPLATE/
    ├── bug_report.md
    └── feature_request.md
```

Lidos como evidência e nunca alterados: `backend/`, `frontend/`, `scripts/`,
`.github/workflows/`, `docker-compose*.yml`, `.env.example` e `.specify/memory/constitution.md`.

**Structure Decision**: nenhum arquivo novo fora da pasta da feature. Os diagramas moram
dentro dos docs que os usam (R1), então não existe `docs/diagrams/`.

## Fases da implementação (para o `/speckit-tasks`)

1. **Preparação:** worktree e branch (R10), mover a pasta da feature para lá, criar o
   `auditoria.md` com a base (`sha` da `dev`) e registrar a D-01 (contextos da DEPLOYMENT).
2. **US1, docs de referência:** um doc por vez, na ordem da R4. Em cada doc: varredura
   (subagente Sonnet com prompt fechado, se valer a pena pelo tamanho), revisão dos
   achados, correções de `doc desatualizado`, formulário das de `código suspeito` (R7),
   commit. Os diagramas desse doc já são escritos em Mermaid (R5), então a US2 anda junto
   na ARCHITECTURE, DATABASE, DEPLOYMENT e SECURITY.
   - A DATABASE depende do schema aplicado (R3).
   - Os 5 diagramas de sequência novos da §6 (6.4, 6.5, 6.6, 6.6.1, 6.7) entram com a auditoria da ARCHITECTURE.
3. **US3, docs de entrada:** README, CONTRIBUTING, CLAUDE.md e templates, conferidos depois
   dos de referência porque apontam para eles.
4. **Fechamento:** checagem de links e de desenho em texto, parse do Mermaid, amostra de 20
   afirmações (quickstart 1–10), `./mvnw clean test` e `npm run build` uma vez, issues
   confirmadas pelo mantenedor (R7), issue da feature e code review. O implement termina
   aqui.
5. **Entrega** (fora do implement): `/speckit-converge`, `/validar-quickstart` (grava o
   `validation.md` com os passos 1–10), push e PR para `dev`, quickstart 11–12 no PR e
   merge depois do CI verde.

## Complexity Tracking

| Violação | Por que é preciso | Alternativa mais simples rejeitada porque |
|---|---|---|
| Checkpoints sem `./mvnw clean test` (fluxo, fase 3) | Nenhum arquivo de `backend/` nem de `frontend/` muda (FR-006). Rodar a suíte com Testcontainers em cada um dos 5 checkpoints não testaria nada que a feature altera | Rodar em todo checkpoint custa vários minutos de Docker por fase, com resultado garantidamente igual. No lugar: o `git diff --stat` em cada checkpoint prova que o código não mudou, e a suíte e o build rodam uma vez antes do converge (T057), com a saída mostrada |
