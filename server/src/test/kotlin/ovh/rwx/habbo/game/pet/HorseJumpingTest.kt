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

import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.interactors.HorseObstacleItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.camera.Dimensions
import ovh.rwx.habbo.camera.SwfInfo
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.util.Vector3
import kotlin.random.Random

/**
 * Pulo de cavalo ([HorseJumping]): obstáculo 2×3 em (4, 3) com rotação 0 = ladrilhos x 4..5, y 3..5; a barra corre em
 * y, então cruzar é andar em x.
 */
class HorseJumpingTest : WiredHarness() {
    private val obstacleTiles = (4..5).flatMap { x -> (3..5).map { y -> Vector2(x, y) } }

    /** Sorteio fixo: [double] para a chance; o estado de falha é sempre a primeira variação. */
    private class FixedRandom(private val double: Double) : Random() {
        override fun nextBits(bitCount: Int) = 0
        override fun nextDouble() = double
        override fun nextInt(from: Int, until: Int) = from
    }

    private val alwaysClean = FixedRandom(0.0)
    private val alwaysFail = FixedRandom(0.999)

    @Before
    fun mockPersistence() {
        mockkObject(PetDao, WriteBehindManager, PetAchievements)
        every { PetDao.savePet(any()) } returns Unit
        every { WriteBehindManager.queue(any<Collection<WriteKey>>(), any()) } returns Unit
        every { PetAchievements.onHorseJump(any(), any(), any()) } returns Unit
        every { PetAchievements.onHorseMounted(any(), any()) } returns Unit
    }

    @After
    fun unmockPersistence() {
        unmockkObject(PetDao, WriteBehindManager, PetAchievements)
    }

    private fun obstacle(): RoomItem {
        every { HabboGame.instance!!.cameraManager.getSwfInfo("obstacle_oxer") } returns SwfInfo(
            checksum = "test", directions = listOf(4, 2), states = listOf(0, 1, 2, 3, 4),
            dimensions = Dimensions(2.0, 3.0, 0.1)
        )
        furnishing("obstacle_oxer", InteractionType.HORSE_OBSTACLE)
        itemManager.furnishings["obstacle_oxer"] = itemManager.furnishings.getValue("obstacle_oxer").copy(walkable = true)
        itemManager.furniInteractor[InteractionType.HORSE_OBSTACLE] = HorseObstacleItemInteractor()
        return item(500, "obstacle_oxer", 4, 3)
    }

    private fun mounted(x: Int, y: Int): Pair<RoomUser, RoomPet> {
        val user = roomUser(1, x, y + 1)
        room.roomGamemap.addRoomEntity(user, user.currentVector3.vector2)
        room.userManager.entities[1] = user
        val data = PetData(
            id = 11700, userId = 1, roomId = 1, name = "Egua Pocoto", race = 6, type = PetAssets.HORSE,
            color = "FFFFFF", happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0,
            createdAt = 0, x = x, y = y, z = 0.0, rot = 2, extraDataJson = """{"hasSaddle":true}"""
        )
        val pet = RoomPet(data, room, 2, Vector3(x, y, 0.0), 2, 2).also {
            room.userManager.entities[2] = it
            room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
        }
        HorseRiding.mount(user, pet)
        return user to pet
    }

    private fun majorTick() = repeat(10) { room.tick() }

    /** Anda até parar; devolve os ladrilhos em que o cavalo estava com `jmp`. */
    private val obstacleStates = mutableListOf<String>()

    private fun ride(user: RoomUser, pet: RoomPet, x: Int, y: Int): List<Vector2> {
        user.moveTo(x, y)
        room.tick()
        val jumpingOn = mutableListOf<Vector2>()
        var guard = 0
        while (user.walking && guard++ < 30) {
            majorTick()
            pet.statusMap["mv"]?.second?.split(",")?.let { (sx, sy) ->
                if (pet.statusMap.containsKey("jmp")) jumpingOn += Vector2(sx.toInt(), sy.toInt())
            }
            room.itemManager.items[500]?.let { obstacleStates += it.extraData }
        }
        assertFalse("parou", user.walking)
        return jumpingOn
    }

