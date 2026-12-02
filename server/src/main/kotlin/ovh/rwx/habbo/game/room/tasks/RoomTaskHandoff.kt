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

package ovh.rwx.habbo.game.room.tasks

import org.slf4j.LoggerFactory
import ovh.rwx.habbo.game.item.wired.WiredContext
import ovh.rwx.habbo.game.item.wired.WiredDelayEvent
import ovh.rwx.habbo.game.item.wired.effect.WiredEffect
import ovh.rwx.habbo.game.item.wired.trigger.WiredTrigger
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.games.GameTeam
import ovh.rwx.habbo.game.room.games.RoomGameType
import ovh.rwx.habbo.game.room.games.banzai.BattleBanzaiGame
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.handoff.HandoffCodec
import ovh.rwx.habbo.handoff.TaskSnapshot
import ovh.rwx.habbo.handoff.TypedValue
import java.util.IdentityHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Serializa as tarefas de sala que atravessam ticks ([IRoomTask.survivesHandoff]). Referências a entidades e mobis
 * viajam como virtualId/itemId; um [WiredContext] compartilhado por vários efeitos com delay continua compartilhado.
 */
object RoomTaskHandoff {
    private val log = LoggerFactory.getLogger(RoomTaskHandoff::class.java)

    private const val WIRED_DELAY = "wired_delay"
    private const val BANZAI_TELEPORT = "banzai_teleport"
    private const val BANZAI_FLICKER = "banzai_flicker"
    private const val BANZAI_PUCK = "banzai_puck"

    data class ContextHandoff(
        val id: Int,
        val triggerItemId: Int,
        val triggererVirtualId: Int? = null,
        val sourceItemId: Int? = null,
        val targetFurnis: List<Int> = emptyList(),
        val targetUsers: List<Int> = emptyList(),
        val signalFurnis: List<Int> = emptyList(),
        val signalUsers: List<Int> = emptyList(),
        val variables: Map<String, TypedValue> = emptyMap(),
        val placeholders: Map<String, String> = emptyMap(),
        val cancelled: Boolean = false,
        val executionDepth: Int = 0,
    )

    data class WiredDelayHandoff(
        val effectItemId: Int,
        val roomEntityVirtualId: Int? = null,
        val delay: Int,
        val counter: Int,
        /** Só na primeira tarefa que usa o contexto; as demais trazem apenas [contextId]. */
        val context: ContextHandoff? = null,
        val contextId: Int,
    )

    data class BanzaiTeleportHandoff(val virtualId: Int, val sourceItemId: Int, val targetItemId: Int, val counter: Int)

    data class BanzaiFlickerHandoff(
        val tileIds: List<Int>,
        val teamColor: Int,
        val on: Boolean,
        val count: Int,
        val cancelled: Boolean,
    )

    data class BanzaiPuckHandoff(
        val puckId: Int,
        val kickerVirtualId: Int,
        val direction: Int,
        val gameTeam: String? = null,
        val totalSteps: Int,
        val nextStep: Int,
        val generation: Long,
        val remainingTicks: Int,
    )

    fun capture(tasks: List<IRoomTask>): List<TaskSnapshot> {
        val contextIds = IdentityHashMap<WiredContext, Int>()

        return tasks.mapNotNull { task ->
            when (task) {
                is WiredDelayTask -> {
                    val event = task.wiredDelayEvent
                    val known = contextIds[event.wiredContext]
                    val contextId = known ?: contextIds.size.also { contextIds[event.wiredContext] = it }
                    TaskSnapshot(
                        WIRED_DELAY,
                        HandoffCodec.encode(
                            WiredDelayHandoff(
                                effectItemId = event.wiredEffect.roomItem.id,
                                roomEntityVirtualId = event.roomEntity?.virtualID,
                                delay = event.delay,
                                counter = event.counter.get(),
                                context = if (known == null) captureContext(contextId, event.wiredContext) else null,
                                contextId = contextId,
                            )
                        )
                    )
                }

                is BanzaiTeleportTask -> TaskSnapshot(
                    BANZAI_TELEPORT,
                    HandoffCodec.encode(
                        BanzaiTeleportHandoff(
                            task.roomUser.virtualID,
                            task.sourceItem.id,
                            task.targetItem.id,
                            task.counter.get()
                        )
                    )
                )

                is BattleBanzaiTilesFlickerTask -> TaskSnapshot(
                    BANZAI_FLICKER,
                    HandoffCodec.encode(
                        BanzaiFlickerHandoff(task.tiles.map { it.id }, task.teamColor, task.on, task.count, task.cancelled)
                    )
                )

                is BattleBanzaiGame.BanzaiPuckStepTask -> TaskSnapshot(
                    BANZAI_PUCK,
                    HandoffCodec.encode(
                        BanzaiPuckHandoff(
                            puckId = task.puck.id,
                            kickerVirtualId = task.kicker.virtualID,
                            direction = task.direction,
                            gameTeam = task.gameTeam?.name,
                            totalSteps = task.totalSteps,
                            nextStep = task.nextStep,
                            generation = task.generation,
                            remainingTicks = task.remainingTicks,
                        )
                    )
                )

                else -> {
                    log.warn("Handoff: task {} survives handoff but has no codec, dropping it", task.javaClass.name)
                    null
                }
            }
        }
    }

