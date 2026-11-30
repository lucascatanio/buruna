# Research: Auditar a documentação contra o código

Decisões tomadas no planejamento. As decisões R1 e R2 foram do mantenedor em 2026-11-30.
As demais são de método, sem efeito no que o leitor dos docs vê.

## Levantamento inicial (2026-11-30, `dev` em `327cdd4`)

- **Docs no escopo:** 7 de referência (ARCHITECTURE 436 linhas, DEPLOYMENT 461,
  DEVELOPMENT 153, SECURITY 154, glossário 137, DATABASE 134, TESTING 50) e 6 de entrada
  (README 77, CONTRIBUTING 110, CLAUDE.md 56, template de PR, 2 templates de issue).
- **Diagramas em texto:** 9 no total.

  | Doc | Seção | Linhas | Vira |
  |---|---|---|---|
  | DATABASE | §1 Diagrama de entidades | 29 | `erDiagram` |
  | ARCHITECTURE | §3 Camadas e regra de dependência | 7 | `flowchart` |
  | ARCHITECTURE | §6.1 Cadastro e aprovação | 12 | `sequenceDiagram` |
  | ARCHITECTURE | §6.3 Leitura de obra | 13 | `sequenceDiagram` |
  | ARCHITECTURE | §6.3.1 Leitura de capítulo | 10 | `sequenceDiagram` |
  | ARCHITECTURE | §6.4.1 Upload de capítulo | 12 | `sequenceDiagram` |
  | ARCHITECTURE | §6.4.2 Importação do MangaDex | 13 | `sequenceDiagram` |
  | DEPLOYMENT | §1 Visão geral | 74 | `flowchart` |
  | SECURITY | Ciclo de vida do JWT + Refresh Token | 35 | `sequenceDiagram` |

- **Fluxos da ARCHITECTURE §6 sem diagrama hoje:** §6.2 (autenticação, que remete à
  SECURITY), §6.4, §6.5, §6.6, §6.6.1 e §6.7. Pela FR-008, os cinco últimos ganham
  diagrama de sequência na própria seção. A §6.2 continua apontando para o diagrama da
  SECURITY, que serve aos dois docs (caso de borda da spec), para não duplicar.
- **Banco:** 37 migrations (V1–V37) e 19 tabelas no estado final (`mangas` e `manga_tags`
  foram renomeadas para `works` e `work_tags` na V27).
- **Backend:** 404 arquivos Java em `src/main`, 21 controllers, 6 contextos mais `shared/`
  e `feedback/`.
- **Divergência já vista:** a DEPLOYMENT §1 lista 5 contextos no backend, e o código tem 6
  (falta `sourcing`). Ela entra no registro como D-01 quando a auditoria começar.

## R1. Formato dos diagramas: Mermaid dentro do próprio `.md`

