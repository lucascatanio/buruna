# Feature Specification: Auditar a documentação contra o código

**Feature Branch**: `docs/004-auditar-documentacao`

**Created**: 2026-11-30

**Status**: Draft

**Issue**: pendente (o mantenedor abre depois; a spec é atualizada com o número)

**Input**: User description: "preciso verificar se a documentação do projeto realmente reflete o estado atual da codebase (em código e arquitetura) e se não tiver atualizar os docs". Escopo combinado: docs de referência e docs de entrada; os diagramas e tabelas de banco que hoje estão em texto viram imagens, e os fluxos viram diagramas de sequência. Divergência em que o código parece errado é decidida caso a caso pelo mantenedor.

## Contexto

A constituição diz que os docs de referência "descrevem o sistema como ele é hoje" e que o
PR que muda comportamento atualiza o doc afetado. Desde o redesenho em capítulos (v2.0.0 e
v2.1.0), a entrada do contexto `sourcing`, o Job de ingestão e a migração da plataforma
(v2.3.1), muita coisa mudou em sequência, e nem toda mudança levou o doc junto. Um exemplo
já visível: a visão geral do deploy lista cinco contextos no backend, e o código tem seis.

O projeto recebe contribuição da comunidade. Quem chega de fora lê primeiro o README, o
CONTRIBUTING e a ARCHITECTURE, e confia no que está escrito. Doc desatualizado faz a pessoa
procurar classe que não existe, rodar comando que não funciona ou propor mudança contra uma
regra que já mudou.

Além disso, os diagramas (arquitetura, infraestrutura, modelo de dados e fluxos) estão
desenhados com caracteres de texto. São difíceis de ler em tela estreita, quebram quando
alguém edita uma linha e não mostram com clareza a ordem das mensagens entre as partes.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Contribuidor encontra nos docs de referência o sistema que existe (Priority: P1)

Uma pessoa que nunca mexeu no Burūna quer corrigir um bug na leitura de capítulos. Lê a
ARCHITECTURE para achar o contexto e o caso de uso, a DATABASE para entender as tabelas, a
TESTING para saber que tipo de teste escrever e a DEVELOPMENT para subir o ambiente. Tudo
que ela procura a partir do doc (pacote, classe, endpoint, tabela, migration, variável de
ambiente, comando, serviço de infraestrutura) existe com o nome e o papel descritos.

**Why this priority**: é o motivo da auditoria. Doc errado custa mais que doc ausente,
porque a pessoa acredita nele.

**Independent Test**: escolher ao acaso afirmações verificáveis de cada doc de referência
(nomes, contagens, caminhos, comandos, fluxos) e conferir cada uma no código e na
configuração do repositório. Todas batem.

**Acceptance Scenarios**:

1. **Given** um doc de referência cita um pacote, classe, endpoint, tabela ou migration,
   **When** a pessoa procura esse item no repositório, **Then** ele existe com o nome e a
   responsabilidade descritos.
2. **Given** a DEVELOPMENT descreve como subir o ambiente local, **When** alguém segue o
   passo a passo num checkout limpo, **Then** o ambiente sobe sem passo que o doc não cite.
3. **Given** um fluxo de usuário descrito na ARCHITECTURE, **When** a pessoa segue o fluxo
   no código, **Then** a ordem das chamadas, os participantes e os pontos de entrada são os
   do doc.
4. **Given** algo que o doc descreve saiu do código, **When** a auditoria termina, **Then**
   o doc não fala mais disso como se existisse.

---

### User Story 2 - Diagramas legíveis no lugar dos desenhos em texto (Priority: P2)

A mesma pessoa abre a DATABASE e vê o modelo de dados como diagrama de entidades, com as
tabelas, os relacionamentos e a cardinalidade. Na ARCHITECTURE, cada fluxo de usuário
aparece como diagrama de sequência, com as mensagens entre navegador, backend, Job de
ingestão e armazenamento na ordem em que acontecem. Na DEPLOYMENT, a infraestrutura aparece
como diagrama de componentes.

**Why this priority**: os desenhos em texto continuam corretos depois da US1, só ficam
difíceis de ler. A troca melhora a leitura, mas depende de o conteúdo já estar certo.

**Independent Test**: abrir cada doc no visualizador do GitHub e conferir que nenhum
diagrama ficou em caracteres de texto e que cada diagrama novo traz pelo menos a informação
do desenho que substituiu.

**Acceptance Scenarios**:

1. **Given** um diagrama desenhado em caracteres de texto num doc do escopo, **When** a
   auditoria termina, **Then** ele foi trocado por um diagrama visual com o mesmo conteúdo
   ou mais.
2. **Given** um fluxo de usuário da ARCHITECTURE, **When** a pessoa abre a seção, **Then**
   vê um diagrama de sequência daquele fluxo.
