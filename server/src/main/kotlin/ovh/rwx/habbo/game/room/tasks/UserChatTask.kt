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

package ovh.rwx.habbo.game.room.tasks

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.room.RoomUserChatData
import ovh.rwx.habbo.game.item.wired.trigger.SayTriggerData
import ovh.rwx.habbo.game.item.wired.trigger.triggers.WiredTriggerSaysSomething
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.RoomChatMessageBubbles
import ovh.rwx.habbo.game.room.RoomChatType
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.game.user.block.BlockPolicy
import ovh.rwx.habbo.kotlin.containsAny
import ovh.rwx.habbo.plugin.event.events.room.RoomUserChatEvent
import ovh.rwx.habbo.util.Direction
import java.util.*

class UserChatTask(
    private val roomUser: RoomUser,
    private val virtualID: Int,
    private val message: String,
    private val bubble: RoomChatMessageBubbles,
    private val type: RoomChatType,
    private val skipCommands: Boolean
) : IRoomTask {
    override fun executeTask(room: Room) {
        roomUser.idle = false
        val speechEmotion = getSpeechEmotion(message.uppercase(Locale.getDefault()))

        if (skipCommands) {
            // Se skipCommands é true, apenas enviamos o pacote para os usuários
            // e ignoramos Wireds, Filtros e Plugins para evitar loop.
            broadcastMessage(room, filterMessage = message, speechEmotion = speechEmotion)
            return
        }

        HabboServer.pluginManager.executeEventAsync(RoomUserChatEvent(room, roomUser, message, bubble, type))

        if (message.startsWith(':')) return

        var filterMessage = message

        room.wordFilter.forEach { filterMessage = filterMessage.replace(it, "bobba") }

        val triggeredWireds =
            room.itemManager.wiredHandler.triggerWired(
                WiredTriggerSaysSomething::class, roomUser,
                SayTriggerData(filterMessage)
            )

        if (triggeredWireds.isNotEmpty()) {
            val shouldHide =
                triggeredWireds.filterIsInstance<WiredTriggerSaysSomething>().any { it.shouldHideMessage() }
            if (shouldHide) return

            // Se o wired não esconde, ele vira um sussurro privado por padrão em muitas builds
            sendResponse(
                roomUser.habboSession,
                RoomChatType.WHISPER,
                roomUser.virtualID,
                filterMessage,
                speechEmotion,
                bubble
            )
            return
        }

        broadcastMessage(room, filterMessage, speechEmotion)

        // Pet command detection: check if message matches "<petName> <trickCommand>"
        if (type != RoomChatType.WHISPER) {
            processPetCommands(room, filterMessage)
            HabboServer.habboGame.achievementManager.progress(roomUser.habboSession, "ACH_Tutorial3", 1, false)
        }
    }

    /**
     * Envia a resposta de chat baseada na versão do protocolo do cliente (R63A ou R63B/v2)
     */
    private fun sendResponse(
        habboSession: HabboSession,
        chatType: RoomChatType,
        virtualId: Int,
        message: String,
        emotion: Int,
        bubble: RoomChatMessageBubbles
    ) {
        val (outgoing, outgoingR63A) = chatOutgoing(chatType)

        habboSession.sendResponse(
            outgoing,
            outgoingR63A,
            RoomUserChatData(
                virtualId = virtualId,
                message = message,
                emotion = emotion,
                bubble = bubble
            )
        )
    }

    private fun chatOutgoing(chatType: RoomChatType): Pair<Outgoing, OutgoingR63A> = when (chatType) {
        RoomChatType.WHISPER -> Outgoing.ROOM_USER_WHISPER to OutgoingR63A.ROOM_USER_WHISPER
        RoomChatType.SHOUT -> Outgoing.ROOM_USER_SHOUT to OutgoingR63A.ROOM_USER_SHOUT
        else -> Outgoing.ROOM_USER_CHAT to OutgoingR63A.ROOM_USER_CHAT
    }

    private fun turnHeadTowardsSpeaker(listener: RoomEntity, speaker: RoomUser) {
        val listenerUser = listener as? RoomUser ?: return
        if (listener == speaker || listener.walking || listenerUser.idle || listener.kicked) return

        val targetRotation = Direction.calculate(
            listener.currentVector3.x,
            listener.currentVector3.y,
            speaker.currentVector3.x,
            speaker.currentVector3.y
        )

        // aritmética primeiro: a maioria dos ouvintes está de costas para quem fala e sai aqui, sem tocar no mapa de
        // status (2 lookups em ConcurrentHashMap por ouvinte por fala eram ~26% do custo de um chat em quarto cheio)
        if (Direction.rotationDistance(listener.bodyRotation, targetRotation) > 1) return
        if (listener.statusMap.containsKey("sit") || listener.statusMap.containsKey("lay")) return

        listenerUser.headRotation = targetRotation
        listenerUser.headResetTick = 4 // 2 segundos (4 ciclos de 500ms)
        listenerUser.updateNeeded = true
    }

    private fun broadcastMessage(room: Room, filterMessage: String, speechEmotion: Int) {
        if (type == RoomChatType.WHISPER) {
            sendResponse(roomUser.habboSession, type, virtualID, filterMessage, speechEmotion, bubble)
        } else {
            // Primeiro decide QUEM ouve; depois serializa a mensagem uma vez por release e clona (antes o @Response
            // era reexecutado para cada ouvinte — ~18% da CPU do tick num quarto cheio)
            val listeners = ArrayList<HabboSession>(room.userManager.entities.size)
            val speakerId = roomUser.habboSession.userInformation.id

            room.userManager.entities.values.forEach { targetUser ->
                // Adicionado check para não enviar para quem foi desconectado/kicked no meio do loop
                if (targetUser.kicked) return@forEach

                val canHear = when (type) {
                    RoomChatType.CHAT -> room.roomData.chatMaxDistance <= 0 ||
                            room.roomGamemap.tileDistance(
                                roomUser.currentVector3.x, roomUser.currentVector3.y,
                                targetUser.currentVector3.x, targetUser.currentVector3.y
                            ) <= room.roomData.chatMaxDistance

                    RoomChatType.SHOUT -> true
                }

                if (canHear) {
                    // o cliente não filtra o chat de ignorados: quem ignora o falante não o recebe
                    (targetUser as? RoomUser)?.habboSession
                        ?.takeUnless { it.habboIgnores.isIgnoring(speakerId) }
                        // bloqueio nos dois sentidos (o cliente só esconde para quem bloqueou)
                        ?.takeIf { BlockPolicy.canHearChat(it.habboBlocks, speakerId) }
                        ?.let { listeners += it }
                    turnHeadTowardsSpeaker(targetUser, roomUser)
                }
            }

            if (listeners.isNotEmpty()) {
                val (outgoing, outgoingR63A) = chatOutgoing(type)

                room.networkDispatcher.sendResponseToSessions(
                    listeners,
                    outgoing,
                    outgoingR63A,
                    RoomUserChatData(virtualId = virtualID, message = filterMessage, emotion = speechEmotion, bubble = bubble)
                )
            }
        }
    }

    /**
     * "<nome do mascote> <comando>": o painel de treino fala exatamente isso (com o texto `pet.command.<id>`); só o dono
     * comanda. Nomes podem ter espaço: vence o nome mais longo que casar.
     */
    private fun processPetCommands(room: Room, message: String) {
        val ownerId = roomUser.habboSession.userInformation.id

        val pet = room.userManager.entities.values.asSequence()
            .filterIsInstance<RoomPet>()
            .filter { it.petData.userId == ownerId && message.startsWith(it.petData.name + " ", ignoreCase = true) }
            .maxByOrNull { it.petData.name.length } ?: return

        val command = HabboServer.habboGame.petManager.commandWords
            .find(message.substring(pet.petData.name.length + 1), pet.petData.type) ?: return

        pet.ai.handleCommand(command, roomUser)
    }
}

private fun getSpeechEmotion(message: String): Int {
    return when {
        message.containsAny(":)", ";)", ":D", ";D", "[:", "]=D", ":-)") -> 1
        message.containsAny(">:(", ">:[", ":@", ">=(") -> 2
        message.containsAny(":O", ":0", "O_O", "o.O") -> 3
        message.containsAny(":(", ":[", "=(", "='(", ":<") -> 4
        else -> 0
    }
}
