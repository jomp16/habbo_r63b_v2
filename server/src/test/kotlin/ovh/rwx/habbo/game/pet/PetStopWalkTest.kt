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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.util.Vector3

/**
 * Comando de mascote no meio de um passo ("vem", "deita", "fica"): o `mv` já foi anunciado para o ladrilho seguinte, então
 * o servidor tem de ficar NELE; ficar no antigo faz o cliente voltar um quadrado.
 */
class PetStopWalkTest : WiredHarness() {
    private fun walkingPet(): RoomPet {
        val data = PetData(
            id = 11701, userId = 1, roomId = 1, name = "Rex", race = 0, type = 0, color = "FFFFFF",
            happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0,
            createdAt = 0, x = 1, y = 1, z = 0.0, rot = 2
        )
        initGamemap()
        return RoomPet(data, room, 2, Vector3(1, 1, 0.0), 2, 2).also {
            room.userManager.entities[2] = it
            room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
        }
    }

    @Test
    fun `parar no meio do passo fica no ladrilho para onde o cliente ja andava`() {
        val pet = walkingPet()
        pet.moveTo(8, 1)
        var guard = 0
        while (pet.nextStepVector == null && guard++ < 50) room.tick()
        assertNotNull(pet.nextStepVector)
        val planned = pet.nextStepVector!!.vector2
        assertTrue(pet.statusMap.containsKey("mv"))

        pet.stopWalkingAtStep()

        assertEquals(planned, pet.currentVector3.vector2)
        assertFalse(pet.statusMap.containsKey("mv"))
        assertFalse(pet.walking)
    }
}
