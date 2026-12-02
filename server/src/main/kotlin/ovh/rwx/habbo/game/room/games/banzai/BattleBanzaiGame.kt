/*
 * Copyright (C) 2015-2026 jomp16 <root@rwx.ovh>
 *
 * This file is part of habbo_r63b_v2.
 *
 * habbo_r63b_v2 is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * habbo_r63b_v2 is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with habbo_r63b_v2. If not, see <http://www.gnu.org/licenses/>.
 */

package ovh.rwx.habbo.game.room.games.banzai

import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.interactors.TimerItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.item.wired.trigger.EmptyTriggerData
import ovh.rwx.habbo.game.item.wired.trigger.GameTriggerData
import ovh.rwx.habbo.game.item.wired.trigger.triggers.WiredTriggerGameEnds
import ovh.rwx.habbo.game.item.wired.trigger.triggers.WiredTriggerGameStarts
import ovh.rwx.habbo.game.item.wired.trigger.triggers.WiredTriggerScoreAchieved
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.games.GameTeam
import ovh.rwx.habbo.game.room.games.RoomGame
import ovh.rwx.habbo.game.room.slide.ObjectSlide
import ovh.rwx.habbo.game.room.slide.SlideItem
import ovh.rwx.habbo.game.room.tasks.BattleBanzaiTilesFlickerTask
import ovh.rwx.habbo.game.room.tasks.UserAction
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.room.user.RoomUserEffect
import ovh.rwx.habbo.util.Direction
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.handoff.HandoffCodec
import com.fasterxml.jackson.databind.JsonNode
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

class BattleBanzaiGame(room: Room) : RoomGame(room) {
    private val stateLock = Any()
    private val userTeams = ConcurrentHashMap<Int, GameTeam>()
    private val gateAssignments = ConcurrentHashMap<Int, Int>() // userId -> gateId
    private val pendingTileUpdates = ConcurrentLinkedQueue<Pair<RoomUser, RoomItem>>()
    private val movingPucks: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val puckLastMoveTime = ConcurrentHashMap<Int, Long>()
    private val puckGenerations = ConcurrentHashMap<Int, AtomicLong>()

    @Volatile
    private var activeFlickerTask: BattleBanzaiTilesFlickerTask? = null

    // --- Handoff (seamless deploy) ---

    internal data class BanzaiHandoff(
        val userTeams: Map<Int, String> = emptyMap(),
        val gateAssignments: Map<Int, Int> = emptyMap(),
        /** virtualId → itemId, na ordem da fila */
        val pendingTileUpdates: List<Pair<Int, Int>> = emptyList(),
        val movingPucks: List<Int> = emptyList(),
        val puckLastMoveTime: Map<Int, Long> = emptyMap(),
        val puckGenerations: Map<Int, Long> = emptyMap(),
    )

    override fun captureHandoffData(): JsonNode = synchronized(stateLock) {
        HandoffCodec.encode(
            BanzaiHandoff(
                userTeams = userTeams.mapValues { it.value.name },
                gateAssignments = gateAssignments.toMap(),
                pendingTileUpdates = pendingTileUpdates.map { it.first.virtualID to it.second.id },
                movingPucks = movingPucks.toList(),
                puckLastMoveTime = puckLastMoveTime.toMap(),
                puckGenerations = puckGenerations.mapValues { it.value.get() },
            )
        )
    }

