# Plantas monstro (pet type 16): plano

Fontes: AS3 do AIR `WIN63-202611041140-327405090` (nomes semi-legíveis), `RELEASE63-201305221112-286302280`,
JSONs do Sulek em `habboair-patcher/cache/flash-<release>.json` (nome → header por build) e o
`monsterplant.swf` (`gordon/PRODUCTION-202104091531-593308026/`, exportado com `ffdec -export binaryData`).
Regras de jogo: guias colados pelo usuário em 2026-12-03 (resumo no `HANDOFF.md`, seção 2).

## 1. Pacotes

### Cliente → servidor

| Ação                          | Composer (Sulek)                             | Payload                                     | Observação                                                                                                    |
|-------------------------------|----------------------------------------------|---------------------------------------------|---------------------------------------------------------------------------------------------------------------|
| Plantar semente               | `UseFurnitureMessageComposer` (já temos `ROOM_TRIGGER_ITEM`) | `(itemId, 0)`                               | `roomSession.plantSeed(id)`. O client pede confirmação (`ROWRE_MONSTERPLANT_SEED_PLANT_CONFIRMATION_DIALOG`, logic `furniture_monsterplant_seed`, specialtype 19). Sem pacote novo: o interactor da semente trata. |
| Tratar                        | `RespectPetMessageComposer` (`PET_RESPECT`)  | `(petId)`                                   | Botão "treat" manda o MESMO pacote do respeito, sem gastar `petRespectLeft` no client. Para planta = tratar, não respeito (não descontar respeito, não dar `PET_RESPECT_NOTIFICATION`). |
| Reviver / fertilizar / recruzar | `UsePetProductMessageComposer` (`PET_USE_PRODUCT`) | `(itemId, petId)`                       | O botão "revive" só abre o catálogo do produto (categoria 20, customparams 16); usar = arrastar o produto (`ROSM_USE_PRODUCT_*`). Produtos: specialtype 20 revival, 21 rebreed, 22 fertilize. |
| Compostar                     | `CompostPlantMessageComposer` (NOVO)         | `(petId)`                                   | Só aparece com `monsterplants.composting.enabled` + dono do quarto + planta morta (`canRevive`). Confirmação `monsterplant.confirm.*.compost`. |
| Permissão "Pode reproduzir"   | `TogglePetBreedingPermissionMessageComposer` (NOVO) | `(petId)`                            | Checkbox só com `level == levelMax` e `canBreed`.                                                              |
| Cruzar (convite/aceite/cancela) | `BreedPetsMessageComposer` (NOVO)          | `(state, petId1, petId2)`                   | state 0 = pedir (`breedPets`), 1 = cancelar, 2 = aceitar. Ids = `webID` (id do pet).                           |
| (Colheita)                    | `HarvestPetMessageComposer`                  | `(petId)`                                   | `canHarvest`: não é da planta no client atual; fica fora (sempre `false`).                                     |

### Servidor → cliente

| Evento (Sulek)          | Payload                                                                                          | Uso                                                                                                   |
|-------------------------|--------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|
| `PetStatusUpdateEvent` (NOVO) | `roomIndex, petId, canBreed, canHarvest, canRevive, hasBreedingPermission` (2 int + 4 bool) | Atualiza o menu/infostand após tratar/morrer/reviver/toggle/cruzar.                                  |
| `PetLevelUpdateEvent` (NOVO)  | `roomIndex, petId, level`                                                                   | Crescimento (estágio 1..7).                                                                            |
| `PetBreedingEvent` (NOVO, AIR 2641) | `state, ownPetId, otherPetId`                                                         | 0 = abre janela "save" (pedido próprio), 1 = cancelado, 2 = aceito, 3 = convite ao dono da outra planta (janela com "accept"). |
| `PetBreedingResultEvent` (NOVO, AIR 2194) | 2× `{stuffId, classId, productCode, userId, userName, rarityLevel, hasMutation}` | Janela de resultado (sementes no inventário, botão "Colocar no quarto"). Falha = um dos lados vazio/do outro dono (`breedpetsresult.widget.text.sorry`). |
| `PetFigureUpdateEvent` (temos) | —                                                                                      | Mudança de figura (ex.: morte/reviver se mudar partes).                                               |
| `PetInfo` (temos)       | ver seção 2                                                                                       |                                                                                                       |

