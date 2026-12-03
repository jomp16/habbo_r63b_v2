# Cruzamento de mascotes (caixas de criação)

Status: **implementado** (2026-12-03) e testado no AIR WIN63-202611041140 via hcd: botão "Reproduzir" → os dois
cachorros sobem na caixa → janela com as 4 categorias e os filhotes desenhados → "Vamos cruzar" → filhote na sala,
caixa apagada, `ACH_DogBreeder`; "Não, obrigado" devolve a caixa ao estado 0. Código: `V44__pet_breeding.sql`,
`PetBreeding` (regras), `BreedingNestItemInteractor` (caixa + handoff), `PetAI` (`BREED`), `PetCommand.BREED`,
`PetBreedingConfirmHandler`/`PetBreedingCancelHandler`, `PetBreeding*Response`; testes `PetBreedingTest` e
`BreedingNestTest`. Diferenças do plano abaixo: o filhote nasce **na sala** (não no inventário), 2641/2194 não são
usados (são da planta monstro), os prazos são 2 min sozinho na caixa e 60 s de janela sem resposta, e as cores dos
filhotes NÃO entraram em `pet_breeds` (o catálogo listaria as não vendáveis; o filhote usa a paleta direto).
Headers de PRODUCTION (2016, 2021-04, 2021-11, 2023-11) conferidos no AS3 de cada uma (composers do
AvatarInfoWidget, eventos do handler de pets da sessão; mesmo formato dos parsers); 2016: 3382/2713 in,
634/1625/2527 out. O hash do `Messages.txt` NÃO é confiável entre PRODUCTION: o da permissão de cruzar do 2016 é o
da permissão de montar no 2021. 2011/2012 DISABLED (o client não tem a janela da caixa).

FAQ dos filhotes (Sulake), aplicado: cruzar **gasta energia** (`PetBreeding.ENERGY_PERCENT` = 50% da máxima: o
mascote recusa o comando sem ela e cada pai a perde no nascimento; a comida devolve 15% por porção), **com fome ou
infeliz não cruza** (já era a regra), e **sem lugar para o filhote** (`PetLimits.birthError`: sala cheia ou o dono da
caixa com `max_own_pets_per_room` mascotes nela) a janela nem abre, ou, se encheu depois, fecha: o dono recebe o
`ROOM_PET_ERROR_NOTIFICATION` (2 ou 5) e os pais saem da caixa. NÃO aplicado: "os pais precisam ter o cruzamento
habilitado pelos donos". No client (2013, PRODUCTION 2016–2023 e AIR) a caixa de "permitir cruzar"
(`toggle_breeding_permission`, `hasBreedingPermission` do PetInfo) só aparece no menu da **planta monstro** (nível
máximo + `canBreed`); nos mascotes das caixas o botão "breed" só depende de `nest.breeding.<espécie>.enabled`. O
fluxo do FAQ ("clique duplo na caixa, escolha os pais numa lista") não existe nesses clients. O pacote da permissão
(2016: 3379; 2021-04: 3076; 2021-11: 1458; 2023-11: 2634) fica para quando houver cruzamento de plantas.

## Fontes

- **Client AIR** `WIN63-202611041140-327405090` (`dumps_repo/.../Habbo_codigo_completo.txt`): composers, parsers,
  widgets (`ConfirmPetBreedingView`, `BreedPetsResultView`, `NestBreedingSuccessView`) e o botão "Cruzar".
- **`external_variables`** do hotel: `nest.breeding.{bear,terrier,cat,dog,pig}.enabled=true` (já ligados).
- **`external_flash_texts`**: `pet.breed.<tipo>.<n>` dá o nome das 20 cores de cada filhote; `pet.command.46` é a
  palavra do comando "Cruzar".
- **Assets**: `pet_breeding_{cat,dog,terrier,bear,pig}.swf` são `furniture_multistate` com 3 estados (0, 1, 2).
- **Guias de fansite** (2026, sobre o Habbo oficial): "Como upar conquistas de Mascotes" e "Mundo das Conquistas —
  Criador de Filhotinhos". As regras abaixo marcadas com *(guia)* vêm deles.
