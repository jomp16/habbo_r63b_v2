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
import org.junit.Test

class PetAchievementsTest {
    /** "Você pode upar até 19 níveis por mascote já que o nível 1 já vem desbloqueado." */
    @Test
    fun `niveis treinados nao contam o nivel 1`() {
        assertEquals(0, PetAchievements.trainedLevels(emptyList()))
        assertEquals(0, PetAchievements.trainedLevels(listOf(0, 99)))
        assertEquals(1, PetAchievements.trainedLevels(listOf(100)))
        assertEquals(19, PetAchievements.trainedLevels(listOf(Int.MAX_VALUE)))
        // 17 mascotes no 20 (o mínimo do guia para os 320 níveis do ACH_PetLevelUp10) + um no 2
        assertEquals(17 * 19 + 1, PetAchievements.trainedLevels(List(17) { Int.MAX_VALUE } + 100))
    }

    @Test
    fun `cada filhote tem o seu grupo de criador`() {
        assertEquals(
            mapOf(24 to "ACH_BearBreeder", 25 to "ACH_TerrierBreeder", 28 to "ACH_CatBreeder", 29 to "ACH_DogBreeder", 30 to "ACH_PigBreeder"),
            PetAchievements.BREEDER_GROUPS
        )
    }

    @Test
    fun `backfill de colecionadores pega o melhor quarto e ignora plantas mortas`() {
        val roomA = listOf(
            MonsterPlantExtraData(mpType = 1, mpColor = 0),
            MonsterPlantExtraData(mpType = 2, mpColor = 0),
            MonsterPlantExtraData(mpType = 3, mpColor = 1, isDead = true),
        )
        val roomB = listOf(
            MonsterPlantExtraData(mpType = 1, mpColor = 2),
            MonsterPlantExtraData(mpType = 1, mpColor = 3),
            MonsterPlantExtraData(mpType = 1, mpColor = 4),
        )
        assertEquals(0 to 0, PetAchievements.bestPlantCollection(emptyMap()))
        // roomA: 2 formas vivas, 1 cor viva; roomB: 1 forma viva, 3 cores vivas -> melhor por dimensão = (2, 3)
        assertEquals(2 to 3, PetAchievements.bestPlantCollection(mapOf(10 to roomA, 20 to roomB)))
    }
}
