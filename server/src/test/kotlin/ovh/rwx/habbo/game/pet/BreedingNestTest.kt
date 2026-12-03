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
import ovh.rwx.habbo.communication.outgoing.room.RoomPetErrorNotificationResponse.RoomPetErrorNotification
import ovh.rwx.habbo.config.PetConfig
import ovh.rwx.habbo.database.item.ItemDao
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.interactors.BreedingNestItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.util.Vector3
import kotlin.random.Random

/**
 * Caixa de criação ([BreedingNestItemInteractor]) com a IA real: dois cachorros recebem "Cruzar", andam até a caixa
 * de cachorrinho em (5, 5), sobem nela e o dono da caixa recebe a janela; confirmar faz nascer o filhote ali.
 */
class BreedingNestTest : WiredHarness() {
    private lateinit var handler: HabboHandler
    private lateinit var nest: RoomItem
    private lateinit var owner: RoomUser
    private val interactor = BreedingNestItemInteractor()
    private var nextPetId = 900
    private var petConfig = PetConfig()

    @Before
    fun setUp() {
        mockkObject(PetDao, WriteBehindManager, PetAchievements, PetNames, PetLimits, Random.Default)
        every { Random.nextDouble() } returns 0.0 // sempre obedece
        every { PetLimits.config() } answers { petConfig }
        every { PetDao.savePet(any()) } returns Unit
        every { WriteBehindManager.queue(any<Collection<WriteKey>>(), any()) } returns Unit
        every { PetAchievements.onPetBred(any(), any()) } returns Unit
        every { PetNames.validate(any()) } answers { if (firstArg<String>().isBlank()) PetNames.TOO_SHORT else PetNames.OK }
        every { ItemDao.deleteItems(any()) } returns Unit
        every { PetDao.insertPet(any(), any(), any(), any(), any(), any()) } answers {
            pet(nextPetId++, arg(0), arg(2), 0, 0, race = arg(3), name = arg(1))
        }

        handler = mockk(relaxed = true)
        every { handler.hasOutgoing(any(), any()) } returns true
        every { handler.invokeResponse(any<HabboSession>(), any<Outgoing>(), *anyVararg()) } returns null
        every { HabboGame.instance!!.habboHandler } returns handler
        every { HabboGame.instance!!.petManager.breeding } returns PetBreedingTest.breeding()

        furnishing("pet_breeding_dog", InteractionType.PET_BREEDING_NEST)
        itemManager.furnishings["pet_breeding_dog"] = itemManager.furnishings.getValue("pet_breeding_dog").copy(walkable = true)
        itemManager.furniInteractor[InteractionType.PET_BREEDING_NEST] = interactor
        nest = item(600, "pet_breeding_dog", 5, 5)
        initGamemap()
        // as falas dos mascotes leem o HabboServer (que não sobe aqui): sala com mascotes silenciados
        room.roomData.muteAllPets = true

        owner = roomUser(1, 1, 8)
        room.userManager.entities[1] = owner
        room.roomGamemap.addRoomEntity(owner, owner.currentVector3.vector2)
    }

    @After
    fun tearDown() {
        unmockkObject(PetDao, WriteBehindManager, PetAchievements, PetNames, PetLimits, Random.Default)
    }

    private fun pet(id: Int, userId: Int, type: Int, x: Int, y: Int, race: Int = 1, name: String = "Rex$id") = PetData(
        id = id, userId = userId, roomId = 1, name = name, race = race, type = type, color = "FFFFFF",
        happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0, createdAt = 0,
        x = x, y = y, z = 0.0, rot = 2
    )

    private fun roomPet(id: Int, x: Int, y: Int, type: Int = 0): RoomPet {
        val virtualId = 100 + id
        return RoomPet(pet(id, 1, type, x, y), room, virtualId, Vector3(x, y, 0.0), 2, 2).also {
            room.userManager.entities[virtualId] = it
            room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
        }
    }

    private fun majorTick() = repeat(10) { room.tick() }

    private fun breed(vararg pets: RoomPet) {
        pets.forEach { it.ai.handleCommand(PetCommand.BREED, owner) }
        var guard = 0
        while (nest.extraData != pets.size.toString() && guard++ < 40) majorTick()
    }

    private fun requested() = verify {
        handler.invokeResponse(owner.habboSession, Outgoing.PET_BREEDING_CONFIRM_REQUEST, *anyVararg())
    }

    @Test
    fun `cansado demais nao vai cruzar`() {
        val rex = roomPet(1, 2, 5)
        rex.petData.energy = PetBreeding.energyCost(rex.petData) - 1

        rex.ai.handleCommand(PetCommand.BREED, owner)
        repeat(10) { majorTick() }

        assertEquals("0", nest.extraData)
        assertEquals(Vector2(2, 5), rex.currentVector3.vector2)
    }

