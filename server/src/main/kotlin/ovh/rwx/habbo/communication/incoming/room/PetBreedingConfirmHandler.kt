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
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.room.pet.BreedingResultData
import ovh.rwx.habbo.game.item.interactors.BreedingNestItemInteractor
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.user.HabboSession

/**
 * ConfirmPetBreedingComposer (`nestId, nome do filhote, pet1, pet2`): "Vamos cruzar" na janela da caixa de criação
 * ([BreedingNestItemInteractor.confirm]), na thread da sala. O sucesso responde lá mesmo, antes do NestBreedingSuccess.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetBreedingConfirmHandler {
    @Handler(Incoming.PET_BREEDING_CONFIRM)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val nestId = habboRequest.readInt()
        val name = habboRequest.readUTF().trim()
        val pet1 = habboRequest.readInt()
        val pet2 = habboRequest.readInt()

        habboSession.currentRoom?.addTask(object : IRoomTask {
            override fun executeTask(room: Room) {
                val user = habboSession.roomUser?.takeIf { it.room === room } ?: return
                val nest = room.itemManager.items[nestId]
                val interactor = nest?.let { BreedingNestItemInteractor.of(it) }
                val result = if (nest == null || interactor == null) BreedingNestItemInteractor.RESULT_NO_NEST
                else interactor.confirm(room, user, nest, name, pet1, pet2)
                if (BreedingNestItemInteractor.isClientError(result)) {
                    habboSession.sendHabboResponse(Outgoing.PET_BREEDING_CONFIRM_RESULT, BreedingResultData(nestId, result))
                }
            }
        })
    }
}