3. **Given** o modelo de dados da DATABASE, **When** a pessoa abre a seção, **Then** vê um
   diagrama de entidades com todas as tabelas atuais e seus relacionamentos.
4. **Given** um contribuidor precisa mudar um diagrama numa feature futura, **When** abre o
   repositório, **Then** encontra a fonte do diagrama versionada e consegue editá-la.

---

### User Story 3 - Docs de entrada corretos para quem chega (Priority: P3)

Uma pessoa encontra o repositório pelo GitHub. O README diz o que é o Burūna, qual stack ele
usa e como começar. O CONTRIBUTING explica branch, PR e o fluxo do Spec Kit como ele roda
hoje. O CLAUDE.md aponta para os arquivos certos. Os templates de PR e de issue pedem o que
o CI e a revisão realmente cobram.

**Why this priority**: esses docs mudam pouco e são curtos, mas são a primeira impressão do
projeto. Vêm depois porque quase tudo neles aponta para os docs de referência da US1.

**Independent Test**: seguir cada link, comando e versão citados nos docs de entrada e
conferir que levam ao lugar certo e batem com o repositório.

**Acceptance Scenarios**:

1. **Given** o README cita versões da stack, **When** comparadas com o que o projeto usa,
   **Then** são as mesmas.
2. **Given** o CONTRIBUTING descreve os portões do PR, **When** comparados com o que o CI
   cobra, **Then** são os mesmos.
3. **Given** qualquer link interno nos docs do escopo, **When** a pessoa clica, **Then**
   chega ao arquivo e à seção certos.

---

### User Story 4 - Mantenedor decide as divergências em que o código parece errado (Priority: P2)

Durante a auditoria aparece um caso em que o doc descreve o comportamento esperado e o
código faz outra coisa, por exemplo uma regra da constituição que o código não cumpre. O
mantenedor recebe o caso com o trecho do doc, o trecho do código e as opções, e decide o
que fazer com cada um.

**Why this priority**: sem essa decisão, a auditoria poderia "corrigir" o doc para
descrever um bug, ou deixar o doc dizendo algo falso. As duas saídas são piores que
perguntar.

**Independent Test**: conferir no registro da auditoria que cada divergência desse tipo tem
a decisão do mantenedor e o destino (doc ajustado, issue aberta ou os dois).

**Acceptance Scenarios**:

1. **Given** uma divergência em que o código parece errado, **When** a auditoria a
   encontra, **Then** o mantenedor é consultado antes de qualquer mudança no doc.
2. **Given** o mantenedor decidiu, **When** a auditoria termina, **Then** o registro mostra
   a decisão e, se for o caso, o número da issue aberta para o código.

---

### Edge Cases

- **Doc descreve algo que saiu do código** (rota antiga, tabela removida, contexto
  renomeado): o texto sai ou passa a dizer que foi removido e quando, conforme o
  estilo que o doc já usa para coisas legadas.
- **Código cumpre a regra, mas o doc repete a regra com outra redação**: a constituição é
  a fonte única. O doc passa a apontar para ela em vez de repetir.
- **Divergência entre o código e a constituição**: a constituição está fora do escopo. O
  caso vai para o mantenedor (US4), e se a regra precisar mudar, isso é uma emenda à parte.
- **Registro de decisões (ARCHITECTURE §7)**: é histórico. Decisão antiga não é reescrita.
  Corrige-se só link quebrado ou a marcação de decisão substituída, no padrão que o
  registro já usa.
- **Fato que só existe em produção** (agendamento, configuração de serviço na nuvem,
  segredos): o que não dá para conferir pelo repositório é confirmado com o mantenedor ou
  por consulta só de leitura. Nada é inventado nem mudado em produção.
- **Bug achado no código durante a auditoria**: não é corrigido aqui. Vira issue, e o doc
  descreve o comportamento atual ou o caso vai para a US4.
- **Issue já aberta sobre o mesmo ponto** (por exemplo a #169, chave de exemplo no
  `.env.example`): o doc é ajustado se estiver errado, e a correção de código fica na issue
  que já existe.
- **Fluxo já desenhado em outro doc do escopo** (a autenticação da ARCHITECTURE §6.2, cujo
  ciclo completo está na SECURITY): a seção aponta para o diagrama de lá em vez de
  duplicá-lo, e conta como fluxo com diagrama (FR-008, SC-005).
- **Diagrama grande demais para uma imagem legível** (o modelo de dados inteiro, por
  exemplo): pode ser dividido por contexto, desde que nenhuma tabela ou relacionamento se
  perca.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: A auditoria MUST conferir contra o repositório toda afirmação verificável dos
  docs de referência: ARCHITECTURE, DATABASE, DEPLOYMENT, DEVELOPMENT, TESTING, glossário de
  domínio e SECURITY.
- **FR-002**: A auditoria MUST conferir os docs de entrada: README, CONTRIBUTING, CLAUDE.md
  e os templates de PR e de issue.
