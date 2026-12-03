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
import ovh.rwx.habbo.communication.outgoing.room.pet.PetCommandsData

class PetCommandTest {
    private fun pet(experience: Int, type: Int = 0) = PetData(
        id = 1, userId = 2, roomId = 0, name = "Rex", race = 0, type = type, color = "FFFFFF",
        happiness = 100, experience = experience, energy = 100, hunger = 0, thirst = 0, respect = 0,
        createdAt = 0, x = 0, y = 0, z = 0.0, rot = 0
    )

    @Test
    fun theTrainingButtonTextFromTheGamedataMatchesWithoutAccents() {
        val words = PetCommandWords(mapOf(5 to "finge de morto", 0 to "Livre", 22 to "girar", 40 to "girar"))

        assertEquals(PetCommand.PLAY_DEAD, words.find("finge de morto", 0))
        assertEquals(PetCommand.PLAY_DEAD, words.find("  FINGE   de MORTO ", 0))
        assertEquals(PetCommand.FREE, words.find("livre", 0))
        assertEquals(PetCommand.DOWN, words.find("deita", 0))
        assertEquals(PetCommand.SIT, words.find("sit", 0))
        assertNull(words.find("voa", 0))
        // "girar" é o 22 (e o 40, que nenhum tipo usa): só quem tem a pose entende
        assertEquals(PetCommand.SPIN, words.find("girar", 12))
        assertNull(words.find("girar", 0))
        // o cachorro não coaxa
        assertNull(words.find("coacha", 0))
        assertEquals(PetCommand.CROAK, words.find("coacha", 11))
    }

    @Test
    fun aLevelOnePetKnowsOneSimpleCommandAndLevelsFollowArcturus() {
        // 46 = "Cruzar" (caixa de criação): o cachorro tem caixa, e o client tira o botão se a flag do hotel desligar
        val newborn = PetCommandsData.of(pet(experience = 0))
        assertEquals((0..17).toList() + 46, newborn.allCommands)
        assertEquals(listOf(0, 1, 46), newborn.enabledCommands)

        val levelFive = pet(experience = 600) // limiares 100, 200, 400, 600: com 600 sai do 4 e entra no 5
        assertEquals(5, levelFive.level)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7, 13, 14, 46), PetCommandsData.of(levelFive).enabledCommands)

        assertEquals((0..17).toList() + 46, PetCommandsData.of(pet(experience = 1_000_000)).enabledCommands)
    }

    @Test
    fun commandsComeFromTheAssetPosturesAndMatchArcturusForTheDragon() {
        // pet_commands do Arcturus 3.0 para o tipo 12, a única lista por tipo do prior art
        val arcturusDragon = listOf(0, 35, 5, 3, 36, 37, 38, 2, 6, 7, 22, 8, 9, 41, 10, 11, 12, 13, 14, 15, 16, 42)
        assertEquals(arcturusDragon.sorted(), PetCommand.forType(12).map { it.id }.sorted())

        assertEquals(listOf(0, 2, 3, 6, 7, 8, 9, 13, 14, 15, 16, 44), PetCommand.forType(15).map { it.id })
        assertEquals(listOf(0, 1, 3, 5, 6, 7, 8, 9, 11, 13, 14, 15, 16, 33, 34), PetCommand.forType(10).map { it.id })
        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 13, 14, 15, 16, 21, 27, 28, 29, 30),
            PetCommand.forType(11).map { it.id }
        )
        assertEquals("spn", PetCommand.SPIN.postureFor(8))
        assertEquals("trn", PetCommand.SPIN.postureFor(12))
    }

    @Test
    fun sleepAndGesturesUseWhatTheAssetHas() {
        assertEquals("lay", PetAssets.sleepPosture(0))
        assertEquals("slp", PetAssets.sleepPosture(10))
        assertEquals("joy", PetAssets.gesture(0, "joy", "sml"))
        assertEquals("sml", PetAssets.gesture(15, "joy", "sml"))
        assertNull(PetAssets.gesture(13, "sml"))
    }

    @Test
    fun maxEnergyGrowsWithTheLevel() {
        assertEquals(100, pet(experience = 0).maxEnergy)
        assertEquals(180, pet(experience = 600).maxEnergy)
        assertEquals(PetLevel.MAX_LEVEL, pet(experience = 1_000_000).level)
    }
}
