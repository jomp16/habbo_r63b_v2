# AGENTS.md

Habbo R63B retro server in Kotlin (Java 25 toolchain, Kotlin 2.4.21). Multi-module Gradle build; Netty + MySQL/MariaDB +
hot-load plugin system.

## Build & run

- **Init submodules first**: `git submodule update --init --recursive` (`pathfinding`, `habbo_imaging`,
  `plugin_manager`, `camera_renderer`, `plugins_src/plugin_webapp`).
- Build: `./gradlew clean assembleDist` → `launcher/build/distributions/launcher-0.1.0-SNAPSHOT.{jar,tbz2}`.
- Run: `cd launcher/build/distributions && java -jar launcher-0.1.0-SNAPSHOT.jar` (`ovh.rwx.MainKt`,
  `launcher/src/main/kotlin/ovh/rwx/Main.kt`).
- CI: `gradle assemble check`. Only `pathfinding` has tests (`GridTest.kt`).
- No root `run` task. `camera_renderer/` is a **separate Gradle build** (own `settings.gradle`): don't run root Gradle
  inside it; use `gradle :camera:run` from root.

## Runtime configuration

- `config.yaml` is **required** in the CWD (gitignored; copy `config.example.yaml`). Real RSA keys
  (`encryption.rsa.N/D/E`) go only in `config.yaml`.
- Dist unpacks `config.example.yaml`, `fastfood_localization.json`, `plugins/` relative to CWD.
- `port` (TCP) and `ws_port` (WebSocket) are bound; `web_port` is parsed but **not bound** (add any HTTP listener in
  `HabboServer.start()` beside the TCP/WS bootstraps).
