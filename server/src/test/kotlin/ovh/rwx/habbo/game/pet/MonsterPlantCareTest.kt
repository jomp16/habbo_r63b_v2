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
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ovh.rwx.habbo.communication.HabboHandler
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.room.pet.PetBreedingData
import ovh.rwx.habbo.communication.outgoing.room.pet.PetBreedingResultData
import ovh.rwx.habbo.communication.outgoing.room.pet.PlantBreedingState
import ovh.rwx.habbo.config.PetConfig
import ovh.rwx.habbo.database.item.ItemDao
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.room.RoomDao
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.user.UserItem
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.util.Vector3
import kotlin.random.Random

/**
 * A planta monstro na sala ([MonsterPlantCare]) com sala, gamemap e entidades reais: plantar a semente, crescer, tratar,
 * morrer, reviver, compostar e o convite de cruzamento entre dois donos. O relógio e o acaso são fixos.
 */
class MonsterPlantCareTest : WiredHarness() {
    private lateinit var handler: HabboHandler
    private lateinit var alice: RoomUser
    private lateinit var bob: RoomUser
    private var now = 1_000_000L
    private var nextPetId = 500
    private var nextItemId = 9000
    private val inserted = mutableListOf<PetData>()

    @Before
    fun setUp() {
        mockkObject(PetDao, WriteBehindManager, PetAchievements, PetLimits, RoomDao)
        every { RoomDao.getRights(any()) } returns emptyList()
        every { PetLimits.config() } returns PetConfig()
        every { PetDao.savePet(any()) } returns Unit
        every { PetDao.deletePet(any()) } returns Unit
        every { WriteBehindManager.queue(any<Collection<WriteKey>>(), any()) } returns Unit
        every { PetAchievements.onPlantTreated(any()) } returns Unit
        every { PetAchievements.onPlantDied(any()) } returns Unit
        every { PetAchievements.onPlantRevived(any()) } returns Unit
        every { PetAchievements.onPlantBred(any()) } returns Unit
        every { PetAchievements.onPlantBreedFailed(any()) } returns Unit
        every { PetAchievements.onPlantCollection(any(), any(), any()) } returns Unit
        every { ItemDao.deleteItems(any()) } returns Unit
        every { PetDao.insertPet(any(), any(), any(), any(), any(), any()) } answers {
            pet(nextPetId++, arg(0), name = arg(1)).also { inserted += it }
        }
        every { ItemDao.addItems(any(), any(), any()) } answers {
            val userId = firstArg<Int>()
            secondArg<List<ovh.rwx.habbo.database.item.ItemPurchaseData>>().map {
                UserItem(nextItemId++, userId, it.furnishing.itemName, it.extraData, limited = false)
            }
        }

        handler = mockk(relaxed = true)
        every { handler.hasOutgoing(any(), any()) } returns true
        every { handler.invokeResponse(any<HabboSession>(), any<Outgoing>(), *anyVararg()) } returns null
        every { HabboGame.instance!!.habboHandler } returns handler

        MonsterPlantCare.clock = { now }
        MonsterPlantCare.random = Random(42)
        // o mobi entra direto na lista da sala (o setFloorItem real lê o nome do dono no banco)
        MonsterPlantCare.placeFloorItem = { room, item, x, y, rot ->
            item.position = Vector3(x, y, 0.0)
            item.rotation = rot
            room.itemManager.items[item.id] = item
            true
        }

        furnishing(MonsterPlantCare.SEED_ITEM, InteractionType.MONSTERPLANT_SEED, spriteId = 4332)
        furnishing(MonsterPlantCare.COMPOST_ITEM, spriteId = 4580)
        furnishing("mnstr_revival", InteractionType.PET_PRODUCT)
        initGamemap()
        room.roomData.muteAllPets = true

        alice = user(1, 1, 8) // dona do quarto (RoomData userId = 1)
        bob = user(2, 2, 8)
        MonsterPlantCare.sessionOf = { id -> listOf(alice, bob).firstOrNull { it.habboSession.userInformation.id == id }?.habboSession }
    }

    @After
    fun tearDown() {
        unmockkObject(PetDao, WriteBehindManager, PetAchievements, PetLimits, RoomDao)
        MonsterPlantCare.placeFloorItem = { room, item, x, y, rot ->
            room.itemManager.setFloorItem(item, ovh.rwx.habbo.util.Vector2(x, y), rot, null)
        }
        MonsterPlantCare.clock = { System.currentTimeMillis() / 1000 }
        MonsterPlantCare.random = Random.Default
    }

