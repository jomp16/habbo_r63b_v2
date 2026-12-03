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

package ovh.rwx.habbo.game.item.logic

import ovh.rwx.habbo.game.item.Furnishing
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.LimitedItemData
import ovh.rwx.habbo.game.item.stuff.LegacyStuffData
import ovh.rwx.habbo.game.item.stuff.MapStuffData
import ovh.rwx.habbo.game.item.stuff.StuffData
import ovh.rwx.habbo.game.pet.MonsterPlantCare

/**
 * Semente de planta monstro. A do cruzamento guarda a raridade no `extra_data` (o número) e vai como `MapStuffData`
 * `{state, rarity}`: o inventário do client mostra "inventory.rarity" (`MapStuffData.rarityLevel`). A do catálogo não tem
 * raridade (sorteada ao plantar): estado legado "0".
 */
@Suppress("unused")
class MonsterPlantSeedFurnitureLogic : FurnitureLogic() {
    override val interactionTypes: List<InteractionType> = listOf(InteractionType.MONSTERPLANT_SEED)

    override fun parseStuffData(
        extraData: String,
        furnishing: Furnishing,
        limitedItemData: LimitedItemData?,
        magicRemove: Boolean
    ): StuffData {
        val rarity = MonsterPlantCare.seedRarity(extraData) ?: return LegacyStuffData("0")
        return MapStuffData(linkedMapOf("state" to "0", "rarity" to rarity.toString()))
    }
}