    @Test
    fun `cruzar a barra pula e pousa do outro lado`() {
        assertEquals(Vector2(6, 4), HorseJumping.crossing(obstacleTiles, Vector2(3, 4), Vector2(4, 4)))
        assertEquals(Vector2(3, 4), HorseJumping.crossing(obstacleTiles, Vector2(6, 4), Vector2(5, 4)))
        assertEquals("na diagonal também cruza", Vector2(6, 5), HorseJumping.crossing(obstacleTiles, Vector2(3, 4), Vector2(4, 5)))
    }

    @Test
    fun `entrar pela ponta ou andar dentro nao e pulo`() {
        assertNull(HorseJumping.crossing(obstacleTiles, Vector2(4, 2), Vector2(4, 3)))
        assertNull(HorseJumping.crossing(obstacleTiles, Vector2(4, 4), Vector2(5, 4)))
        assertNull(HorseJumping.crossing(obstacleTiles, Vector2(3, 4), Vector2(3, 5)))
    }

    @Test
    fun `chance cresce com o nivel e cai com o cavalo cansado`() {
        assertEquals(0.62, HorseJumping.cleanChance(1, 100, 100), 1e-9)
        assertEquals(0.98, HorseJumping.cleanChance(19, 100, 100), 1e-9)
        assertEquals(0.98, HorseJumping.cleanChance(20, 100, 100), 1e-9)
        assertEquals(0.47, HorseJumping.cleanChance(1, 10, 100), 1e-9)
        assertEquals(HorseJumping.CLEAN_STATE, HorseJumping.stateFor(true, alwaysFail))
        assertTrue(HorseJumping.stateFor(false, alwaysFail) in 1..3)
    }

    @Test
    fun `cavalo montado atravessando pula e o mobi anima`() {
        val obstacle = obstacle()
        initGamemap()
        val (user, pet) = mounted(2, 4)
        majorTick()

        val jumping = ride(user, pet, 8, 4)

        assertEquals(Vector2(8, 4), user.currentVector3.vector2)
        assertEquals("jmp só nos dois ladrilhos do obstáculo", listOf(Vector2(4, 4), Vector2(5, 4)), jumping)
        assertFalse("pousou: sem jmp", pet.statusMap.containsKey("jmp"))
        val shown = obstacleStates.filter { it != HorseJumping.IDLE_STATE }.distinct()
        assertEquals("o mobi mostrou um resultado", 1, shown.size)
        assertTrue(shown.single().toInt() in 1..HorseJumping.CLEAN_STATE)
        verify(exactly = 1) { PetAchievements.onHorseJump(user.habboSession, 1, any()) }

        repeat(HorseJumping.RESET_TICKS + 1) { majorTick() }
        assertEquals("volta ao parado", HorseJumping.IDLE_STATE, obstacle.extraData)
    }

    @Test
    fun `parar em cima do obstaculo segue ate o pouso`() {
        obstacle()
        initGamemap()
        val (user, pet) = mounted(2, 4)
        majorTick()

        ride(user, pet, 4, 4)
        // o empurrão até o pouso (sem esperar o cavalo passear sozinho, que leva 3 s parado)
        var guard = 0
        do majorTick() while (user.walking && guard++ < 10)

        assertEquals("não fica em cima: pousa depois da barra", Vector2(6, 4), user.currentVector3.vector2)
        assertEquals(Vector2(6, 4), pet.currentVector3.vector2)
        assertFalse(pet.statusMap.containsKey("jmp"))
    }

    @Test
    fun `andar sem cavalo ou pela ponta nao pula`() {
        val obstacle = obstacle()
        initGamemap()
        val (user, pet) = mounted(4, 0)
        majorTick()

        ride(user, pet, 4, 7)

        assertEquals(HorseJumping.IDLE_STATE, obstacle.extraData)
        verify(exactly = 0) { PetAchievements.onHorseJump(any(), any(), any()) }
    }