- **FR-003**: São verificáveis, no mínimo: contextos e pacotes, classes e casos de uso
  citados, endpoints, tabelas, colunas e migrations (incluindo a contagem), variáveis de
  ambiente, comandos e scripts, serviços e jobs de infraestrutura, versões da stack, fluxos
  de usuário e links internos.
- **FR-004**: Toda divergência em que o doc está desatualizado MUST ser corrigida no doc,
  para descrever o código como ele é.
- **FR-005**: Toda divergência em que o código parece violar o que o doc ou a constituição
  descrevem MUST ser levada ao mantenedor antes de mudar o doc, com o trecho do doc, o trecho
  do código e as opções. A decisão vale só para aquele caso.
- **FR-006**: A auditoria MUST NOT mudar código de aplicação, configuração de produção nem
  a constituição. O que precisar disso vira issue.
- **FR-007**: Todo diagrama dos docs do escopo desenhado em caracteres de texto MUST virar
  diagrama visual, renderizado onde os contribuidores leem os docs (o GitHub).
- **FR-008**: Cada fluxo de usuário descrito na ARCHITECTURE MUST ter um diagrama de
  sequência, inclusive os que hoje são só texto corrido. O diagrama fica na própria seção
  ou, quando o mesmo fluxo já está desenhado em outro doc do escopo, a seção aponta para
  ele.
- **FR-009**: O modelo de dados da DATABASE MUST virar diagrama de entidades com todas as
  tabelas atuais, seus relacionamentos e a cardinalidade.
- **FR-010**: A visão geral de infraestrutura da DEPLOYMENT MUST virar diagrama de
  componentes.
- **FR-011**: Todo diagrama novo MUST ter a fonte versionada no repositório, editável por um
  contribuidor sem depender de conta ou ferramenta paga.
- **FR-012**: Nenhum diagrama novo MUST perder informação que o desenho em texto tinha. Se o
  detalhe não cabe no diagrama, fica no texto ao lado.
- **FR-013**: A auditoria MUST manter um registro, na pasta desta feature, com cada
  divergência encontrada: doc e trecho, o que o código mostra, o tipo (doc desatualizado ou
  código suspeito) e o destino (corrigido, decisão do mantenedor, issue).
- **FR-014**: Todo texto novo ou reescrito nos docs MUST estar em pt-BR, em frases curtas e
  diretas como as dos docs atuais, e não repetir regra da constituição: aponta para ela.

### Key Entities

- **Doc do escopo**: um arquivo de documentação auditado, com seu público (contribuidor,
  quem chega, operação) e as afirmações verificáveis que contém.
- **Divergência**: uma afirmação do doc que não bate com o repositório. Tem o trecho do doc,
  a evidência no código, o tipo e o destino.
- **Diagrama**: a representação visual de arquitetura, infraestrutura, modelo de dados ou
  fluxo, com fonte versionada e o desenho em texto que substitui.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos docs do escopo auditados, e toda divergência encontrada aparece no
  registro com destino definido. Nenhuma fica sem destino.
- **SC-002**: Numa amostra de 20 afirmações verificáveis tiradas ao acaso dos docs do escopo
  depois da auditoria, as 20 batem com o repositório.
- **SC-003**: Zero link interno quebrado (arquivo ou âncora) nos docs do escopo.
- **SC-004**: Zero diagrama em caracteres de texto nos docs do escopo.
- **SC-005**: 100% dos fluxos de usuário da ARCHITECTURE com diagrama de sequência.
- **SC-006**: Alguém que segue só a DEVELOPMENT num checkout limpo sobe o ambiente local sem
  precisar de passo fora do doc.
- **SC-007**: Toda divergência do tipo "código suspeito" tem a decisão do mantenedor
  registrada antes de o doc mudar.

## Assumptions

- O escopo é o combinado: docs de referência e docs de entrada. Ficam fora a constituição,
  o BRAND.md e as pastas de `specs/` (que são registro histórico de cada feature).
- "Estado atual" é a branch `dev` no momento em que a auditoria começa. Mudança que entrar
  na `dev` durante o trabalho é conferida de novo antes do PR.
- A forma de produzir os diagramas (texto que o GitHub desenha ou arquivo de imagem gerado)
  é decisão do plano, que traz as alternativas para o mantenedor escolher. A spec só exige
  que renderizem no GitHub e que a fonte fique editável no repositório.
- A constituição dispensa spec para ajuste de doc (regra 5). O mantenedor escolheu o fluxo
  com spec pelo tamanho da auditoria. Como o PR não muda código de aplicação, o portão de
  `validation.md` do CI não se aplica; a validação é o registro de divergências e os
  critérios acima.
- A issue no GitHub ainda não existe. O mantenedor abre durante o trabalho, a spec passa a
  citá-la, e ela é pré-requisito do PR (constituição, regra 1).