    /** Recria as tarefas na ordem original; uma referência que sumiu (mobi recolhido, usuário fora) descarta a tarefa. */
    fun restore(room: Room, snapshots: List<TaskSnapshot>): List<IRoomTask> {
        val contexts = HashMap<Int, WiredContext>()

        return snapshots.mapNotNull { snapshot ->
            runCatching {
                when (snapshot.type) {
                    WIRED_DELAY -> restoreWiredDelay(room, HandoffCodec.decode(snapshot.data), contexts)
                    BANZAI_TELEPORT -> {
                        val data = HandoffCodec.decode<BanzaiTeleportHandoff>(snapshot.data)
                        val user = room.userManager.entities[data.virtualId] as? RoomUser ?: return@runCatching null
                        val source = room.itemManager.items[data.sourceItemId] ?: return@runCatching null
                        val target = room.itemManager.items[data.targetItemId] ?: return@runCatching null
                        BanzaiTeleportTask(user, source, target).apply { counter.set(data.counter) }
                    }

                    BANZAI_FLICKER -> {
                        val data = HandoffCodec.decode<BanzaiFlickerHandoff>(snapshot.data)
                        val tiles = data.tileIds.mapNotNull { room.itemManager.items[it] }
                        BattleBanzaiTilesFlickerTask(tiles, data.teamColor).apply {
                            on = data.on
                            count = data.count
                            cancelled = data.cancelled
                            (room.gameManager.getGame(RoomGameType.BATTLE_BANZAI) as? BattleBanzaiGame)
                                ?.adoptFlickerTask(this)
                        }
                    }

                    BANZAI_PUCK -> {
                        val data = HandoffCodec.decode<BanzaiPuckHandoff>(snapshot.data)
                        val game = room.gameManager.registerGame(RoomGameType.BATTLE_BANZAI) as? BattleBanzaiGame
                            ?: return@runCatching null
                        val puck = room.itemManager.items[data.puckId] ?: return@runCatching null
                        val kicker = room.userManager.entities[data.kickerVirtualId] as? RoomUser
                            ?: return@runCatching null
                        game.restorePuckStep(
                            puck,
                            kicker,
                            data.direction,
                            data.gameTeam?.let { runCatching { GameTeam.valueOf(it) }.getOrNull() },
                            data.totalSteps,
                            data.nextStep,
                            data.generation,
                            data.remainingTicks
                        )
                    }

                    else -> {
                        log.warn("Handoff: unknown task type {} in room {}", snapshot.type, room.roomData.id)
                        null
                    }
                }
            }.onFailure {
                log.warn("Handoff: failed to restore task {} in room {}", snapshot.type, room.roomData.id, it)
            }.getOrNull()
        }
    }

    private fun captureContext(id: Int, context: WiredContext) = ContextHandoff(
        id = id,
        triggerItemId = context.trigger.roomItem.id,
        triggererVirtualId = context.triggererUser?.virtualID,
        sourceItemId = context.sourceItem?.id,
        targetFurnis = context.targetFurnis.map { it.id },
        targetUsers = context.targetUsers.map { it.virtualID },
        signalFurnis = context.signalFurnis.map { it.id },
        signalUsers = context.signalUsers.map { it.virtualID },
        variables = context.variables.mapValues { HandoffCodec.typed(it.value) },
        placeholders = context.placeholders.toMap(),
        cancelled = context.cancelled,
        executionDepth = context.executionDepth,
    )

    private fun restoreWiredDelay(room: Room, data: WiredDelayHandoff, contexts: MutableMap<Int, WiredContext>): IRoomTask? {
        val effect = room.itemManager.wiredHandler.findWiredItem(data.effectItemId) as? WiredEffect ?: return null
        val context = contexts[data.contextId] ?: data.context?.let { restoreContext(room, it) }?.also {
            contexts[data.contextId] = it
        } ?: return null
        val entities = room.userManager.entities
        val event = WiredDelayEvent(
            wiredEffect = effect,
            roomEntity = data.roomEntityVirtualId?.let { entities[it] },
            delay = data.delay,
            wiredContext = context,
            counter = AtomicInteger(data.counter),
        )
        return WiredDelayTask(event)
    }

    private fun restoreContext(room: Room, data: ContextHandoff): WiredContext? {
        val trigger = room.itemManager.wiredHandler.findWiredItem(data.triggerItemId) as? WiredTrigger<*> ?: return null
        val items = room.itemManager.items
        val entities = room.userManager.entities
        return WiredContext(
            targetFurnis = data.targetFurnis.mapNotNull { items[it] }.toMutableList(),
            targetUsers = data.targetUsers.mapNotNull { entities[it] }.toMutableList(),
            signalFurnis = data.signalFurnis.mapNotNull { items[it] }.toMutableList(),
            signalUsers = data.signalUsers.mapNotNull { entities[it] }.toMutableList(),
            triggererUser = data.triggererVirtualId?.let { entities[it] },
            sourceItem = data.sourceItemId?.let { items[it] },
            trigger = trigger,
            variables = data.variables.mapValues { HandoffCodec.untyped(it.value) }.toMutableMap(),
            placeholders = data.placeholders.toMutableMap(),
            cancelled = data.cancelled,
            executionDepth = data.executionDepth,
        )
    }
}
