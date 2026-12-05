# Plano: efeitos de avatar (catálogo + inventário + ativação)

Objetivo: vender efeitos de avatar (produto `e`) pelo catálogo como o oficial: compra entrega unidades INATIVAS, o
jogador ativa (começa a contar), usa na sala (`ROOM_USER_EFFECT`) e o efeito expira. Origem das 53 ofertas oficiais:
`PACKET_INFOS/classic_capture/catalog.json` (páginas `temp_effects` Roupas, `temp_effect_duckets` Ducket Shop,
`ny2015_permeffects` permanentes).

## Já existia
- `Outgoing.AVATAR_EFFECTS` (lista, hoje sempre `writeInt(0)`), `Outgoing.ROOM_USER_EFFECT` e `Incoming.AVATAR_EFFECT`
  (selecionar) com header nas 25 releases + R63A; `RoomEntity.effect` + `RoomHumanoid.onEffectChanged` (broadcast).
- `furnishings.type` já tem `'e'`; `ItemType.EFFECT`.

## Protocolo (cliente WIN63 202610131318 e RELEASE63-35255 pré-shuffle)
- Saída: `AVATAR_EFFECTS` = n × {type, subType (>= 2012?), duration, inactiveCount, secondsLeftIfActive, isPermanent
  (modernos)}; `AVATAR_EFFECT_ADDED` {type, subType, duration, isPermanent}; `AVATAR_EFFECT_ACTIVATED` {type, duration,
  isPermanent}; `AVATAR_EFFECT_EXPIRED` {type}; `AVATAR_EFFECT_SELECTED` {type} (servidor → cliente).
- Entrada: `AVATAR_EFFECT` (selecionar, {type}) e `AVATAR_EFFECT_ACTIVATE` ({type}) — pré-shuffle 372 e 373.
- Era pré-2012 (RELEASE63-35255): sem subType nem isPermanent. Confirmar por release com o AS3 antes de escrever.
- Header NULL numa release = sem ativação nela: o fallback é ativar na compra e reenviar `AVATAR_EFFECTS`.

## Dados
- V49 (expand-only): `furnishing_effects (item_name PK/FK, effect_id, sub_type, duration_seconds, permanent)` e
  `users_effects (id, user_id FK, effect_id, sub_type, duration_seconds, permanent, activated_at NULL = inativa)`; uma
  linha por unidade comprada. `furnishings` ganha `avatar_effect<N>` (type `e`) para cada id das ofertas oficiais.
- Duração dos temporários NÃO está no catálogo oficial: 6 dias (fonte: Habbox wiki "Avatar Effects", de 2022), ajustável
  por linha de `furnishing_effects`. O bastão de piñata (24 h) não existe no nosso catálogo.
  Permanentes (`ny2015_permeffects`: 186, 236, 247) = `permanent = 1` (sem duração), uma unidade por usuário.
- Ids oficiais: 1-10, 12, 13, 15-22, 48, 71, 72, 137-139, 162, 172, 173, 186, 236, 247.

## Emulador (ordem)
1. `Furnishing`: tipo `e` não tem furnidata; `FurnishingRowDto.toDomain` monta com spriteId = id do efeito.
2. `game/effect/`: definições, `UserEffects` (por sessão, carregado no login), DAO com WriteKey.user, expiração (tarefa
   periódica; `activated_at` é absoluto, então sobrevive ao handoff).
3. Compra: ramo `EFFECT` em `CatalogManager.purchase` (cobra pelo `CurrencyService`, estorna se falhar, manda ADDED).
4. Handlers: `AVATAR_EFFECT` (valida posse/ativa, aplica `RoomEntity.effect`), `AVATAR_EFFECT_ACTIVATE`.
5. Headers por release (migration): `releases_*_headers`; NULL,NULL onde ainda não provado; DISABLED onde não existe.
6. Importador: ofertas `e` → `item_name = avatar_effect<N>` (plano `mobis_plan.py`, produtos `e`).

## Estado (2026-12-05)
- [x] V49, uma migration só (tabelas + 32 furnishings `avatar_effect<N>` + headers PROVADOS nas 25 releases e R63A; corrige
  o AVATAR_EFFECT de 2012-07)  - [x] `Furnishing` tipo `e`  - [x] `HabboEffects`/`EffectDao`/`EffectManager`
- [x] compra (`CatalogEffectService`)  - [x] handlers `UserAvatarEffectHandler`/`UserAvatarEffectActivateHandler`
- [x] responses por era  - [x] expiração (a cada 5 s)  - [x] reaplicar o efeito a cada sala  - [x] handoff (adoptSelected)
- [x] `mobis_plan.py` gera as ofertas `e`
- [ ] deploy do emulador (a V49 roda no boot) e SÓ DEPOIS importar (o CMS exige o furnishing no banco)
- [ ] testar no cliente: comprar, ativar, usar, trocar de sala, expirar, permanente, handoff
- Fora do escopo: `AvatarEffectSelectedMessageEvent`; quais efeitos são permanentes (hoje 186, 236, 247 pela página `ny2015_permeffects`; a wiki de 2022 lista outros 11).
