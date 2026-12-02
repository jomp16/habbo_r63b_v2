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

package ovh.rwx.habbo.game.room

interface IRoomTask {
    fun executeTask(room: Room)

    // Por padrão é false (500ms). Mude para true em tarefas de movimento/rollers.
    val highFrequency: Boolean
        get() = false

    /**
     * Handoff: true para tarefas que atravessam ticks (se reagendam). Essas viajam no snapshot via
     * [ovh.rwx.habbo.game.room.tasks.RoomTaskHandoff]; as demais são executadas na hora, antes do snapshot.
     */
    val survivesHandoff: Boolean
        get() = false
}