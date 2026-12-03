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

package ovh.rwx.habbo.game.pet

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.database.item.ItemDao
import ovh.rwx.habbo.database.item.ItemPurchaseData
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.room.user.RoomUserEffect

/**
 * Produtos de mascote ([PetProduct]) e sela. O produto é de uso único: sai da sala e do banco. A sela vai para o cavalo
 * e volta como mobi ao inventário do dono ao ser tirada (ou trocada por outra).
 */
object PetCustomization {
    /** Produto do mobi pelo furnidata, ou `null` se o mobi não é produto de mascote. */
    fun productOf(item: RoomItem): PetProduct? {
        val xml = HabboServer.habboGame.itemManager.furniXMLInfos[item.itemName] ?: return null
        if (!PetProduct.isPetProduct(xml.specialType)) return null
        return PetProduct.parse(xml.specialType, xml.customParams)
    }

    /**
     * Aplica [item] em [pet] (pacote `PET_USE_PRODUCT`): só o dono do mascote, e o mobi precisa ser dele ou o usuário
     * ter direitos no quarto. Devolve `true` se aplicou.
     */
    fun apply(user: RoomUser, pet: RoomPet, item: RoomItem): Boolean {
        val session = user.habboSession
        val data = pet.petData
        if (data.userId != session.userInformation.id) return false
        if (item.userId != session.userInformation.id && !pet.room.userManager.hasRights(session)) return false

        val product = productOf(item) ?: return false
        if (product.petType != data.type) return false
        if (data.isMonsterPlant) return MonsterPlantCare.useProduct(user, pet, item, product)
        val horse = data.horseData ?: return false

        when (product) {
            is PetProduct.Shampoo -> data.race =
                HabboServer.habboGame.petManager.paletteForColor(data.type, data.race, product.colorName) ?: return false

            is PetProduct.CustomPart -> horse.hairStyle = product.parts.firstOrNull() ?: return false
            is PetProduct.CustomPartShampoo -> horse.hairColor = product.palettes.firstOrNull() ?: return false
            is PetProduct.Saddle -> {
                if (horse.hasSaddle) giveSaddleBack(pet)
                horse.hasSaddle = true
                horse.saddlePart = product.part
                horse.saddlePalette = product.palette
                horse.saddleEffect = product.effect
                horse.saddleFurni = item.itemName
                pet.rider?.let { it.effect = RoomUserEffect(product.effect, 0) }
                // deitado com sela, a sela flutua (RoomPet.saddled): levanta
                if (pet.statusMap.keys.any { it.startsWith("lay") }) pet.setPosture(null)
            }
            is PetProduct.PlantRevival, is PetProduct.PlantRebreed, is PetProduct.PlantFertilizer -> return false
        }

        if (pet.room.itemManager.removeItem(null, item)) ItemDao.deleteItems(listOf(item.id))
        pet.save()
        HorseRiding.broadcastFigure(pet)
        session.sendResponse(Outgoing.PET_INFO, OutgoingR63A.PET_INFO, data, session.userInformation.id)
        return true
    }

    /** Tira a sela (pacote `PET_REMOVE_SADDLE`, só o dono): desce quem estiver montado e devolve o mobi. */
    fun removeSaddle(user: RoomUser, pet: RoomPet): Boolean {
        val horse = pet.petData.horseData ?: return false
        if (pet.petData.userId != user.habboSession.userInformation.id || !horse.hasSaddle) return false

        pet.rider?.let { HorseRiding.dismount(it) }
        giveSaddleBack(pet)
        horse.hasSaddle = false
        pet.save()
        HorseRiding.broadcastFigure(pet)
        return true
    }

    /** "Outros podem montar" (pacote `PET_TOGGLE_RIDING`, só o dono); tirando a permissão, desce quem não é o dono. */
    fun toggleRiding(user: RoomUser, pet: RoomPet): Boolean {
        val horse = pet.petData.horseData ?: return false
        if (pet.petData.userId != user.habboSession.userInformation.id) return false

        horse.anyoneCanRide = !horse.anyoneCanRide
        pet.rider?.takeIf { !horse.anyoneCanRide && it.habboSession.userInformation.id != pet.petData.userId }
            ?.let { HorseRiding.dismount(it) }
        pet.save()
        user.habboSession.sendResponse(Outgoing.PET_INFO, OutgoingR63A.PET_INFO, pet.petData, user.habboSession.userInformation.id)
        return true
    }

    /** A sela do cavalo vira mobi de novo no inventário do dono (no banco sempre; na sessão se estiver online). */
    private fun giveSaddleBack(pet: RoomPet) {
        val horse = pet.petData.horseData ?: return
        val furnishing = HabboServer.habboGame.itemManager.furnishings[horse.saddleFurni] ?: return
        val items = ItemDao.addItems(pet.petData.userId, listOf(ItemPurchaseData(furnishing, "0", limited = false, buildersClub = false)))
        HabboServer.habboSessionManager.getHabboSessionById(pet.petData.userId)?.habboInventory?.addItems(items)
    }
}
