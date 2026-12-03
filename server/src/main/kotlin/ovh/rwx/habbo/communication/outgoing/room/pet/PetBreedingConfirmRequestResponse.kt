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
import ovh.rwx.habbo.game.pet.BreedingCategory
import ovh.rwx.habbo.game.pet.PetData

data class BreedingRequestData(
    val nestId: Int,
    val pet1: PetData,
    val pet2: PetData,
    val categories: List<BreedingCategory>,
    val babyType: Int
)

/**
 * ConfirmBreedingRequest: abre a janela "Cruzando mascotes" para o dono da caixa. Parser do AS3 (WIN63 e 2013):
 * `nestId`, dois `ConfirmPetBreedingPetData` (`webId, name, level, figure, owner`), as categorias de raridade
 * (`chance, LOOP breedId`) na ordem épico → comum e o tipo do filhote. Os dois pais precisam estar na sala (o client
 * os procura pelo `webId`); cada `breedId` é desenhado como a figura `"<tipo do filhote> <breedId>"`.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetBreedingConfirmRequestResponse {
    @Response(Outgoing.PET_BREEDING_CONFIRM_REQUEST)
    fun response(habboResponse: HabboResponse, data: BreedingRequestData) {
        habboResponse.apply {
            writeInt(data.nestId)
            listOf(data.pet1, data.pet2).forEach { pet ->
                writeInt(pet.id)
                writeUTF(pet.name)
                writeInt(pet.level)
                writeUTF(pet.figureString)
                writeUTF(pet.ownerName)
            }
            writeInt(data.categories.size)
            data.categories.forEach { category ->
                writeInt(category.chance)
                writeInt(category.breeds.size)
                category.breeds.forEach { writeInt(it) }
            }
            writeInt(data.babyType)
        }
    }
}
