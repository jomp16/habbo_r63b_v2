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

/** O que um furnishing `avatar_effect<N>` entrega (`furnishing_effects`, V49). */
data class EffectDefinition(
    val itemName: String,
    val effectId: Int,
    val subType: Int,
    val durationSeconds: Int,
    val permanent: Boolean
)

/**
 * UMA unidade de efeito de um usuário (`users_effects`). [activatedAtEpochSeconds] nulo = inativa no inventário; o prazo
 * é absoluto (ativação + duração), então sobrevive a handoff e a restart sem estado só em memória.
 */
data class UserEffect(
    val id: Int,
    val effectId: Int,
    val subType: Int,
    val durationSeconds: Int,
    val permanent: Boolean,
    val activatedAtEpochSeconds: Long?
) {
    val isActive: Boolean get() = activatedAtEpochSeconds != null

    /** Segundos que faltam se ativo (0 = acabou); permanente nunca acaba. */
    fun secondsLeft(nowEpochSeconds: Long): Int {
        val start = activatedAtEpochSeconds ?: return durationSeconds
        if (permanent) return durationSeconds
        return (start + durationSeconds - nowEpochSeconds).coerceIn(0, durationSeconds.toLong()).toInt()
    }

    fun isExpired(nowEpochSeconds: Long): Boolean = isActive && !permanent && secondsLeft(nowEpochSeconds) <= 0
}
