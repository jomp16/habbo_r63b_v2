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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.util.Vector3

/**
 * Montaria em sincronia com o avatar, e o mascote que fica na sala descarregada. Regressões de 2026-12-02:
 * - o `mv` do cavalo saía um tick maior (500 ms) depois do do avatar quando o cavalo vinha antes no mapa de entidades
 *   (a sala recolhia o `updateNeeded` logo após o tick de cada entidade, e o passo do cavalo é decidido no tick do
 *   cavaleiro);
 * - o avatar chegava e parava, o cavalo seguia com o `mv` e a direção antiga por mais um tick;
 * - a sala descarregada (vazia/inatividade) tirava os mascotes e, como continua em memória com initialized=true, o
 *   startLoop não os recarregava: sumiam até o emulador reiniciar.
 *
 * A ordem do mapa de entidades (ConcurrentHashMap<Int, _>) segue o virtualID para ids pequenos: os testes de montaria
 * rodam com o cavalo antes e depois do cavaleiro.
 */
class HorseRidingSyncTest : WiredHarness() {
    @Before
    fun mockPersistence() {
        mockkObject(PetDao, WriteBehindManager)
        every { PetDao.savePet(any()) } returns Unit
        every { WriteBehindManager.queue(any<Collection<WriteKey>>(), any()) } returns Unit
    }

    @After
    fun unmockPersistence() {
        unmockkObject(PetDao, WriteBehindManager)
    }

    private fun horse(virtualId: Int, ownerId: Int, x: Int, y: Int): RoomPet {
        val data = PetData(
            id = 11700, userId = ownerId, roomId = 1, name = "Egua Pocoto", race = 6, type = PetAssets.HORSE,
            color = "FFFFFF", happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0,
            createdAt = 0, x = x, y = y, z = 0.0, rot = 2, extraDataJson = """{"hasSaddle":true}"""
        )
        return RoomPet(data, room, virtualId, Vector3(x, y, 0.0), 2, 2).also {
            room.userManager.entities[virtualId] = it
            room.roomGamemap.addRoomEntity(it, it.currentVector3.vector2)
        }
    }

    /** Cavaleiro montado em (2, 2); [horseFirst] = o cavalo vem antes do cavaleiro na iteração das entidades. */
    private fun mounted(horseFirst: Boolean): Pair<RoomUser, RoomPet> {
        initGamemap()
        val (userId, horseId) = if (horseFirst) 2 to 1 else 1 to 2
        val user = roomUser(userId, 2, 3)
        room.roomGamemap.addRoomEntity(user, user.currentVector3.vector2)
        room.userManager.entities[userId] = user
        val pet = horse(horseId, ownerId = userId, 2, 2)
        HorseRiding.mount(user, pet)
        assertSame(pet, user.ridingPet)
        return user to pet
    }

    private fun mv(entity: ovh.rwx.habbo.game.room.user.RoomEntity): String? = entity.statusMap["mv"]?.second

    /** Um tick maior (500 ms) = 10 ticks de 50 ms; o último é o que processa as entidades. */
    private fun majorTick() = repeat(10) { room.tick() }

    private fun walkTogether(horseFirst: Boolean) {
        val (user, pet) = mounted(horseFirst)
        majorTick() // o mount entra no pacote
        user.moveTo(5, 2, rotation = 4)
        room.tick() // o UserMoveTask (alta frequência) registra o objetivo
        assertTrue(user.walking)

        var walkedTicks = 0
        while (user.walking && walkedTicks++ < 10) {
            majorTick()
            // nada do cavalo fica para o tick seguinte: o que o tick do cavaleiro mudou nele saiu no mesmo pacote
            assertFalse("cavalo com atualização pendente (horseFirst=$horseFirst, tick $walkedTicks)", pet.updateNeeded)
            assertFalse(user.updateNeeded)
            mv(user)?.let { userMv ->
                val (x, y) = userMv.split(",")
                assertEquals("o cavalo anuncia o mesmo passo do cavaleiro", "$x,$y", mv(pet)?.split(",")?.take(2)?.joinToString(","))
                assertEquals("e vira para o mesmo lado", user.bodyRotation, pet.bodyRotation)
            }
            assertEquals("mesmo ladrilho a cada passo comitado", user.currentVector3.vector2, pet.currentVector3.vector2)
        }

        // chegou: no MESMO tick o cavalo para, no ladrilho e na rotação final do cavaleiro (a pedida no moveTo)
        assertFalse(user.walking)
        assertEquals(Vector2(5, 2), user.currentVector3.vector2)
        assertEquals(Vector2(5, 2), pet.currentVector3.vector2)
        assertNull("o cavaleiro parou", mv(user))
        assertNull("o cavalo parou junto, sem mais um tick andando", mv(pet))
        assertEquals(4, user.bodyRotation)
        assertEquals("o cavalo olha para onde o cavaleiro olha", 4, pet.bodyRotation)
        assertFalse(pet.updateNeeded)
    }

    @Test
    fun `cavalo antes do cavaleiro no mapa anda e para no mesmo tick`() = walkTogether(horseFirst = true)

    @Test
    fun `cavalo depois do cavaleiro no mapa anda e para no mesmo tick`() = walkTogether(horseFirst = false)

    @Test
    fun `sala descarregada mantem o mascote e o devolve ao gamemap ao voltar`() {
        initGamemap()
        val pet = horse(7, ownerId = 1, 3, 3)
        // descarrega no meio de uma caminhada
        pet.moveTo(7, 3)
        room.tick()
        majorTick()
        assertTrue(pet.walking)
        assertTrue(mv(pet) != null)

        room.stopLoop(force = true)

        assertSame("o mascote continua entidade da sala descarregada", pet, room.userManager.entities[7])
        assertFalse("parado", pet.walking)
        assertNull("sem mv", mv(pet))
        val tile = pet.currentVector3.vector2
        assertTrue("o gamemap foi limpo", room.roomGamemap.getEntitiesFromVector2(tile).isEmpty())

        // o que o startLoop faz antes de subir o loop (o initialize() não roda de novo numa sala já inicializada)
        room.restorePetsToGamemap()
        assertTrue(room.roomGamemap.getEntitiesFromVector2(tile).contains(pet))
    }
}