    override fun restoreHandoffData(data: JsonNode) {
        val snapshot = HandoffCodec.decode<BanzaiHandoff>(data)
        synchronized(stateLock) {
            userTeams.clear()
            snapshot.userTeams.forEach { (userId, team) ->
                runCatching { GameTeam.valueOf(team) }.getOrNull()?.let { userTeams[userId] = it }
            }
            gateAssignments.clear()
            gateAssignments.putAll(snapshot.gateAssignments)
            pendingTileUpdates.clear()
            snapshot.pendingTileUpdates.forEach { (virtualId, itemId) ->
                val user = room.userManager.entities[virtualId] as? RoomUser ?: return@forEach
                val item = room.itemManager.items[itemId] ?: return@forEach
                pendingTileUpdates.offer(user to item)
            }
            movingPucks.clear()
            movingPucks.addAll(snapshot.movingPucks)
            puckLastMoveTime.clear()
            puckLastMoveTime.putAll(snapshot.puckLastMoveTime)
            puckGenerations.clear()
            snapshot.puckGenerations.forEach { (puckId, generation) -> puckGenerations[puckId] = AtomicLong(generation) }
        }
    }

    /** O flicker restaurado volta a ser o cancelável por start()/unload(). */
    internal fun adoptFlickerTask(task: BattleBanzaiTilesFlickerTask) {
        activeFlickerTask = task
    }

    internal fun restorePuckStep(
        puck: RoomItem,
        kicker: RoomUser,
        direction: Int,
        gameTeam: GameTeam?,
        totalSteps: Int,
        nextStep: Int,
        generation: Long,
        remainingTicks: Int
    ): IRoomTask = BanzaiPuckStepTask(puck, kicker, direction, gameTeam, totalSteps, nextStep, generation, remainingTicks)

    companion object {
        private val TEAM_EFFECTS = mapOf(
            GameTeam.RED to 33, // Vermelho
            GameTeam.GREEN to 34, // Verde
            GameTeam.BLUE to 35, // Azul
            GameTeam.YELLOW to 36  // Amarelo
        )
    }

    override fun start() {
        synchronized(stateLock) {
            if (running) return
            running = true
            paused = false
            activeFlickerTask?.cancel()
            activeFlickerTask = null
            cancelAllPucks()
            pendingTileUpdates.clear()
        }

        // Reset da arena ANTES de iniciar
        resetTiles()
        resetScores()

        // Acionar Wired
        room.itemManager.wiredHandler.triggerWired(WiredTriggerGameStarts::class, null, EmptyTriggerData)
    }

    override fun pause() {
        synchronized(stateLock) {
            if (!running) return
            running = false
            paused = true
        }

        // Reseta tiles que ficaram em "1" (não foram pintados) para "0"
        room.itemManager.items.values
            .filter { it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE && it.extraData == "1" }
            .forEach {
                it.extraData = "0"
                it.update(updateDb = false, updateClient = true)
            }
    }

    override fun resume() {
        synchronized(stateLock) {
            if (running || !paused) return
            running = true
            paused = false
        }

        // Reseta tiles "0" para "1"
        room.itemManager.items.values
            .filter { it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE && it.extraData == "0" }
            .forEach {
                it.extraData = "1"
                it.update(updateDb = false, updateClient = true)
            }
    }

