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

package ovh.rwx.habbo.communication.outgoing.room.pet

import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.Response
import ovh.rwx.habbo.communication.ResponseR63A
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.game.pet.PetData

/**
 * PetLevelNotificationEvent (notificação "notifications.text.petlevel" do dono): `petId`, `petName`, `level` e a
 * figura do mascote, que segue a mesma evolução da figura do inventário (habbo-timeline: string de look até
 * 2011-02-15, depois type/breed/color e, de 2011-09-14 em diante, PetFigureData).
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetLevelNotificationResponse {
    @Response(Outgoing.PET_LEVEL_NOTIFICATION)
    @ResponseR63A(OutgoingR63A.PET_LEVEL_NOTIFICATION)
    fun response(habboResponse: HabboResponse, petData: PetData) {
        habboResponse.apply {
            writeInt(petData.id)
            writeUTF(petData.name)
            writeInt(petData.level)
            with(petData) { writePetFigureData() }
        }
    }
}
