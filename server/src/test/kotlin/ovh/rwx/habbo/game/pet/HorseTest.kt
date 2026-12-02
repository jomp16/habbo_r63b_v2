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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HorseTest {
    @Test
    fun productsComeFromTheFurnidataCustomParams() {
        // customparams reais do furnidata do hotel
        assertEquals(PetProduct.Saddle(15, 4, 9, 0, 77), PetProduct.parse(16, "15 4 9 0 77")) // horse_saddle1
        assertEquals(PetProduct.Saddle(15, 4, 10, 0, 103), PetProduct.parse(16, "15 4 10 0 103")) // horse_saddle2
        assertEquals(PetProduct.Shampoo(15, "Beige"), PetProduct.parse(13, "15 Beige")) // horse_dye_01
        assertEquals(PetProduct.CustomPartShampoo(15, listOf(2, 3), listOf(50, 50)), PetProduct.parse(15, "15 2,3 50,50"))
        assertEquals(PetProduct.CustomPart(15, listOf(2, 3), listOf(101, 101)), PetProduct.parse(14, "15 2,3 101,101 1,1"))
        assertEquals(PetProduct.CustomPart(15, listOf(2, 3), listOf(-1, -1)), PetProduct.parse(14, "15 2,3 -1,-1 1,1"))
        assertNull(PetProduct.parse(1, "15 Beige"))
        assertNull(PetProduct.parse(16, ""))
    }

    @Test
    fun shampooKeepsTheBreedAndPicksThePaletteOfTheColor() {
        // pet_breeds do cavalo (raça, paleta, colortag do horse.swf)
        val breeds = listOf(
            PetBreed(15, 1, 2, true, false, 15), PetBreed(15, 2, 3, true, false, 15),
            PetBreed(15, 1, 6, true, true, 13), PetBreed(15, 2, 7, true, true, 13),
            PetBreed(15, 1, 86, false, false, 9), PetBreed(15, 2, 87, false, false, 9),
        )
        assertEquals(15, PetAssets.colorTag("Beige"))
        assertEquals(13, PetAssets.colorTag("Brown"))
        assertEquals(6, PetManager.paletteForColor(breeds, currentPalette = 2, colorName = "Brown"))
        assertEquals(7, PetManager.paletteForColor(breeds, currentPalette = 3, colorName = "Brown"))
        assertEquals(87, PetManager.paletteForColor(breeds, currentPalette = 7, colorName = "Blue"))
        assertNull(PetManager.paletteForColor(breeds, currentPalette = 2, colorName = "Null"))
        assertNull(PetManager.paletteForColor(breeds, currentPalette = 2, colorName = "Gold"))
    }

    @Test
    fun theFigureHasManeTailAndSaddle() {
        val horse = HorseExtraData(hairStyle = 101, hairColor = 50)
        assertEquals(listOf(Triple(2, 101, 50), Triple(3, 101, 50)), horse.customParts())

        horse.hasSaddle = true
        horse.saddlePart = 10
        assertEquals(Triple(4, 10, 0), horse.customParts().last())

        val pet = PetData(
            id = 1, userId = 2, roomId = 0, name = "Pé de Pano", race = 2, type = 15, color = "FFFFFF",
            happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0, createdAt = 0,
            x = 0, y = 0, z = 0.0, rot = 0,
            extraDataJson = """{"hairStyle":101,"hairColor":50,"hasSaddle":true}"""
        )
        assertEquals("15 2 FFFFFF 3 2 101 50 3 101 50 4 9 0", pet.figureString)
        // JSON antigo, sem os campos novos da sela: defaults da sela comum
        assertEquals(77, pet.horseData!!.saddleEffect)
    }

    @Test
    fun vocalsComeFromTheHotelTexts() {
        val vocals = PetVocals.fromTexts(
            mapOf(
                "pet.vocals.15.EATING.0" to "Isto é delicioso!",
                "pet.vocals.15.DISOBEY.0" to "Não estou muito afim.",
                "pet.vocals.15.NOT_A_CATEGORY.0" to "x",
                "pet.command.1" to "senta",
            )
        )
        assertEquals("Isto é delicioso!", vocals.random(15, PetVocals.Category.EATING))
        assertNull(vocals.random(0, PetVocals.Category.EATING))
        assertEquals(2, vocals.size)
    }
}