    override fun stop() {
        synchronized(stateLock) {
            if (!running && !paused) return
            running = false
            paused = false
            pendingTileUpdates.clear()
            cancelAllPucks()
        }

        // Para relógios Banzai ainda ativos (ex: fim antecipado quando todos os tiles travam)
        room.itemManager.items.values
            .filter { it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_COUNTER }
            .forEach { counter ->
                (counter.furnishing.interactor as? TimerItemInteractor)?.stopTimer(counter)
            }

        // 2. Reseta tiles que ficaram em "1" (não foram pintados) para "0"
        room.itemManager.items.values
            .filter { it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE && it.extraData == "1" }
            .forEach {
                it.extraData = "0"
                it.update(updateDb = false, updateClient = true)
            }

        // 3. Determina o vencedor
        val maxScore = teamScores.values.maxOrNull() ?: 0
        val winningTeams = teamScores.filter { it.value == maxScore }.keys
        val isDraw = winningTeams.size > 1

        // 4. Feedback nos jogadores e efeito de piscar (se não for empate)
        if (!isDraw && winningTeams.isNotEmpty()) {
            val winningTeam = winningTeams.first()
            val teamScore = teamScores[winningTeam] ?: 0

            // Jogadores acenam e ganham achievements
            userTeams.forEach { (userId, team) ->
                room.userManager.entities.values.filterIsInstance<RoomUser>()
                    .find { it.habboSession.userInformation.id == userId }?.let { entity ->
                        // ACH_BattleBallPlayer: jogar Battle Banzai
                        HabboGame.instance?.achievementManager?.progress(
                            entity.habboSession,
                            "ACH_BattleBallPlayer",
                            1,
                            accumulate = true
                        )

                        if (team == winningTeam) {
                            entity.action(UserAction.WAVE)

                            // ACH_BattleBallWinner: ganhar pontos vencedores
                            HabboGame.instance?.achievementManager?.progress(
                                entity.habboSession,
                                "ACH_BattleBallWinner",
                                teamScore,
                                accumulate = true
                            )
                        }
                    }
            }

            // Tiles vencedores piscam
            val winningTiles = room.itemManager.items.values
                .filter {
                    it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE &&
                            it.extraData.toIntOrNull()
                                ?.let { state -> state / 3 == winningTeam.color && state % 3 == 2 } == true
                }

            if (winningTiles.isNotEmpty()) {
                val flickerTask = BattleBanzaiTilesFlickerTask(winningTiles, winningTeam.color)
                activeFlickerTask = flickerTask
                room.addTask(flickerTask)
            }
        }

        // NOTA: Tiles pintados (diferentes de "1") ficam para mostrar o resultado

        // Resetar triggers de pontuação para o próximo jogo
        room.itemManager.wiredHandler.resetTriggerer(WiredTriggerScoreAchieved::class)

        // Acionar Wired
        room.itemManager.wiredHandler.triggerWired(WiredTriggerGameEnds::class, null, EmptyTriggerData)
    }

    override fun unload() {
        synchronized(stateLock) {
            running = false
            paused = false
            activeFlickerTask?.cancel()
            activeFlickerTask = null
            cancelAllPucks()
            pendingTileUpdates.clear()
            userTeams.clear()
            gateAssignments.clear()
            teamScores.clear()
            puckLastMoveTime.clear()
        }
    }

    override fun onUserWalksOn(roomEntity: RoomEntity, roomItem: RoomItem) {
        val roomUser = roomEntity as? RoomUser ?: return
        when (roomItem.furnishing.interactionType) {
            InteractionType.BATTLE_BANZAI_GATE_RED, InteractionType.BATTLE_BANZAI_GATE_GREEN,
            InteractionType.BATTLE_BANZAI_GATE_BLUE, InteractionType.BATTLE_BANZAI_GATE_YELLOW -> handleGateEntry(
                roomUser,
                roomItem
            )

            InteractionType.BATTLE_BANZAI_TILE -> {
                if (running) {
                    pendingTileUpdates.offer(Pair(roomUser, roomItem))
                }
            }

            InteractionType.BATTLE_BANZAI_PUCK -> {
                // Lógica Inteligente de Chute vs Drag
                val now = System.currentTimeMillis()
                val lastMove = puckLastMoveTime[roomItem.id] ?: 0L

                // Se o puck se moveu nos últimos 1000ms, ele está "Quente".
                // Significa que o usuário está arrastando/driblando ele.
                // Nesse caso, forçamos Drag (1) para evitar que o último passo vire um chute.
                val isPuckHot = (now - lastMove) < 1000

                var velocity = 1 // Padrão: Drag/Drible

                if (!isPuckHot) {
                    // Só consideramos Chute Forte se o puck estava PARADO (Frio).
                    // Verifica se o destino final é exatamente onde o puck está.
                    val isClickedTarget = roomUser.objectiveVector2?.let { dest ->
                        dest.x == roomItem.position.x && dest.y == roomItem.position.y
                    } ?: false

                    if (isClickedTarget) {
                        velocity = 6 // Chute Forte com Física
                    }
                }

                // Se for Drag (1), usa lógica de "continuidade" para não travar
                handlePuckKick(roomUser, roomItem, velocity)
            }

            else -> {}
        }
    }

