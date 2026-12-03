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

/**
 * Uma semente do resultado. `stuffId` = id do mobi no inventário de [userId] (o botão "Colocar no quarto"), -1 = sem
 * semente (o client esconde a segunda; se nenhuma é de quem vê, mostra o "sorry").
 */
data class PlantSeedResult(
    val stuffId: Int,
    val classId: Int,
    val productCode: String,
    val userId: Int,
    val userName: String,
    val rarityLevel: Int,
    val hasMutation: Boolean,
) {
    companion object {
        val NONE = PlantSeedResult(-1, 0, "", 0, "", 0, false)
    }
}

data class PetBreedingResultData(val seed1: PlantSeedResult, val seed2: PlantSeedResult)

/** PetBreedingResultEvent: dois `{stuffId, classId, productCode, userId, userName, rarityLevel, hasMutation}`. */
@Suppress("unused", "UNUSED_PARAMETER")
class PetBreedingResultResponse {
    @Response(Outgoing.PET_BREEDING_RESULT)
    fun response(habboResponse: HabboResponse, data: PetBreedingResultData) {
        listOf(data.seed1, data.seed2).forEach { seed ->
            habboResponse.apply {
                writeInt(seed.stuffId)
                writeInt(seed.classId)
                writeUTF(seed.productCode)
                writeInt(seed.userId)
                writeUTF(seed.userName)
                writeInt(seed.rarityLevel)
                writeBoolean(seed.hasMutation)
            }
        }
    }
}