- **`habbo-timeline`**: `BreedPetsMessageComposer` aparece em `RELEASE63-201204181558` (3 ints). Antes disso não há
  cruzamento: as releases 2011 e 2012-02/03 ficam com os headers `DISABLED`.

## Regras do jogo

1. Cada caixa cruza uma espécie: urso (4), terrier (3), gato (1), cachorro (0) e porco (5). O filhote é
   `bearbaby` (24), `terrierbaby` (25), `kittenbaby` (28), `puppybaby` (29) e `pigletbaby` (30).
2. O dono da caixa a põe no **próprio quarto** e põe os dois mascotes adultos da espécie. Os mascotes podem ser de
   donos diferentes: cada dono manda o seu cruzar *(guia)*.
3. O comando **"Cruzar"** (comando 46) faz o mascote andar até a caixa da espécie dele e subir nela. No menu do
   próprio mascote o client mostra o botão "breed" se `nest.breeding.<espécie>.enabled`; o botão só fala
   `"<nome> " + pet.command.46` no chat, como o painel de treino. Mascote **com fome ou triste não cruza** *(guia)*:
   vale a regra de obediência que o `PetAI` já tem (`HUNGRY`, felicidade).
4. Com os **dois** mascotes na caixa, o **dono da caixa** recebe a janela de confirmação. Ela mostra os dois
   mascotes, as **4 categorias de raridade** com a chance de cada uma e as cores possíveis, e um campo de nome
   *(guia: "surgirá uma janela, a qual, rapidamente você deve escolher o nome")*. Ele confirma ("Vamos cruzar") ou
   cancela.
