/*
 * Copyright (C) 2015-2025 jomp16 <root@rwx.ovh>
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

package ovh.rwx.habbo.communication.incoming.messenger

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.HandlerR63A
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.messenger.MessengerChatData
import ovh.rwx.habbo.communication.outgoing.messenger.MessengerInitData
import ovh.rwx.habbo.database.messenger.MessengerDao
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.game.user.minimail.MinimailNotifier

@Suppress("unused", "UNUSED_PARAMETER")
class MessengerInitializeHandler {
    // classic-js (web/Electron) manda 2x: o send da conexão ENFILEIRA antes do login e devolve false, a guarda
    // do friendlist não liga e o USER_OBJECT dispara outro init (~230 ms depois); sem descarte, amigos em dobro
    @Handler(Incoming.MESSENGER_INIT, dedupeMs = 2000)
    @HandlerR63A(IncomingR63A.MESSENGER_INIT)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        if (habboSession.habboMessenger.initialized) {
            sendInit(habboSession)
            return
        }

        // O messenger carrega em paralelo ao login (sessionScope). Esperar aqui prenderia a fila serial da sessão e
        // os pacotes seguintes (navegador, sala, catálogo) ficariam atrás dele: a resposta é agendada na própria
        // fila para quando o load terminar (o await suspende e libera a vez).
        habboSession.sessionScope.launch(habboSession.packetDispatcher) {
            if (habboSession.habboMessenger.awaitInitialized(INIT_TIMEOUT_MS)) sendInit(habboSession)
        }
    }

    private fun sendInit(habboSession: HabboSession) {
        // R63A envia o init combinado (pré-shuffle o header estático 12 carrega limites + amigos + requests)
        habboSession.sendResponse(
            Outgoing.MESSENGER_INIT,
            OutgoingR63A.MESSENGER_INIT,
            MessengerInitData(
                maxFriends = 500,
                maxFriendsHC = 3000,
                friends = habboSession.habboMessenger.friends.values,
            )
        )

        // A partir de 2014-12-10 os amigos saem do init e vão num pacote separado (BuddyList);
        // antes disso a lista já vai embutida no próprio init
        if (habboSession.isVersionAtLeast(2014, 12, 10)) {
            habboSession.sendHabboResponse(Outgoing.MESSENGER_FRIENDS, habboSession.habboMessenger.friends.values)
        }

        // lê e apaga as mensagens offline no banco: fora da thread do handler, para o init não esperar essa ida
        HabboServer.applicationScope.launch(Dispatchers.IO) {
            MessengerDao.getOfflineMessages(habboSession.userInformation.id).forEach {
                habboSession.sendResponse(
                    Outgoing.MESSENGER_CHAT,
                    OutgoingR63A.MESSENGER_CHAT,
                    MessengerChatData(
                        id = it.first,
                        message = it.second,
                        diffTimestamp = it.third,
                    )
                )
            }
            // as não lidas do Minimail do CMS (o ícone da toolbar, 2012-02-29 →)
            MinimailNotifier.sendUnreadCount(habboSession)
        }

        habboSession.habboMessenger.notifyFriends()
    }

    private companion object {
        const val INIT_TIMEOUT_MS = 5_000L
    }
}
