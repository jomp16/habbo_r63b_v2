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

package ovh.rwx.habbo.communication.outgoing.room

import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.Response
import ovh.rwx.habbo.communication.ResponseR63A
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.negotiatesFeatures
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.game.room.user.RoomEntity

@Suppress("unused", "UNUSED_PARAMETER")
class RoomUserStatusesResponse {
    @Response(Outgoing.ROOM_USERS_STATUSES)
    @ResponseR63A(OutgoingR63A.ROOM_USERS_STATUSES)
    fun response(habboResponse: HabboResponse, roomEntities: Collection<RoomEntity>) {
        habboResponse.apply {
            writeInt(roomEntities.size)

            roomEntities.forEach {
                writeInt(it.virtualID)
                writeInt(it.currentVector3.x)
                writeInt(it.currentVector3.y)
                writeUTF(it.currentVector3.z.toString())
                writeInt(it.headRotation)
                writeInt(it.bodyRotation)
                // jumpingPower (WIN63-202604081729-823620372+): o client só o aplica ao passo (`mv`) do mesmo pacote e o usa
                // como força da curva do movimento (RoomObjectMoveUpdateMessage.curveStrength): a entidade sobe em
                // parábola, pico = força/100 × (tamanho do passo)/4. O pulo do cavalo o liga (HorseJumping).
                if (isVersionAtLeast(2026, 4, 8)) {
                    writeInt(if (it.statusMap.containsKey("mv")) it.jumpingPower else 0)
                }
                val stringBuilder = StringBuilder("/")

                // `mv` primeiro: o client fica com a ÚLTIMA postura da lista (RoomMessageHandler, o `mv` não tem
                // prioridade), então uma postura explícita junto do movimento (o `jmp` do cavalo pulando) vence. A
                // ordem do ConcurrentHashMap é a do hash, não a de inserção.
                it.statusMap.entries.filter { mutableEntry -> mutableEntry.key.isNotBlank() }
                    .sortedByDescending { mutableEntry -> mutableEntry.key == "mv" }.forEach { mutableEntry ->
                    stringBuilder.append(mutableEntry.key)

                    if (mutableEntry.value.second.isNotBlank()) stringBuilder.append(' ').append(mutableEntry.value.second)

                    stringBuilder.append('/')
                }
                stringBuilder.append('/')

                writeUTF(stringBuilder.toString())
                // classic-js (features no hello): lê um Int reservado depois do status e descarta; sem ele as
                // entradas seguintes desalinham (posição e direção erradas)
                if (negotiatesFeatures) writeInt(0)
            }
        }
    }
}