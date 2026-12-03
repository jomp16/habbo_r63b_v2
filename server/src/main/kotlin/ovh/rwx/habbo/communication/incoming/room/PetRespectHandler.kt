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
import ovh.rwx.habbo.communication.HandlerR63A
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.game.pet.MonsterPlantCare
import ovh.rwx.habbo.game.pet.PetAchievements
import ovh.rwx.habbo.game.room.tasks.PetRoomTask
import ovh.rwx.habbo.game.user.HabboSession

@Suppress("unused", "UNUSED_PARAMETER")
class PetRespectHandler {
    @Handler(Incoming.PET_RESPECT)
    @HandlerR63A(IncomingR63A.PET_RESPECT)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val room = habboSession.currentRoom ?: return
        val petId = habboRequest.readInt()

        // "Tratar" a planta monstro usa este pacote e não gasta respeito (o client nem desconta o petRespectLeft)
        if (room.userManager.getPet(petId)?.petData?.isMonsterPlant == true) {
            PetRoomTask.queue(habboSession, petId) { user, pet -> MonsterPlantCare.treat(user, pet) }
            return
        }
        if (habboSession.userStats.dailyPetRespectPoints <= 0) return

        val roomPet = room.userManager.getPet(petId) ?: return

        habboSession.userStats.dailyPetRespectPoints--
        roomPet.petData.respect++
        roomPet.ai.onScratched()

        PetAchievements.onPetRespected(habboSession, roomPet.petData)
        room.sendResponse(Outgoing.PET_RESPECT_NOTIFICATION, OutgoingR63A.PET_RESPECT_NOTIFICATION, roomPet.petData)

        // o carinho também treina: XP (estrela) e, se subir de nível, o aviso ao dono
        roomPet.addExperience(RESPECT_EXPERIENCE)
    }

    private companion object {
        const val RESPECT_EXPERIENCE = 10
    }
}