**Decisão:** cada diagrama é um bloco ` ```mermaid ` no próprio doc, no lugar do desenho em
texto. Os tipos usados são `sequenceDiagram` (fluxos), `erDiagram` (modelo de dados) e
`flowchart` (camadas e infraestrutura).

**Motivo:** o GitHub desenha o bloco como imagem, a fonte é o próprio doc (FR-011) e o
diff de um PR que muda o diagrama continua legível. Não há passo de geração nem SVG para
manter sincronizado.

**Alternativas consideradas:** fonte (PlantUML/D2) com SVG gerado e commitado, que dá mais
controle visual, mas precisa de um passo de geração e deixa fonte e imagem se
desencontrarem; draw.io/Excalidraw, com layout livre, mas diff ilegível e revisão só
visual.

**Consequências:**
- Só sintaxe que o GitHub desenha hoje: nada de tipos beta (`architecture-beta`,
  `block-beta`). A infraestrutura usa `flowchart` com `subgraph`.
- O preview do VS Code precisa de extensão para desenhar Mermaid. O GitHub é a referência
  de como o doc aparece (FR-007).

## R2. Diagrama de entidades com as colunas completas

**Decisão:** a DATABASE §1 vira um único `erDiagram` com as 19 tabelas, cada uma com todas
as colunas e o tipo, marcando `PK`, `FK` e `UK`, e com a cardinalidade de cada
relacionamento.

**Consequências para o resto da DATABASE:**
- **§2 (constraints e índices):** saem as linhas que só listam colunas novas (V17, V20,
  V21, V31 e parecidas), porque o diagrama já mostra as colunas. Ficam o que o diagrama não
  mostra: `INDEX`, `CHECK`, PK composta explicada e a coluna de observação com o porquê.
- **§3 (migrations):** continua como tabela.
- **Diagrama ilegível:** se no GitHub as 19 tabelas com colunas ficarem ilegíveis mesmo com
  o zoom do visualizador, a auditoria para e leva o caso ao mantenedor antes de dividir por
  contexto. A spec permite dividir (edge case), mas a escolha foi um diagrama só.

**Alternativas consideradas:** só relacionamentos e chaves, com a §2 intacta; um diagrama
por contexto mais uma visão geral.

## R3. De onde vêm as colunas: o schema aplicado, não a leitura das migrations

**Decisão:** as 37 migrations são aplicadas em ordem, com `psql`, num Postgres 16
descartável em Docker, numa porta livre (5434). As colunas, tipos, chaves e constraints
saem do `\d` de cada tabela. Os nomes e os papéis que o diagrama e a §2 citam são
conferidos nas entidades JPA.

**Motivo:** reconstruir o estado final lendo 37 arquivos de `ALTER` à mão é onde o erro
aparece. Aplicar o SQL dá o schema real. Uma porta separada não interfere em outras
sessões que usam a 5433.

**Alternativas consideradas:** subir o backend para o Flyway rodar, que é mais pesado e
disputa portas com outras sessões; ler as entidades JPA, que mostram o mapeamento e não o
schema (sem `CHECK` nem índice).

## R4. Método da auditoria: afirmação por afirmação, doc por doc

**Decisão:** para cada doc do escopo, ler seção por seção e conferir cada afirmação
verificável (FR-003) no repositório, por busca e leitura do código. Cada divergência entra
no registro (R6) no momento em que aparece. A ordem segue as prioridades da spec:
ARCHITECTURE, DATABASE, DEVELOPMENT, TESTING, DEPLOYMENT, SECURITY, glossário, e depois os
docs de entrada.

**Divisão do trabalho:** a varredura de cada doc pode ir para um subagente Sonnet, com
prompt fechado: o doc, a lista do que conferir, o formato do registro e a proibição de
editar arquivo. As correções no doc, as decisões e a revisão do que o subagente trouxe
ficam na sessão principal. Divergência sem evidência (trecho de código ou saída de
comando) não entra no registro.

**Motivo:** a FR-003 lista o que é verificável. Separar varredura e correção mantém a
decisão sobre o texto num lugar só, e o registro fica com evidência auditável.

## R5. Diagramas em texto são corrigidos já em Mermaid

**Decisão:** quando a auditoria acha divergência num desenho em texto, a correção é feita
direto no diagrama Mermaid que o substitui. O desenho antigo não é corrigido antes.

**Motivo:** corrigir o desenho em texto e depois reescrevê-lo é trabalho dobrado. A US1
continua testável sozinha, porque o registro mostra cada divergência de diagrama e o
diagrama novo é conferido contra o código.

**Consequência:** o conteúdo de cada diagrama novo é conferido contra o código (US1) e
contra o desenho antigo (FR-012: nada se perde, a menos que o registro diga que saiu do
código).

## R6. Registro da auditoria em `auditoria.md`

**Decisão:** o registro da FR-013 fica em `specs/004-auditar-documentacao/auditoria.md`,
com o formato do [data-model.md](data-model.md). O `research.md` guarda só as decisões de
planejamento.

**Motivo:** o registro é o produto da auditoria e cresce durante o trabalho. Misturá-lo com
as decisões de planejamento atrapalha a leitura das duas coisas.

## R7. Divergência de "código suspeito": pergunta em lote, por doc

**Decisão:** as divergências em que o código parece errado (FR-005) se acumulam no registro
com o estado `aguardando decisão`. Ao fim de cada doc, vão ao mantenedor num formulário
curto, uma pergunta por divergência, com o trecho do doc, o do código e as opções. O texto
afetado não muda até a resposta.

**Motivo:** perguntar a cada achado interrompe demais. Esperar o fim da auditoria inteira
segura correções que dependem da resposta. O lote por doc fica no meio.

**Opções que cada pergunta oferece:** (a) o doc passa a descrever o código e abre-se issue
para o código; (b) o doc fica como está e abre-se issue para o código; (c) o doc passa a
descrever o código e não há issue (o comportamento é o certo). As issues são criadas só
depois da confirmação do mantenedor, porque são ação externa.

## R8. Verificações mecânicas ficam fora do repositório

**Decisão:** a checagem de links internos (arquivo e âncora), a busca por desenho em texto
que sobrou e o parse dos blocos Mermaid são comandos e scripts de uso único, rodados do
scratchpad, sem nada commitado. O parse usa o `mermaid-cli` pela imagem Docker oficial
(`minlag/mermaid-cli`), e a confirmação final é ver os diagramas no GitHub, na aba de
arquivos do PR.

**Motivo:** a spec não pede ferramenta permanente, e a constituição (VI) pede motivo
concreto para infraestrutura nova. Um verificador de links no CI pode virar issue depois,
se o mantenedor quiser.

**Alternativas consideradas:** um workflow de CI com verificador de links e de Mermaid,
que impediria regressões, mas aumenta o escopo e cria manutenção.

## R9. Fatos que só existem em produção

**Decisão:** o que a DEPLOYMENT afirma sobre produção (agendamentos do Cloud Scheduler,
configuração dos serviços e do Job, buckets, segredos) e que o repositório não mostra é
conferido assim: primeiro contra `.github/workflows/deploy.yml` e os scripts; o que
continuar sem evidência vai para o mantenedor com o comando `gcloud ... describe` (só
leitura) para ele rodar, conforme a regra de mutações em produção. Nenhum comando que
altera produção é executado.

## R10. Onde o trabalho acontece

**Decisão:** worktree próprio (`../buruna-wt-004`) a partir de `origin/dev`, branch
`docs/004-auditar-documentacao`. A spec, o plano e os artefatos desta pasta, que hoje
estão sem commit no checkout principal, são movidos para lá no começo da implementação.
Um commit por doc auditado (`docs(<doc>): ...`) e PR para `dev` sem a label `sem-spec`,
porque não há código de aplicação no PR.

**Motivo:** outras sessões usam o checkout principal (memória do projeto). Commit por doc
deixa a revisão do PR andar doc a doc.
