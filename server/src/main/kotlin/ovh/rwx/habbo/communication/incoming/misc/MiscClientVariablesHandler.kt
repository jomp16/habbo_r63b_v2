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

package ovh.rwx.habbo.communication.incoming.misc

import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.HabboPlatform
import ovh.rwx.habbo.communication.HabboVersion
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.HandlerR63A
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.game.user.HabboSession

@Suppress("unused", "UNUSED_PARAMETER", "UNUSED_VARIABLE")
class MiscClientVariablesHandler {
    @Handler(Incoming.MISC_CLIENT_VARIABLES, requiredAuth = false)
    @HandlerR63A(IncomingR63A.MISC_CLIENT_VARIABLES, requiredAuth = false)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val unknown = habboRequest.readInt()
        val gordonUrl = habboRequest.readUTF()
        val externalVariablesUrl = habboRequest.readUTF()

        // O 4000 (ReleaseCheck) é a fonte autoritativa da release do client; o gordonUrl daqui
        // (misc client variables) aponta pro flash.client.url — que pode ser um flash-assets
        // genérico, sem relação com a build do Habbo.swf. Só preenche se o release check não rodou.
        if (gordonUrl != "app:/" && !habboSession.releaseCheckReceived) {
            val current = habboSession.habboVersion
            if (HabboVersion.isClassicJs(current.releaseString)) {
                // classic-js (marcado pelo decoder no 4000): a data vem daqui; o protocolo é o do AIR
                HabboVersion.runCatching { parse(gordonUrl) }.getOrNull()?.let {
                    habboSession.habboVersion = it.copy(
                        platform = HabboPlatform.AIR,
                        releaseString = current.releaseString,
                        clientFeatures = current.clientFeatures,
                    )
                }
            } else {
                habboSession.habboVersion = HabboVersion.parse(gordonUrl).copy(clientFeatures = current.clientFeatures)
            }
        }
    }
}