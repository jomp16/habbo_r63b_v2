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

package ovh.rwx.habbo.communication.incoming.handshake

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.ClientHello
import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.HabboVersion
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.HandlerR63A
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.game.user.HabboSession

@Suppress("unused", "UNUSED_PARAMETER")
class HandshakeReleaseCheckHandler {
    private val log: Logger = LoggerFactory.getLogger(javaClass)

    @Handler(Incoming.RELEASE_CHECK, requiredAuth = false)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        habboSession.clientHello = ClientHello.read(habboRequest)
        habboSession.clientHello.let {
            log.info("Client hello: type={}, platform={}, device={}, features=[{}]", it.clientType, it.platform, it.deviceCategory, it.features.joinToString())
        }

        if (!HabboServer.habboHandler.releases.contains(habboSession.release)) {
            log.warn("Server doesn't have this release. Client: {}, available releases: {}. Disconnecting user...", habboSession.release, HabboServer.habboHandler.releases.sorted().joinToString())

            habboSession.channel.disconnect()
        }

        val features = habboSession.clientHello.features

        // classic-js: o 4000 não traz data (a versão provisória vem do decoder e as misc client variables refinam);
        // as features entram na versão, que decide o fio das respostas
        if (HabboVersion.isClassicJs(habboSession.release)) {
            habboSession.habboVersion = habboSession.habboVersion.copy(clientFeatures = features)
            return
        }

        habboSession.habboVersion = HabboVersion.parse(habboSession.release).copy(clientFeatures = features)
        habboSession.releaseCheckReceived = true
    }

    @HandlerR63A(IncomingR63A.RELEASE_CHECK, requiredAuth = false)
    fun handleR63A(habboSession: HabboSession, habboRequest: HabboRequest) {
        // noop
    }
}