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

package ovh.rwx.habbo.communication.outgoing.user

import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.Response
import ovh.rwx.habbo.communication.ResponseR63A
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A

/**
 * Um tipo de efeito do usuário: [inactiveCount] unidades guardadas e, se uma está ativa, [secondsLeftIfActive] (>= 0);
 * -1 = nenhuma ativa. O cliente conta a unidade ativa em cima das inativas.
 */
data class AvatarEffectEntry(
    val type: Int,
    val subType: Int,
    val duration: Int,
    val inactiveCount: Int,
    val secondsLeftIfActive: Int,
    val permanent: Boolean
)

data class AvatarEffectsData(val entries: List<AvatarEffectEntry>)

/**
 * Lista de efeitos do usuário. Formato por era (habbo-timeline + AS3 de cada release): (type, duration, inactive,
 * secondsLeft) até 2012-10; + subType depois de 2012-10-10; + isPermanent (bool) a partir de 2014-12-10.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class UserAvatarEffectsResponse {
    @Response(Outgoing.AVATAR_EFFECTS)
    @ResponseR63A(OutgoingR63A.AVATAR_EFFECTS)
    fun response(habboResponse: HabboResponse, data: AvatarEffectsData) {
        habboResponse.apply {
            writeInt(data.entries.size)
            data.entries.forEach {
                writeInt(it.type)
                if (isVersionAtLeast(2012, 10, 10)) writeInt(it.subType)
                writeInt(it.duration)
                writeInt(it.inactiveCount)
                writeInt(it.secondsLeftIfActive)
                if (isVersionAtLeast(2014, 12, 10)) writeBoolean(it.permanent)
            }
        }
    }
}
