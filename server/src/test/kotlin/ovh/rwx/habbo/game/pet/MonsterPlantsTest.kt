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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ovh.rwx.habbo.game.pet.MonsterPlants.ADULT_WELLBEING_SECONDS
import ovh.rwx.habbo.game.pet.MonsterPlants.GROW_SECONDS
import ovh.rwx.habbo.game.pet.MonsterPlants.SEED_WELLBEING_SECONDS
import kotlin.random.Random

/** Regras puras da planta monstro ([MonsterPlants]). */
class MonsterPlantsTest {
    private val t0 = 1_000_000L
    private val hour = 3600L

    private fun plant(random: Random = Random(1), rarity: Int? = null) = MonsterPlants.create(t0, random, rarity)

    @Test
    fun `12 formas e 11 cores cobrem as pecas e paletas do swf`() {
        assertEquals((1..12).toSet(), MonsterPlants.Shape.entries.map { it.part }.toSet())
        assertEquals((0..10).toSet(), MonsterPlants.Color.entries.map { it.palette }.toSet())
        // faixas do guia: Squarg 0–5, Snozzle (secreta) 6–11, Fulvus 0–6, Cyaneus 5–11
        assertEquals(0, MonsterPlants.Shape.SQUARG.rarity)
        assertEquals(6, MonsterPlants.Shape.SNOZZLE.rarity)
        assertEquals(5, MonsterPlants.Color.CYANEUS.rarity)
        assertEquals(MonsterPlants.MAX_RARITY, MonsterPlants.Shape.SNOZZLE.rarity + MonsterPlants.Color.CYANEUS.rarity)
    }

    @Test
    fun `semente de cruzamento sai com a raridade exata e nome cor forma`() {
        for (rarity in 0..MonsterPlants.MAX_RARITY) {
            repeat(20) { seed ->
                val p = plant(Random(seed), rarity)
                assertEquals(rarity, p.rarity)
                val shape = MonsterPlants.Shape.ofPart(p.mpType)!!
                val color = MonsterPlants.Color.ofPalette(p.mpColor)!!
                assertEquals(rarity, shape.rarity + color.rarity)
                assertEquals("${color.displayName} ${shape.displayName}", MonsterPlants.nameOf(p))
                assertTrue(p.mpEyes in 1..12 && p.mpNose in 1..12 && p.mpMouth in 1..12)
                assertTrue(p.mpEyesColor in 0..10 && p.mpNoseColor in 0..10 && p.mpMouthColor in 0..10)
                assertTrue("nasce podendo cruzar", p.breedable)
            }
        }
    }

    @Test
    fun `semente comum favorece o comum e a rara respeita o minimo`() {
        val common = (0 until 2000).map { MonsterPlants.create(t0, Random(it)).rarity }
        assertTrue(common.count { it <= 3 } > common.count { it >= 8 } * 5)
        repeat(300) {
            assertTrue(MonsterPlants.create(t0, Random(it), minRarity = MonsterPlants.RARE_SEED_MIN_RARITY).rarity >= 5)
        }
    }

    @Test
    fun `figura tem body boca nariz e olhos`() {
        val p = plant()
        val parts = MonsterPlants.customParts(p)
        assertEquals(listOf(1, 2, 3, 4), parts.map { it.first })
        assertEquals(Triple(1, p.mpType, p.mpColor), parts[0])
    }

    @Test
    fun `cresce em seis estagios ate a adulta em 48 horas`() {
        val p = plant()
        assertEquals(1, MonsterPlants.level(p, t0))
        assertEquals("grw1", MonsterPlants.posture(p, t0))
        assertEquals(GROW_SECONDS.toInt(), MonsterPlants.remainingGrowingSeconds(p, t0))
        assertEquals(4, MonsterPlants.level(p, t0 + 24 * hour))
        assertEquals(6, MonsterPlants.level(p, t0 + GROW_SECONDS - 1))
        assertEquals(MonsterPlants.ADULT_LEVEL, MonsterPlants.level(p, t0 + GROW_SECONDS))
        assertNull("adulta: std", MonsterPlants.posture(p, t0 + GROW_SECONDS))
        assertEquals(0, MonsterPlants.remainingGrowingSeconds(p, t0 + GROW_SECONDS + hour))
    }

