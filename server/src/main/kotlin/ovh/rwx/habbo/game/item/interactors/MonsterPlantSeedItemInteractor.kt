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

package ovh.rwx.habbo.game.item.interactors

import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.ItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.pet.MonsterPlantCare
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomUser

/**
 * Semente de planta monstro (`mnstr_seed*`, furnidata `specialtype` 19). O clique duplo abre a confirmação "Plantar"
 * no client (`FurnitureMonsterplantSeedLogic`), que então manda o uso do mobi (`UseFurniture`, estado 0): a semente
 * some e vira a planta no mesmo lugar ([MonsterPlantCare.plantSeed]), na thread da sala.
 */
@Suppress("unused")
class MonsterPlantSeedItemInteractor : ItemInteractor() {
    override val interactionType = listOf(InteractionType.MONSTERPLANT_SEED)

    override fun onTrigger(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem, hasRights: Boolean, request: Int) {
        val user = roomEntity as? RoomUser ?: return
        room.addTask(object : IRoomTask {
            override fun executeTask(room: Room) {
                val seed = room.itemManager.items[roomItem.id] ?: return
                if (user.room !== room) return
                MonsterPlantCare.plantSeed(room, user, seed)
            }
        })
    }
}
