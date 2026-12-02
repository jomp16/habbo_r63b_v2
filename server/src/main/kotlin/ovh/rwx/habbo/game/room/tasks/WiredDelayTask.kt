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

import ovh.rwx.habbo.game.item.wired.WiredDelayEvent
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.slide.flushWiredMovements

class WiredDelayTask(internal val wiredDelayEvent: WiredDelayEvent) : IRoomTask {
    override val survivesHandoff: Boolean get() = true

    override fun executeTask(room: Room) {
        if (wiredDelayEvent.counter.incrementAndGet() >= wiredDelayEvent.delay) {
            room.itemManager.wiredHandler.lightWired(wiredDelayEvent.wiredEffect)
            wiredDelayEvent.wiredEffect.onEffect(wiredDelayEvent.wiredContext)

            if (wiredDelayEvent.wiredContext.batchedMovements.isNotEmpty()) {
                room.flushWiredMovements(wiredDelayEvent.wiredContext.batchedMovements)
                wiredDelayEvent.wiredContext.batchedMovements.clear()
            }

            return
        }

        room.addTask(this)
    }
}