    private fun user(id: Int, x: Int, y: Int) = roomUser(id, x, y).also {
        it.habboSession.habboInventory = mockk(relaxed = true)
        room.userManager.entities[id] = it
        room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
    }

    private fun pet(id: Int, userId: Int, name: String = "Planta$id") = PetData(
        id = id, userId = userId, roomId = 1, name = name, race = 0, type = MonsterPlants.TYPE, color = "FFFFFF",
        happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0, createdAt = 0,
        x = 0, y = 0, z = 0.0, rot = 2
    )

    /** Planta já na sala, plantada em [plantedAt] com raridade [rarity]. */
    private fun plantIn(id: Int, ownerId: Int, x: Int, y: Int, rarity: Int = 3, plantedAt: Long = now): RoomPet {
        val data = pet(id, ownerId)
        data.extraDataJson = PetData.encodeExtraData(MonsterPlants.create(plantedAt, Random(id), rarity))
        val virtualId = 100 + id
        return RoomPet(data, room, virtualId, Vector3(x, y, 0.0), 2, 2).also {
            room.userManager.entities[virtualId] = it
            room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
        }
    }

    private fun sent(user: RoomUser, outgoing: Outgoing, vararg args: Any) = verify {
        handler.invokeResponse(user.habboSession, outgoing, *args)
    }

    @Test
    fun `plantar a semente vira planta no lugar dela`() {
        val seed = item(700, MonsterPlantCare.SEED_ITEM, 5, 5).also { it.userId = 1 }

        val plant = MonsterPlantCare.plantSeed(room, alice, seed)

        assertNotNull(plant)
        assertNull("semente some", room.itemManager.items[700])
        verify { ItemDao.deleteItems(listOf(700)) }
        assertEquals(5, plant!!.currentVector3.x)
        assertEquals(MonsterPlants.TYPE, plant.petData.type)
        assertEquals(MonsterPlants.nameOf(plant.petData.monsterPlantData!!), plant.petData.name)
        assertTrue("postura do estágio 1", plant.statusMap.containsKey("grw1"))
        verify { PetDao.insertPet(1, any(), MonsterPlants.TYPE, 0, "FFFFFF", PetDao.ORIGIN_SEED) }
    }

    @Test
    fun `semente de cruzamento traz a raridade e so o dono planta`() {
        val seed = item(701, MonsterPlantCare.SEED_ITEM, 4, 4).also { it.userId = 1; it.extraData = "9" }
        assertNull("semente de outra pessoa", MonsterPlantCare.plantSeed(room, bob, seed))

        val plant = MonsterPlantCare.plantSeed(room, alice, seed)!!
        assertEquals(9, plant.petData.monsterPlantData!!.rarity)
    }

    @Test
    fun `cresce morre e tem o rip`() {
        val plant = plantIn(1, 1, 3, 3)
        MonsterPlantCare.tick(plant)
        assertTrue(plant.statusMap.containsKey("grw1"))

        now += 25 * 3600
        MonsterPlantCare.tick(plant)
        assertTrue(plant.statusMap.containsKey("grw4"))
        assertFalse(plant.statusMap.containsKey("grw1"))

        now += 12 * 3600 // 37 h sem trato: morreu com 36 h
        MonsterPlantCare.tick(plant)
        assertTrue(plant.petData.monsterPlantData!!.isDead)
        assertTrue(plant.statusMap.containsKey("rip"))
        verify(exactly = 1) { PetAchievements.onPlantDied(1) }

        MonsterPlantCare.tick(plant)
        verify(exactly = 1) { PetAchievements.onPlantDied(1) }
    }

    @Test
    fun `qualquer pessoa trata sem gastar respeito`() {
        val plant = plantIn(1, 1, 3, 3)
        now += 3600

        // a sessão de teste nem tem userStats: o trato não pode tocar no respeito
        assertTrue(MonsterPlantCare.treat(bob, plant))

        assertEquals(now, plant.petData.monsterPlantData!!.lastTreatedAt)
        assertEquals("sml", plant.statusMap["gst"]?.second)
        verify { PetAchievements.onPlantTreated(bob.habboSession) }
        assertFalse("já cheia", MonsterPlantCare.treat(bob, plant))

        val grownPlant = plantIn(2, 1, 4, 3, plantedAt = now - MonsterPlants.GROW_SECONDS)
        grownPlant.petData.monsterPlantData!!.lastTreatedAt = now - 3600
        assertTrue(MonsterPlantCare.treat(bob, grownPlant))
        assertEquals("hpy", grownPlant.statusMap["gst"]?.second)
    }

