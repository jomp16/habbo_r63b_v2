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
 * Raça vendável/conhecida de um tipo (`pet_breeds`). [paletteId] é a paleta do asset (a "raça" que o client envia na
 * compra); [breedId] é a raça do asset (no cavalo, o padrão 1-4; nos outros, igual à paleta); [colorTag] é o grupo de
 * cor da paleta no asset (índice em [PetAssets.COLOR_TAGS], usado pelo shampoo; 0 = sem grupo).
 */
data class PetBreed(
    val petType: Int,
    val breedId: Int,
    val paletteId: Int,
    val sellable: Boolean,
    val rare: Boolean,
    val colorTag: Int = 0
)
