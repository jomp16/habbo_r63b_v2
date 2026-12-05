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

import kotlin.math.abs
import kotlin.random.Random

/**
 * Regras puras da planta monstro (pet type 16; plano em `docs/PLAN_MONSTER_PLANTS.md`). Sem estado nem rede: o tempo
 * entra como `now` (epoch em segundos) e o acaso como [Random], para os testes.
 *
 * - Cresce em [GROW_SECONDS] (~48 h) pelos estágios 1..[ADULT_LEVEL] (posturas `grw1`..`grw6` e `std` adulta); o adubo
 *   pula o crescimento.
 * - O bem-estar dura [SEED_WELLBEING_SECONDS] crescendo e [ADULT_WELLBEING_SECONDS] adulta; tratar enche de novo, e
 *   zerado a planta morre (`rip`).
 * - Raridade 0..11 = raridade da forma (0..6) + da cor (0..5), as faixas do guia ("Squarg 0–5", "Cyaneus 5–11").
 */
object MonsterPlants {
    const val TYPE = 16
    const val ADULT_LEVEL = 7
    const val MAX_RARITY = 11

    const val GROW_SECONDS = 48L * 3600
    const val SEED_WELLBEING_SECONDS = 36L * 3600
    const val ADULT_WELLBEING_SECONDS = 72L * 3600

    /** Adubo: 4 s por estágio (2 s seta `spd` + 2 s coração `sml` ao subir de estágio; adulta ao fim da 6ª seta). */
    const val FERTILIZE_HALF_STEP_SECONDS = 2L
    const val FERTILIZE_STEP_SECONDS = FERTILIZE_HALF_STEP_SECONDS * 2
    const val FERTILIZE_SECONDS = (ADULT_LEVEL - 1) * FERTILIZE_STEP_SECONDS - FERTILIZE_HALF_STEP_SECONDS

    /** `mnstr_seed_rare`: "Planta-monstro de nível mínimo 5". */
    const val RARE_SEED_MIN_RARITY = 5

    /** Chance de mutação no cruzamento (a semente sai um nível acima do melhor pai). */
    const val MUTATION_PERCENT = 10

    /** Falha: base + por nível de diferença entre os pais (guia: "1 com 8" falha muito mais), com teto. */
    const val FAIL_BASE_PERCENT = 5
    const val FAIL_PER_LEVEL_PERCENT = 6
    const val FAIL_MAX_PERCENT = 60

    /**
     * Formas: peça da camada body (1..12, conferidas nas imagens do `monsterplant.swf` e na ficha do habbonews 2023-08,
     * que lista as 12 em ordem alfabética) e raridade.
     */
    enum class Shape(val part: Int, val rarity: Int, val displayName: String) {
        BLUNGON(1, 0, "Blungon"),
        SQUARG(5, 0, "Squarg"),
        WAILZOR(2, 1, "Wailzor"),
        STUMPY(3, 1, "Stumpy"),
        SUNSPIKE(4, 2, "Sunspike"),
        WEGGYTUM(9, 2, "Weggytum"),
        SHROOMER(6, 3, "Shroomer"),
        ZUCHINU(7, 3, "Zuchinu"),
        WYSTIQUE(10, 4, "Wystique"),
        HAIRBULLIS(11, 4, "Hairbullis"),
        ABYSSWIRL(8, 5, "Abysswirl"),
        SNOZZLE(12, 6, "Snozzle");

        companion object {
            fun ofPart(part: Int): Shape? = entries.firstOrNull { it.part == part }
        }
    }

    /** Cores: paleta 0..10 (`mnstr_pal1..11`) e raridade (mesma fonte das formas). */
    enum class Color(val palette: Int, val rarity: Int, val displayName: String) {
        FULVUS(9, 0, "Fulvus"),
        AENUEUS(0, 0, "Aenueus"),
        GRISEUS(1, 1, "Griseus"),
        VIRIDULUS(3, 1, "Viridulus"),
        PHOENICUS(5, 2, "Phoenicus"),
        INCARNATUS(2, 2, "Incarnatus"),
        AMETHYST(8, 3, "Amethyst"),
        CINEREUS(10, 3, "Cinereus"),
        ATAMASC(7, 4, "Atamasc"),
        AZUREUS(6, 4, "Azureus"),
        CYANEUS(4, 5, "Cyaneus");

