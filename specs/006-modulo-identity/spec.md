# Feature Specification: Módulo Identity da v3

**Feature Branch**: `docs/196-spec-identity`

**Created**: 2027-01-01

**Status**: Draft

**Issue**: [#196](https://github.com/lucascatanio/buruna/issues/196)

**Input**: User description: "Módulo Identity da v3 (issue #196): cadastro com aprovação ou convite, login com senha e com Google, sessão por dispositivo, 2FA, redefinição de senha, papéis USER/COLLABORATOR/ADMIN, telas de admin de usuários, exclusão de conta com anonimização e continuidade das contas atuais no corte."

## Contexto

O Burūna é um site fechado: só lê quem o ADMIN deixou entrar. A v3
([REDESIGN](../../docs/REDESIGN.md), §4.1 e §6.1) reescreve o site, e o Identity é o primeiro
módulo porque os outros precisam saber quem é a pessoa e o que ela pode fazer.

Além de refazer o que existe, o módulo resolve quatro incômodos da v2:

- entrar no celular derruba a sessão do PC, porque só vale uma por vez;
- quem o ADMIN já conhece passa pela mesma fila de aprovação de um estranho;
- só dá para entrar com senha;
- ninguém vê onde a própria conta está aberta.

O que muda para quem usa:

| Assunto | v2 | v3 |
|---|---|---|
| Entrada | Pedido de acesso com aprovação | Pedido com aprovação, ou convite |
| E-mail do cadastro | Nunca confirmado | Confirmado por link antes de o pedido chegar ao ADMIN |
| Login | E-mail e senha | E-mail e senha, ou Google |
| Sessões | Uma por pessoa | Uma por dispositivo, com tela para encerrar |
| 2FA perdido | Só mexendo no banco | Códigos de recuperação |
| Papel de leitor | `READER` | `USER`, com a mesma função |
| Inatividade | Aviso em 75 dias e desativação em 90 | Não existe |
| Cota de armazenamento | Por usuário | Não existe (a coleção privada saiu) |

## Clarifications

### Session 2027-01-01

- Q: Como vincular o Google a uma conta com senha que já existe com o mesmo e-mail? → A: As
  contas novas confirmam o e-mail por um link que expira, e com o e-mail confirmado o vínculo é
  automático.
- Q: E as contas da v2, que nunca confirmaram o e-mail? → A: O primeiro login com Google pede a
  senha uma vez (e o código, se houver 2FA) para vincular.
- Q: Com o e-mail confirmado e o 2FA ligado, o vínculo também é automático? → A: Não. Pede o código
  uma vez, só para vincular.
- Q: No primeiro login com Google, de onde vêm o nome de usuário e a apresentação? → A: De uma tela
  para completar o cadastro. Com convite, só o nome.
- Q: Quem só usa Google pode passar a ter senha? → A: Sim, pelo link de "esqueci a senha".
- Q: Como o ADMIN convida alguém? → A: Copia o link ou digita um e-mail para o site enviar. O e-mail
  só serve para a entrega: entra quem usar o link primeiro.
- Q: Como volta a entrar quem perde o aplicativo do 2FA? → A: Com códigos de recuperação guardados ao
  ligar o 2FA. O ADMIN não desliga o 2FA de ninguém.
- Q: O ADMIN ainda desativa contas à mão, e o que acontece com as inativas da v2? → A: Desativa e
  reativa. As inativas da v2 chegam ativas, inclusive as desativadas à mão, porque a v2 não guarda
  o motivo.
- Q: Como quem só usa Google confirma a exclusão da conta? → A: Escolhe de novo a mesma conta na tela
  do Google.
- Q: Em quanto tempo vale a mudança de papel, a desativação ou o fim de uma sessão? → A: Em até 15
  minutos.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Entrar com senha e continuar conectado (Priority: P1)

Uma pessoa com conta ativa informa e-mail e senha e entra. Fecha o navegador, volta no dia
seguinte e continua conectada. Quando quer, sai, e aquele dispositivo deixa de ter acesso.

**Why this priority**: todos os outros módulos dependem de saber quem está usando o site.

**Independent Test**: com uma conta ativa criada pelo comando de ambiente local, entrar,
recarregar a página, abrir uma segunda aba, sair e conferir que as telas protegidas voltam a
pedir login.

**Acceptance Scenarios**:

1. **Given** uma conta ativa, **When** a pessoa informa e-mail e senha corretos, **Then** entra
   e vê a tela que tinha pedido antes do login, ou a inicial.
2. **Given** um e-mail sem conta ou uma senha errada, **When** a pessoa tenta entrar, **Then**
   recebe a mesma mensagem nos dois casos.
3. **Given** uma pessoa conectada, **When** fecha o navegador e volta dentro do prazo da
   sessão, **Then** continua conectada sem informar a senha.
4. **Given** duas abas abertas no mesmo navegador, **When** as duas renovam a sessão ao mesmo
   tempo, **Then** as duas continuam conectadas e nenhuma mostra erro.
5. **Given** uma pessoa conectada, **When** sai, **Then** a sessão daquele dispositivo acaba, e
   sair de novo não dá erro.
6. **Given** uma conta aguardando aprovação, **When** a pessoa acerta a senha, **Then** não
   entra e lê que o cadastro ainda não foi aprovado.
7. **Given** um visitante na tela de login, **When** clica no link do projeto, **Then** o
   repositório no GitHub abre em outra aba.

---

### User Story 2 - Pedir acesso e ser aprovado (Priority: P1)

Um visitante preenche e-mail, nome de usuário, senha e uma mensagem de apresentação, e confirma
o e-mail por um link. Os ADMINs recebem um aviso, abrem a lista de pendentes, leem a
apresentação e aprovam ou recusam. A pessoa é avisada por e-mail nos dois casos.

**Why this priority**: é a porta de entrada de hoje e o que mantém o site fechado.

**Independent Test**: fazer um pedido, confirmar o e-mail, conferir o aviso ao ADMIN, aprovar e
entrar com a conta; fazer outro, recusar com motivo e conferir o e-mail.

**Acceptance Scenarios**:

1. **Given** um visitante sem conta, **When** envia o pedido com dados válidos, **Then** recebe um
   e-mail com um link de confirmação, e o ADMIN ainda não vê nada.
2. **Given** um pedido à espera de confirmação, **When** a pessoa abre o link e confirma, **Then** a
   conta fica `PENDING` com papel `USER`, e os ADMINs ativos recebem um e-mail.
3. **Given** um link de confirmação vencido, **When** alguém o abre, **Then** lê que ele venceu e
   encontra o caminho para pedir acesso de novo.
4. **Given** um pedido pendente, **When** o ADMIN aprova, **Then** a conta fica `ACTIVE`, a
   pessoa recebe um e-mail e consegue entrar.
5. **Given** um pedido pendente, **When** o ADMIN recusa, com ou sem motivo, **Then** os dados
   do pedido são apagados, a pessoa recebe um e-mail com o motivo, se houver, e pode pedir de
   novo.
6. **Given** um e-mail que já tem conta, **When** alguém pede acesso com ele, **Then** a tela
   responde como num pedido novo, nenhuma conta é criada, e o dono do e-mail recebe um aviso.
7. **Given** um nome de usuário em uso, **When** alguém o escolhe, **Then** o formulário aponta o
   erro nesse campo.
8. **Given** um pedido já resolvido por um ADMIN, **When** outro tenta aprovar ou recusar,
   **Then** nada muda, e ele lê que o pedido já foi resolvido.

---

### User Story 3 - As contas atuais continuam valendo depois do corte (Priority: P1)

Quem já usa o Burūna abre o site no dia seguinte ao corte, entra com o e-mail e a senha de
sempre, usa o código do aplicativo autenticador de sempre se tiver 2FA, e encontra a conta com
o mesmo nome e o papel equivalente.

**Why this priority**: se as contas não atravessarem, o corte deixa todo mundo do lado de fora.

**Independent Test**: carregar contas no formato da v2 (com e sem 2FA, em cada papel e
situação) e entrar com a senha e o código originais.

**Acceptance Scenarios**:

1. **Given** uma conta ativa vinda da v2, **When** a pessoa usa a senha atual, **Then** entra sem
   redefinir nada.
2. **Given** essa conta depois do primeiro login, **When** a pessoa entra de novo, **Then** a
   senha continua valendo e já está guardada no formato de proteção da v3.
3. **Given** uma conta da v2 com 2FA, **When** a pessoa usa o aplicativo já configurado, **Then**
   o código é aceito sem novo cadastro.
4. **Given** uma conta `READER` da v2, **When** ela chega à v3, **Then** tem papel `USER`;
   `COLLABORATOR` e `ADMIN` continuam iguais.
5. **Given** uma sessão aberta na v2, **When** o corte acontece, **Then** a pessoa precisa entrar
   de novo, uma vez.
6. **Given** uma conta inativa na v2, **When** chega à v3, **Then** está `ACTIVE`, e a pessoa entra
   com a senha de antes.
7. **Given** uma conta da v2 com 2FA, **When** a pessoa entra pela primeira vez, **Then** é avisada de
   que ainda não tem códigos de recuperação e pode gerá-los.
8. **Given** uma conta já excluída na v2, **When** chega à v3, **Then** continua anonimizada e
   ninguém entra nela.

---

### User Story 4 - Entrar por convite (Priority: P2)

O ADMIN cria um convite e copia o link para mandar por onde quiser, ou digita um e-mail para o
site enviar. A pessoa abre o link, escolhe como vai entrar e já começa a usar o site, sem fila.

**Why this priority**: tira da fila quem o ADMIN já conhece, mas o site funciona sem isso.

**Independent Test**: criar um convite, aceitar com senha e entrar direto; tentar reusar o link,
usar um vencido e um cancelado.

**Acceptance Scenarios**:

1. **Given** um convite válido, **When** a pessoa conclui o cadastro por ele, com senha ou com
   Google, **Then** a conta nasce `ACTIVE` com papel `USER`, a pessoa já está conectada, e o convite
   fica usado.
2. **Given** um convite usado, vencido ou cancelado, **When** alguém abre o link, **Then** lê que
   o convite não vale mais e encontra o caminho para pedir acesso.
3. **Given** um convite válido, **When** duas pessoas tentam usá-lo ao mesmo tempo, **Then** só
   uma conta é criada.
4. **Given** convites criados, **When** o ADMIN abre a lista, **Then** vê a situação de cada um e
   pode cancelar os que ainda não foram usados.
5. **Given** um convite enviado a um e-mail, **When** a pessoa se cadastra com outro, **Then** o
   cadastro é aceito: o e-mail do convite só serviu para a entrega.

---

### User Story 5 - Entrar com Google (Priority: P2)

A pessoa clica em "Entrar com Google", escolhe a conta e entra. Se ainda não tem conta no
Burūna, completa o cadastro, e o pedido vai para a aprovação do ADMIN.

**Why this priority**: facilita a entrada, mas a senha já cobre o acesso.

**Independent Test**: com contas Google de teste, entrar com um e-mail sem conta, com um já
vinculado e com um igual ao de uma conta com senha; cancelar no meio.

**Acceptance Scenarios**:

1. **Given** uma conta Google já vinculada a uma conta ativa, **When** a pessoa entra com ela,
   **Then** entra sem senha e sem código de 2FA do Burūna.
2. **Given** uma conta Google com e-mail desconhecido e sem convite, **When** a pessoa entra com
   ela, **Then** escolhe o nome de usuário e escreve a apresentação; ao enviar, a conta nasce
   `PENDING` e segue a aprovação da User Story 2, sem confirmar o e-mail de novo.
3. **Given** a tela de completar o cadastro, **When** a pessoa desiste, **Then** nenhum pedido é
   criado.
4. **Given** uma conta com senha, e-mail confirmado e sem 2FA, **When** a pessoa entra com a conta
   Google do mesmo e-mail, **Then** as duas ficam vinculadas, e ela entra.
5. **Given** a mesma situação com o 2FA ligado, **When** a pessoa entra com Google pela primeira
   vez, **Then** informa o código para vincular, e nos próximos logins com Google não.
6. **Given** uma conta com senha e e-mail não confirmado, como as da v2, **When** a pessoa entra com
   a conta Google do mesmo e-mail, **Then** precisa da senha, e do código se tiver 2FA, para
   vincular; sem isso, nada é vinculado e ela não entra.
7. **Given** a tela do Google aberta, **When** a pessoa cancela ou o retorno é inválido, **Then**
   volta ao login com uma mensagem clara, e nada é criado.

---

### User Story 6 - Redefinir a senha esquecida (Priority: P2)

A pessoa informa o e-mail, recebe um link, escolhe outra senha e volta a entrar.

**Why this priority**: sem isso, esquecer a senha vira trabalho manual do ADMIN.

**Independent Test**: pedir o link, trocar a senha, conferir que a antiga não vale mais e que as
sessões abertas caíram; repetir com link usado, vencido e conta com 2FA.

**Acceptance Scenarios**:

1. **Given** uma conta ativa, **When** a pessoa pede a redefinição, **Then** recebe um e-mail com
   um link que vale 1 hora e serve uma vez.
2. **Given** um e-mail sem conta ou de conta não ativa, **When** alguém pede a redefinição,
   **Then** a tela responde igual, e nenhum link é enviado.
3. **Given** um link válido, **When** a pessoa define a nova senha, **Then** a antiga deixa de
   valer e todas as sessões dela são encerradas.
4. **Given** uma conta com 2FA, **When** a pessoa usa o link, **Then** precisa também do código,
   e um código errado não gasta o link nem troca a senha.
5. **Given** um segundo pedido, **When** a pessoa usa o link do primeiro, **Then** ele é recusado.
6. **Given** uma conta que só entra pelo Google, **When** a pessoa pede a redefinição e usa o link,
   **Then** cria a primeira senha e passa a entrar dos dois jeitos.

---

### User Story 7 - Proteger a conta com um segundo fator (Priority: P2)

Quem entra com senha liga o 2FA na tela de segurança: lê o QR code com um aplicativo
autenticador, confirma um código e guarda os códigos de recuperação. O próximo login com senha
pede o código do aplicativo, e os de recuperação servem para quando ele se perder.

**Why this priority**: já existe na v2 e protege sobretudo o ADMIN.

**Independent Test**: ligar o 2FA, sair, entrar com o código do aplicativo e depois com um de
recuperação, errar até bloquear, desligar.

**Acceptance Scenarios**:

1. **Given** uma conta com senha, **When** a pessoa lê o QR code e confirma um código, **Then** o
   2FA fica ligado, e os códigos de recuperação aparecem uma única vez; sem a confirmação,
   continua desligado.
2. **Given** o 2FA ligado, **When** a pessoa acerta a senha, **Then** ainda precisa do código para
   entrar.
3. **Given** um código já usado, **When** alguém o repete, **Then** é recusado.
4. **Given** 5 códigos errados seguidos, **When** a pessoa tenta de novo, **Then** o segundo fator
   fica bloqueado por 15 minutos.
5. **Given** o 2FA ligado, **When** a pessoa informa um código válido na tela de segurança,
   **Then** pode desligá-lo.
6. **Given** uma conta que só entra pelo Google, **When** a pessoa abre a tela de segurança,
   **Then** lê que a proteção vem da conta Google, e o 2FA não é oferecido.
7. **Given** uma pessoa que perdeu o aplicativo, **When** usa um código de recuperação, **Then**
   entra, aquele código não serve mais, e ela vê quantos restam.
8. **Given** uma pessoa conectada com 2FA, **When** informa um código válido e gera novos códigos de
   recuperação, **Then** os anteriores deixam de valer.

---

### User Story 8 - Ver e encerrar as próprias sessões (Priority: P2)

A pessoa usa o site no celular e no PC ao mesmo tempo. Na tela de segurança vê onde a conta está
aberta e encerra uma sessão, ou todas as outras.

**Why this priority**: uma sessão por vez incomoda todo dia; a tela permite reagir a um aparelho
perdido.

**Independent Test**: entrar em dois navegadores, ver as duas sessões, encerrar uma pela outra.

**Acceptance Scenarios**:

1. **Given** uma pessoa conectada no PC, **When** entra no celular, **Then** os dois continuam
   conectados.
2. **Given** duas sessões, **When** a pessoa abre a lista, **Then** vê o dispositivo e o último
   uso de cada uma, e qual é a atual.
3. **Given** duas sessões, **When** encerra a outra, **Then** aquele dispositivo perde o acesso
   no prazo do FR-027 e precisa entrar de novo.
4. **Given** várias sessões, **When** escolhe encerrar todas as outras, **Then** só a atual fica.

---

### User Story 9 - Administrar usuários (Priority: P2)

O ADMIN lista os usuários, encontra uma pessoa e muda o papel dela ou desativa a conta.

**Why this priority**: sem isso ninguém vira COLLABORATOR, mas só o módulo Catalog precisa desse
papel.

**Independent Test**: como ADMIN, promover um usuário e conferir o novo acesso, desativar e
reativar outro; como COLLABORATOR, tentar abrir as mesmas telas.

**Acceptance Scenarios**:

1. **Given** um ADMIN, **When** abre a lista, **Then** vê nome, e-mail, papel, situação e data de
   cadastro, em páginas, e pode filtrar por situação e buscar por nome ou e-mail.
2. **Given** um ADMIN, **When** muda o papel de alguém, **Then** o novo papel vale no prazo do
   FR-027, sem a pessoa precisar entrar de novo.
3. **Given** um COLLABORATOR ou USER, **When** tenta abrir uma tela ou executar uma ação de
   administração, **Then** é recusado.
4. **Given** um único ADMIN ativo, **When** ele tenta deixar de ser ADMIN, se desativar ou excluir a
   conta, **Then** é recusado com a explicação.
5. **Given** uma conta ativa, **When** o ADMIN a desativa, **Then** as sessões dela acabam, e a
   pessoa não entra por nenhum método.
6. **Given** uma conta desativada, **When** o ADMIN a reativa, **Then** a pessoa volta a entrar com
   os mesmos dados, papel e métodos de entrada.

---

### User Story 10 - Excluir a própria conta (Priority: P3)

A pessoa pede a exclusão na tela de segurança, confirma que é ela mesma e perde o acesso. O que
publicou no catálogo continua, sem nada que a identifique.

**Why this priority**: é direito de quem usa, mas pouco frequente.

**Independent Test**: excluir uma conta com conteúdo publicado e conferir que o conteúdo ficou,
que os dados pessoais sumiram e que o mesmo e-mail pode pedir acesso de novo.

**Acceptance Scenarios**:

1. **Given** uma conta com senha, **When** a pessoa confirma com a senha, e com o código se tiver
   2FA, **Then** a conta é anonimizada e todas as sessões acabam.
2. **Given** uma conta que só entra pelo Google, **When** a pessoa pede a exclusão, **Then** escolhe a
   mesma conta na tela do Google para confirmar; outra conta Google, ou cancelar, não exclui nada.
3. **Given** uma confirmação errada, **When** a pessoa tenta excluir, **Then** nada muda, e ela
   continua conectada.
4. **Given** uma conta excluída, **When** alguém vê o que ela publicou, **Then** o conteúdo está
   lá sem nome nem e-mail da pessoa.
5. **Given** uma conta excluída, **When** a mesma pessoa pede acesso com o mesmo e-mail ou a
   mesma conta Google, **Then** começa do zero, como alguém novo.

### Edge Cases

- **Duas pessoas pedem o mesmo e-mail ou nome ao mesmo tempo:** só uma conta é criada.
- **Maiúsculas no e-mail e no nome de usuário:** `Ana@x.com` e `ana@x.com` são o mesmo e-mail, e
  `Ana` e `ana` são o mesmo nome. A v2 diferencia, então pode haver par que colida no corte
  (FR-048).
- **E-mail de aviso não sai:** o pedido confirmado, a aprovação e a recusa valem mesmo assim. O
  ADMIN vê o pendente na lista, e o link do convite pode ser copiado.
- **E-mail de confirmação não chega:** a pessoa faz o pedido de novo, e só o link mais recente vale.
- **Alguém pede acesso com o e-mail de outra pessoa:** o pedido não confirmado não reserva o
  e-mail. A página do link mostra o nome de usuário pedido e só confirma com um clique explícito,
  e o e-mail diz para ignorar se não foi a pessoa que pediu.
- **Nome tomado enquanto o pedido espera a confirmação:** ao confirmar, a pessoa escolhe outro nome,
  sem refazer o pedido.
- **Conta já vinculada a um Google, e outro Google chega com o mesmo e-mail:** o login é recusado, e
  o vínculo existente não muda.
- **Convidado digita errado o próprio e-mail:** ele entra, mas a conta fica com o e-mail não
  confirmado, e a tela de segurança mostra isso e reenvia o link.
- **Convite aberto por quem já tem conta ou pedido pendente:** o convite não muda a conta que
  existe nem é gasto. Quem está pendente depende da aprovação.
- **Link do convite perdido:** ele só aparece ao ser criado. O ADMIN cancela e cria outro.
- **Perdeu o aplicativo e os códigos de recuperação:** quem já vinculou o Google entra por ele. Os
  demais dependem do mantenedor, fora das telas, como na v2.
- **Conta muda de situação no meio do login com 2FA:** a situação é conferida de novo depois do
  código.
- **Resposta da renovação se perde na rede:** a pessoa continua conectada se tentar de novo
  dentro da tolerância do FR-024; depois dela, precisa entrar.
- **Sair e renovar ao mesmo tempo:** a sessão acaba, sem erro para a pessoa.
- **E-mail da conta Google muda:** o vínculo é com a conta Google, não com o e-mail dela. A
  pessoa continua entrando, e o e-mail no Burūna não muda.
- **Google sem e-mail verificado:** o login é recusado com a explicação.
- **Convite aberto por quem já está conectado:** nada é criado, e o convite continua válido.
- **Senha bloqueada por tentativas de outra pessoa:** o dono ainda entra pelo Google, se
  vinculado, ou espera o prazo.

## Requirements *(mandatory)*

### Functional Requirements

**Cadastro e aprovação**

- **FR-001**: O visitante MUST poder pedir acesso com e-mail, nome de usuário (3 a 50 caracteres),
  senha (mínimo de 8 caracteres) e mensagem de apresentação.
- **FR-002**: O pedido feito com senha MUST só chegar aos ADMINs depois que a pessoa confirmar o
  e-mail por um link, que vale 24 horas e serve uma vez. Enquanto não é confirmado, o pedido não
  reserva e-mail nem nome; passado o prazo, é descartado.
- **FR-003**: A conta criada sem convite MUST nascer `PENDING`, com papel `USER`, e não dar acesso
  a nada até a aprovação.
- **FR-004**: O sistema MUST avisar por e-mail todos os ADMINs ativos a cada conta que fica
  `PENDING`.
- **FR-005**: O ADMIN MUST poder aprovar ou recusar um pedido pendente. A recusa aceita um motivo
  e apaga os dados do pedido. A pessoa MUST ser avisada por e-mail nos dois casos.
- **FR-006**: E-mail e nome de usuário MUST ser únicos, sem diferenciar maiúsculas de minúsculas.
- **FR-007**: O pedido com e-mail já cadastrado MUST ter a mesma resposta de um pedido novo, e o
  aviso vai só para o dono do e-mail.
- **FR-008**: Pedido de acesso, login com senha e pedido de redefinição MUST passar por uma
  verificação contra robôs.
- **FR-009**: Cada conta MUST registrar se o e-mail foi confirmado. Confirmam o e-mail: o link de
  confirmação, o link de redefinição de senha e o cadastro ou vínculo com uma conta Google do
  mesmo e-mail.

**Convite**

- **FR-010**: O ADMIN MUST poder criar um convite e copiar o link, ou informar um e-mail para o
  site enviá-lo. O e-mail informado não restringe quem usa o link.
- **FR-011**: O convite MUST servir para uma conta só, valer por 7 dias e poder ser cancelado
  antes do uso. O link aparece só no momento da criação.
- **FR-012**: A conta criada por convite MUST nascer `ACTIVE`, com papel `USER`, sem mensagem de
  apresentação. Se for criada com senha, a pessoa entra na hora e recebe o link de confirmação do
  e-mail.
- **FR-013**: O ADMIN MUST ver os convites com situação (pendente, usado, vencido, cancelado),
  data, e-mail de entrega, se houver, e a conta criada, quando usado.

**Login**

- **FR-014**: A pessoa MUST poder entrar com e-mail e senha ou com a conta Google vinculada.
- **FR-015**: Falha de login com senha MUST dar a mesma mensagem, e sem diferença perceptível de
  tempo, para e-mail inexistente e senha errada.
- **FR-016**: Depois de 5 senhas erradas seguidas, a verificação da senha daquela conta MUST ficar
  bloqueada por 15 minutos, em todo lugar que pede a senha. No login, a conta bloqueada dá a mesma
  resposta de senha errada, e o texto dela sempre cita o bloqueio temporário, para não revelar
  quais e-mails têm conta.
- **FR-017**: Só conta `ACTIVE` entra, por qualquer método. Depois de provar que é a dona, a
  pessoa MUST ler por que não entrou (aguardando aprovação ou desativada).
- **FR-018**: O login com Google MUST aceitar só conta Google com e-mail verificado e deixar a
  pessoa escolher a conta a cada vez.
- **FR-019**: O primeiro login com Google de e-mail desconhecido MUST pedir o nome de usuário e a
  apresentação antes de criar a conta `PENDING`. Com convite, pede só o nome, e a conta nasce
  `ACTIVE`.
- **FR-020**: O primeiro login com Google com o e-mail de uma conta existente MUST vincular as
  duas assim: e-mail confirmado e sem 2FA, automático; e-mail confirmado e com 2FA, depois do
  código; e-mail não confirmado, depois da senha, e do código se houver 2FA.
- **FR-021**: A tela de login MUST ter um link para o repositório do projeto, aberto em outra aba
  sem dar a ela acesso à página de origem.

**Sessão**

- **FR-022**: Cada login MUST criar uma sessão própria, sem encerrar as outras.
- **FR-023**: A sessão MUST durar 7 dias a partir do último uso.
- **FR-024**: Renovações simultâneas da mesma sessão MUST dar certo para todas as abas. A
  credencial recém-trocada continua aceita por 10 segundos; depois disso, é recusada.
- **FR-025**: A pessoa MUST ver as próprias sessões, com dispositivo, último uso e indicação da
  atual, e encerrar uma ou todas as outras. Ninguém vê nem encerra a sessão de outra pessoa.
- **FR-026**: Sair MUST encerrar a sessão do dispositivo e dar certo mesmo que ela já tenha
  acabado.
- **FR-027**: Mudança de papel, desativação, exclusão e encerramento de sessão MUST valer em até
  15 minutos nos dispositivos conectados.
- **FR-028**: Credencial de sessão, código de recuperação e os links de confirmação, redefinição e
  convite MUST ser guardados de um jeito que não permita usá-los a partir de uma cópia do banco.

**2FA**

- **FR-029**: Quem tem senha MUST poder ligar o 2FA com um aplicativo autenticador e desligá-lo
  informando um código válido. Ele só liga depois de um código confirmado.
- **FR-030**: Com 2FA ligado, o login com senha, a redefinição de senha, a exclusão da conta e o
  vínculo com o Google MUST exigir o código. O login com um Google já vinculado não exige.
- **FR-031**: Cada código MUST valer uma vez, e 5 erros seguidos, somando os do aplicativo e os de
  recuperação, MUST bloquear o segundo fator por 15 minutos.
- **FR-032**: Ao ligar o 2FA, a pessoa MUST receber 10 códigos de recuperação, mostrados uma única
  vez. Cada um serve uma vez, em qualquer lugar que peça o código do aplicativo. Ela vê quantos
  restam e pode gerar outros com um código válido, o que anula os anteriores.

**Redefinição de senha**

- **FR-033**: A pessoa MUST poder pedir um link de redefinição, que vale 1 hora, serve uma vez e
  deixa de valer quando outro é pedido. Só conta `ACTIVE` recebe o link.
- **FR-034**: O pedido MUST responder igual, e sem diferença perceptível de tempo, exista ou não a
  conta.
- **FR-035**: Redefinir a senha MUST encerrar todas as sessões da pessoa.
- **FR-036**: Quem só entra pelo Google MUST poder criar a primeira senha pelo mesmo link.

**Papéis e administração**

- **FR-037**: Os papéis MUST ser `USER`, `COLLABORATOR` e `ADMIN`, cada um com tudo o que o
  anterior pode. Cada pessoa tem um.
- **FR-038**: Só o ADMIN MUST acessar as telas e ações de administração de usuários: pendentes,
  lista, papéis, desativação e convites.
- **FR-039**: O ADMIN MUST poder listar os usuários em páginas, filtrar por situação, buscar por
  nome ou e-mail e mudar o papel de uma conta não excluída.
- **FR-040**: O ADMIN MUST poder desativar uma conta `ACTIVE` e reativar uma `INACTIVE`. Desativar
  encerra as sessões e não apaga dado nenhum.
- **FR-041**: O site MUST ter sempre ao menos um ADMIN ativo: a ação que tiraria o último é
  recusada, mesmo com dois ADMINs agindo ao mesmo tempo.
- **FR-042**: O módulo MUST oferecer aos outros módulos o identificador e o papel de quem está
  conectado, o nome de usuário a partir do identificador, os e-mails dos ADMINs ativos e a
  contagem de usuários ativos, e nada além disso.

**Exclusão de conta**

- **FR-043**: A pessoa MUST poder excluir a própria conta depois de confirmar que é a dona: com a
  senha, e o código se tiver 2FA; ou, se não tem senha, escolhendo de novo a mesma conta Google. A
  exclusão é definitiva.
- **FR-044**: A exclusão MUST apagar e-mail, nome de usuário, apresentação, senha, 2FA, códigos de
  recuperação, vínculo com o Google, sessões e links pendentes. O identificador fica, para o
  conteúdo publicado não perder a referência.

**Contas atuais**

- **FR-045**: O módulo MUST aceitar as contas da v2 com identificador, e-mail, nome, apresentação,
  data de cadastro, senha e 2FA preservados, trocando `READER` por `USER`. A senha é regravada no
  formato da v3 no primeiro login, sem ação da pessoa.
- **FR-046**: As contas `INACTIVE` da v2 MUST chegar `ACTIVE`; as `PENDING` continuam pendentes,
  sem precisar confirmar o e-mail; as `DELETED` continuam anonimizadas. Sessões e links de
  redefinição não atravessam.
- **FR-047**: Toda conta da v2 MUST chegar com o e-mail marcado como não confirmado.
- **FR-048**: O módulo MUST definir quais contas da v2 não cabem nas regras da v3 (e-mail ou nome
  que só difere em maiúsculas), para a migração apontá-las antes do corte, sem descartar nenhuma
  em silêncio.

### Key Entities *(include if feature involves data)*

- **Usuário**: a pessoa com acesso ou à espera dele. Tem e-mail, nome de usuário, apresentação,
  papel, situação, se o e-mail foi confirmado, e ao menos um método de entrada (senha, Google ou
  os dois). Com senha, pode ter 2FA e códigos de recuperação.
- **Pedido não confirmado**: pedido de acesso com senha à espera do clique no link. Vira usuário
  `PENDING` ao ser confirmado, ou some em 24 horas.
- **Situação do usuário**: `PENDING` (aguardando aprovação) → `ACTIVE` ⇄ `INACTIVE` (desativada pelo
  ADMIN), e `DELETED` (anonimizada, definitiva).
- **Convite**: autorização de um ADMIN para uma pessoa entrar sem fila. Tem e-mail de entrega
  opcional, validade, situação, quem criou e a conta que nasceu dele.
- **Sessão**: um dispositivo conectado. Tem nome do dispositivo, início, último uso e fim.
- **Pedido de redefinição de senha**: link de uso único, com validade, ligado a um usuário.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% das contas ativas e inativas da v2, numa cópia dos dados de produção, entram na
  v3 com a senha e o 2FA de hoje, fora as apontadas pelo FR-048.
- **SC-002**: A pessoa convidada sai do link e chega ao site conectada em menos de 2 minutos, sem
  ação do ADMIN.
- **SC-003**: O ADMIN resolve um pedido pendente em menos de 30 segundos depois de abrir a lista.
- **SC-004**: Com a mesma conta em dois dispositivos por 7 dias de uso, nenhum é desconectado por
  causa do outro.
- **SC-005**: Em 100 renovações simultâneas da mesma sessão, feitas por duas abas, nenhuma
  termina em erro ou desconexão.
- **SC-006**: Nenhuma ação de administração é aceita de USER ou COLLABORATOR: todas têm teste que
  prova a recusa.
- **SC-007**: Quem observa as respostas de login e de redefinição não distingue e-mail com conta
  de e-mail sem conta, nem pelo texto nem pelo tempo.
- **SC-008**: Depois de uma exclusão, uma busca nos dados do módulo não encontra e-mail, nome nem
  vínculo Google da pessoa.
- **SC-009**: Nenhum caminho de entrada ou de troca de senha de uma conta com 2FA dispensa o segundo
  fator, fora o login com um Google já vinculado: cada caminho tem teste.
- **SC-010**: Um dispositivo com a sessão encerrada, ou de conta desativada, perde o acesso em até
  15 minutos em todos os testes.
- **SC-011**: Todos os fluxos desta spec funcionam numa tela de 360 px de largura e só com o
  teclado.

## Assumptions

**Valores mantidos da v2:** senha de 8 caracteres ou mais, nome de 3 a 50, sessão de 7 dias, link
de redefinição de 1 hora, 2FA bloqueado por 15 minutos depois de 5 erros.

**Valores novos, adotados sem pergunta:** bloqueio da senha com os mesmos 5 erros e 15 minutos,
convite de 7 dias, link de confirmação de 24 horas, 10 códigos de recuperação, 10 segundos de
tolerância na renovação.

**Riscos aceitos**

- Escolher a conta no Google confirma a exclusão, mas o navegador já conectado ao Google não pede a
  senha dele. Num computador deixado aberto com os dois sites conectados, a confirmação não
  segura.
- As contas inativas da v2 voltam ativas mesmo que o ADMIN as tenha desativado de propósito. O
  ADMIN desativa de novo depois do corte, se for o caso.

**Fora do escopo**

- Trocar e-mail, nome de usuário ou avatar. A v2 não tem tela para isso, e o avatar não é usado.
- Inatividade automática e cota, que saem da v3 (REDESIGN §2.1).
- O script de migração, a janela de corte e a volta à v2 (#201). Aqui fica o contrato: o que o
  módulo aceita de uma conta da v2 (FR-045 a FR-048).
- O destino de progresso, histórico, avaliações e lista de leitura de quem exclui a conta, que
  cada módulo dono define (#198, #199).
- A tela do painel do ADMIN com números de vários módulos, que não pertence a nenhum deles.
- A configuração do limite de requisições na borda, que é infraestrutura.

**Dependências**

- **Spike (#192):** a spec não depende do resultado; o plano e o código, sim. O plano lê o
  registro dos achados antes de decidir como fazer o login com Google, a sessão e a borda.
- **Base da v3:** a spec do spike deixa para este módulo montar a base limpa de `server/` e
  `web/`, porque o código do spike não entra na `dev`. Essa base é a primeira fase do plano.
- **Portões e ambiente local (#194, #195):** sem eles o PR não tem verificação no CI nem como
  gravar o `validation.md`. Entram depois da base e antes do primeiro PR com comportamento.
- **Tela inicial:** até o Catalog (#197) existir, quem entra cai na página da própria conta.
