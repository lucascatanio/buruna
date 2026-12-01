# Quickstart: validar a auditoria da documentação

Roteiro para conferir que a auditoria terminou e que os docs batem com o código. Cada passo
traz a ação, o resultado esperado e o requisito que cobre. Os comandos rodam a partir da
raiz do worktree da feature (`../buruna-wt-004`). Os scripts de uso único ficam no
scratchpad e não são commitados ([research R8](research.md#r8-verificações-mecânicas-ficam-fora-do-repositório)).

**Docs do escopo:** a lista do [data-model.md](data-model.md#doc-do-escopo).

**Resultado no `validation.md`:** o `/validar-quickstart` roda os passos 1–10 e grava
`**Resultado**: APROVADA` quando todos passam, antes de o PR abrir (constituição, fase 4).
Os passos 11 e 12 só existem com o PR aberto: ficam numa seção "Depois do push" do
`validation.md`, preenchida no PR, como a constituição prevê para o que só vale depois da
entrega.

## Pré-requisitos

- Docker rodando (Postgres descartável e `mermaid-cli`).
- `auditoria.md` com todos os docs em `auditado`.
- A `dev` não andou desde a base registrada no `auditoria.md`. Se andou, o diff dos
  arquivos que mudaram é auditado de novo antes de seguir (premissa da spec).

## Antes do PR

### 1. Registro completo (SC-001, SC-007, FR-013)

- **Ação:** abrir `specs/004-auditar-documentacao/auditoria.md`.
- **Esperado:** os 13 docs aparecem em `auditado`. Nenhuma divergência fica em
  `aguardando decisão`. Toda divergência tem evidência em "Código mostra". Toda divergência
  `código suspeito` tem a decisão correspondente em "Decisões do mantenedor", e todo
  destino com issue cita o número.

### 2. Nenhum desenho em texto sobrou (SC-004, FR-007)

- **Ação:** buscar caracteres de desenho de caixa e setas dentro de blocos de código nos
  docs do escopo:
  `grep -nE '[│┌┐└┘├┤┬┴┼►◄▼▲]' docs/*.md README.md CONTRIBUTING.md CLAUDE.md SECURITY.md .github/*.md .github/ISSUE_TEMPLATE/*.md`
- **Esperado:** nenhuma linha, ou só linhas fora de bloco de código que não são
  diagrama (cada uma justificada no registro).

### 3. Todo fluxo da ARCHITECTURE §6 tem diagrama de sequência (SC-005, FR-008)

- **Ação:** listar as subseções da §6 e, em cada uma, o bloco ` ```mermaid ` com
  `sequenceDiagram`.
- **Esperado:** §6.1, §6.3, §6.3.1, §6.4, §6.4.1, §6.4.2, §6.5, §6.6, §6.6.1 e §6.7 com o
  diagrama. A §6.2 aponta para o diagrama da SECURITY (research, levantamento inicial).
  Subseção nova criada pela auditoria também tem diagrama.

### 4. Todos os blocos Mermaid são válidos (FR-007, FR-011)

- **Ação:** extrair cada bloco ` ```mermaid ` dos docs do escopo para um arquivo `.mmd` no
  scratchpad e renderizar cada um com
  `docker run --rm -u "$(id -u)" -v <scratchpad>:/data minlag/mermaid-cli -i /data/<n>.mmd -o /data/<n>.svg`.
- **Esperado:** todos geram SVG sem erro.

### 5. Diagrama de entidades igual ao schema real (FR-009, R2, R3)

- **Ação:** subir `postgres:16` descartável na porta 5434, aplicar
  `backend/src/main/resources/db/migration/V*.sql` em ordem de versão com `psql` e
  comparar o `\d` de cada tabela com o `erDiagram` da DATABASE §1. Derrubar o container no
  fim.
- **Esperado:** as 19 tabelas (mais as que migrations novas criarem) aparecem no diagrama,
  com as mesmas colunas e tipos, `PK`/`FK`/`UK` corretos e um relacionamento para cada FK.
  A §2 traz os `INDEX` e `CHECK` que o `\d` mostra e que o diagrama não mostra.

### 6. Nenhum link interno quebrado (SC-003, US3)

- **Ação:** rodar o script de uso único que, para cada link relativo dos docs do escopo,
  confere que o arquivo existe e, quando há `#âncora`, que a âncora existe no destino
  (título no formato de slug do GitHub ou `<a id>` explícito).
- **Esperado:** zero links quebrados.

### 7. Amostra de 20 afirmações (SC-002, US1, FR-014)

- **Ação:** sortear 20 afirmações verificáveis dos docs do escopo depois da auditoria (pelo
  menos uma de cada doc de referência) e conferir cada uma no repositório. Quem confere não
  é quem escreveu o trecho: um subagente que não participou da correção daquele doc, ou o
  mantenedor.
- **Esperado:** as 20 batem. Uma falha volta o doc para `em auditoria`. Nos trechos
  sorteados que a auditoria reescreveu, o texto está em pt-BR, em frases curtas, e aponta
  para a constituição em vez de repetir regra.

### 8. Ambiente local só pela DEVELOPMENT (SC-006, US1 cenário 2)

- **Ação:** num worktree limpo a partir da branch da feature, seguir a `docs/DEVELOPMENT.md`
  ao pé da letra, sem consultar outro arquivo, até o app abrir no navegador e o login de
  admin funcionar. Antes, conferir que as portas 5433, 8080 e 5173 estão livres. Se outra
  sessão estiver usando, combinar com o mantenedor quando rodar, porque o `dev-env.sh`
  reaproveita o que já estiver nas portas e o teste deixaria de partir do zero.
- **Esperado:** o ambiente sobe sem nenhum passo fora do doc. Passo que faltar ou estiver
  errado vira divergência e a DEVELOPMENT é corrigida.

### 9. Versões e portões dos docs de entrada (US3 cenários 1 e 2)

- **Ação:** comparar as versões da stack citadas no README e na constituição com o
  `backend/pom.xml` e o `frontend/package.json`. Comparar os portões de PR do CONTRIBUTING
  e do template de PR com `.github/workflows/ci.yml` e `spec-check.yml`.
- **Esperado:** batem. Divergência entre o README e a constituição: o README é corrigido.
  Constituição divergente do código vai para o mantenedor (fora do escopo, FR-006).

### 10. Nada fora dos docs mudou (FR-006)

- **Ação:** `git diff --stat origin/dev...HEAD`; depois, `./mvnw clean test` em `backend/`
  e `npm run build` em `frontend/`, mostrando a saída.
- **Esperado:** só arquivos do escopo e a pasta `specs/004-auditar-documentacao/`. Nenhum
  arquivo em `backend/`, `frontend/`, `.specify/memory/`, `.github/workflows/` nem
  `scripts/`. Suíte e build verdes (plan, *Complexity Tracking*).

## Depois do push (no PR, antes do merge)

### 11. Diagramas desenhados no GitHub (FR-007, US2)

- **Ação:** na aba "Files changed" do PR, abrir cada doc com diagrama na visualização
  renderizada (rich diff), ou abrir os arquivos na branch pelo GitHub.
- **Esperado:** todos os diagramas aparecem como imagem, sem "Unable to render". O de
  entidades fica legível com o zoom do visualizador. Se não ficar, para e leva o caso ao
  mantenedor (R2).

### 12. CI verde

- **Ação:** acompanhar os checks do PR.
- **Esperado:** `ci.yml` e `spec-check.yml` verdes. Como não há código de aplicação, o
  portão de `validation.md` não se aplica.
