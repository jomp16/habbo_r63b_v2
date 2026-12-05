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

/** Efeito novo no inventário, inativo. */
data class AvatarEffectAddedData(val type: Int, val subType: Int, val duration: Int, val permanent: Boolean)

/** (type, duration); + subType a partir de 2012-10-15; + isPermanent (bool) a partir de 2014-12-10. */
@Suppress("unused", "UNUSED_PARAMETER")
class UserAvatarEffectAddedResponse {
    @Response(Outgoing.AVATAR_EFFECT_ADDED)
    @ResponseR63A(OutgoingR63A.AVATAR_EFFECT_ADDED)
    fun response(habboResponse: HabboResponse, data: AvatarEffectAddedData) {
        habboResponse.apply {
            writeInt(data.type)
            if (isVersionAtLeast(2012, 10, 15)) writeInt(data.subType)
            writeInt(data.duration)
            if (isVersionAtLeast(2014, 12, 10)) writeBoolean(data.permanent)
        }
    }
}