    override fun tick() {
        if (!running) return

        // Processa tiles agendados do tick anterior
        while (true) {
            val (roomUser, tile) = pendingTileUpdates.poll() ?: break
            handleTileWalk(roomUser, tile)
        }

        // Verifica se todos os tiles foram locked (ignora sala sem tiles)
        val banzaiTiles = room.itemManager.items.values
            .filter { it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE }

        if (banzaiTiles.isNotEmpty() && banzaiTiles.all { (it.extraData.toIntOrNull() ?: 0) % 3 == 2 }) {
            stop()
        }
    }

    override fun joinTeam(gameTeam: GameTeam, roomEntity: RoomEntity) {
        val roomUser = roomEntity as? RoomUser ?: return
        val userId = roomUser.habboSession.userInformation.id

        val teamToUpdate: GameTeam? = synchronized(stateLock) {
            val currentTeam = userTeams[userId]

            if (currentTeam == null) {
                if (isStrictTeamFull(gameTeam)) {
                    return
                }

                userTeams[userId] = gameTeam
                TEAM_EFFECTS[gameTeam]?.let { roomUser.effect = RoomUserEffect(it, Integer.MAX_VALUE) }
                gameTeam
            } else {
                // Usuário já tem time - remove do time atual ao passar por qualquer portão
                userTeams.remove(userId)
                gateAssignments.remove(userId)
                roomUser.effect = null
                currentTeam
            }
        }

        teamToUpdate?.let { updateGateCounter(it) }
    }

    override fun leaveTeam(gameTeam: GameTeam, roomEntity: RoomEntity) {
        val roomUser = roomEntity as? RoomUser ?: return
        val userId = roomUser.habboSession.userInformation.id

        val previousTeam = synchronized(stateLock) {
            val currentTeam = userTeams.remove(userId) ?: return
            gateAssignments.remove(userId)
            roomUser.effect = null
            currentTeam
        }

        updateGateCounter(previousTeam)
    }

    private fun handleGateEntry(roomUser: RoomUser, gate: RoomItem) {
        val gameTeam = getTeamColor(gate.furnishing.interactionType) ?: return
        val userId = roomUser.habboSession.userInformation.id

        val teamToUpdate = synchronized(stateLock) {
            val currentTeam = userTeams[userId]

            if (currentTeam != null) {
                userTeams.remove(userId)
                gateAssignments.remove(userId)
                roomUser.effect = null
                currentTeam
            } else {
                val playersInThisGate = gateAssignments.values.count { it == gate.id }
                if (playersInThisGate >= 5 || isStrictTeamFull(gameTeam)) {
                    return
                }

                gateAssignments[userId] = gate.id
                userTeams[userId] = gameTeam
                TEAM_EFFECTS[gameTeam]?.let { roomUser.effect = RoomUserEffect(it, Integer.MAX_VALUE) }
                gameTeam
            }
        }

        updateGateCounter(teamToUpdate)
    }

    private fun isStrictTeamFull(gameTeam: GameTeam): Boolean {
        val strict = HabboGame.instance?.config?.gameConfig?.banzai?.strict ?: false
        return strict && userTeams.values.count { it == gameTeam } >= 5
    }

    private fun updateGateCounter(gameTeam: GameTeam) {
        val count = userTeams.values.count { it == gameTeam }
        val gateType = when (gameTeam) {
            GameTeam.RED -> InteractionType.BATTLE_BANZAI_GATE_RED
            GameTeam.GREEN -> InteractionType.BATTLE_BANZAI_GATE_GREEN
            GameTeam.BLUE -> InteractionType.BATTLE_BANZAI_GATE_BLUE
            GameTeam.YELLOW -> InteractionType.BATTLE_BANZAI_GATE_YELLOW
            else -> return
        }

        room.itemManager.items.values
            .filter { it.furnishing.interactionType == gateType }
            .forEach {
                it.extraData = count.toString()
                it.update(updateDb = false, updateClient = true)
            }
    }