    @Test
    fun `o filhote gasta a energia dos pais`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)
        val expected = rex.petData.energy - PetBreeding.energyCost(rex.petData)

        assertEquals(BreedingNestItemInteractor.RESULT_OK, interactor.confirm(room, owner, nest, "Filhote", 1, 2))

        assertEquals(expected, rex.petData.energy)
        assertEquals(expected, bob.petData.energy)
        verify { PetDao.savePet(rex.petData) }
    }

    @Test
    fun `sala sem lugar para o filhote nem abre a janela`() {
        petConfig = PetConfig(maxPetsPerRoom = 2)
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        listOf(rex, bob).forEach { it.ai.handleCommand(PetCommand.BREED, owner) }
        repeat(20) { majorTick() }

        verify(exactly = 0) {
            handler.invokeResponse(owner.habboSession, Outgoing.PET_BREEDING_CONFIRM_REQUEST, *anyVararg())
        }
        verify(atLeast = 1) {
            handler.invokeResponse(owner.habboSession, Outgoing.ROOM_PET_ERROR_NOTIFICATION, RoomPetErrorNotification.MAX_PETS)
        }
        assertEquals("0", nest.extraData)
    }

    @Test
    fun `a sala encheu antes de confirmar`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)
        petConfig = PetConfig(maxOwnPetsPerRoom = 2)

        val result = interactor.confirm(room, owner, nest, "Filhote", 1, 2)

        assertEquals(BreedingNestItemInteractor.RESULT_PET_LIMIT, result)
        assertFalse(BreedingNestItemInteractor.isClientError(result))
        verify(exactly = 0) { PetDao.insertPet(any(), any(), any(), any(), any(), any()) }
        verify {
            handler.invokeResponse(
                owner.habboSession, Outgoing.ROOM_PET_ERROR_NOTIFICATION, RoomPetErrorNotification.MAX_NUMBER_OF_OWN_PETS
            )
        }
        assertNotNull("a caixa fica", room.itemManager.items[600])
        assertFalse(interactor.contains(nest, rex) || interactor.contains(nest, bob))
    }

    @Test
    fun `o casal sobe na caixa e o dono recebe a janela`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)

        breed(rex)
        assertEquals("um mascote", "1", nest.extraData)
        assertEquals(Vector2(5, 5), rex.currentVector3.vector2)

        breed(rex, bob)
        assertEquals("o casal", "2", nest.extraData)
        assertEquals("dividem o ladrilho", Vector2(5, 5), bob.currentVector3.vector2)
        assertTrue(interactor.contains(nest, rex) && interactor.contains(nest, bob))
        requested()

        // ficam na caixa esperando a resposta
        repeat(10) { majorTick() }
        assertEquals(Vector2(5, 5), rex.currentVector3.vector2)
        assertEquals("2", nest.extraData)
    }

    @Test
    fun `confirmar faz nascer o filhote no lugar da caixa`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)

        val result = interactor.confirm(room, owner, nest, "Filhote", 1, 2)

        assertEquals(BreedingNestItemInteractor.RESULT_OK, result)
        assertNull("a caixa some", room.itemManager.items[600])
        verify { PetDao.insertPet(1, "Filhote", 29, any(), PetBreeding.BABY_COLOR, PetDao.ORIGIN_BREEDING) }
        val baby = room.userManager.entities.values.filterIsInstance<RoomPet>().firstOrNull { it.petData.type == 29 }
        assertNotNull("filhote na sala", baby)
        assertEquals(Vector2(5, 5), baby!!.currentVector3.vector2)
        assertTrue("cor da tabela", baby.petData.race in 1..20)
        verify { PetAchievements.onPetBred(1, baby.petData) }
        verify { handler.invokeResponse(owner.habboSession, Outgoing.PET_BREEDING_NEST_SUCCESS, *anyVararg()) }

        // os pais voltam a andar
        repeat(30) { majorTick() }
        assertFalse(interactor.contains(nest, rex))
    }

    @Test
    fun `nome invalido nao cruza e a janela continua`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)

        assertEquals(BreedingNestItemInteractor.RESULT_INVALID_NAME, interactor.confirm(room, owner, nest, "", 1, 2))
        assertNotNull(room.itemManager.items[600])
        assertEquals("2", nest.extraData)
    }

    @Test
    fun `so o dono da caixa confirma e pais ausentes sao avisados`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)

        val stranger = roomUser(7, 1, 1)
        assertEquals(BreedingNestItemInteractor.RESULT_NO_NEST, interactor.confirm(room, stranger, nest, "Filhote", 1, 2))
        assertEquals(BreedingNestItemInteractor.RESULT_PETS_MISSING, interactor.confirm(room, owner, nest, "Filhote", 1, 3))
    }

    @Test
    fun `cancelar tira os pais da caixa`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)

        interactor.cancel(room, owner, nest)

        assertEquals("0", nest.extraData)
        assertFalse(interactor.contains(nest, rex) || interactor.contains(nest, bob))
    }

    @Test
    fun `o mascote mandado embora sai da caixa e ela volta a esperar`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)

        bob.ai.handleCommand(PetCommand.FREE, owner)

        assertEquals("1", nest.extraData)
        assertTrue(interactor.contains(nest, rex))
        assertEquals(BreedingNestItemInteractor.RESULT_PETS_MISSING, interactor.confirm(room, owner, nest, "Filhote", 1, 2))
    }

    @Test
    fun `outra especie nao entra e a caixa cheia nao aceita um terceiro`() {
        // (o comando recusado faz o mascote falar, e as falas leem o HabboServer: aqui só a regra da caixa)
        val cat = roomPet(3, 2, 2, type = 1)
        assertFalse(interactor.accepts(nest, cat))
        assertFalse(interactor.join(room, nest, cat))
        assertEquals("0", nest.extraData)

        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)
        val max = roomPet(4, 5, 8)
        assertFalse(interactor.accepts(nest, max))
        assertFalse(interactor.join(room, nest, max))
        assertEquals("2", nest.extraData)
    }

    @Test
    fun `cruzamento esperando confirmacao sobrevive ao handoff`() {
        val rex = roomPet(1, 2, 5)
        val bob = roomPet(2, 8, 5)
        breed(rex, bob)

        val state = interactor.captureHandoffState(nest)!!
        val fresh = BreedingNestItemInteractor()
        fresh.restoreHandoffState(room, nest, state)

        assertTrue(fresh.contains(nest, rex) && fresh.contains(nest, bob))
    }
}
