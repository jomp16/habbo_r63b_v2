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

package ovh.rwx.habbo.communication.incoming.user

import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.HandlerR63A
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.game.user.HabboSession

/** Usar um efeito do inventário (id do efeito) ou parar de usar (-1, como o cliente manda ao desmarcar). */
@Suppress("unused", "UNUSED_PARAMETER")
class UserAvatarEffectHandler {
    @Handler(Incoming.AVATAR_EFFECT)
    @HandlerR63A(IncomingR63A.AVATAR_EFFECT)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        habboSession.habboEffects.select(habboRequest.readInt())
    }
}