    override fun onEntityLeaveRoom(roomEntity: RoomEntity) {
        val roomUser = roomEntity as? RoomUser ?: return
        val userId = roomUser.habboSession.userInformation.id

        val previousTeam = synchronized(stateLock) {
            gateAssignments.remove(userId)
            userTeams.remove(userId)
        }

        previousTeam?.let { updateGateCounter(it) }
    }

    override fun getTeamColor(interactionType: InteractionType): GameTeam? {
        return when (interactionType) {
            InteractionType.BATTLE_BANZAI_GATE_RED -> GameTeam.RED
            InteractionType.BATTLE_BANZAI_GATE_GREEN -> GameTeam.GREEN
            InteractionType.BATTLE_BANZAI_GATE_BLUE -> GameTeam.BLUE
            InteractionType.BATTLE_BANZAI_GATE_YELLOW -> GameTeam.YELLOW
            else -> null
        }
    }

    private fun handleTileWalk(roomUser: RoomUser, tile: RoomItem) {
        if (!running) return

        val userId = roomUser.habboSession.userInformation.id
        val userTeam = userTeams[userId] ?: return

        if (tile.extraData.isEmpty()) {
            tile.extraData = "0"
        }

        val state = tile.extraData.toIntOrNull() ?: 0

        // Verifica se está locked (state % 3 == 2)
        if (state % 3 == 2) return

        val currentTeamColor = userTeam.color
        val check = state - (currentTeamColor * 3)

        val newState = if (check == 0 || check == 1) {
            // Mesmo time - incrementa
            state + 1
        } else {
            // Time inimigo - ROUBA (reseta para nível 0 do novo time)
            currentTeamColor * 3
        }

        tile.extraData = newState.toString()
        tile.update(updateDb = false, updateClient = true)

        if (newState % 3 == 2) {
            // LOCK! Adiciona pontuação de lock
            addScore(userTeam, 1)
            tileLocked(userTeam, tile, roomUser)
        }

        // IMPORTANTE: Não validamos a posição do usuário aqui
        // O onUserWalksOn é chamado quando o usuário está "no ar" indo para o tile
        // A coordenada currentVector3 ainda não foi atualizada, mas isso é esperado
    }

    private fun tileLocked(gameTeam: GameTeam, tile: RoomItem, roomUser: RoomUser) {
        val x = tile.position.x
        val y = tile.position.y

        val tilesByCoord = HashMap<Pair<Int, Int>, RoomItem>()
        for (item in room.itemManager.items.values) {
            if (item.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE) {
                tilesByCoord[item.position.x to item.position.y] = item
            }
        }

        val filledAreas = listOfNotNull(
            floodFill(x, y - 1, tilesByCoord, gameTeam),
            floodFill(x, y + 1, tilesByCoord, gameTeam),
            floodFill(x - 1, y, tilesByCoord, gameTeam),
            floodFill(x + 1, y, tilesByCoord, gameTeam)
        )

        val largestArea = filledAreas.maxByOrNull { it.size }

        var totalLockedCount = 1 // Conta o tile que foi pisado

        if (!largestArea.isNullOrEmpty()) {
            val lockedState = ((gameTeam.color * 3) + 2).toString()
            largestArea.forEach { coord ->
                val tileItem = tilesByCoord[coord] ?: return@forEach
                val state = tileItem.extraData.toIntOrNull() ?: 0
                if (state % 3 != 2) {
                    tileItem.extraData = lockedState
                    tileItem.update(updateDb = false, updateClient = true)
                    totalLockedCount++
                }
            }
        }

        if (totalLockedCount > 1) {
            addScore(gameTeam, totalLockedCount - 1) // Score do flood fill apenas
        }

        HabboGame.instance?.achievementManager?.progress(
            roomUser.habboSession,
            "ACH_BattleBallTilesLocked",
            totalLockedCount,
            accumulate = true
        )
    }