    @Test
    fun `semente sem trato morre em 36 horas`() {
        val p = plant()
        assertFalse(MonsterPlants.shouldDie(p, t0 + SEED_WELLBEING_SECONDS - 1))
        assertTrue(MonsterPlants.shouldDie(p, t0 + SEED_WELLBEING_SECONDS))
        MonsterPlants.die(p)
        assertTrue(p.isDead)
        assertEquals(t0 + SEED_WELLBEING_SECONDS, p.deathTimestamp)
        assertEquals("rip", MonsterPlants.posture(p, t0 + SEED_WELLBEING_SECONDS))
        assertEquals(0, MonsterPlants.remainingWellBeingSeconds(p, t0 + SEED_WELLBEING_SECONDS))
        assertFalse("morta não trata", MonsterPlants.canTreat(p, t0 + SEED_WELLBEING_SECONDS))
    }

    @Test
    fun `tratada a tempo cresce e a adulta aguenta 72 horas`() {
        val p = plant()
        MonsterPlants.treat(p, t0 + 30 * hour)
        assertFalse(MonsterPlants.shouldDie(p, t0 + GROW_SECONDS))
        assertEquals(t0 + 30 * hour + ADULT_WELLBEING_SECONDS, MonsterPlants.deathTime(p))
        assertEquals(ADULT_WELLBEING_SECONDS.toInt(), MonsterPlants.maxWellBeingSeconds(p, t0 + GROW_SECONDS))
        assertTrue(MonsterPlants.shouldDie(p, t0 + 30 * hour + ADULT_WELLBEING_SECONDS))
    }

    @Test
    fun `tratada no fim do crescimento a barra desce e o tratar volta`() {
        val p = plant()
        // tratada a 6 h de crescer: o prazo da morte já é o da adulta (72 h), mas a barra segue o da semente
        val treatedAt = t0 + GROW_SECONDS - 6 * hour
        MonsterPlants.treat(p, treatedAt)
        assertEquals(SEED_WELLBEING_SECONDS.toInt(), MonsterPlants.remainingWellBeingSeconds(p, treatedAt))
        assertEquals((SEED_WELLBEING_SECONDS - hour).toInt(), MonsterPlants.remainingWellBeingSeconds(p, treatedAt + hour))
        assertTrue(MonsterPlants.canTreat(p, treatedAt + hour))
        assertFalse("não morre ao fim das 36 h da semente", MonsterPlants.shouldDie(p, treatedAt + SEED_WELLBEING_SECONDS))
    }

    @Test
    fun `tratar so com o bem estar abaixo do cheio`() {
        val p = plant()
        assertFalse("recém plantada está cheia", MonsterPlants.canTreat(p, t0))
        assertTrue(MonsterPlants.canTreat(p, t0 + hour))
        assertEquals((SEED_WELLBEING_SECONDS - hour).toInt(), MonsterPlants.remainingWellBeingSeconds(p, t0 + hour))
    }

    @Test
    fun `adubo acelera o crescimento 1 estagio a cada 4 s so da planta viva crescendo`() {
        val p = plant()
        val tFert = t0 + hour
        assertTrue(MonsterPlants.fertilize(p, tFert))
        assertFalse("não gasta outro adubo enquanto já acelera", MonsterPlants.fertilize(p, tFert + 1))

        for (stage in 1..6) {
            val tSpd = tFert + (stage - 1) * MonsterPlants.FERTILIZE_STEP_SECONDS
            assertEquals(stage, MonsterPlants.level(p, tSpd))
            assertEquals("spd", MonsterPlants.fertilizeGesture(p, tSpd))
            if (stage < 6) {
                val tHeart = tSpd + MonsterPlants.FERTILIZE_HALF_STEP_SECONDS
                assertEquals(stage + 1, MonsterPlants.level(p, tHeart))
                assertEquals("sml", MonsterPlants.fertilizeGesture(p, tHeart))
            }
        }
        val tDone = tFert + MonsterPlants.FERTILIZE_SECONDS
        assertEquals(MonsterPlants.ADULT_LEVEL, MonsterPlants.level(p, tDone))
        assertFalse(MonsterPlants.isFertilizing(p, tDone))
        assertNull(MonsterPlants.fertilizeGesture(p, tDone))
        assertFalse("já adulta", MonsterPlants.fertilize(p, tDone + 1))

        val dead = plant().also { MonsterPlants.die(it) }
        assertFalse(MonsterPlants.fertilize(dead, t0))
    }