5. Confirmado: nasce o filhote, de **cor aleatória** sorteada pela raridade, **no inventário do dono da caixa**
   *(guia: "só o dono da mesma irá receber o filhotinho")*, com `origin = 'breeding'`. A **caixa some** *(guia: "pode
   ser usada apenas uma vez")*. Os pais saem da caixa e voltam ao normal.
6. O **nível dos pais** aumenta a chance de raridade alta *(guia: "se o casal for do nível +15 o filhote tem mais
   chances de nascer raro")*.
7. Conquistas: o `ACH_*Breeder` do dono da caixa sobe pela recontagem de cores (`PetAchievements.onPetAcquired` já
   faz isso para filhotes). O filhote cruzado **não** conta no `ACH_PetLover` (o backfill conta só
   `origin = 'catalog'`).

## Protocolo (headers do WIN63-202611041140; os de outras releases saem do `habbo-timeline`/`Messages.txt`)

O client manda (`releases_incoming_headers`):

| Header | Composer (Sulek) | Campos | Uso |
|---|---|---|---|
| 652 | `ConfirmPetBreedingComposer` | `nestId:int, name:String, pet1:int, pet2:int` | "Vamos cruzar" com o nome do filhote |
| 920 | `CancelPetBreeding` | `nestId:int` | cancelar a janela |
| 322 | `BreedPetsMessageComposer` | `0:int, pet1:int, pet2:int` | cruzar **planta monstro** (`BreedPetView`), não caixa: fora deste plano |

O client recebe (`releases_outgoing_headers`):

| Header | Evento | Campos | Uso |
|---|---|---|---|
| 2641 | `PetBreeding` | `state:int, ownPetId:int, otherPetId:int` | andamento para o dono de cada mascote (foi para a caixa, o outro chegou, cancelado) |
| 2572 | `ConfirmBreedingRequest` | `nestId:int, pet1, pet2, LOOP rarityCategory, resultPetType:int` | abre a janela de confirmação para o dono da caixa |
| 3480 | `ConfirmBreedingResult` | `breedingNestStuffId:int, result:int` | resposta ao 652 (sucesso ou motivo da falha) |
| 2410 | `NestBreedingSuccess` | `petId:int, rarityCategory:int` | "nasceu": o filhote e a raridade sorteada |
| 2194 | `PetBreedingResult` | `resultData, otherResultData` | resultado para os dois lados (planta monstro e caixa) |

Estruturas:
- **pet** (`ConfirmPetBreedingPetData`): `webId:int, name:String, level:int, figure:String, owner:String`.
- **rarityCategory** (`BreedingRarityCategoryData`): `chance:int, LOOP breedId:int`.
- **resultData** (`PetBreedingResultEventData`): `stuffId:int, classId:int, productCode:String, userId:int,
  userName:String, rarityLevel:int, hasMutation:Boolean`.

### Conferido no AS3 do WIN63-202611041140 (2026-12-02, `AvatarInfoWidget`/`ConfirmPetBreedingView`/`NestBreedingSuccessView`)

- **2641 `PetBreeding` e 2194 `PetBreedingResult` são da planta monstro** (`state` 0/3 abre
  `BreedMonsterPlantsConfirmationView`, 1 cancela, 2 aceita; 2194 abre `BreedPetsResultView`). A caixa NÃO usa os dois.
- **Fluxo da caixa**: 2572 → janela; o client manda 652 ("Vamos cruzar", nome vazio é barrado no client) ou 920
  (cancelar/fechar); o servidor responde 3480 e, se nasceu, 2410.
- **3480 `result`**: 0 = ok (fecha a janela), 1 = caixa não encontrada, 2 = mascotes saíram da caixa, 3 = nome inválido
  (alerta e reabilita o botão; a janela fica).
- **2572**: os dois pets são procurados NA SALA (`findPetRoomObjectIdByWebId`); a lista de raridade vai na ordem
  **épico, raro, incomum, comum** (`breedpets.confirmation.widget.raritycategory.1..4`); cada `breedId` é desenhado
  como figura `"<tipoFilhote> <breedId>"`, ou seja, **breedId = paleta do filhote**.
- **2410 `rarityCategory`**: 0 épico, 1 raro, 2 incomum, 3 comum (`breedpets.nestbreeding.success.raritycategory.N`).
  O `petId` é procurado NA SALA (`getUserDataByIndex`): **o filhote nasce na sala, sobre a caixa**, dono = dono da
  caixa (no inventário a janela não abre: "Couldn't find the correct pet").
- **Botão "Cruzar"** (menu do próprio pet, modo 0): fala `"<nome> " + pet.command.46` ("Cruzar") no chat; aparece para
  os tipos 4, 3, 1, 0, 5 se `nest.breeding.<espécie>.enabled`. O painel de treino remove o 46 da lista se a flag do
  tipo estiver desligada.
- **Paletas dos assets** (`*baby.swf`, `_assets`): 24/25 têm 0–19; 28/29/30 têm 0–20, mas o 0 é a paleta-mestre
  (`color1="123456"`): cores válidas 1–20, e **20 é o dourado** (`pet.breed.<28|29|30>.20`). Fecha a pendência do
  índice do dourado: épico de 28/29/30 = 18, 19, 20. Proposta para as 4 sem lista: terrier 3 comum, gato 16 raro,
  cachorro 17 raro, porco 11 incomum (20 cores por filhote em todos).
- **Caixa** (`pet_breeding_*`, furnidata/asset): 1×1, `canstandon=1`, altura 0; estado 0 parado, 1 quadro fixo, 2
  animação de cruzamento. No banco hoje: `breedingbear`/`breedingterrier` (2 modos) e `default` (1 modo) nos outros:
  a migration troca para o tipo novo e `interaction_modes_count = 3`. Dois pets no mesmo ladrilho: o
  `RoomPet.stepOnto` hoje recusa ladrilho ocupado (precisa de uma variante que aceite o parceiro).
- **Conquista**: `PetAchievements.onPetAcquired` conta `countDistinctRaces` no banco em IO, o que pode rodar antes do
  INSERT write-behind. No cruzamento, enfileirar a recontagem com a mesma `WriteKey.pet(novoId)` (e não somar
  `ACH_PetLover`).

## Dados

### Feito: origem do mascote (`V42__users_pets_origin.sql`)
`users_pets.origin VARCHAR(16) NOT NULL DEFAULT 'catalog'`: `catalog` (Habbo Loja) ou `breeding`. VARCHAR para
aceitar `pack`/`gift`/`staff` sem outro ALTER. As linhas existentes são todas `catalog` (era a única forma de ganhar
mascote). `PetDao.countPetsByUserId` (backfill do `ACH_PetLover`) já conta só `catalog`.

### A fazer: cores e raridade dos filhotes (migration nova)
`pet_breeds` tem só 10 cores para 28/29/30 e nenhuma para 24/25; os textos do hotel nomeiam **20 por filhote**.
Tabela nova, uma linha por cor que o cruzamento pode dar:

```sql
CREATE TABLE IF NOT EXISTS `pet_breeding_races` (
  `pet_type`     INT NOT NULL,      -- filhote (24, 25, 28, 29, 30)
  `breed_id`     INT NOT NULL,      -- índice de pet.breed.<tipo>.<n>
  `rarity_level` TINYINT NOT NULL,  -- 1 comum, 2 incomum, 3 raro, 4 épico
  PRIMARY KEY (`pet_type`, `breed_id`)
);
```

As cores dos filhotes entram também em `pet_breeds`, com a paleta de cada uma lida do asset do filhote
(`kittenbaby.swf` etc.). Isso precisa ser conferido na implementação: em 28/29/30 hoje `breed_id = palette_id`.

Raridade por nome: as listas dos guias contra `pet.breed.<tipo>.<n>`. Gato, cachorro e porco seguem blocos por
índice (comum 1–6, incomum 7–10/11, raro 11/12–17, épico 18–19 + "dourado"); urso e terrier não (a tabela vale).

| Filhote | Comum | Incomum | Raro | Épico | Sem raridade nos guias |
|---|---|---|---|---|---|
| 24 urso | 0 1 2 4 5 6 | 7 8 9 14 19 | 12 13 15 16 17 18 | 3 10 11 | — |
| 25 terrier | 0 1 2 7 8 9 | 4 5 6 11 12 13 | 10 14 15 16 | 17 18 19 | 3 (Bonitinho) |
| 28 gato | 1–6 | 7–11 | 12 13 14 15 17 | 18 19 + "Gatinho dourado" | 16 (Pelo curto exótico) |
| 29 cachorro | 1–6 | 7–11 | 12–16 | 18 19 + "Filhotinho dourado" | 17 (Vira-lata 5) |
| 30 porco | 1–6 | 7–10 | 12–17 | 18 19 + "Porquinho dourado" | 11 (Javali europeu) |

Pendências: o índice do "dourado" (não há `pet.breed` dele nos textos: talvez seja a cor 0 ou 20, conferir no
asset), e a raridade das 4 cores sem lista nos guias. A proposta é usar o padrão por índice (terrier 3 comum, gato
16 raro, cachorro 17 raro, porco 11 incomum). As conquistas pedem 19 cores (20 no urso), então dá para zerar mesmo
sem o dourado.

### A fazer: chance da raridade
O client mostra a chance de cada categoria (vem no 2572), mas nenhuma fonte dá a fórmula da Sulake. Proposta, com
`n` = média dos níveis dos pais (1 a 20):

| Raridade | Nível 1 | Nível 20 |
|---|---|---|
| Comum | 60% | 30% |
| Incomum | 25% | 30% |
| Raro | 12% | 28% |
| Épico | 3% | 12% |

Interpolação linear entre os dois extremos. Assim a regra "+15 tem mais chance" do guia vale, e o épico nunca passa
de 12%. Sorteia-se a categoria e, dentro dela, uma cor uniforme. Os números ficam numa tabela/config, não no código.

## Servidor

- **`PetCommand.BREED(46)`**: só para as 5 espécies adultas; nível mínimo a definir (o guia não cita; proposta 1).
  `perform` anda até a caixa da espécie mais próxima no quarto (`goToItem` com o tipo novo) e, ao chegar, sobe nela
  (como o ninho).
- **`InteractionType.PET_BREEDING_NEST`** (`breeding_nest`), com a espécie vinda do nome do mobi
  (`pet_breeding_<espécie>`). Uma migration troca os `breedingterrier`/`breedingbear`/`default` atuais dos 5 mobis
  com `UPDATE ... WHERE item_name IN (...)` (não é rename de enum, é dado).
- **`BreedingNestInteractor`** (descoberto pelo `ClassIndex`, como os outros interactors):
  - estado do mobi: 0 = vazia, 1 = um mascote, 2 = dois (animação de cruzamento);
  - o mascote chega: `PetBreeding` (2641) para o dono dele; com dois, `ConfirmBreedingRequest` (2572) só para o
    dono da caixa (que precisa estar no quarto) e um prazo (proposta 30 s);
  - o mascote sai da caixa, o dono o recolhe ou o prazo vence: cancela, estado 0/1 e `PetBreeding` para os dois.
- **Handlers** `PET_BREEDING_CONFIRM` (652) e `PET_BREEDING_CANCEL` (920), com o throttle por sessão de sempre:
  valida que quem confirma é o dono da caixa, que os dois mascotes ainda estão nela, e que o nome é válido (mesma
  regra do nome na compra). Na sala (`PetRoomTask`/`IRoomTask`):
  1. sorteia raridade e cor;
  2. `PetDao.insertPet(..., origin = "breeding")` (o `insertPet` ganha o parâmetro, padrão `catalog`) no inventário
     do dono da caixa;
  3. remove a caixa (`itemManager.removeItem` + `ItemDao.deleteItems`);
  4. pais de volta ao normal (`PetAI.becomeIdle`), com XP pelo cruzamento (a definir);
  5. `ConfirmBreedingResult` (3480), `NestBreedingSuccess` (2410), `PetBreedingResult` (2194) para os dois donos e
     `INVENTORY_UNSEEN_ITEMS` do filhote;
  6. `PetAchievements.onPetAcquired(donoDaCaixa, tipoDoFilhote)` (recontagem do `ACH_*Breeder`).
- **Escritas**: o INSERT do filhote declara `WriteKey.pet(novoId)` + `WriteKey.user(dono)`; o DELETE da caixa,
  `WriteKey.item(caixaId)`. Nada de JDBC na thread da sala.
- **Handoff**: um cruzamento esperando confirmação vive só em RAM. Vai para o snapshot pelo
  `ItemInteractor.captureHandoffState`/`restoreHandoffState` da caixa (pets por `petId`, prazo como ms restantes).
- **Era**: os enums `PET_BREEDING_*` só têm header a partir de 2012-04-18. As releases anteriores ficam com
  `header = NULL, override_method = 'DISABLED'` (uma linha por release, como exige a validação do boot). Nelas o
  comando 46 não existe no client.

## Testes

- Raridade: a chance soma 100 em todo nível; nível 20 favorece épico/raro; o sorteio só devolve cores da categoria.
- Fluxo no `WiredHarness`: duas caixas e quatro pets; um chega (estado 1), dois (estado 2 + pedido ao dono);
  confirmar cria o filhote `breeding` no dono da caixa e remove a caixa; cancelar ou o pet sair volta ao estado 0/1.
- `ACH_PetLover` não conta `breeding`; `ACH_*Breeder` conta cores distintas de filhotes comprados e cruzados.
- E2E com o hcd no AIR: `hcd trace` nos handlers do client (`ConfirmPetBreedingView`) para conferir a janela.

## Fora deste plano

- Cruzamento de **planta monstro** (`BreedPetsMessageComposer` 322, `BreedMonsterPlantsConfirmationView`).
- Pulo de cavalo e as conquistas dele.
- Origem `pack` (packs de filhotes do catálogo): a coluna já aceita, falta o catálogo de packs.
