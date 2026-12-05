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

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import ovh.rwx.habbo.database.effect.EffectDao
import ovh.rwx.habbo.game.user.HabboSession

/** Definições dos efeitos vendáveis (`furnishing_effects`): quanto dura cada um e se é permanente. */
class EffectManager {
    private val log = LoggerFactory.getLogger(javaClass)

    @Volatile
    private var byItemName: Map<String, EffectDefinition> = emptyMap()

    fun load() {
        val definitions = EffectDao.getDefinitions()
        byItemName = definitions.associateBy { it.itemName }
        log.info("Loaded {} avatar effect definitions!", definitions.size)
    }

    fun definitionOf(itemName: String): EffectDefinition? = byItemName[itemName]

    /**
     * Relógio de expiração: a cada [EXPIRY_CHECK_MS] ms tira do inventário o efeito ativo que acabou e avisa o cliente.
     * O prazo é absoluto (`activated_at` + duração), então um atraso aqui só adia o aviso, nunca estende o efeito.
     */
    fun startExpiry(scope: CoroutineScope, sessions: () -> Collection<HabboSession>) {
        scope.launch {
            while (isActive) {
                delay(EXPIRY_CHECK_MS)
                sessions().forEach { session ->
                    if (!session.hasEffects) return@forEach
                    try {
                        session.habboEffects.tickExpiry()
                    } catch (e: Exception) {
                        log.warn("Falha ao expirar efeitos de {}", session.userInformation.id, e)
                    }
                }
            }
        }
    }

    private companion object {
        const val EXPIRY_CHECK_MS = 5_000L
    }
}
