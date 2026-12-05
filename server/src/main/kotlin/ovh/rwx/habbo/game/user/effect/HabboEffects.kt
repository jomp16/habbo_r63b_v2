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

package ovh.rwx.habbo.game.user.effect

import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.user.AvatarEffectActivatedData
import ovh.rwx.habbo.communication.outgoing.user.AvatarEffectAddedData
import ovh.rwx.habbo.communication.outgoing.user.AvatarEffectEntry
import ovh.rwx.habbo.communication.outgoing.user.AvatarEffectsData
import ovh.rwx.habbo.database.effect.EffectDao
import ovh.rwx.habbo.game.effect.EffectDefinition
import ovh.rwx.habbo.game.effect.UserEffect
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.room.user.RoomUserEffect
import ovh.rwx.habbo.game.user.HabboSession

/**
 * Efeitos de avatar do usuário (`users_effects`, V49): UMA unidade por compra. A unidade nasce inativa; ativar começa o
 * relógio (`activated_at` absoluto, então sobrevive a handoff/restart); o permanente nasce ativo e nunca acaba.
 * Só uma unidade de cada tipo fica ativa por vez, e um efeito "em uso" é o que está em [selectedEffectId].
 */
class HabboEffects(private val habboSession: HabboSession) {
    private val lock = Any()
    private val units = ArrayList<UserEffect>()
    private var initialized = false
    private var listRequested = false
    private var pendingSelected = 0

    /** Efeito em uso (0 = nenhum). Reaplicado a cada sala em que o usuário entra. */
    @Volatile
    var selectedEffectId: Int = 0
        private set

    private val userId: Int get() = habboSession.userInformation.id

    /** Até 2014-12-10 o protocolo não tem o flag "permanente": o efeito vai como temporário de duração enorme. */
    private val wireHasPermanentFlag: Boolean get() = habboSession.habboVersion.isVersionAtLeast(2014, 12, 10)

    private fun now(): Long = System.currentTimeMillis() / 1000

    fun load() {
        synchronized(lock) {
            if (initialized) return
            units += EffectDao.getUserEffects(userId)
            initialized = true
            pruneExpiredLocked(now())
            if (pendingSelected > 0) adoptLocked(pendingSelected)
            pendingSelected = 0
            if (listRequested) sendListLocked()
        }
    }

    /** O login pede a lista; sai agora se o carregamento já terminou, senão sai quando terminar. */
    fun requestList() {
        synchronized(lock) {
            listRequested = true
            if (initialized) sendListLocked()
        }
    }

    /** Entrega [count] unidades de [definition] pela compra. false = já tem o efeito permanente (nada é entregue). */
    fun addPurchased(definition: EffectDefinition, count: Int): Boolean = synchronized(lock) {
        if (definition.permanent) {
            if (units.any { it.effectId == definition.effectId && it.subType == definition.subType }) return false
            val unit = EffectDao.addUnits(userId, definition, 1).single().copy(activatedAtEpochSeconds = now())
            EffectDao.activate(userId, unit.id, unit.activatedAtEpochSeconds!!)
            units += unit
            sendListLocked() // sem "ADDED ativo": o permanente já chega ativo, na lista
        } else {
            EffectDao.addUnits(userId, definition, count).forEach {
                units += it
                habboSession.sendResponse(
                    Outgoing.AVATAR_EFFECT_ADDED,
                    OutgoingR63A.AVATAR_EFFECT_ADDED,
                    AvatarEffectAddedData(it.effectId, it.subType, it.durationSeconds, false)
                )
            }
        }
        true
    }

    fun hasPermanent(definition: EffectDefinition): Boolean = synchronized(lock) {
        definition.permanent && units.any { it.effectId == definition.effectId && it.subType == definition.subType }
    }

    /** O cliente pediu para ativar o efeito [effectType]: ativa uma unidade inativa, se não houver outra ativa. */
    fun activate(effectType: Int): Boolean = synchronized(lock) { activateLocked(effectType) }

