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

package ovh.rwx.habbo.game.effect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UserEffectTest {
    private fun unit(activatedAt: Long?, duration: Int = 3600, permanent: Boolean = false) =
        UserEffect(1, 20, 0, duration, permanent, activatedAt)

    @Test
    fun `unidade inativa guarda a duracao inteira e nunca expira`() {
        val u = unit(null)
        assertFalse(u.isActive)
        assertEquals(3600, u.secondsLeft(1_000_000))
        assertFalse(u.isExpired(Long.MAX_VALUE / 2))
    }

    @Test
    fun `prazo e absoluto, ativacao mais duracao`() {
        val u = unit(1_000)
        assertTrue(u.isActive)
        assertEquals(3600, u.secondsLeft(1_000))
        assertEquals(600, u.secondsLeft(1_000 + 3_000))
        assertFalse(u.isExpired(1_000 + 3_599))
        assertTrue(u.isExpired(1_000 + 3_600))
        assertEquals(0, u.secondsLeft(1_000 + 99_999)) // nunca negativo
    }

    @Test
    fun `permanente nunca acaba`() {
        val u = unit(1_000, duration = 0, permanent = true)
        assertFalse(u.isExpired(Long.MAX_VALUE / 2))
    }

    @Test
    fun `nome do furnishing de efeito`() {
        assertEquals(247, AvatarEffectNames.effectIdOf("avatar_effect247"))
        assertEquals("avatar_effect1", AvatarEffectNames.itemNameOf(1))
        assertNull(AvatarEffectNames.effectIdOf("avatar_effect"))
        assertNull(AvatarEffectNames.effectIdOf("avatar_effect12_dt"))
        assertNull(AvatarEffectNames.effectIdOf("rare_dragonlamp"))
    }
}
