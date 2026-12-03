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
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Regras do cruzamento ([PetBreeding]) com os dados da V44 para o cachorrinho (29). */
class PetBreedingTest {
    companion object {
        /** Cachorrinho da V44: comum 1-6, incomum 7-11, raro 12-17, épico 18-20 (20 = dourado). */
        val PUPPY_RACES = (1..20).map { breed ->
            PetBreedingRace(29, breed, when (breed) {
                in 1..6 -> 1
                in 7..11 -> 2
                in 12..17 -> 3
                else -> 4
            })
        }

        val RARITIES = listOf(
            PetBreedingRarity(1, 60, 30), PetBreedingRarity(2, 25, 30),
            PetBreedingRarity(3, 12, 28), PetBreedingRarity(4, 3, 12)
        )

        fun breeding() = PetBreeding(PUPPY_RACES, RARITIES)
    }

    @Test
    fun `categorias vao do epico ao comum como a janela do client`() {
        val categories = breeding().categories(29, 1, 1)
        assertEquals(listOf(4, 3, 2, 1), categories.map { it.rarityLevel })
        assertEquals(listOf(18, 19, 20), categories[0].breeds)
        assertEquals((1..6).toList(), categories[3].breeds)
    }

    @Test
    fun `chance soma 100 em todo nivel e o nivel alto favorece o raro`() {
        for (level in 1..20) {
            assertEquals("nível $level", 100, breeding().categories(29, level, level).sumOf { it.chance })
        }
        val low = breeding().categories(29, 1, 1).associate { it.rarityLevel to it.chance }
        val high = breeding().categories(29, 20, 20).associate { it.rarityLevel to it.chance }
        assertEquals(mapOf(4 to 3, 3 to 12, 2 to 25, 1 to 60), low)
        assertEquals(mapOf(4 to 12, 3 to 28, 2 to 30, 1 to 30), high)
        assertTrue("média dos pais", breeding().categories(29, 1, 20)[0].chance in 4..11)
    }

    @Test
    fun `sorteio devolve uma cor da categoria sorteada e o indice da lista`() {
        val breeding = breeding()
        repeat(500) {
            val outcome = breeding.roll(29, 10, 12, Random(it))!!
            val category = breeding.categories(29, 10, 12)[outcome.rarityCategory]
            assertEquals(category.rarityLevel, outcome.rarityLevel)
            assertTrue(outcome.breedId in category.breeds)
        }
    }

    @Test
    fun `filhote sem cores nao sorteia`() {
        assertNull(breeding().roll(24, 1, 1))
        assertTrue(breeding().categories(24, 1, 1).isEmpty())
    }

    @Test
    fun `especie pela caixa e filhote pela especie`() {
        assertEquals(0, PetBreeding.nestSpecies("pet_breeding_dog"))
        assertEquals(4, PetBreeding.nestSpecies("pet_breeding_bear"))
        assertNull(PetBreeding.nestSpecies("pet_nest_basket"))
        assertEquals(mapOf(4 to 24, 3 to 25, 1 to 28, 0 to 29, 5 to 30), PetBreeding.BABY_OF)
        assertTrue(PetCommand.BREED.availableFor(0))
        assertTrue("cavalo não tem caixa", !PetCommand.BREED.availableFor(PetAssets.HORSE))
    }
}