    private fun floodFill(
        startX: Int,
        startY: Int,
        tilesByCoord: Map<Pair<Int, Int>, RoomItem>,
        gameTeam: GameTeam
    ): Set<Pair<Int, Int>>? {
        val visited = HashSet<Pair<Int, Int>>()
        val queue = ArrayDeque<Pair<Int, Int>>()
        queue.addLast(startX to startY)

        while (queue.isNotEmpty()) {
            val coord = queue.removeFirst()
            if (coord in visited) continue

            val currentTile = tilesByCoord[coord] ?: return null
            val state = currentTile.extraData.toIntOrNull() ?: 0

            if (state % 3 == 2) {
                // Borda do mesmo time fecha a área; tile locked de time inimigo abre/invalida
                if (state / 3 == gameTeam.color) continue else return null
            }

            visited.add(coord)

            val (cx, cy) = coord
            queue.addLast(cx to (cy - 1))
            queue.addLast(cx to (cy + 1))
            queue.addLast((cx - 1) to cy)
            queue.addLast((cx + 1) to cy)
        }

        return visited
    }

    override fun addScore(gameTeam: GameTeam, points: Int) {
        val totalScore = teamScores.merge(gameTeam, points, Int::plus) ?: points
        updateScoreboards(gameTeam)

        room.itemManager.wiredHandler.triggerWired(
            WiredTriggerScoreAchieved::class, null,
            GameTriggerData(gameTeam, totalScore)
        )
    }

    private fun updateScoreboards(gameTeam: GameTeam) {
        val score = teamScores[gameTeam] ?: 0
        val scoreboardType = when (gameTeam) {
            GameTeam.RED -> InteractionType.BATTLE_BANZAI_SCOREBOARD_RED
            GameTeam.GREEN -> InteractionType.BATTLE_BANZAI_SCOREBOARD_GREEN
            GameTeam.BLUE -> InteractionType.BATTLE_BANZAI_SCOREBOARD_BLUE
            GameTeam.YELLOW -> InteractionType.BATTLE_BANZAI_SCOREBOARD_YELLOW
            else -> return
        }

        room.itemManager.items.values
            .filter { it.furnishing.interactionType == scoreboardType }
            .forEach {
                it.extraData = score.toString()
                it.update(updateDb = false, updateClient = true)
            }
    }

    fun handlePuckKick(kicker: RoomUser, puck: RoomItem, velocity: Int) {
        // Invalida qualquer passo agendado anterior deste puck
        val generation = puckGenerations.computeIfAbsent(puck.id) { AtomicLong(0) }.incrementAndGet()

        val userId = kicker.habboSession.userInformation.id
        val team = userTeams[userId]

        // Direção do chute é a direção que o usuário está olhando
        val direction = kicker.bodyRotation

        // Pinta o tile de onde o puck está saindo (se tiver jogo rodando e time)
        if (team != null && running) {
            val newExtraData = team.color.toString()

            if (puck.extraData != newExtraData) {
                puck.extraData = newExtraData
                puck.update(updateDb = false, updateClient = true)
            }

            val startTile = room.itemManager.items.values.find {
                it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE &&
                        it.position.x == puck.position.x && it.position.y == puck.position.y
            }
            startTile?.let { handleTileWalk(kicker, it) }
        }

        movingPucks.add(puck.id)
        puckLastMoveTime[puck.id] = System.currentTimeMillis()

        kickPuck(puck, kicker, direction, team, velocity, 0, generation)
    }

