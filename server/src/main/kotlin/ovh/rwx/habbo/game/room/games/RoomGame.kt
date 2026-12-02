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

package ovh.rwx.habbo.game.room.games

import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.handoff.RoomGameSnapshot
import com.fasterxml.jackson.databind.JsonNode

import java.util.concurrent.ConcurrentHashMap

abstract class RoomGame(val room: Room) {
    @Volatile
    var running: Boolean = false
        protected set

    @Volatile
    var paused: Boolean = false
        protected set

    var configuredTime = 30
        protected set

    val teamScores = ConcurrentHashMap<GameTeam, Int>()

    open fun load() {}

    open fun unload() {}

    /** Handoff: estado específico do jogo (times, gates, pucks...) além do que a base já leva. */
    protected open fun captureHandoffData(): JsonNode? = null

    /** Chamado com as entidades e os mobis já restaurados. */
    protected open fun restoreHandoffData(data: JsonNode) {}

    fun captureHandoff(type: String) = RoomGameSnapshot(
        type = type,
        running = running,
        paused = paused,
        configuredTime = configuredTime,
        teamScores = teamScores.mapKeys { it.key.name },
        data = captureHandoffData(),
    )

    fun restoreHandoff(snapshot: RoomGameSnapshot) {
        running = snapshot.running
        paused = snapshot.paused
        configuredTime = snapshot.configuredTime
        teamScores.clear()
        snapshot.teamScores.forEach { (team, score) ->
            runCatching { GameTeam.valueOf(team) }.getOrNull()?.let { teamScores[it] = score }
        }
        snapshot.data?.let { restoreHandoffData(it) }
    }

    abstract fun start()

    abstract fun pause()

    abstract fun resume()

    abstract fun stop()

    open fun onUserWalksOn(roomEntity: RoomEntity, roomItem: RoomItem) {}

    open fun onUserWalkOff(roomEntity: RoomEntity, roomItem: RoomItem) {}

    open fun handleInteraction(roomEntity: RoomEntity, roomItem: RoomItem, state: Int = 0) {}

    open fun tick() {}

    open fun onEntityLeaveRoom(roomEntity: RoomEntity) {}

    open fun addScore(gameTeam: GameTeam, points: Int) {}

    open fun getTeamColor(interactionType: InteractionType): GameTeam? = null

    open fun joinTeam(gameTeam: GameTeam, roomEntity: RoomEntity) {}

    open fun leaveTeam(gameTeam: GameTeam, roomEntity: RoomEntity) {}
}