    @Test
    fun `revitalizador revive a planta morta do dono e some`() {
        val plant = plantIn(1, 1, 3, 3)
        plant.petData.monsterPlantData!!.isDead = true
        val revival = item(800, "mnstr_revival", 6, 6).also { it.userId = 1 }

        assertTrue(MonsterPlantCare.useProduct(alice, plant, revival, PetProduct.PlantRevival(16)))

        assertFalse(plant.petData.monsterPlantData!!.isDead)
        assertNull(room.itemManager.items[800])
        verify { PetAchievements.onPlantRevived(alice.habboSession) }
        assertFalse("viva não usa de novo", MonsterPlantCare.useProduct(alice, plant, item(801, "mnstr_revival", 6, 7), PetProduct.PlantRevival(16)))
    }

    @Test
    fun `pode reproduzir so o dono muda`() {
        val plant = plantIn(1, 1, 3, 3)
        assertFalse(MonsterPlantCare.toggleBreeding(bob, plant))
        assertTrue(MonsterPlantCare.toggleBreeding(alice, plant))
        assertTrue(plant.petData.monsterPlantData!!.allowBreed)
    }

    @Test
    fun `compostar a morta so o dono do quarto e deixa o mobi`() {
        val plant = plantIn(1, 2, 3, 3)
        assertFalse("viva", MonsterPlantCare.compost(alice, plant))
        plant.petData.monsterPlantData!!.isDead = true
        assertFalse("bob não é dono do quarto", MonsterPlantCare.compost(bob, plant))

        assertTrue(MonsterPlantCare.compost(alice, plant))

        assertNull(room.userManager.getPet(1))
        verify { PetDao.deletePet(1) }
        val compost = room.itemManager.items.values.single { it.itemName == MonsterPlantCare.COMPOST_ITEM }
        assertEquals(3, compost.position.x)
        assertEquals(3, compost.position.y)
    }

    @Test
    fun `convite entre donos e o aceite dao uma semente a cada`() {
        val grown = now - MonsterPlants.GROW_SECONDS
        val mine = plantIn(1, 1, 3, 3, rarity = 4, plantedAt = grown)
        val theirs = plantIn(2, 2, 5, 3, rarity = 4, plantedAt = grown)
        listOf(mine, theirs).forEach { it.petData.monsterPlantData!!.lastTreatedAt = now }

        MonsterPlantCare.requestBreed(alice, 1, 2)
        sent(alice, Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.CANCELLED, 1, 2))

