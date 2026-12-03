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
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.util.Vector3

/** Cuidados com o mascote que seguem o asset da Sulake, não uma convenção do servidor (regressões de 2026-12-02). */
class PetCareTest : WiredHarness() {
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

    private fun horse(saddle: Boolean) = RoomPet(
        PetData(
            id = 1, userId = 1, roomId = 1, name = "Egua Pocoto", race = 6, type = PetAssets.HORSE, color = "FFFFFF",
            happiness = 100, experience = 0, energy = 100, hunger = 0, thirst = 0, respect = 0, createdAt = 0,
            x = 2, y = 2, z = 0.0, rot = 2, extraDataJson = """{"hasSaddle":$saddle}"""
        ),
        room, 1, Vector3(2, 2, 0.0), 2, 2
    )

    /** horse.swf não tem a sela deitada: com `lay`, a sela do quadro em pé flutua sobre o cavalo. */
    @Test
    fun `cavalo selado nao deita, sem sela deita`() {
        initGamemap()
        val saddled = horse(saddle = true)
        saddled.setPosture("lay")
        assertFalse("selado fica em pé", saddled.statusMap.containsKey("lay"))

        val bare = horse(saddle = false)
        bare.setPosture("lay")
        assertTrue(bare.statusMap.containsKey("lay"))
    }

    /** waterbowl_basic: estado 0 não tem a camada da água (vazio); a lâmina cresce do 1 ao 5 (5 = cheio). */
    @Test
    fun `encher o pote de agua vai para o estado cheio do asset`() {
        initGamemap()
        every { HabboGame.instance!!.cameraManager.getSwfInfo("waterbowl_basic") } returns
            SwfInfo(checksum = "t", directions = listOf(2), states = (0..5).toList(), dimensions = Dimensions(1.0, 1.0, 1.0))
        furnishing("waterbowl_basic*2", InteractionType.PET_DRINK)
        itemManager.furniInteractor[InteractionType.PET_DRINK] = PetItemInteractor()
        val bowl = item(10, "waterbowl_basic*2", 4, 4).apply { extraData = "0" }
        val owner = roomUser(1, 3, 4)

        bowl.furnishing.interactor!!.onTrigger(room, owner, bowl, true, 0)
        assertEquals("vazio (0) -> cheio (5)", "5", bowl.extraData)

        bowl.extraData = "2"
        bowl.furnishing.interactor!!.onTrigger(room, owner, bowl, false, 0)
        assertEquals("sem direitos não enche", "2", bowl.extraData)
    }
}
