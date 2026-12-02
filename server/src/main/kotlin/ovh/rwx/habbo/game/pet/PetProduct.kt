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

/**
 * Mobi que se usa num mascote (widget "usar produto" do client, pacote `PET_USE_PRODUCT`). O tipo e o efeito vêm do
 * furnidata (`specialtype` + `customparams`), os mesmos dados que o client usa para montar o widget:
 * - 13 shampoo (`horse_dye_*`): "15 Beige" = tipo do mascote e cor do corpo pelo nome ([PetAssets.COLOR_TAGS]);
 * - 14 penteado (`horse_hairstyle_*`): "15 2,3 101,101 1,1" = camadas (2 rabo, 3 crina) e peças;
 * - 15 tintura (`horse_hairdye_*`): "15 2,3 50,50" = camadas e paletas;
 * - 16 sela (`horse_saddle*`): "15 4 9 0 77" = camada, peça, paleta e efeito de avatar ao montar.
 */
sealed interface PetProduct {
    val petType: Int

    data class Shampoo(override val petType: Int, val colorName: String) : PetProduct
    data class CustomPart(override val petType: Int, val layers: List<Int>, val parts: List<Int>) : PetProduct
    data class CustomPartShampoo(override val petType: Int, val layers: List<Int>, val palettes: List<Int>) : PetProduct
    data class Saddle(override val petType: Int, val layer: Int, val part: Int, val palette: Int, val effect: Int) :
        PetProduct

    companion object {
        const val SHAMPOO = 13
        const val CUSTOM_PART = 14
        const val CUSTOM_PART_SHAMPOO = 15
        const val SADDLE = 16

        fun isPetProduct(specialType: Int) = specialType in SHAMPOO..SADDLE

        fun parse(specialType: Int, customParams: String): PetProduct? {
            val args = customParams.trim().split(Regex("\\s+"))
            val petType = args.getOrNull(0)?.toIntOrNull() ?: return null
            fun ints(index: Int) = args.getOrNull(index)?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()

            return when (specialType) {
                SHAMPOO -> args.getOrNull(1)?.let { Shampoo(petType, it) }
                CUSTOM_PART -> CustomPart(petType, ints(1), ints(2)).takeIf { it.layers.isNotEmpty() }
                CUSTOM_PART_SHAMPOO -> CustomPartShampoo(petType, ints(1), ints(2)).takeIf { it.layers.isNotEmpty() }
                SADDLE -> {
                    val values = args.drop(1).mapNotNull { it.toIntOrNull() }
                    if (values.size < 3) null
                    else Saddle(petType, values[0], values[1], values[2], values.getOrElse(3) { RIDING_EFFECT })
                }

                else -> null
            }
        }

        /** Efeito de avatar "Riding" (effectmap), o da sela comum. */
        const val RIDING_EFFECT = 77
    }
}