        companion object {
            fun ofPalette(palette: Int): Color? = entries.firstOrNull { it.palette == palette }
        }
    }

    /** Peso de sorteio por nível de raridade (semente comum): o comum sai muito mais. */
    private val SHAPE_WEIGHTS = intArrayOf(32, 24, 16, 12, 8, 5, 3)
    private val COLOR_WEIGHTS = intArrayOf(32, 24, 18, 12, 9, 5)

    private const val FACE_PARTS = 12
    private const val PALETTES = 11

    // region Geração

    /** Planta nova de uma semente: raridade exata (semente de cruzamento) ou sorteada com [minRarity]. */
    fun create(now: Long, random: Random, rarity: Int? = null, minRarity: Int = 0): MonsterPlantExtraData {
        val (shape, color) = if (rarity != null) pickExact(rarity.coerceIn(0, MAX_RARITY), random)
        else pickRandom(minRarity.coerceIn(0, MAX_RARITY), random)
        return MonsterPlantExtraData(
            breedable = true,
            rarity = shape.rarity + color.rarity,
            mpType = shape.part,
            mpColor = color.palette,
            mpMouth = random.nextInt(1, FACE_PARTS + 1),
            mpMouthColor = random.nextInt(PALETTES),
            mpNose = random.nextInt(1, FACE_PARTS + 1),
            mpNoseColor = random.nextInt(PALETTES),
            mpEyes = random.nextInt(1, FACE_PARTS + 1),
            mpEyesColor = random.nextInt(PALETTES),
            plantedAt = now,
            lastTreatedAt = now,
        )
    }

    private fun pickExact(rarity: Int, random: Random): Pair<Shape, Color> {
        val combos = Shape.entries.flatMap { s -> Color.entries.filter { s.rarity + it.rarity == rarity }.map { s to it } }
        return combos[random.nextInt(combos.size)]
    }

    private fun pickRandom(minRarity: Int, random: Random): Pair<Shape, Color> {
        val combos = Shape.entries.flatMap { s ->
            Color.entries.filter { s.rarity + it.rarity >= minRarity }.map { s to it }
        }
        val weights = combos.map { (s, c) -> SHAPE_WEIGHTS[s.rarity] * COLOR_WEIGHTS[c.rarity] }
        var roll = random.nextInt(weights.sum())
        combos.forEachIndexed { i, combo ->
            roll -= weights[i]
            if (roll < 0) return combo
        }
        return combos.last()
    }

    /** Nome do oficial: cor e depois forma ("Cyaneus Snozzle"). */
    fun nameOf(plant: MonsterPlantExtraData): String =
        "${Color.ofPalette(plant.mpColor)?.displayName ?: "?"} ${Shape.ofPart(plant.mpType)?.displayName ?: "?"}"

    /** Partes da figura (camada, peça, paleta): body, mouth, nose, eye do `monsterplant.swf` (o vaso fica o padrão). */
    fun customParts(plant: MonsterPlantExtraData): List<Triple<Int, Int, Int>> = listOf(
        Triple(1, plant.mpType, plant.mpColor),
        Triple(2, plant.mpMouth, plant.mpMouthColor),
        Triple(3, plant.mpNose, plant.mpNoseColor),
        Triple(4, plant.mpEyes, plant.mpEyesColor),
    )

    // endregion

    // region Tempo

    private fun grownAt(plant: MonsterPlantExtraData): Long {
        val natural = plant.plantedAt + GROW_SECONDS
        return if (plant.fertilizedAt > 0) minOf(natural, plant.fertilizedAt + FERTILIZE_SECONDS) else natural
    }

    fun isGrown(plant: MonsterPlantExtraData, now: Long): Boolean = now >= grownAt(plant)

    /** Ainda subindo de estágio sob efeito do adubo (dispara o gesto `spd`). */
    fun isFertilizing(plant: MonsterPlantExtraData, now: Long): Boolean =
        !plant.isDead && plant.fertilizedAt > 0 && !isGrown(plant, now)