    @Test
    fun `revitalizador volta a vida cheia sem devolver o cruzamento`() {
        val p = plant().also { it.breedable = false; MonsterPlants.die(it) }
        MonsterPlants.revive(p, t0 + 100 * hour)
        assertFalse(p.isDead)
        assertEquals(0L, p.deathTimestamp)
        assertFalse(p.breedable)
        assertFalse(MonsterPlants.shouldDie(p, t0 + 100 * hour + hour))
    }

    @Test
    fun `cruza so adulta viva e que ainda pode`() {
        val p = plant()
        assertFalse("crescendo", MonsterPlants.canBreed(p, t0))
        assertTrue(MonsterPlants.canBreed(p, t0 + GROW_SECONDS))
        p.breedable = false
        assertFalse(MonsterPlants.canBreed(p, t0 + GROW_SECONDS))
    }

    @Test
    fun `pocao de recruzamento por faixa de raridade`() {
        assertEquals(0..5, MonsterPlants.rebreedRange("mnstr_rebreed"))
        assertEquals(6..8, MonsterPlants.rebreedRange("mnstr_rebreed_2"))
        assertEquals(9..11, MonsterPlants.rebreedRange("mnstr_rebreed_3"))
        assertNull(MonsterPlants.rebreedRange("mnstr_fert"))
    }

    @Test
    fun `cruzar donos diferentes da uma semente a cada entre as raridades dos pais`() {
        var twoSeeds = 0
        repeat(500) { seed ->
            val outcome = MonsterPlants.breed(1, 3, 2, 3, Random(seed))
            assertEquals(2, outcome.seeds.size + outcome.unlucky.size)
            if (outcome.seeds.size == 2) twoSeeds++
            outcome.seeds.forEach { assertTrue(it.rarity == 3 || (it.mutation && it.rarity == 4)) }
        }
        // falha base de 5%: quase sempre os dois ganham
        assertTrue(twoSeeds > 440)
    }

    @Test
    fun `mesmo dono ganha uma semente so e a falha nao da nenhuma`() {
        repeat(300) { seed ->
            val outcome = MonsterPlants.breed(7, 2, 7, 5, Random(seed))
            assertTrue(outcome.seeds.size <= 1)
            assertEquals(1, outcome.seeds.size + outcome.unlucky.size)
            outcome.seeds.forEach { assertTrue(it.rarity in 2..6) }
        }
    }

    @Test
    fun `falha cresce com a diferenca de raridade e tem teto`() {
        assertEquals(5, MonsterPlants.failPercent(4, 4))
        assertTrue(MonsterPlants.failPercent(1, 8) > MonsterPlants.failPercent(1, 2))
        assertEquals(MonsterPlants.FAIL_MAX_PERCENT, MonsterPlants.failPercent(0, 11))
    }

    @Test
    fun `mutacao nunca passa da raridade maxima`() {
        repeat(500) { seed ->
            MonsterPlants.breed(1, 11, 2, 11, Random(seed)).seeds.forEach {
                assertEquals(11, it.rarity)
                assertFalse(it.mutation)
            }
        }
    }

    @Test
    fun `colecao conta formas e cores das vivas`() {
        val a = plant(Random(1), 0)
        val b = plant(Random(2), 11)
        val dead = plant(Random(3), 6).also { MonsterPlants.die(it) }
        assertEquals(2, MonsterPlants.distinctShapes(listOf(a, b, dead)))
        assertEquals(2, MonsterPlants.distinctColors(listOf(a, b, dead)))
    }
}