- MOTD file (`motd_enabled`, `motd_file_path`): lines starting with `#` are stripped.
- **Asset index**: `AssetMapping` (`camera_renderer`) compiles `asset_mapping.json` into `cache/asset_mapping.idx`
  (CWD; mmap, binary search; ~2 MB of heap instead of ~120 MB) and rebuilds it when the JSON's size or mtime (ms)
  changes. The JSON stays the source of truth (`extract_assets.py` unchanged). Same v3 format as the Go
  [habbo-render](https://git.rwx.ovh/Habbo/habbo-render) (`internal/assets/index.go`): in production both share
  `/opt/habbo/cache/asset_mapping.idx`; a layout change must bump the magic in both. A rebuild parses the 60 MB JSON
  (memory peak): on the VPS, prefer shipping a locally built index (`habbo-render`'s `deploy.sh --index`).
- **habbo-render**: in production, nginx routes `/api/v1/habbo-imaging/avatarimage` and `/badge/` to the Go service
  (`127.0.0.1:8090`); the emulator's `HabboImagingApiV1Controller` stays as fallback. Rendering changes in
  `habbo_imaging`/`camera_renderer` must keep pixel parity with it (its `scripts/parity.sh --regen`).
- **Camera render path**: with `camera.renderer.enabled` the emulator POSTs the camera JSON to the `habbo-render`
  (`CameraManager.renderCameraData`); production runs `fallback_local: false` (a failure means "photo not published", logged),
  the local Kotlin renderer runs only with `enabled: false`. `CameraManager.renderStats` (emulator side counters) +
  the service's `/stats` feed the CMS "Renderização" tab (`GET /api/v1/admin/render`, pushed every 1 s on the admin WS).
- **External images in a camera payload** (the wall photos arrive as `http(s)://…` sprite names) are accepted ONLY under
  `camera.photo_url_prefix` (same as the service's `HR_PHOTO_URL_PREFIX`), read from `camera_data/` (PNG, ≤ 4 MB, no
  `..`, no symlink out), never over HTTP. Both renderers ignore anything else (the payload is client-controlled:
  arbitrary URLs would mean SSRF and third-party/NSFW images). The service counts ignored ones in `/stats`
  (`camera_remote_skipped`) and the Kotlin one in `HabboCameraRenderer.externalImagesRejected`. Keep the rule identical
  in `HabboCameraRenderer.readPhoto` and `habbo-render`'s `Remote.read`.

## Deploy (`scripts/deploy.sh`, `deploy/habbo.service`, `deploy/handoff-reload.sh`)

- systemd `habbo.service` (`Type=notify`, `NotifyAccess=all`, user `habbo:habbo`, `-Xms256m -Xmx768m` — a VPS tem
  1,5 GiB de RAM, `-Xms768m` arrisca OOM no overlap de 2 JVMs).
- Layout versionado: `/opt/habbo/releases/<YYYYMMDD-HHMMSS>/` + symlink `/opt/habbo/current` (mantém últimas 3) +
  `/opt/habbo/shared/` (`config.yaml`, `log4j2-prod.xml`, `cache/`, `logs/`, `motd/`, `run/`, `camera_data` symlink,
  `handoff-reload.sh`).
- **Seamless reload é o padrão**: `./scripts/deploy.sh` compila, sincroniza e roda `systemctl reload habbo.service`
  (handoff de FDs via Netty Epoll `SCM_RIGHTS` em `/opt/habbo/shared/run/handoff.sock`), com fallback automático para
  `restart`. `ExecReload` usa double-fork (`handoff-reload.sh`) para a nova JVM virar filha direta do PID 1 antes do
  `sd_notify(MAINPID=)`.
- Flags: `--skip-build`, `--no-seamless`/`--hard-restart`, `--sync-camera`, `--status`, `--tail [N]`,
  `--game-wait=N`. `DEPLOY_TARGET` sobrescreve o alvo.
- **Invariantes do handoff (`ovh.rwx.habbo.handoff`, `HabboServer.kt`)**:
  - **Handoff completo = nada em memória se perde.** Todo estado novo que vive só em RAM entra no snapshot pelo gancho
    do dono, nunca é descartado/resetado no quiesce: entidade → `RoomEntity`/`RoomHumanoid.captureHandoffState`/
    `restoreHandoffState` (`EntityStateSnapshot`, prazos como ms restantes); mobi → `RoomItem.captureHandoff`
    (extradata, posição, ticks, `interactingUsers`) e, se o interactor guarda algo fora do item,
    `ItemInteractor.captureHandoffState`/`restoreHandoffState`; wired → `WiredItem.captureHandoffState` (só estado de
    execução: a configuração vem do `setData()`); jogo de sala → `RoomGame.captureHandoffData`; tarefa que se reagenda
    → `survivesHandoff = true` + codec em `RoomTaskHandoff` (as outras rodam na hora no `pauseForHandoff`); estado
    global → `GlobalSnapshot`. Campos novos no payload SEMPRE com default (a JVM nova lê o payload da antiga).
  - **Ordem na adoção**: salas etapa 1 (`prepareFromHandoff`: mobis sobre o banco, sem loop) → sessões/usuários →
    global → salas etapa 2 (`finishHandoffRestore`: estado que referencia entidades, então o loop) → bytes pendentes
    → `autoRead`. Referências cruzam como virtualId/itemId.
  - **SnowWar**: partida em andamento não migra. O `deploy.sh` cria `handoff.sock.prepare` (o emulador segura partidas
    novas e cria `.ready` sem arena rodando) e espera até `--game-wait` s antes do reload; lobbies migram.
  - **Hi-Lo**: `HiLoSequence.releaseAllUnusedBlocks()` roda em `quiesceForHandoff()` e `warmUp()` roda *depois* de
    `adoptFromHandoff()` (senão cada reload queima 1 bloco por sequência).
  - **Sessão & `RoomUser`**: novos campos de protocolo (`HabboVersion.platform`/`releaseString`) entram em
    `SessionSnapshot` + `restoreFromSnapshot`; `"mv"` é removido na restauração e a caminhada é recalculada
    (`resumeHandoffWalk`).
  - **WebSocket adotado**: pula `HttpServerCodec`/`WebSocketServerProtocolHandler` (usa `WebSocket13FrameDecoder`/
    `Encoder` + `HabboNettyWebSocketHandler`); `HabboSession.isWebSocket` checa `HabboNettyWebSocketHandler`.
  - **RC4 & `eventLoop` no quiesce**: `RC4Encryption` (`state`/`x`/`y`) não é thread-safe nem `volatile`. No
    `quiesceForHandoff()`, `autoRead = false`, `handoffFrozen = true` (bloqueia escritas tardias no `outbox`),
    `drainOutboxOnEventLoop()`, `snapshotCrypto` (IN e OUT) e `drainPendingBytes()` **devem** rodar sincronamente no
    `channel.eventLoop()` — rodar fora do event loop dessincroniza o keystream RC4 (`Invalid delimiter` / `Invalid
    message length`).
  - **Plugins & Rollback**: plugins externos (`plugin_webapp`) carregam em `start()` após o handoff para não colidir
    `web_port`; `resumeFromFailedHandoff()` recarrega built-ins (`ClassIndex`) e externos.
  - **Flyway**: migrations em deploy seamless devem ser expand-only (nunca `DROP`/`RENAME` no mesmo deploy).
- **Testes E2E locais (repos irmãos)**: `../habbo_client_driver` (`hcd`) testa clientes PIXI JS (WebSocket) contra
  `dev_stack.sh`; `../habbo_client_sdk` (`./run.sh handoff`) testa bots TCP+RC4.

## Local dev DB (`scripts/dev_db.sh`)

Docker MariaDB `habbo-dev-mariadb` at `127.0.0.1:3306`. `sync` (prod dump → local), `sync --baseline` (schema + static
tables only), `reset` (from cached dump), `up|down|status|cli`.

## Local dev stack (`scripts/dev_stack.sh`, `scripts/dev_swf_proxy.go`)

Runs MariaDB + local SWF/API proxy (`127.0.0.1:8081` → `/api/v1` & `/api/camera` to `web_port`, rewrites `hotelview.banner.url`
in `external_override_variables`, proxies static SWF/gamedata read-only) + local CMS (`CMS_DIR`, default
`/home/jomp16/Downloads/Habbo/cms`, isolated config in `build/dev-stack/cms.config.local.json`). The script does **not**
start the emulator: the user runs it from IntelliJ. Warns if `config.yaml` defines `dynamic_dns` (never touch prod
`/etc/hosts`). Commands: `setup|start|stop|status|logs [proxy|cms]`.
The proxy also tunnels `/game` (WebSocket) to the emulator `ws_port`: the AIR client has its host baked in
(`habbo.rwx.ovh:443`) and only honours `?relay=ws://...`, which the CMS sends from `emulator.relay` in the generated
local config. The AIR client's cross-origin fetches to `swf.habbo.rwx.ovh` rely on the edge nginx CORS allowlist
(`nginx.local.rwx.ovh`, `location /`), which includes `http://127.0.0.1:<port>`.
**The upstream is production: a dev run must never write to it.** Only GET/HEAD/OPTIONS reach it (a POST nobody routed
gets 405). The clients' crash/error reports go to the LOCAL CMS: `/flash_client_error` and `/api/client/errors` are
routed to `-cms` (default `http://127.0.0.1:8080`), and the proxy rewrites `client.fatal.error.url` in the
`external_variables` it serves (the R63-era clients POST/navigate straight to that address, never through the proxy).
A new client variable that points at a production endpoint the client WRITES to needs the same rewrite in
`rewriteVariables`.

## Modules

`:launcher`, `:server` (bulk of the code), `:plugin_manager`/`:pathfinding`/`:habbo_imaging` (submodules), `:camera`
(`camera_renderer/camera/`), `:plugin_impl1` (sample plugin), `:plugin_webapp` (submodule, Javalin).

- Plugin JARs build into `$rootDir/plugins/` (libs in `plugins/lib/<name>/`, see `plugins_src/common_plugins.gradle`);
  they are not in the launcher's lib/ — loaded at runtime by `PluginManager.loadPluginsFromDir`.

## Architecture

- `HabboServer.kt` is the singleton root: HikariCP → Kwery → Netty → handlers → game state → plugin manager.
- **Class discovery is static, generated at build time** by `:server:generateClassIndex`
  (`build-logic/.../GenerateClassIndexTask.kt`, ASM) into `META-INF/habbo/class-index.txt`, read by
  `ovh.rwx.habbo.util.ClassIndex`. No classpath scan (ClassGraph is gone). Covers `@Handler`/`@HandlerR63A`/`@Response`/
  `@ResponseR63A`, `@FFHandler`/`@FFResponse`, `@WiredItemInteractor`, concrete `ItemInteractor`/`FurnitureLogic`
  subclasses, and built-in `PluginListener`s. **A new kind of discoverable class must be added to the task registration
  in `server/build.gradle.kts` AND `ClassIndex.Kind`.** Re-read on every call: Gradle compile + `reload_handlers` picks
  up new handlers; IDE-native builds don't regenerate it.
- Plugin JARs: `habbo.plugin-conventions` runs `generatePluginDescriptor` (ASM), producing the final `plugin.json` =
  hand-written `src/main/plugin/plugin.json` (kept OUTSIDE `resources/` on purpose: JRebel would serve the un-generated
  copy) + `entryPoints` (concrete `PluginListener` subclasses). `PluginManager.addPluginJar` loads only `entryPoints`
  and rejects JARs without them (rebuild the plugin).
- Packets: `communication/incoming/` (`@Handler(Incoming.X)`) and `communication/outgoing/` (`@Response(Outgoing.X)`). A
  new client message needs an `Incoming` enum entry and a handler.
- DB: DAOs in `server/.../database/` load `.sql` from `server/src/main/resources/sql/` with `:name` params.
- Game state: `game/{room,item,user,achievement,camera,wired}/`. `IRoomTask`s run on the room scheduler pool
  (`room_task.threads`).

## Achievements

- Progresso via `achievementManager.progress(session, "ACH_X", n, accumulate)`: `accumulate = true` para contadores,
  `false` para estados absolutos (só sobe). Grupo ausente no banco é ignorado em silêncio.
- **Backfill no login**: `backfillDerivedAchievements()` (`game/user/SessionAchievements.kt`) recalcula, com
  `accumulate = false`, tudo que deriva de estado persistido. Grupo novo com dado no banco = gatilho ao vivo + linha ali.
- Dono offline (ex.: recados, mascotes): `progress(session?, userId, ...)` grava no banco, então chame fora das threads
  de rede/sala (`applicationScope.launch(Dispatchers.IO)`, ver `game/pet/PetAchievements.kt`).
- **Login diário (`ACH_Login`)**: conta ENTRAR em cada dia (ficar logado não farma). Regra pura em `LoginStreak`
  (teste `LoginStreakTest`); `UserLoginsDao` grava no máximo 1 linha por usuário por dia em `users_logins` (write-behind,
  cache em memória contra reentrada rápida; relogar toda hora em dev não cria linhas). Contas sem linha usam
  `users_stats.last_online` como semente. Perder um dia zera o progresso do grupo, o nível fica.
- Estado do Passe de Trocas e pendências: `docs/PLAN_TRADING_PASS_IMPLEMENTATION.md`.

## Wired

- 19 triggers under `game/item/wire/trigger/triggers/`. A new trigger needs `WiredTriggerType`, the class, and any
  client UI mapping.
- Rewards: `WiredRewardNotificationResponse`; reasons `0` BADGE_REWARDED, `-7` ITEM_REWARDED, errors 1–5, 8 (see
  `DEVELOPMENT_GUIDE.md`).
- Don't bypass the per-session throttle on wired handlers.
- Execution order, sources, Wired 2.0 variables and DAO rules: read `AGENTS_WIRED.md` before touching wired code.

## Pets (`game/pet/`, `RoomPet`)

- Rules follow Sulake's 2009 "Pet Training" article + pet FAQ: obeyed command = XP (`PET_EXPERIENCE` star) + energy
  cost; tired/hungry/thirsty pets disobey; obedience grows with level; food has `interaction_modes_count` portions
  (state = portions eaten, removed when empty); water bowls with >1 state empty per sip and the owner refills them
  (double-click); starving pets sleep and only wake for food; pets leave with the owner from rooms that aren't his.
- `PetAI` runs on the room thread each 500 ms tick and calls `RoomPet` directly. `moveTo` only queues a
  `UserMoveTask`: after asking to walk, wait (`walkGrace`) before treating "not walking" as arrival. Pet furni
  (`pet_food`/`pet_drink`/`pet_toy`/`pet_nest`, `PetItemInteractor`) report arrival via `onTrigger` with the `RoomPet`.
- Training panel: the client asks `PET_COMMANDS` and its buttons speak `"<pet name> <pet.command.N text>"` in chat;
  `PetCommandWords` reads `pet.command.*` from the hotel's `external.texts.txt` (fallback words in `PetCommand`).
  Commands 0–17: command N unlocks at level N (sit at 1). A new pet type (horse, monster plant…) gets its own list in
  `PetCommand.forType`.
- Only send postures/gestures the pet asset has (`dog.swf`: postures `std sit lay beg ded jmp pla spk eat snf scr rdy
  bnd`, gestures `gst` `sml sad agr puz joy crz eyb mis srp tng wav`; no `slp`/`drk`). Horse assets differ.
- `PetInfo` is one date-branched `@Response` (figure string until 2011-08-17, stable since 2012-04-18).
- **Horse jumping** (`HorseJumping`, `HorseObstacleItemInteractor`, `RoomPet.followRider`): obstacles (`obstacle_*`, 2×3) are
  jumped ALONG their long axis (the direction the furni points: 3 tiles of lane, rot 0/4 = y, 2/6 = x), from either tip,
  straight or diagonal; walking into the side is not a jump. The clean/knocked roll (`cleanChance`, by level and energy)
  happens when the rider's step ENTERS the lane (`RoomPet.jumpRoll`) because the same packet already carries
  `jumpingPower` (`RoomEntity.jumpingPower`, written by `RoomUserStatusesResponse` from 2026-04-08: the AIR client
  draws a parabola during the `mv`, peak = power/100 × step/4): clean = 240 + 8/level (max 400), knocked = 140; both
  horse and rider get it, reset on dismount. `jmp` rides on the horse for every lane tile. The obstacle's size comes from
  the camera `SwfInfo`: **without `camera_data/assets_renderer_v2/asset_mapping.json` (or `cache/asset_mapping.idx`) every
  furni is 1×1 and nothing jumps**; when running the dist from another folder, symlink `camera_data` and `cache` into it.
  Verified with `hcd` on AIR WIN63-202611041140 and PRODUCTION-201611291003 (`snap-on` shots on `jmp`).
- **Breeding nests** (`pet_breeding_*`, `BreedingNestItemInteractor`, `docs/PLAN_PET_BREEDING.md`): command 46 walks the
  pet onto its species' nest; with both parents in it the NEST OWNER gets `PET_BREEDING_CONFIRM_REQUEST`. The baby is
  born IN THE ROOM on the nest tile (the client looks it up there for `PET_BREEDING_NEST_SUCCESS`), `origin = 'breeding'`.
  Rarity list order is epic → common (client index 0 = epic); `breedId` = baby palette (`pet_breeding_races`).
  2641/2194 (`PetBreeding`/`PetBreedingResult`) belong to monster plants, not nests. Breeding costs
  `PetBreeding.ENERGY_PERCENT` of max energy per parent; the baby obeys `PetLimits.birthError` (room cap / owner cap).
  The client's "allow breeding" checkbox (`toggle_breeding_permission`) is monster-plant-only, not for nest pets.
  Room pet caps live in `PetLimits` (placing and birth).

## Avatar effects (`game/effect/`, `game/user/effect/HabboEffects`, `docs/PLAN_AVATAR_EFFECTS.md`)

- Product type `e` in the catalog is NOT a furni: the furnishing is `avatar_effect<N>` (`furnishings.type = 'e'`, N = effect
  id = the "sprite"; no furnidata, `FurnishingRowDto.toDomain` special-cases it) with `furnishing_effects` (duration,
  permanent; temporaries last 6 days, per the Habbox wiki: the official catalog carries no duration, and
  which effects are permanent is inferred from the page `ny2015_permeffects`). Purchase goes through `CatalogEffectService`
  (charge via `CurrencyService`, refund on failure), never `CatalogPurchaseService`.
- `users_effects`: ONE row per purchased unit, `activated_at` NULL = inactive. The deadline is absolute (activation +
  duration), so nothing lives only in RAM except the in-use effect, which the restored room entity carries over a handoff
  (`HabboEffects.adoptSelected`). Permanent effects arrive already active, via the full `AVATAR_EFFECTS` list.
- Client flow: `ACTIVATE` then `AVATAR_EFFECT` (select; `-1` = stop). The client marks the effect "in use" on
  `AVATAR_EFFECT_ACTIVATED`, so activating does not apply it: select does (`RoomUserEffect(id, Int.MAX_VALUE)`).
- Wire format changes by era (`UserAvatarEffects*Response`): `subType` from 2012-10, `isPermanent` boolean from
  2014-12-10; before that a permanent effect goes out as a 10-year temporary one. `AvatarEffectSelectedMessageEvent` is
  deliberately not implemented (the 2011-2013 client never registers it).
- The V49 headers are all proven (Sulek cache + AS3 per release). In RELEASE63-201207040943 the old `AVATAR_EFFECT` header
  was the ACTIVATE one: the SELECT composer is the only one built with `-1`.

## SnowStorm (Game2 / SnowWar)

**Read `AGENTS_SNOWWAR.md` before touching any SnowWar code** (lifecycle, AS3-parity invariants, collisions, checksum
diagnosis). Typed enums only, never raw ints.

## FastFood (BaseJump)

- `ovh.rwx.fastfood`: authoritative server (physics in `FastFoodPhysics`, match in `FastFoodGame`, bots in
  `game/bot/FastFoodBot`). The client (`BaseJump.swf`, transpiled to PIXI) only renders the server's verdicts.
- Threads: packets are handled on the Netty event loop (no per-session executors); ONE daemon thread
  (`FastFoodGameManager`) ticks the lobby and every match at 16 ms, so match state needs no locks. Anything touching a
  match goes through `FastFoodGameManager.run`. Broadcasts serialize once (`FastFoodHandler.serialize`) and share the
  payload.
- 3 seats per match and 6 plates to win are fixed in the client (`Player.§_-LC§`); END_GAME's FIRST entry is the
  winner.
- Game Center ids (`game_center_games.game_type_id`) are Sulake's: snowwar 0, basejump 3 (V33). Up to
  RELEASE63-201208142302 the client has them hard-coded (no GAME_CENTER_LIST; a game shows only with
  `game.center.<name>.enabled=true`, set in the gamedata `fastfood` override), and even 2013 treats 0 as SnowWar. Never
  renumber them.

## Packet responses & MethodHandles

- `HabboHandler.invokeResponse` calls `@Response` methods via `MethodHandle.invokeWithArguments`: **no Kotlin default
  parameters**; the signature must match exactly what `session.sendHabboResponse(...)` passes, else
  `WrongMethodTypeException`.
- Composite payloads: one `data class` DTO, signature `(habboResponse: HabboResponse, data: MyData)`.
- **Era branching**: in unified `@Response` methods NEVER inspect transport properties like
  `habboResponse.outgoingR63A != null`. Use date predicates: `isVersionBetween(...)`, `isVersionBefore(y, m, d)`,
  `isVersionAtLeast(y, m, d)`.
- **Merge multi-release packets** with the same semantic intent (e.g. `GetInterstitialMessageComposer`): unify enum
  names (`LOAD_INTERSTITIALS`, `SHOW_INTERSTITIALS`) and merge `@Handler`+`@HandlerR63A` / `@Response`+`@ResponseR63A`
  into single files with date branching; no duplicates or stubs.

## AS3 defaults & UI

- **Keep classic Habbo semantics** for new flags from modern releases (`idleSleepEnabled`, `leaveOnDoorTileEnabled`):
  DB/entity default preserves the old behavior (sleep on idle = `true`, leave on door tile = `true`) unless the game
  always did the opposite.
- **Negated checkboxes**: check the AS3 controller (`*Ctrl.as`/`*View.as`); `_doNot...`/`_hide...` boxes often serialize
  `data.flag = !checkBox.isSelected`.
- **Defaults come from the AS3 DTO field initializers** (`private var _SafeStr_xxxx:Boolean = true/false;`), never from
  stubs/mocks in `@Response`.

## Protocol alignment vs persistence

- **Ephemeral/abandoned protocol fields** (e.g. Beta 2009 flags dropped in R44, the 6 moderation ints from the
  2012-11-14 24h test) MUST be drained in the incoming handler (`readInt()`/`readBoolean()`) to keep the Netty buffer
  aligned, and NEVER persisted (no DB columns/entity properties; YAGNI).
- **Absent optional fields** (e.g. Beta thicknesses, AIR 2026 dynamic categories): the save handler MUST preserve
  existing state (`room.roomData.property`), never reset to 0/defaults.
- **Modern AIR (WIN63 2026-05-18+)**: chat only sends/receives `chatFloodSensitivity` (`chatFloodProtection`) plus 6 new
  AFK/Sleep/Door/Pets flags. The other 4 chat fields and `allowNavigatorDynCats` are gone; sending `chatType` corrupts
  the AIR UI.
- **`ROOM_UPDATE_FURNI_STACK` / `UpdateStackingHeightComposer`** exists only from 2013-05-16
  (`RELEASE63-201305162304-499805981`). For all earlier releases (`20111005`, `20111213`, `20120402`, `20120704`) it
  MUST stay `header = NULL, override_method = 'DISABLED'` in the DB: sending it corrupts the buffer (in `20111005` it
  collided with `ObjectsDataUpdateMessageEvent` 3887 → fatal parse error). Legacy clients recompute stack height from
  `ROOM_FLOOR_ITEM_REMOVE`/`ROOM_FLOOR_ITEM_UPDATE`.

## Database

- **NEVER read, search, edit, stage or commit `sql_dump/database.sql`**, and never use DB dumps to derive packet
  structures, headers or release differences. Use `habbo-timeline` (`~/.local/bin/habbo-timeline`, via the
  `timeline-as3` skill) and the AS3 decompilations.
- MariaDB/InnoDB, `utf8mb4_unicode_520_ci`; Kwery `MysqlDialect`, Hikari config from `HabboConfig`.
- `sql_dump/dump_sql.sh` (needs `yq`, `mariadb-dump`; `-s` = schema only) regenerates the gitignored dump.

## Flyway migrations

- **Migrations are the single source of truth**: every schema change, table, multi-release/R63A header goes in
  `server/src/main/resources/db/migration/V{N}__<descricao>.sql`. Flyway runs at boot (`FlywayMigration.migrate()` in
  `HabboServer.start()`, before `HabboHandler`).
- **NEVER run manual DDL/DML** (`INSERT`/`UPDATE`/`ALTER TABLE`) on the DB: it diverges from `flyway_schema_history`. To
  validate SQL syntax, only use `START TRANSACTION; SOURCE ...; ROLLBACK;`.
- No `INSERT IGNORE` on PKs (MariaDB logs warning 1062 at boot): use `ON DUPLICATE KEY UPDATE` or `WHERE NOT EXISTS`.
- One batched `INSERT` per table for headers; no commented throwaway queries (`-- SELECT ...`).
- Renames (e.g. `releases_incoming_headers_r63a`/`releases_outgoing_headers_r63a`):
  `UPDATE ... SET name = 'NEW' WHERE name = 'OLD'`, never `DELETE` + `INSERT`.

## Persistence & write-behind

- **No JPA/Hibernate** (state lives in RAM for hours under Netty event loops; dirty-checking thousands of furni is too
  costly). Use **Jdbi 3** + HikariCP with explicit queries. `bindKotlin` placeholders use camelCase property names
  (`:userId`) unless `@ColumnName`.
- **NEVER run blocking JDBC on Netty/game threads** for deferrable work.
- No throwaway insert DTOs (`NewPetInsert`, `NewRoomInsert`) or `KClass` queues/maps in `WriteBehindManager`. One-off
  async writes: `WriteBehindManager.queue(WriteKey.x(id), ...) { db { ... } }` with the SQL kept in the DAO. JDBC
  batching (`batchInsert`/`batchUpdate`) only for natural collections (e.g. `ItemDao.addItems`).
- **`WriteKey` rules** (`KeyedWriteScheduler` runs up to 4 writes in parallel; writes sharing a key run in enqueue
  order, disjoint keys run concurrently):
  - Declare EVERY row the write creates/changes/deletes (`WriteKey.item/.room/.user/.group/.pet(id)`), plus the FK
    parent row when it may have been created in the same window (e.g. `items_wired` declares the item; moving an item to
    a new room declares item + room; `createGroup` declares group + room). Too few keys can reorder rows or break FKs;
    too many only costs parallelism.
  - Rows without a natural key: `WriteKey("tipo", id)`, the SAME key on every operation of that row. If one operation
    only knows the row id and another only the owner/pair, the INSERT declares both (see `MessengerDao`).
  - `queue(emptyList())` = independent (result doesn't depend on order). Keyless `queue { }` (global FIFO) exists but
    NOT for new code.
  - Direct `db { }` writes and the dirty set (`AbstractDirtyEntity.flush()`) are outside the keys; the dirty set runs
    only after the round's queued writes finish.
- **Dirty entities**: continuously mutated entities (`UserInformation`, `UserStats`, `UserPreferences`, `RoomData`,
  `RoomItem`) extend `AbstractDirtyEntity` and implement `flush()`. `WriteBehindManager` only collects the dirty set and
  calls `flush()` polymorphically (no type maps, no `when`, no DAO imports).

## Currencies & bundles (`docs/CURRENCIES.md`)

- **An offer is credits + ONE alternate currency** (`catalog_items.price_points` + `point_type`); the client reads
  exactly one `activityPointType` per offer. Silver (AIR 2024+ `priceInSilver`) is another currency (Collector Wallet),
  sent as 0: never fold it into activity points.
- **Charge through `CurrencyService`** (`check`/`charge`/`canAfford`), never by touching balances: catalog, pets, club,
  camera and habbicon do. Balances are `UserInformation.activityPointsCurrencies` (`UserCurrencies`, keyed by the type
  CODE, not the enum: unknown codes survive load/save); each change dirties only that type.
- **Which types a release's client understands** is data: `activity_point_types` (`available_from/until`, `enabled`),
  from the first original flash texts that carry each type. `ActivityPointTypes.isSupported(version, code)` filters the
  balance packet and the catalog (`CatalogItem.isAvailableFor`); pixels (0) is always supported.
- **Bundles (deals)**: `catalog_deals (id, name)` + `catalog_deal_items (deal_id, position, item_name, amount)`, in
  offer order. Use `CatalogItem.dealProducts` (ordered, unknown furnishings dropped), never scan `furnishings`. Buying
  `N` bundles delivers `amount × N` of each product (the charge is per `N`). A bundle with no valid furnishing hides
  the offer. `catalog_items.deal_id` is `ON DELETE RESTRICT`.
- **Hotel `ready`**: `plugin_webapp` `GET /api/v1/status` (public) has `ready` = `HabboServer.started` (game loaded, ports
  bound). The webapp loads before that, so the API answering is not readiness. The CMS popup waits on it.

## Packet reverse engineering (2011–2013)

- Always consult `AGENTS_FINDING_PACKET.md` (4-step pipeline + anchor table).
- NEVER run regex/`re.DOTALL` scripts over `Habbo_codigo_completo.txt` (30MB+, hangs): use `rg` on `Messages.txt` or
  exact anchors (`inventory.trading.warning`, `ROFCAE_DICE_OFF`, `RWFCRM_REDEEM`, `deleteroom.confirm.message`).
- Flash `Outgoing[...]` = client→server = emulator `releases_incoming_headers`; `Incoming[...]` = server→client =
  `releases_outgoing_headers`.
- AS3 indices are hex (`[0x0600] = 1536`): search `\[(0x[0-9a-fA-F]+|\d+)\]\s*=\s*<Class>;`.

## Conventions

- Kotlin style `official`. License headers: GPLv3 for server/launcher/plugin_impl1/plugin_webapp/camera; LGPLv3 for
  submodules (`pathfinding`, `habbo_imaging`, `plugin_manager`). Match existing headers.
- Package roots: `ovh.rwx` (launcher), `ovh.rwx.habbo` (server), `ovh.rwx.utils.plugin`, `ovh.rwx.utils.pathfinding`,
  `ovh.rwx.habbo.imaging`.
- Achievements: `ACH_<SnakeName>` (e.g. `ACH_BuildersClub`).
- Plugin commands: `@Command(["name"], rank = N, permissionName = "...")` in `PluginListener` subclasses (example:
  `plugins_src/plugin_impl1/.../PluginImpl1Listener.kt`).

## Gotchas

- `BuildConfig` (`GIT_COMMIT_FULL`, `GIT_COMMIT_SHORT`, `BUILD_INSTANT`) is generated at build time; don't read those
  from elsewhere.
- `rebel.xml` (JRebel) is unrelated to the build; it's excluded from the JAR in root `build.gradle`.
- Never commit runtime/reference artifacts: `packet_infos/`, `MISSING_ITEMS.txt`, `camera_data/`, `motd/`, `cache/`.
- `fastFoodServerBootstrap` is commented out in `HabboServer.start()`: keep it so unless you restore
  `FastFoodNettyEncoder`/`Decoder`/`Handler`.
- `DEVELOPMENT_GUIDE.md` (Portuguese, dated): verify against code before relying on it.