Estruturas idênticas no 2013 e no AIR (conferido nos parsers).

### Headers por release

| Release                          | compost | toggle | breed | status | level | breeding | result |
|----------------------------------|---------|--------|-------|--------|-------|----------|--------|
| RELEASE63-201207040943-767851649 | (não tem: DISABLED) | 1270 | 2526 | 1534 | 979 | 1910 | 2864 |
| RELEASE63-201305221112-286302280 | 649     | 3379   | 3434  | 266    | 1977  | 408      | 2421   |
| PRODUCTION-201611291003-338511768 | 3835   | 3379   | 1638  | 1907   | 2824  | 1746     | 1553   |
| PRODUCTION-202104091531-593308026 | 2319   | 3076   | 1125  | 928    | 1757  | 2107     | 3533   |
| PRODUCTION-202111191349-636893688 | 2229   | 1458   | 2536  | 281    | 1432  | 48       | 2551   |
| PRODUCTION-202311200305-397722618 | 1129    | 2634   | 702   | 336    | 2025  | 837      | 2681   |
| WIN63-202512101753-364126151     | 3585    | 136    | 954   | 453    | 2012  | 622      | 2421   |
| WIN63-202601062255-671620806     | 57      | 1093   | 1104  | 1345   | 1610  | 1577     | 242    |
| WIN63-202601121721-391685409     | 2198    | 1400   | 3464  | 249    | 2560  | 95       | 1644   |
| WIN63-202601221005-86019430      | 1415    | 3872   | 3498  | 952    | 651   | 3574     | 3976   |
| WIN63-202602091725-383015954     | 3736    | 2852   | 1769  | 1338   | 616   | 1047     | 766    |
| WIN63-202602131518-521997437     | 336     | 3619   | 1264  | 1345   | 1196  | 3728     | 2867   |
| WIN63-202602181049-129106954     | 3564    | 1176   | 1011  | 2575   | 2500  | 1630     | 2876   |
| WIN63-202604081729-823620372     | 3061    | 1901   | 1180  | 2835   | 2286  | 1950     | 1314   |
| WIN63-202608061514-667123007     | 937     | 1973   | 2916  | 3352   | 3728  | 2609     | 3800   |
| WIN63-202609021410-356326612     | 206     | 1235   | 469   | 3847   | 3465  | 249      | 1252   |
| WIN63-202609021434-290314188     | 170     | 1773   | 822   | 1276   | 2865  | 134      | 635    |
| WIN63-202609091217-117204808     | 365     | 375    | 1505  | 609    | 358   | 2621     | 131    |
| WIN63-202609161723-93809945      | 2939    | 3941   | 2286  | 1090   | 3686  | 2341     | 3568   |
| WIN63-202610121709-785561319     | 3659    | 2146   | 3906  | 2568   | 3573  | 378      | 1422   |
| WIN63-202610271147-806594867     | 1158    | 2448   | 1042  | 1494   | 145   | 2999     | 336    |
| WIN63-202611041140-327405090     | 1689    | 3224   | 322   | 1835   | 415   | 2641     | 2194   |

- WIN63: hashes do AIR (`toggle 96e5fc55…`, `compost 0f4f1d11…`, `breed 4bbe6482…`, `status fdd594f2…`,
  `level 182dfe62…`, `breeding f87ae88e…`, `result f967e3a3…`), únicos em cada `Messages.txt`; a build 2025-12 foi
  conferida também pela classe (`togglePetBreedingPermission`/`compostPlant`/`breedPets`/`onPet*`).