    /** Gesto do ciclo de adubo (`spd` nos 2 s iniciais de cada fase, `sml` nos 2 s após crescer); null fora do adubo. */
    fun fertilizeGesture(plant: MonsterPlantExtraData, now: Long): String? {
        if (!isFertilizing(plant, now)) return null
        val elapsed = (now - plant.fertilizedAt).coerceAtLeast(0)
        return if (elapsed % FERTILIZE_STEP_SECONDS < FERTILIZE_HALF_STEP_SECONDS) "spd" else "sml"
    }

    /** Estágio 1..[ADULT_LEVEL]: seis fases iguais de crescimento, adulta ao fim. */
    fun level(plant: MonsterPlantExtraData, now: Long): Int {
        if (isGrown(plant, now)) return ADULT_LEVEL
        if (plant.fertilizedAt > 0) {
            val elapsed = (now - plant.fertilizedAt).coerceAtLeast(0)
            return (1 + (elapsed + FERTILIZE_HALF_STEP_SECONDS) / FERTILIZE_STEP_SECONDS).toInt()
                .coerceIn(1, ADULT_LEVEL - 1)
        }
        val elapsed = (now - plant.plantedAt).coerceAtLeast(0)
        return (1 + elapsed * (ADULT_LEVEL - 1) / GROW_SECONDS).toInt().coerceIn(1, ADULT_LEVEL - 1)
    }

    fun remainingGrowingSeconds(plant: MonsterPlantExtraData, now: Long): Int =
        (grownAt(plant) - now).coerceIn(0, GROW_SECONDS).toInt()

    /** O bem-estar máximo de agora: o da semente até crescer, o da adulta depois. */
    fun maxWellBeingSeconds(plant: MonsterPlantExtraData, now: Long): Int =
        (if (isGrown(plant, now)) ADULT_WELLBEING_SECONDS else SEED_WELLBEING_SECONDS).toInt()

    /**
     * Segundos de bem-estar que faltam. O prazo é o do estágio em que estava ao ser tratada: crescendo vale o da semente
     * até virar adulta, e a partir daí o da adulta, contado do último trato.
     */
    fun remainingWellBeingSeconds(plant: MonsterPlantExtraData, now: Long): Int {
        if (plant.isDead) return 0
        // crescendo, a barra segue o prazo da semente (36 h do último trato): o prazo da adulta (72 h), que já vale
        // para a morte se ela chega a crescer, deixaria o visor preso em 36/36 e o "Tratar" desativado
        val deadline = if (isGrown(plant, now)) deathTime(plant) else minOf(deathTime(plant), plant.lastTreatedAt + SEED_WELLBEING_SECONDS)
        return (deadline - now).coerceIn(0, maxWellBeingSeconds(plant, now).toLong()).toInt()
    }

    /** Quando o bem-estar zera (epoch s) se ninguém tratar. */
    fun deathTime(plant: MonsterPlantExtraData): Long {
        val grown = grownAt(plant)
        val seedDeadline = plant.lastTreatedAt + SEED_WELLBEING_SECONDS
        // tratada ainda semente e o prazo acaba antes de crescer: morre no prazo da semente; se chega a crescer, vale
        // o prazo da adulta contado do último trato
        if (plant.lastTreatedAt < grown && seedDeadline <= grown) return seedDeadline
        return plant.lastTreatedAt + ADULT_WELLBEING_SECONDS
    }

    /** Morreu agora? (viva e o prazo passou). Não altera nada: quem aplica é [die]. */
    fun shouldDie(plant: MonsterPlantExtraData, now: Long): Boolean = !plant.isDead && now >= deathTime(plant)

    fun die(plant: MonsterPlantExtraData) {
        plant.isDead = true
        plant.deathTimestamp = deathTime(plant)
    }

    /** Postura da sala: `rip` morta, `grwN` crescendo, nenhuma (`std`) adulta. */
    fun posture(plant: MonsterPlantExtraData, now: Long): String? = when {
        plant.isDead -> "rip"
        isGrown(plant, now) -> null
        else -> "grw${level(plant, now)}"
    }