    private fun kickPuck(
        puck: RoomItem,
        kicker: RoomUser,
        direction: Int,
        gameTeam: GameTeam?,
        totalSteps: Int,
        currentStep: Int,
        generation: Long
    ) {
        if (puckGenerations[puck.id]?.get() != generation) return

        puckLastMoveTime[puck.id] = System.currentTimeMillis()

        if (currentStep >= totalSteps) {
            finishPuckMove(puck)
            return
        }

        var moveDirection = direction
        val oldPos = puck.position.copy()
        var (dx, dy) = Direction.fromCode(moveDirection).getOffset()
        var nextVector = Vector2(oldPos.x + dx, oldPos.y + dy)

        if (room.roomGamemap.isBlocked(nextVector, ignoreUsers = true)) {
            moveDirection = Direction.fromCode(direction).turnAround().code
            val inverseOffset = Direction.fromCode(moveDirection).getOffset()
            dx = inverseOffset.first
            dy = inverseOffset.second
            nextVector = Vector2(oldPos.x + dx, oldPos.y + dy)

            // Encurralado nos dois sentidos: encerra sem recursão infinita
            if (room.roomGamemap.isBlocked(nextVector, ignoreUsers = true)) {
                finishPuckMove(puck)
                return
            }
        }

        val nextStep = currentStep + 1
        val delayMs = if (totalSteps == 1) 500L else 100L + (nextStep * 100L)
        val delayTicks = (delayMs / 50L).toInt().coerceAtLeast(1)

        if (room.itemManager.setFloorItem(puck, nextVector, puck.rotation, null)) {
            val batchSlide = ObjectSlide(
                source = oldPos,
                target = puck.position,
                items = listOf(SlideItem(puck.id, oldPos.z, puck.position.z))
            )
            room.sendHabboResponse(Outgoing.ROOM_OBJECT_SLIDE, batchSlide)
            room.sendHabboResponse(OutgoingR63A.ROOM_OBJECT_SLIDE, batchSlide)
        }

        if (running && gameTeam != null) {
            val tile = room.itemManager.items.values.find {
                it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE &&
                        it.position.x == nextVector.x && it.position.y == nextVector.y
            }
            tile?.let { handleTileWalk(kicker, it) }
        }

        // Agenda o próximo passo no loop do próprio quarto (highFrequency = 50ms)
        room.addTask(
            BanzaiPuckStepTask(
                puck = puck,
                kicker = kicker,
                direction = moveDirection,
                gameTeam = gameTeam,
                totalSteps = totalSteps,
                nextStep = nextStep,
                generation = generation,
                remainingTicks = delayTicks
            )
        )
    }

    private fun finishPuckMove(puck: RoomItem) {
        puck.extraData = "0"
        puck.update(updateDb = true, updateClient = true)
        movingPucks.remove(puck.id)
    }

    private fun cancelAllPucks() {
        puckGenerations.values.forEach { it.incrementAndGet() }
        movingPucks.clear()
    }

    internal inner class BanzaiPuckStepTask(
        internal val puck: RoomItem,
        internal val kicker: RoomUser,
        internal val direction: Int,
        internal val gameTeam: GameTeam?,
        internal val totalSteps: Int,
        internal val nextStep: Int,
        internal val generation: Long,
        internal var remainingTicks: Int
    ) : IRoomTask {
        override val highFrequency: Boolean = true

        override val survivesHandoff: Boolean get() = true

        override fun executeTask(room: Room) {
            if (puckGenerations[puck.id]?.get() != generation) return
            if (--remainingTicks > 0) {
                room.addTask(this)
                return
            }
            kickPuck(puck, kicker, direction, gameTeam, totalSteps, nextStep, generation)
        }
    }

    private fun resetTiles() {
        // Reseta todos os tiles para "1" (estado inicial do jogo)
        room.itemManager.items.values
            .filter { it.furnishing.interactionType == InteractionType.BATTLE_BANZAI_TILE }
            .forEach {
                it.extraData = "1"
                it.update(updateDb = false, updateClient = true)
            }
    }

    private fun resetScores() {
        teamScores.clear()
        TEAM_EFFECTS.keys.forEach { updateScoreboards(it) }
    }
}
