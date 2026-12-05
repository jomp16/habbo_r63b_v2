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

package ovh.rwx.habbo.database.effect

import ovh.rwx.habbo.database.db
import ovh.rwx.habbo.database.sequence.HiLoSequence
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.effect.EffectDefinition
import ovh.rwx.habbo.game.effect.UserEffect

/** `furnishing_effects` e `users_effects` (V49). Escritas por write-behind, na ordem da chave do usuário. */
object EffectDao {
    val effectSequence = HiLoSequence("users_effects", blockSize = 100)

    private fun effectKey(id: Int) = WriteKey("effect", id.toLong())

    private data class UserEffectRow(
        val id: Int,
        val effectId: Int,
        val subType: Int,
        val durationSeconds: Int,
        val permanent: Boolean,
        val activatedAtEpoch: Long?
    )

    fun getDefinitions(): List<EffectDefinition> = db {
        query<EffectDefinition>("SELECT `item_name`, `effect_id`, `sub_type`, `duration_seconds`, `permanent` FROM `furnishing_effects`")
    }

    fun getUserEffects(userId: Int): List<UserEffect> = db {
        query<UserEffectRow>(
            "SELECT `id`, `effect_id`, `sub_type`, `duration_seconds`, `permanent`, " +
                "UNIX_TIMESTAMP(`activated_at`) AS `activated_at_epoch` FROM `users_effects` WHERE `user_id` = :userId ORDER BY `id`",
            mapOf("userId" to userId)
        )
    }.map { UserEffect(it.id, it.effectId, it.subType, it.durationSeconds, it.permanent, it.activatedAtEpoch) }

    /** Cria [count] unidades inativas do efeito e devolve já com o id (HiLo); o INSERT vai por write-behind. */
    fun addUnits(userId: Int, definition: EffectDefinition, count: Int): List<UserEffect> {
        val units = List(count) {
            UserEffect(
                effectSequence.nextId(), definition.effectId, definition.subType, definition.durationSeconds,
                definition.permanent, null
            )
        }
        WriteBehindManager.queue(listOf(WriteKey.user(userId)) + units.map { effectKey(it.id) }) {
            db {
                handle.prepareBatch(
                    "INSERT INTO `users_effects` (`id`, `user_id`, `effect_id`, `sub_type`, `duration_seconds`, `permanent`) " +
                        "VALUES (:id, :userId, :effectId, :subType, :durationSeconds, :permanent)"
                ).also { batch ->
                    units.forEach {
                        batch.bind("id", it.id).bind("userId", userId).bind("effectId", it.effectId)
                            .bind("subType", it.subType).bind("durationSeconds", it.durationSeconds)
                            .bind("permanent", it.permanent).add()
                    }
                }.execute()
            }
        }
        return units
    }

    fun activate(userId: Int, effectRowId: Int, atEpochSeconds: Long) {
        WriteBehindManager.queue(listOf(WriteKey.user(userId), effectKey(effectRowId))) {
            db {
                update(
                    "UPDATE `users_effects` SET `activated_at` = FROM_UNIXTIME(:at) WHERE `id` = :id AND `user_id` = :userId",
                    mapOf("at" to atEpochSeconds, "id" to effectRowId, "userId" to userId)
                )
            }
        }
    }

    fun delete(userId: Int, effectRowIds: Collection<Int>) {
        if (effectRowIds.isEmpty()) return
        WriteBehindManager.queue(listOf(WriteKey.user(userId)) + effectRowIds.map { effectKey(it) }) {
            db {
                update(
                    "DELETE FROM `users_effects` WHERE `user_id` = :userId AND `id` IN (<ids>)",
                    mapOf("userId" to userId, "ids" to effectRowIds.toList())
                )
            }
        }
    }
}