        theirs.petData.monsterPlantData!!.allowBreed = true
        MonsterPlantCare.requestBreed(alice, 1, 2)
        sent(bob, Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.INVITE, 2, 1))
        assertEquals(2, mine.ai.plantBreedTarget)

        MonsterPlantCare.random = Random(7)
        MonsterPlantCare.answerBreed(bob, accept = true, ownPetId = 2, otherPetId = 1)

        sent(alice, Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.ACCEPTED, 1, 2))
        assertEquals(0, mine.ai.plantBreedTarget)
        assertFalse(mine.petData.monsterPlantData!!.breedable)
        assertFalse(theirs.petData.monsterPlantData!!.breedable)
        verify { PetAchievements.onPlantBred(1) }
        verify { PetAchievements.onPlantBred(2) }
        verify {
            handler.invokeResponse(alice.habboSession, Outgoing.PET_BREEDING_RESULT, match<PetBreedingResultData> {
                listOf(it.seed1, it.seed2).filter { s -> s.stuffId > 0 }.all { s -> s.productCode == MonsterPlantCare.SEED_ITEM && s.classId == 4332 }
            })
        }
        // já cruzaram: um novo pedido cancela
        MonsterPlantCare.requestBreed(alice, 1, 2)
        verify(exactly = 2) { handler.invokeResponse(alice.habboSession, Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.CANCELLED, 1, 2)) }
    }

    @Test
    fun `recusar o convite avisa quem pediu`() {
        val grown = now - MonsterPlants.GROW_SECONDS
        val mine = plantIn(1, 1, 3, 3, plantedAt = grown)
        val theirs = plantIn(2, 2, 5, 3, plantedAt = grown)
        listOf(mine, theirs).forEach { it.petData.monsterPlantData!!.lastTreatedAt = now }
        theirs.petData.monsterPlantData!!.allowBreed = true

        MonsterPlantCare.requestBreed(alice, 1, 2)
        MonsterPlantCare.answerBreed(bob, accept = false, ownPetId = 2, otherPetId = 1)

        sent(alice, Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.CANCELLED, 1, 2))
        assertTrue(mine.petData.monsterPlantData!!.breedable)
        assertEquals(0, mine.ai.plantBreedTarget)
    }

    @Test
    fun `plantas do mesmo dono cruzam na hora com uma semente no maximo`() {
        val grown = now - MonsterPlants.GROW_SECONDS
        plantIn(1, 1, 3, 3, plantedAt = grown).petData.monsterPlantData!!.lastTreatedAt = now
        plantIn(2, 1, 5, 3, plantedAt = grown).petData.monsterPlantData!!.lastTreatedAt = now

        MonsterPlantCare.requestBreed(alice, 1, 2)

        verify(atMost = 1) { ItemDao.addItems(any(), any(), any()) }
        verify(exactly = 1) { PetAchievements.onPlantBred(1) }
        verify(exactly = 1) { handler.invokeResponse(alice.habboSession, Outgoing.PET_BREEDING_RESULT, any<PetBreedingResultData>()) }
    }

    @Test
    fun `mover e girar atualiza posicao e adubo mantem no novo tile`() {
        val plant = plantIn(1, 1, 3, 3)

        assertFalse("sem direitos na sala não move", MonsterPlantCare.move(bob, plant, 5, 5, 4))
        assertTrue(MonsterPlantCare.move(alice, plant, 5, 5, 4))
        assertEquals(5, plant.currentVector3.x)
        assertEquals(5, plant.currentVector3.y)
        assertEquals(4, plant.bodyRotation)
        assertEquals(5, plant.petData.x)
        assertEquals(5, plant.petData.y)

        // adubar depois de mover mantém a planta no tile novo e alterna `spd` (2 s) + crescimento com coração `sml` (2 s)
        assertEquals(1, plant.petData.level)
        val fert = item(701, "mnstr_fert", 5, 6).also { it.userId = 1 }
        assertTrue(MonsterPlantCare.useProduct(alice, plant, fert, PetProduct.PlantFertilizer(MonsterPlants.TYPE)))
        assertEquals(5, plant.currentVector3.x)
        assertEquals(5, plant.currentVector3.y)
        assertEquals(1, plant.petData.level)
        assertEquals("spd", plant.statusMap["gst"]?.second)

        for (stage in 2..6) {
            now += MonsterPlants.FERTILIZE_HALF_STEP_SECONDS
            MonsterPlantCare.tick(plant)
            assertEquals(stage, plant.petData.level)
            assertTrue("postura grw$stage", plant.statusMap.containsKey("grw$stage"))
            assertEquals("sml", plant.statusMap["gst"]?.second)

            now += MonsterPlants.FERTILIZE_HALF_STEP_SECONDS
            MonsterPlantCare.tick(plant)
            assertEquals(stage, plant.petData.level)
            assertEquals("spd", plant.statusMap["gst"]?.second)
        }

        now += MonsterPlants.FERTILIZE_HALF_STEP_SECONDS
        MonsterPlantCare.tick(plant)
        assertEquals(MonsterPlants.ADULT_LEVEL, plant.petData.level)
        assertEquals("hpy", plant.statusMap["gst"]?.second)
        assertEquals(5, plant.currentVector3.x)
        assertEquals(5, plant.currentVector3.y)
    }

    @Test
    fun `colocar planta nova do inventario ja manda postura grw1 antes do primeiro tick`() {
        alice.roomOpened = true
        val statusesAtBroadcast = mutableListOf<Set<String>>()
        every {
            handler.invokeResponse(alice.habboSession, Outgoing.ROOM_USERS_STATUSES, *anyVararg())
        } answers {
            val varargs = thirdArg<Array<*>>()
            @Suppress("UNCHECKED_CAST")
            val entities = varargs[0] as Collection<RoomPet>
            statusesAtBroadcast += entities.single().statusMap.keys.toSet()
            null
        }

        val data = pet(9, 1).apply {
            x = 4; y = 4
            extraDataJson = PetData.encodeExtraData(MonsterPlants.create(now, Random(9), rarity = 5))
        }
        room.userManager.addPet(data)

        assertEquals(listOf(setOf("grw1")), statusesAtBroadcast)
    }
}
