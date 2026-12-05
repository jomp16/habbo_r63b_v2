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
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ovh.rwx.habbo.camera.Dimensions
import ovh.rwx.habbo.camera.SwfInfo
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.interactors.PetItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.util.Vector3

/**
 * Mascote com fome e a comida: junto dela (em cima ou ao lado) não há caminhada para avisar a chegada, e preso em
 * "fica" ele só sai com "livre", que a fome não pode fazer recusar.
 */
class PetEatOnFoodTest : WiredHarness() {
    @Before
    fun mockPersistence() {
        mockkObject(PetDao, WriteBehindManager, PetAchievements)
        every { PetDao.savePet(any()) } returns Unit
        every { WriteBehindManager.queue(any<Collection<WriteKey>>(), any()) } returns Unit
        every { PetAchievements.onPetFed(any(), any()) } returns Unit
    }

    @After
    fun unmockPersistence() {
        unmockkObject(PetDao, WriteBehindManager, PetAchievements)
    }

    private fun hungryHorse(x: Int, y: Int): RoomPet {
        room.roomData.muteAllPets = true // sem falas: elas vão pelo HabboServer, que o teste não sobe
        val data = PetData(
            id = 11500, userId = 1, roomId = 1, name = "Eguinha", race = 6, type = PetAssets.HORSE, color = "FFFFFF",
            happiness = 100, experience = 0, energy = 79, hunger = 72, thirst = 0, respect = 0, createdAt = 0,
            x = x, y = y, z = 0.0, rot = 2
        )
        return RoomPet(data, room, 2, Vector3(x, y, 0.0), 2, 2).also {
            room.userManager.entities[2] = it
            room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
        }
    }

    private fun food(): RoomItem {
        every { HabboGame.instance!!.cameraManager.getSwfInfo("pet_food_corn") } returns
            SwfInfo(checksum = "t", directions = listOf(2), states = (0..4).toList(), dimensions = Dimensions(1.0, 1.0, 1.0))
        furnishing("pet_food_corn", InteractionType.PET_FOOD)
        itemManager.furnishings["pet_food_corn"] = itemManager.furnishings.getValue("pet_food_corn").copy(walkable = true)
        itemManager.furniInteractor[InteractionType.PET_FOOD] = PetItemInteractor()
        return item(122001, "pet_food_corn", 5, 5).apply { extraData = "3" }
    }

    private fun tickSeconds(n: Int) = repeat(n * 10) { room.tick() }

    private fun assertAte(pet: RoomPet, item: RoomItem) {
        assertEquals("comeu uma porção", "4", item.extraData)
        assertTrue("a fome baixou", pet.petData.hunger < 72)
    }

    @Test
    fun `com fome em cima da comida ele come`() {
        initGamemap()
        val item = food()
        val pet = hungryHorse(5, 5)
        tickSeconds(40)
        assertAte(pet, item)
    }

    @Test
    fun `com fome ao lado da comida ele come`() {
        initGamemap()
        val item = food()
        val pet = hungryHorse(4, 5)
        tickSeconds(40)
        assertAte(pet, item)
    }

    @Test
    fun `com fome ele ignora o comando e preso em fica larga o fica para comer`() {
        initGamemap()
        val item = food()
        val pet = hungryHorse(1, 5)
        val owner = roomUser(1, 8, 8)
        val modeField = PetAI::class.java.getDeclaredField("mode").apply { isAccessible = true }
        modeField.set(pet.ai, modeField.type.enumConstants.first { (it as Enum<*>).name == "STAY" })

        // com fome ele ignora até o "livre"; ainda assim sai do "fica" sozinho para comer
        pet.ai.handleCommand(PetCommand.FREE, owner)
        tickSeconds(60)
        assertAte(pet, item)
        assertEquals("FREE", (modeField.get(pet.ai) as Enum<*>).name)
    }
}