    /** O botão "Tratar" só aparece abaixo de 98% (client); o servidor aceita qualquer trato que não esteja cheio. */
    fun canTreat(plant: MonsterPlantExtraData, now: Long): Boolean =
        !plant.isDead && remainingWellBeingSeconds(plant, now) < maxWellBeingSeconds(plant, now)

    fun treat(plant: MonsterPlantExtraData, now: Long) {
        plant.lastTreatedAt = now
    }

    /** Revitalizador: volta à vida com o bem-estar cheio; não devolve o cruzamento (guia). */
    fun revive(plant: MonsterPlantExtraData, now: Long) {
        plant.isDead = false
        plant.deathTimestamp = 0
        plant.lastTreatedAt = now
    }

    /** Adubo: acelera o crescimento a 1 estágio a cada [FERTILIZE_STEP_SECONDS] (só viva, crescendo e sem adubo ativo). */
    fun fertilize(plant: MonsterPlantExtraData, now: Long): Boolean {
        if (plant.isDead || plant.fertilizedAt > 0 || isGrown(plant, now)) return false
        val currentLevel = level(plant, now)
        plant.fertilizedAt = now - (currentLevel - 1) * FERTILIZE_STEP_SECONDS
        plant.lastTreatedAt = maxOf(plant.lastTreatedAt, now)
        return true
    }

    /** Poção de recruzamento: só para as raridades da poção ("níveis 1 a 5", "6 a 8", "9 e 10"; 0 e 11 nas pontas). */
    fun rebreedRange(itemName: String): IntRange? = when (itemName) {
        "mnstr_rebreed" -> 0..5
        "mnstr_rebreed_2" -> 6..8
        "mnstr_rebreed_3" -> 9..MAX_RARITY
        else -> null
    }

    // endregion

    // region Cruzamento

    /** Adulta, viva e ainda pode cruzar. */
    fun canBreed(plant: MonsterPlantExtraData, now: Long): Boolean =
        !plant.isDead && plant.breedable && isGrown(plant, now)

    data class Seed(val ownerId: Int, val rarity: Int, val mutation: Boolean)

    /** Resultado: as sementes de quem ganhou ([seeds]) e quem ficou sem ([unlucky]). */
    data class BreedOutcome(val seeds: List<Seed>, val unlucky: List<Int>)

    fun failPercent(rarityA: Int, rarityB: Int): Int =
        (FAIL_BASE_PERCENT + FAIL_PER_LEVEL_PERCENT * abs(rarityA - rarityB)).coerceAtMost(FAIL_MAX_PERCENT)

    /**
     * Cruza duas plantas: cada dono ganha uma semente (o mesmo dono, uma só). Pode falhar (mais quando as raridades são
     * distantes): de donos diferentes, só um ganha; do mesmo dono, nenhuma. A semente sai entre as raridades dos pais
     * e, com [MUTATION_PERCENT], um nível acima do melhor.
     */
    fun breed(
        ownerA: Int, rarityA: Int, ownerB: Int, rarityB: Int, random: Random
    ): BreedOutcome {
        val owners = if (ownerA == ownerB) listOf(ownerA) else listOf(ownerA, ownerB)
        val failed = random.nextInt(100) < failPercent(rarityA, rarityB)
        val winners = when {
            !failed -> owners
            owners.size == 1 -> emptyList()
            else -> listOf(owners[random.nextInt(owners.size)])
        }
        val low = minOf(rarityA, rarityB)
        val high = maxOf(rarityA, rarityB)
        val seeds = winners.map { owner ->
            val mutation = random.nextInt(100) < MUTATION_PERCENT && high < MAX_RARITY
            Seed(owner, if (mutation) high + 1 else random.nextInt(low, high + 1), mutation)
        }
        return BreedOutcome(seeds, owners - winners.toSet())
    }

    // endregion

    // region Coleção

    /** Formas e cores diferentes das plantas VIVAS do dono no quarto (ACH_MonsterPlantShape/ColorCollector). */
    fun distinctShapes(plants: List<MonsterPlantExtraData>): Int = plants.filter { !it.isDead }.map { it.mpType }.toSet().size

    fun distinctColors(plants: List<MonsterPlantExtraData>): Int = plants.filter { !it.isDead }.map { it.mpColor }.toSet().size

    // endregion
}
