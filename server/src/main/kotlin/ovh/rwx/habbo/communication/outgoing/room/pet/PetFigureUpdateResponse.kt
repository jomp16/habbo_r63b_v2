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
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.game.pet.PetData

data class PetFigureUpdateData(val roomIndex: Int, val petData: PetData)

/**
 * PetFigureUpdateEvent (sela, cor, crina e montaria do mascote): `roomIndex, petId, PetFigureData, hasSaddle` e, desde
 * 2011-12-13, `isRiding` (parser do AS3 de cada release: 2011-10 lê só um Boolean). Só existe pós-shuffle (cavalo é
 * de 2011-10): sem R63A.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetFigureUpdateResponse {
    @Response(Outgoing.PET_FIGURE_UPDATE)
    fun response(habboResponse: HabboResponse, data: PetFigureUpdateData) {
        val petData = data.petData
        habboResponse.apply {
            writeInt(data.roomIndex)
            writeInt(petData.id)
            with(petData) { writePetFigureData() }
            writeBoolean(petData.horseData?.hasSaddle ?: false)
            if (isVersionAtLeast(2011, 12, 13)) writeBoolean(petData.ridden)
        }
    }
}