    private fun activateLocked(effectType: Int): Boolean {
        if (units.any { it.effectId == effectType && it.isActive }) return false
        val index = units.indexOfFirst { it.effectId == effectType && !it.isActive }
        if (index < 0) return false
        val at = now()
        val unit = units[index].copy(activatedAtEpochSeconds = at)
        units[index] = unit
        EffectDao.activate(userId, unit.id, at)
        habboSession.sendResponse(
            Outgoing.AVATAR_EFFECT_ACTIVATED,
            OutgoingR63A.AVATAR_EFFECT_ACTIVATED,
            AvatarEffectActivatedData(unit.effectId, wireDuration(unit), unit.permanent && wireHasPermanentFlag)
        )
        return true
    }

    /** Usar o efeito [effectType] (0 ou negativo = parar de usar): exige a unidade ativa (ativa sozinho se o cliente não mandou). */
    fun select(effectType: Int) {
        synchronized(lock) {
            if (effectType <= 0) {
                clearSelectedLocked()
                return
            }
            if (units.none { it.effectId == effectType && it.isActive && !it.isExpired(now()) }) {
                if (!activateLocked(effectType)) return
            }
            selectedEffectId = effectType
        }
        habboSession.roomUser?.let { applyTo(it) }
    }

    /** Põe o efeito em uso no [roomUser] (ao entrar numa sala ou ao selecionar). */
    fun applyTo(roomUser: RoomUser) {
        val id = selectedEffectId
        if (id > 0) roomUser.effect = RoomUserEffect(id, Integer.MAX_VALUE)
    }

    /**
     * Handoff: a JVM nova restaura a entidade com o efeito em uso, mas a seleção só existia em RAM. Retoma a seleção se
     * o usuário ainda tem a unidade ativa (se os efeitos ainda estão carregando, valida quando terminarem).
     */
    fun adoptSelected(effectId: Int) {
        if (effectId <= 0) return
        synchronized(lock) {
            if (initialized) adoptLocked(effectId) else pendingSelected = effectId
        }
    }

    private fun adoptLocked(effectId: Int) {
        if (units.any { it.effectId == effectId && it.isActive && !it.isExpired(now()) }) selectedEffectId = effectId
    }

    /** Chamado periodicamente: o que acabou sai do inventário, avisa o cliente e, se estava em uso, para o efeito. */
    fun tickExpiry() {
        synchronized(lock) {
            if (!initialized) return
            pruneExpiredLocked(now())
        }
    }

    private fun pruneExpiredLocked(nowSeconds: Long) {
        val expired = units.filter { it.isExpired(nowSeconds) }
        if (expired.isEmpty()) return
        units.removeAll(expired.toSet())
        EffectDao.delete(userId, expired.map { it.id })
        expired.map { it.effectId }.distinct().forEach { type ->
            habboSession.sendResponse(Outgoing.AVATAR_EFFECT_EXPIRED, OutgoingR63A.AVATAR_EFFECT_EXPIRED, type)
            if (selectedEffectId == type && units.none { it.effectId == type && it.isActive }) clearSelectedLocked()
        }
    }

    private fun clearSelectedLocked() {
        val old = selectedEffectId
        selectedEffectId = 0
        habboSession.roomUser?.let { if (it.effect?.effectId == old) it.effect = null }
    }

    private fun wireDuration(unit: UserEffect): Int =
        if (unit.permanent) (if (wireHasPermanentFlag) 0 else PERMANENT_AS_SECONDS) else unit.durationSeconds

    private fun sendListLocked() {
        val nowSeconds = now()
        val entries = units.groupBy { it.effectId to it.subType }.map { (key, list) ->
            val active = list.firstOrNull { it.isActive }
            AvatarEffectEntry(
                type = key.first,
                subType = key.second,
                duration = wireDuration(list.first()),
                inactiveCount = list.count { !it.isActive },
                secondsLeftIfActive = when {
                    active == null -> -1
                    active.permanent -> if (wireHasPermanentFlag) 0 else PERMANENT_AS_SECONDS
                    else -> active.secondsLeft(nowSeconds)
                },
                permanent = list.first().permanent && wireHasPermanentFlag
            )
        }
        habboSession.sendResponse(Outgoing.AVATAR_EFFECTS, OutgoingR63A.AVATAR_EFFECTS, AvatarEffectsData(entries))
    }

    private companion object {
        /** 10 anos: "para sempre" nas eras sem o flag de efeito permanente. */
        const val PERMANENT_AS_SECONDS = 315_360_000
    }
}
