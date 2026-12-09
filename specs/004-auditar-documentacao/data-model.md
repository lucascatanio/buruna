# Data Model: Auditar a documentação contra o código

A feature não tem dados persistidos. As "entidades" são o registro da auditoria
(`auditoria.md`, ver [research R6](research.md#r6-registro-da-auditoria-em-auditoriamd)) e
os diagramas que ela produz.

## Doc do escopo

| Campo | Descrição |
|---|---|
| Arquivo | Caminho no repositório |
| Grupo | `referência` (FR-001) ou `entrada` (FR-002) |
| Estado | `pendente` → `em auditoria` → `aguardando decisão` → `auditado` |

Referência: `docs/ARCHITECTURE.md`, `docs/DATABASE.md`, `docs/DEVELOPMENT.md`,
`docs/TESTING.md`, `docs/DEPLOYMENT.md`, `SECURITY.md`, `docs/glossario-dominio.md`.
Entrada: `README.md`, `CONTRIBUTING.md`, `CLAUDE.md`,
`.github/pull_request_template.md`, `.github/ISSUE_TEMPLATE/bug_report.md`,
`.github/ISSUE_TEMPLATE/feature_request.md`.

**Transições:** fica `aguardando decisão` enquanto houver uma divergência do tipo
`código suspeito` sem decisão (R7). Só fica `auditado` quando todas as divergências do doc
tiverem destino.

## Divergência

| Campo | Regra |
|---|---|
| ID | `D-NN`, sequencial em toda a auditoria |
| Doc e local | Arquivo e seção (ou linha) do trecho |
| Doc diz | Citação curta do trecho |
| Código mostra | Caminho com linha, ou o comando e a saída que provam. **Obrigatório**: sem evidência não entra (R4) |
| Tipo | `doc desatualizado` (FR-004), `código suspeito` (FR-005), `link quebrado`, `regra repetida` (FR-014) |
| Destino | `doc corrigido`, `aguardando decisão`, `decisão: <a/b/c>` (R7), `issue #NNN`, `confirmado pelo mantenedor` (R9) |

**Regras:**
- `código suspeito` começa sempre em `aguardando decisão` e o texto do doc não muda até a
  decisão (FR-005, SC-007).
- Uma divergência com destino que inclua issue só fecha quando o número existe.
- Uma divergência que cai dentro de um diagrama em texto é corrigida no diagrama Mermaid
  novo (R5) e cita o diagrama.

## Diagrama

| Campo | Regra |
|---|---|
| Doc e seção | Onde ele fica |
| Tipo Mermaid | `sequenceDiagram`, `erDiagram` ou `flowchart` (R1) |
| Substitui | O desenho em texto que sai, ou "novo" quando a seção não tinha diagrama (FR-008) |
| Conferido contra | O código (US1) e o desenho antigo (FR-012) |

**Regras:**
- Nenhuma informação do desenho antigo se perde, a não ser que uma divergência registrada
  diga que saiu do código (FR-012). Detalhe que não cabe no diagrama fica no texto ao lado.
- Rótulos e textos em pt-BR, nomes de código (classe, endpoint, tabela) como estão no
  código.
- O diagrama de entidades segue a R2 e a R3: 19 tabelas, todas as colunas com tipo,
  `PK`/`FK`/`UK` e cardinalidade.

## Formato do `auditoria.md`

```markdown
# Auditoria da documentação

**Base**: `dev` em `<sha>` (<data>)

## Andamento

| Doc | Estado | Divergências |
|---|---|---|

## Divergências

| ID | Doc e local | Doc diz | Código mostra | Tipo | Destino |
|---|---|---|---|---|---|

## Diagramas

| Doc e seção | Tipo | Substitui | Conferido |
|---|---|---|---|

## Decisões do mantenedor

- D-NN (<data>): <opção escolhida e motivo, se houver>
```
