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

data class BreedingResultData(val nestId: Int, val result: Int)

/**
 * ConfirmBreedingResult (`breedingNestStuffId, result`), resposta ao "Vamos cruzar". `result` no `AvatarInfoWidget`:
 * 0 fecha a janela, 1 "caixa de criação não encontrada", 2 "os pais fugiram da caixa", 3 "nome inválido" (a janela
 * fica aberta para corrigir).
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetBreedingConfirmResultResponse {
    @Response(Outgoing.PET_BREEDING_CONFIRM_RESULT)
    fun response(habboResponse: HabboResponse, data: BreedingResultData) {
        habboResponse.apply {
            writeInt(data.nestId)
            writeInt(data.result)
        }
    }
}