- 2013: pela classe (métodos contíguos do `RoomSession` após `pickUpPet`; bloco `addMessageEvent` após PetInfo 839).
- PRODUCTION: Sulek (`flash-<release>.json`); conferido que `PET_RESPECT`/`ROOM_TRIGGER_ITEM` do Sulek batem com o banco.
- 2023-11: compost e toggle pela classe (`roomSession` → `compost` = `_SafeStr_3542` 1129; o método anterior é o
  toggle, 2634, igual ao handoff). O Sulek não tem os dois.
- 2012-07: pela classe. Toggle de cruzar = 1270 (chamado no `case RWUAM_TOGGLE_PET_BREEDING_PERMISSION`). CUIDADO: o
  hash `cdbd421f…` (toggle de cruzar no 2013) é o toggle de MONTAR (2734) no 2012-07: hash de 1 int não identifica.
  BreedPets 2526 (estados 0/1/2 nas constantes); tratar = `PET_RESPECT` 2103; eventos na mesma ordem do 2013 após
  PetInfo 1989, parsers iguais (inclusive o `hasMutation` do resultado). Sem compostagem (`RWUAM_COMPOST_PLANT` ausente).
- 2011-10, 2011-12 e 2012-04: DISABLED (2012-04 só tem `RWUAM_REQUEST_BREED_PET`, sem o resto).
- NÃO rodar `habbo-timeline generate-headers` (travou a máquina). Para um pacote: `habbo-timeline <NomeSulek>`.

## 2. PetInfo e estado

- Client (InfoStandPetView, AIR) para type 16: barra "wellbeing" = `remainingWellBeingSeconds / maxWellBeingSeconds`;
  widget "growth" = `remainingGrowingSeconds`; sem respeito/treinar/comida; botões mover/girar para quem tem direito.
- Botão "Tratar" habilitado se `energy > 0` e `energy / energyMax < 0.98`: mandar `energy`/`maxEnergy` espelhando o
  bem-estar (ex.: segundos restantes / máx.). Morta: `canRevive = true` (botões revive/compost).
- Nível = estágio de crescimento 1..7 (`levelMax` = 7, `adultLevel` = 7). Postura: `grw1`..`grw6` crescendo,
  `std` adulta, `rip` morta; também `grwNill` (doente), `ill`, `rev` (revivendo), `hpy`, `eyb`, `agr`, gestos
  `sml sad ywn thr trd plf hng reb lgh eat`. Só usar essas.
- Cruzar só com `level == levelMax` e `canBreed`; a lista do "Reproduzir" filtra no client: plantas do quarto com
  `canBreed` e (`hasBreedingPermission` ou mesmo dono), mesmo tipo (figure[0]) e outra que não ela.
- `rarityLevel` 0..10 → `infostand.pet.raritylevel.N` (Abundante … Mítica). O guia cita 0..11 (Snozzle/Cyaneus):
  conferir se existe texto 11 (não existe no nosso `external_flash_texts`).

## 3. Figura

`monsterplant.swf`: camadas `0 pot, 1 body, 2 mouth, 3 nose, 4 eye, 5 emoticon`; peças 1..12 nas camadas 1–4
(pot só peça 2/default); paletas 0..10 (`mnstr_pal1..11`, todas as camadas exceto emoticon).
Figura provável: `"16 0 FFFFFF 5 0 -1 10 1 <forma> <cor> 2 <boca> <corBoca> 3 <nariz> <corNariz> 4 <olhos> <corOlhos>"`
(VALIDAR no client: renderizar e comparar).

Formas (peça do body, conferida nas imagens `monsterplant_64_b_2_601_N` exportadas com `ffdec -export image`; os
pares batem com as faixas de raridade do guia):

