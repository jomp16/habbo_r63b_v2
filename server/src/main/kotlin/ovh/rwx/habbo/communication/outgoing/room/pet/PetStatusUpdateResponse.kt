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
import ovh.rwx.habbo.communication.outgoing.Outgoing

data class PetStatusData(
    val roomIndex: Int,
    val petId: Int,
    val canBreed: Boolean,
    val canHarvest: Boolean,
    val canRevive: Boolean,
    val hasBreedingPermission: Boolean,
)

/**
 * PetStatusUpdateEvent (`roomIndex, petId, canBreed, canHarvest, canRevive, hasBreedingPermission`), igual de 2012-07
 * ao AIR: o client atualiza os dados do mascote na sala (menu e lista do "Reproduzir") sem pedir o PetInfo.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetStatusUpdateResponse {
    @Response(Outgoing.PET_STATUS_UPDATE)
    fun response(habboResponse: HabboResponse, data: PetStatusData) {
        habboResponse.apply {
            writeInt(data.roomIndex)
            writeInt(data.petId)
            writeBoolean(data.canBreed)
            writeBoolean(data.canHarvest)
            writeBoolean(data.canRevive)
            writeBoolean(data.hasBreedingPermission)
        }
    }
}
