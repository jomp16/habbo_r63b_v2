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
 * Estados do PetBreedingEvent (`AvatarInfoWidget`, "RWPPBE_PET_BREEDING_"): o client acha as plantas pelo id do pet
 * ([PetBreedingData.ownPetId] é a planta de quem RECEBE).
 */
enum class PlantBreedingState(val code: Int) {
    /** Abre a janela do pedido (com "Reproduzir"): não usado, o próprio client abre ao clicar. */
    REQUEST(0),

    /** Cancelado: fecha a janela/espera e mostra "Cruzamento cancelado". */
    CANCELLED(1),

    /** Aceito: fecha a janela/espera (o resultado vem no [PetBreedingResultResponse]). */
    ACCEPTED(2),

    /** Convite ao dono da outra planta: janela com "Aceitar". */
    INVITE(3),
}

data class PetBreedingData(val state: PlantBreedingState, val ownPetId: Int, val otherPetId: Int)

/** PetBreedingEvent (`state, ownPetId, otherPetId`), o convite de cruzamento das plantas monstro. */
@Suppress("unused", "UNUSED_PARAMETER")
class PetBreedingResponse {
    @Response(Outgoing.PET_BREEDING)
    fun response(habboResponse: HabboResponse, data: PetBreedingData) {
        habboResponse.apply {
            writeInt(data.state.code)
            writeInt(data.ownPetId)
            writeInt(data.otherPetId)
        }
    }
}
