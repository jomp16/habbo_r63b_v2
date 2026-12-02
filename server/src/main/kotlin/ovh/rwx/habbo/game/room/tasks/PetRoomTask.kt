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

import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.user.HabboSession

/**
 * Ação de um usuário sobre um mascote da sala (montar, sela, produtos), executada na thread da sala: os handlers
 * recebem o pacote no Netty e só enfileiram. Some sem efeito se o usuário saiu da sala ou o mascote não está nela.
 */
class PetRoomTask(
    private val session: HabboSession,
    private val petId: Int,
    private val action: (RoomUser, RoomPet) -> Unit
) : IRoomTask {
    override fun executeTask(room: Room) {
        val user = session.roomUser?.takeIf { it.room === room } ?: return
        val pet = room.userManager.getPet(petId) ?: return
        action(user, pet)
    }

    companion object {
        fun queue(session: HabboSession, petId: Int, action: (RoomUser, RoomPet) -> Unit) {
            session.currentRoom?.addTask(PetRoomTask(session, petId, action))
        }
    }
}
