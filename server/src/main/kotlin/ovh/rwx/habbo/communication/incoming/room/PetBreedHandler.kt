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

package ovh.rwx.habbo.communication.incoming.room

import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.game.pet.MonsterPlantCare
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.user.HabboSession

/**
 * BreedPetsMessageComposer (`state, petId1, petId2`), o cruzamento das plantas monstro (2012-07+). `state` 0 = pedir
 * (minha planta, a outra), 1 = cancelar, 2 = aceitar o convite (sempre a planta de quem manda primeiro).
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetBreedHandler {
    @Handler(Incoming.PET_BREED)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val state = habboRequest.readInt()
        val petId1 = habboRequest.readInt()
        val petId2 = habboRequest.readInt()
        val room = habboSession.currentRoom ?: return
        room.addTask(object : IRoomTask {
            override fun executeTask(room: Room) {
                val user = habboSession.roomUser?.takeIf { it.room === room } ?: return
                when (state) {
                    STATE_REQUEST -> MonsterPlantCare.requestBreed(user, petId1, petId2)
                    STATE_CANCEL -> MonsterPlantCare.answerBreed(user, accept = false, petId1, petId2)
                    STATE_ACCEPT -> MonsterPlantCare.answerBreed(user, accept = true, petId1, petId2)
                }
            }
        })
    }

    private companion object {
        const val STATE_REQUEST = 0
        const val STATE_CANCEL = 1
        const val STATE_ACCEPT = 2
    }
}
