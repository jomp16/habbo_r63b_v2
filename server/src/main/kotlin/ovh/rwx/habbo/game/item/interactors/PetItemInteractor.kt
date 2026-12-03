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

package ovh.rwx.habbo.game.item.interactors

import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.ItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser

/**
 * Comida, água, brinquedo e ninho de mascote. Quem usa é o mascote (o [ovh.rwx.habbo.game.pet.PetAI] anda até o
 * mobi e este interactor avisa a chegada); o usuário só enche o pote de água vazio (clique duplo, com direitos).
 * O estado guarda o consumo: porções comidas na comida, nível baixado na água.
 */
@Suppress("unused")
class PetItemInteractor : ItemInteractor() {
    /**
     * [InteractionType.PET_PRODUCT] (sela, shampoo, tintura, penteado: `specialtype` 13-16 no furnidata) não faz nada
     * aqui: o clique abre o widget "usar produto" no client, que manda `PET_USE_PRODUCT`.
     */
    override val interactionType = listOf(
        InteractionType.PET_FOOD,
        InteractionType.PET_DRINK,
        InteractionType.PET_TOY,
        InteractionType.PET_NEST,
        InteractionType.PET_PRODUCT
    )

    override fun onPlace(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem) {
        super.onPlace(room, roomEntity, roomItem)

        // brinquedo largado no meio da brincadeira volta ao estado parado
        if (roomItem.furnishing.interactionType == InteractionType.PET_TOY) roomItem.extraData = "0"
    }

    override fun onTrigger(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem, hasRights: Boolean, request: Int) {
        super.onTrigger(room, roomEntity, roomItem, hasRights, request)

        when (roomEntity) {
            is RoomPet -> roomEntity.ai.onReachedItem(roomItem)
            is RoomUser -> if (hasRights && roomItem.furnishing.interactionType == InteractionType.PET_DRINK) refill(roomItem)
            else -> {}
        }
    }

    /** Enche o pote: o estado é o nível da água (0 = vazio, `interactionModesCount - 1` = cheio; ver PetAI.drink). */
    private fun refill(roomItem: RoomItem) {
        val levels = roomItem.furnishing.interactionModesCount
        if (levels <= 1) return
        val full = (levels - 1).toString()
        if (roomItem.extraData == full) return
        roomItem.extraData = full
        roomItem.update(updateDb = true, updateClient = true)
    }
}
