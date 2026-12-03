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

import kotlin.math.roundToInt
import kotlin.random.Random

/** Uma cor possível do filhote (`pet_breeding_races`): [breedId] é a paleta do asset do filhote. */
data class PetBreedingRace(val petType: Int, val breedId: Int, val rarityLevel: Int)

/** Chance (%) de uma raridade com os pais no nível 1 e no 20 (`pet_breeding_rarities`). */
data class PetBreedingRarity(val rarityLevel: Int, val chanceLevel1: Int, val chanceLevel20: Int)

/** Uma categoria da janela de confirmação: chance e as cores dela. */
data class BreedingCategory(val rarityLevel: Int, val chance: Int, val breeds: List<Int>)

/** O sorteio: a cor do filhote e a categoria (índice na lista do client: 0 épico ... 3 comum). */
data class BreedingOutcome(val breedId: Int, val rarityLevel: Int, val rarityCategory: Int)

/**
 * Regras do cruzamento nas caixas de criação (`docs/PLAN_PET_BREEDING.md`): cada caixa cruza uma espécie adulta e
 * dá o filhote dela; a raridade é sorteada pela média do nível dos pais e a cor é uniforme dentro da raridade.
 *
 * O client (WIN63 `ConfirmPetBreedingView`) desenha as categorias na ordem recebida com os textos
 * `breedpets.confirmation.widget.raritycategory.1..4` = ÉPICO, RARO, INCOMUM, COMUM, e o `NestBreedingSuccess` usa o
 * índice 0-based dessa mesma lista (`breedpets.nestbreeding.success.raritycategory.0` = ÉPICO).
 */
class PetBreeding(races: List<PetBreedingRace>, private val rarities: List<PetBreedingRarity>) {
    private val racesByType: Map<Int, List<PetBreedingRace>> = races.groupBy { it.petType }

    val size: Int get() = racesByType.values.sumOf { it.size }

    /** Categorias do filhote [babyType] para os níveis dos pais, do épico ao comum, só as que têm cor. */
    fun categories(babyType: Int, level1: Int, level2: Int): List<BreedingCategory> {
        val typeRaces = racesByType[babyType].orEmpty()
        val levels = rarities.map { it.rarityLevel }.filter { level -> typeRaces.any { it.rarityLevel == level } }
        val chances = chances((level1 + level2) / 2.0, levels)
        return levels.sortedDescending().map { level ->
            BreedingCategory(level, chances.getValue(level), typeRaces.filter { it.rarityLevel == level }.map { it.breedId }.sorted())
        }
    }

    /** Sorteia a raridade pelas chances e a cor dentro dela; `null` se o filhote não tem cores. */
    fun roll(babyType: Int, level1: Int, level2: Int, random: Random = Random): BreedingOutcome? {
        val categories = categories(babyType, level1, level2)
        if (categories.isEmpty()) return null
        val total = categories.sumOf { it.chance }
        var roll = random.nextInt(total.coerceAtLeast(1))
        val index = categories.indexOfFirst { category ->
            roll -= category.chance
            roll < 0
        }.takeIf { it >= 0 } ?: categories.lastIndex
        val category = categories[index]
        val breedId = category.breeds[random.nextInt(category.breeds.size)]
        return BreedingOutcome(breedId, category.rarityLevel, index)
    }

    /** Chance de cada raridade de [levels] no nível médio [level], somando exatamente 100 (o resto vai à mais comum). */
    private fun chances(level: Double, levels: List<Int>): Map<Int, Int> {
        if (levels.isEmpty()) return emptyMap()
        val t = ((level.coerceIn(1.0, PetLevel.MAX_LEVEL.toDouble()) - 1) / (PetLevel.MAX_LEVEL - 1))
        val raw = rarities.filter { it.rarityLevel in levels }
            .associate { it.rarityLevel to (it.chanceLevel1 + (it.chanceLevel20 - it.chanceLevel1) * t) }
        val sum = raw.values.sum().takeIf { it > 0 } ?: 1.0
        val scaled = raw.mapValues { (it.value * 100 / sum).roundToInt() }.toMutableMap()
        val common = levels.min()
        scaled[common] = scaled.getValue(common) + (100 - scaled.values.sum())
        return scaled
    }

    companion object {
        /** Espécie da caixa pelo nome do mobi (`pet_breeding_<espécie>`) → tipo adulto. */
        private val NEST_SPECIES = mapOf("bear" to 4, "terrier" to 3, "cat" to 1, "dog" to 0, "pig" to 5)

        /** Tipo adulto → filhote (bearbaby, terrierbaby, kittenbaby, puppybaby, pigletbaby). */
        val BABY_OF: Map<Int, Int> = mapOf(4 to 24, 3 to 25, 1 to 28, 0 to 29, 5 to 30)

        /** Cor dos filhotes no `users_pets.color` (o asset só usa a paleta). */
        const val BABY_COLOR = "FFFFFF"

        fun nestSpecies(itemName: String): Int? = NEST_SPECIES[itemName.removePrefix("pet_breeding_")]

        fun canBreed(petType: Int): Boolean = petType in BABY_OF

        /**
         * "Cruzar gasta muita energia; usar o mesmo mascote de novo e de novo exige alimentá-lo muito" (FAQ dos
         * filhotes): cada pai precisa disto ao receber o comando e perde isto quando o filhote nasce. A comida devolve
         * 15% da energia máxima por porção. O número é nosso (o FAQ não dá).
         */
        const val ENERGY_PERCENT = 50

        fun energyCost(parent: PetData): Int = parent.maxEnergy * ENERGY_PERCENT / 100
    }
}