| Peça | Forma      | Visual                 | Raridade |
|------|------------|------------------------|----------|
| 1    | Blungon    | (sem imagem no grw6)   | 0–5      |
| 5    | Squarg     | bulbo pequeno          | 0–5      |
| 2    | Wailzor    | boca aberta            | 1–6      |
| 3    | Stumpy     | toco com folhas        | 1–6      |
| 4    | Sunspike   | fruto com caule        | 2–7      |
| 9    | Weggytum   | botão entre folhas     | 2–7      |
| 6    | Shroomer   | cogumelo               | 3–8      |
| 7    | Zuchinu    | abobrinha comprida     | 3–8      |
| 10   | Wystique   | tentáculos             | 4–9      |
| 11   | Hairbullis | bola peluda            | 4–9      |
| 8    | Abysswirl  | espiral                | 5–10     |
| 12   | Snozzle    | bola com espinhos (secreta) | 6–11 |

Os nomes dos visuais 1, 4, 5, 9 e 12 são os menos óbvios: confirmar no hotel/wiki antes de fechar.

Cores (paleta 0..10 = `mnstr_pal1..11`; rampa do corpo nos índices 113–116 da paleta; só 81–84, 97–100, 113–116,
129–132, 225–227 e 255 mudam entre paletas):

| Paleta | Rampa do corpo           | Cor provável | Raridade |
|--------|--------------------------|--------------|----------|
| 0      | fcde57 f8bc3a f49a1d     | Fulvus       | 0–6      |
| 9      | f9cb91 e3ac6c cb8a49     | Aeneus       | 0–6      |
| 3      | eef1c4 c2ce5c 8c8a36     | Viridulus    | 1–7      |
| 1 ou 8 | ffe7e3 d4a4ac a29899 / e2e0ce cbb0ad b2858d | Griseus | 1–7 |
| 7      | ffcf9f f28054 fd4339     | Phoenicus    | 2–8      |
| 2      | ffead3 e69182 da687c     | Incarnatus   | 2–8      |
| 10     | fcffae f6ea8e e2a4c9     | Amethyst     | 3–9      |
| 8 ou 1 | (a outra)                | Cinereus     | 3–9      |
| 5      | fffbff ffd6ff f6abac     | Atamasc      | 4–10     |
| 4      | e5f9ff a1c6ed a07db5     | Azureus      | 4–10     |
| 6      | 8ae8d3 61d7c9 2bc5bf     | Cyaneus      | 5–11     |

Pendente: Griseus × Cinereus (1/8) e confirmar Amethyst (10) e Azureus (4). Precisa de imagem de referência com nome.

## 4. Furni e variáveis

- furnidata: `mnstr_seed` (specialtype 19, sem params), `mnstr_seed_rare` (19, params 8), `mnstr_revival` (20, 16),
  `mnstr_rebreed`/`_2`/`_3` (21, 16), `mnstr_fert` (22, 16), `mnstr_compost` (mobi comum), versões `_nt`.
- external_variables: `monsterplants.enabled=true`, `monsterplants.composting.enabled=true`.
- Textos: `breedpets.widget.plant*`, `breedpetsresult.*`, `infostand.pet.raritylevel.*`, `infostand.button.pettreat`,
  `infostand.pet.text.growth`, `monsterplant.confirm.*.compost`.

## 5. Próximos passos

1. Headers: fechados. Mapeamento forma/cor: confirmar os itens marcados na seção 3. Validar a figura no client.
2. V45: headers (padrão da V44, tabela temporária) + `interaction_type` dos `mnstr_*` (semente → interactor de
   plantio; produtos → `pet` / produto de planta).
3. Código: interactor da semente, tick de crescimento/bem-estar/morte (handoff-safe, prazos em ms restantes),
   tratar via `PET_RESPECT`, produtos via `PetCustomization`, compost, toggle, fluxo de cruzamento + resultado,
   conquistas `ACH_MonsterPlant*` (+ backfill dos colecionadores), testes.