    @Test
    fun `sequencia de limpos conta e zera ao derrubar ou desmontar`() {
        val obstacle = obstacle()
        initGamemap()
        val (user, _) = mounted(3, 3)
        // o cavaleiro acabou de entrar em (4, 4) vindo de (3, 4)
        fun jump(random: Random) {
            user.currentVector3 = Vector3(4, 4, 1.0)
            HorseJumping.onRiderEntered(room, user, obstacle, Vector2(3, 4), random)
        }

        jump(alwaysClean)
        jump(alwaysClean)
        assertEquals(2, user.horseJumpStreak)
        assertEquals(HorseJumping.CLEAN_STATE.toString(), obstacle.extraData)
        verify { PetAchievements.onHorseJump(user.habboSession, 1, 2) }

        jump(alwaysFail)
        assertEquals(0, user.horseJumpStreak)
        assertTrue(obstacle.extraData.toInt() in 1..3)

        jump(alwaysClean)
        HorseRiding.dismount(user)
        assertEquals(0, user.horseJumpStreak)
    }

    /**
     * O "upador" do guia: montado e parado, o cavalo com sede vai sozinho até a água do outro lado do obstáculo, levando
     * o cavaleiro, e pula no caminho. Beber baixa o nível do pote (o cavaleiro chegando não é o dono enchendo).
     */
    @Test
    fun `montado e parado o cavalo com sede vai a agua sozinho e pula no caminho`() {
        obstacle()
        every { HabboGame.instance!!.cameraManager.getSwfInfo("waterbowl_basic") } returns
            SwfInfo(checksum = "t", directions = listOf(2), states = (0..5).toList(), dimensions = Dimensions(1.0, 1.0, 1.0))
        furnishing("waterbowl_basic", InteractionType.PET_DRINK)
        val bowl = item(10, "waterbowl_basic", 8, 4).apply { extraData = "5" }
        initGamemap()
        room.roomData.muteAllPets = true
        val (user, pet) = mounted(2, 4)
        pet.petData.thirst = 80

        var guard = 0
        while (pet.petData.thirst >= 80 && guard++ < 80) majorTick()

        assertEquals("bebeu", 30, pet.petData.thirst)
        assertEquals("um gole baixa um nível, não enche", "4", bowl.extraData)
        assertEquals("o cavaleiro foi junto", user.currentVector3.vector2, pet.currentVector3.vector2)
        assertEquals("parou ao lado do pote", Vector2(7, 4), user.currentVector3.vector2)
        verify(atLeast = 1) { PetAchievements.onHorseJump(user.habboSession, 1, any()) }
    }

    @Test
    fun `montado e parado sem vontade o cavalo passeia com o cavaleiro`() {
        initGamemap()
        room.roomData.muteAllPets = true
        val (user, pet) = mounted(4, 4)
        val start = user.currentVector3.vector2

        var guard = 0
        while (user.currentVector3.vector2 == start && guard++ < 40) majorTick()

        assertTrue("saiu do lugar sem o usuário pedir", user.currentVector3.vector2 != start)
        assertTrue("ainda montado", user.ridingPet === pet)
    }

    @Test
    fun `cavaleiro conduzindo adia a vontade do cavalo`() {
        initGamemap()
        room.roomData.muteAllPets = true
        val (user, pet) = mounted(1, 4)
        pet.petData.thirst = 0

        // conduz de um lado para o outro: enquanto anda, o cavalo não decide nada
        repeat(3) { lap ->
            ride(user, pet, if (lap % 2 == 0) 8 else 1, 4)
        }
        val stoppedAt = user.currentVector3.vector2
        majorTick()
        assertEquals("acabou de parar: o cavalo espera antes de sair", stoppedAt, user.currentVector3.vector2)
    }
}
