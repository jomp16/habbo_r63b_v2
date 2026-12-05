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

data class AvatarEffectActivatedData(val type: Int, val duration: Int, val permanent: Boolean)

/**
 * Efeito ativado. O cliente já marca o efeito como "em uso" ao receber isto; quem o aplica na sala é a seleção
 * (AVATAR_EFFECT), que ele manda logo depois. (type, duration); + isPermanent (bool) a partir de 2014-12-10.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class UserAvatarEffectActivatedResponse {
    @Response(Outgoing.AVATAR_EFFECT_ACTIVATED)
    @ResponseR63A(OutgoingR63A.AVATAR_EFFECT_ACTIVATED)
    fun response(habboResponse: HabboResponse, data: AvatarEffectActivatedData) {
        habboResponse.apply {
            writeInt(data.type)
            writeInt(data.duration)
            if (isVersionAtLeast(2014, 12, 10)) writeBoolean(data.permanent)
        }
    }
}
