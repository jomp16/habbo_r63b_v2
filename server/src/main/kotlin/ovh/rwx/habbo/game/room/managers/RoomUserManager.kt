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

package ovh.rwx.habbo.game.room.managers

import kotlinx.coroutines.launch
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.plugin.event.events.room.RoomLeaveEvent
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.misc.MiscGenericErrorResponse
import ovh.rwx.habbo.communication.outgoing.room.RoomRightLevelData
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.room.RoomDao
import ovh.rwx.habbo.game.pet.HorseRiding
import ovh.rwx.habbo.game.pet.MonsterPlantCare
import ovh.rwx.habbo.game.pet.PetData
import ovh.rwx.habbo.game.room.RightData
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.tasks.UserJoinRoomTask
import ovh.rwx.habbo.game.room.tasks.UserPartRoomTask
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.util.Vector3
import ovh.rwx.habbo.handoff.EntityStateSnapshot
import ovh.rwx.habbo.handoff.PetSnapshot
import java.util.concurrent.ConcurrentHashMap

class RoomUserManager(private val room: Room) {
    private val log: Logger = LoggerFactory.getLogger(javaClass)

    val rights: MutableSet<RightData> by lazy {
        if (room.roomData.virtual) HashSet() else HashSet(RoomDao.getRights(room.roomData.id))
    }
    val entities: MutableMap<Int, RoomEntity> by lazy { ConcurrentHashMap() }
    val usersWithRights: Set<RoomEntity>
        get() = entities.values.filterIsInstance<RoomUser>().filter { hasRights(it) }.toSet()

    fun hasRights(
        habboSession: HabboSession?,
        ownerRight: Boolean = false,
        ignorePermissionAnyRoomOwner: Boolean = false
    ): Boolean {
        if (habboSession == null) return false

        val userId = habboSession.userInformation.id
        val isOwner =
            room.roomData.ownerId == userId || (!ignorePermissionAnyRoomOwner && habboSession.hasPermission("acc_any_room_owner"))

        if (ownerRight) return isOwner
        if (isOwner) return true

        room.group?.let { g ->
            val isGroupAdmin = g.admins.any { it.userId == userId } || habboSession.hasPermission("acc_any_group_admin")
            if (g.groupData.onlyAdminCanDecorateRoom) {
                if (isGroupAdmin) return true
            } else {
                if (g.members.any { it.userId == userId } || isGroupAdmin) return true
            }
        }

        return rights.any { it.userId == userId }
    }

    fun hasRights(
        roomEntity: RoomEntity?,
        ownerRight: Boolean = false,
        ignorePermissionAnyRoomOwner: Boolean = false
    ): Boolean {
        if (roomEntity == null) return false
        val roomUser = roomEntity as? RoomUser ?: return false
        return hasRights(roomUser.habboSession, ownerRight, ignorePermissionAnyRoomOwner)
    }

    fun addUser(habboSession: HabboSession) {
        // checar e inserir juntos: duas entradas simultâneas da mesma sessão criavam duas entidades
        val newUser = synchronized(this) {
            if (!room.running || entities.values.filterIsInstance<RoomUser>()
                    .any { it.habboSession == habboSession }
            ) return

            var virtualId: Int

            do {
                virtualId = (1..Int.MAX_VALUE).random()
            } while (entities.containsKey(virtualId))

            RoomUser(
                habboSession,
                room,
                virtualId,
                room.roomModel.doorVector3,
                room.roomModel.doorDir,
                room.roomModel.doorDir
            ).apply { roomOpened = false } // sem broadcasts até a carga inicial (UserJoinRoomTask)
                // Adiciona o usuário imediatamente ao mapa para permitir remoção em caso de disconnect
                // O estado pendingJoin=true indica que o join ainda não foi completado
                .also { entities[virtualId] = it }
        }

        // Enfileira a tarefa de join que vai completar a inicialização e definir pendingJoin=false
        room.addTask(UserJoinRoomTask(newUser))
    }

    fun loadPets(prefetched: List<PetData>? = null) {
        (prefetched ?: PetDao.getPetsByRoomId(room.roomData.id)).forEach { addPet(it) }
    }

    fun addPet(petData: PetData) {
        var virtualId: Int

        do {
            virtualId = (1..Int.MAX_VALUE).random()
        } while (entities.containsKey(virtualId))

        val roomPet = RoomPet(
            petData,
            room,
            virtualId,
            Vector3(petData.x, petData.y, petData.z),
            petData.rot,
            petData.rot
        )

        roomPet.pendingJoin = false

        entities[virtualId] = roomPet
        room.roomGamemap.addRoomEntity(roomPet, roomPet.currentVector3.vector2)
        MonsterPlantCare.prepareForRoom(roomPet)

        // Broadcast to all users
        room.sendResponse(Outgoing.ROOM_USERS, OutgoingR63A.ROOM_USERS, listOf(roomPet))
        room.sendResponse(Outgoing.ROOM_USERS_STATUSES, OutgoingR63A.ROOM_USERS_STATUSES, listOf(roomPet))
    }

    fun getPet(petId: Int): RoomPet? =
        entities.values.firstOrNull { it is RoomPet && it.petData.id == petId } as RoomPet?

    /** Tira o mascote da sala e devolve ao inventário do dono (no banco sempre; na sessão se ele estiver online). */
    fun returnPetToOwner(roomPet: RoomPet) {
        roomPet.petData.roomId = 0
        removeEntity(roomPet, notifyClient = false, kickNotification = false)
        HabboServer.habboSessionManager.getHabboSessionById(roomPet.petData.userId)
            ?.habboInventory?.addPet(roomPet.petData)
    }

    fun restoreUser(
        session: HabboSession,
        virtualId: Int,
        pos: Vector3,
        headRot: Int,
        bodyRot: Int,
        idle: Boolean,
        danceId: Int,
        handItem: Int,
        effectId: Int,
        statuses: Map<String, String>,
        state: EntityStateSnapshot? = null
    ): RoomUser {
        val user = RoomUser(session, room, virtualId, pos, headRot, bodyRot).apply {
            roomOpened = true
            pendingJoin = false
        }
        if (state != null) {
            user.restoreHandoffState(state)
        } else {
            user.restoreSilentState(idle, danceId, handItem, effectId, statuses)
        }
        entities[virtualId] = user
        room.roomGamemap.addRoomEntity(user, pos.vector2)
        session.currentRoom = room
        session.roomUser = user
        // o efeito em uso (escolhido no inventário) só existia em RAM: a entidade restaurada o traz
        if (session.hasEffects) user.effect?.let { session.habboEffects.adoptSelected(it.effectId) }
        // as variáveis wired do usuário (que o join normal carregaria) vêm do snapshot da sala, no finishHandoffRestore
        state?.let { user.resumeHandoffWalk(it) }
        return user
    }

    /** Mascotes já carregadas do banco pelo initialize(): mesmo virtualId, posição e estado da instância anterior. */
    fun reconcilePets(pets: List<PetSnapshot>) {
        if (pets.isEmpty()) return

        val petsById = entities.values.filterIsInstance<RoomPet>().associateBy { it.petData.id }
        val virtualIdUpdates = mutableListOf<Pair<RoomPet, Int>>()

        for (info in pets) {
            val pet = petsById[info.petId] ?: continue
            if (pet.virtualID != info.virtualId) {
                entities.remove(pet.virtualID, pet)
                virtualIdUpdates += pet to info.virtualId
            }

            val oldPos = pet.currentVector3.vector2
            val newPos = Vector3(info.x, info.y, info.z)
            pet.currentVector3 = newPos
            pet.headRotation = info.headRotation
            pet.bodyRotation = info.bodyRotation
            room.roomGamemap.updateRoomEntityMovement(pet, oldPos, newPos.vector2)
            info.state?.let { pet.restoreHandoffState(it) }
            info.ai?.let { pet.ai.restoreHandoff(it) }
        }

        for ((pet, newVirtualId) in virtualIdUpdates) {
            pet.virtualID = newVirtualId
            entities[newVirtualId] = pet
        }

        for (info in pets) {
            val state = info.state ?: continue
            petsById[info.petId]?.resumeHandoffWalk(state)
        }
    }

    fun removeEntity(roomEntity: RoomEntity?, notifyClient: Boolean, kickNotification: Boolean) {
        if (roomEntity == null) return

        val existed = entities.remove(roomEntity.virtualID) != null
        if (!existed && !roomEntity.pendingJoin) return

        if (roomEntity is RoomUser) {
            // Cancela qualquer troca ativa do usuário antes de remover
            room.tradeManager.onUserDisconnect(roomEntity)
            HabboServer.pluginManager.executeEventAsync(RoomLeaveEvent(room, roomEntity.habboSession))
            val session = roomEntity.habboSession
            // Baús com auto-lock: trancam quando o dono sai do quarto
            HabboServer.habboGame.chestManager.onUserLeaveRoom(room, session)
            room.wiredVariableManager.onUserLeave(session.userInformation.id)
            returnVisitingPets(session.userInformation.id)
            handleUserDisconnectionMessages(session, notifyClient, kickNotification)
            // só desvincula a sessão se esta é a entidade dela (ou o join ainda não a vinculou): remover uma duplicata
            // órfã não pode tirar da sessão a entidade certa
            if (session.currentRoom == room && (session.roomUser == null || session.roomUser === roomEntity)) {
                session.roomUser = null
                session.currentRoom = null
                HabboServer.applicationScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                    session.habboMessenger.notifyFriends()
                }
            }
        }

        // montaria: quem sai montado desce; cavalo saindo derruba o cavaleiro
        if (roomEntity is RoomUser) HorseRiding.dismount(roomEntity, removing = true)
        if (roomEntity is RoomPet) roomEntity.rider?.let { HorseRiding.dismount(it) }

        // mascote saindo (recolhido, dono saiu ou sala descarregando): grava posição e estado com o room_id atual
        if (roomEntity is RoomPet && !room.roomData.virtual) roomEntity.save()

        // Remove do gamemap (se o usuário já foi adicionado)
        room.roomGamemap.removeRoomEntity(roomEntity, roomEntity.currentVector3.vector2)
        roomEntity.nextStepVector?.let { room.roomGamemap.removeRoomEntity(roomEntity, it.vector2) }

        entities.remove(roomEntity.virtualID)

        // Só envia UserPartRoomTask se o usuário já tinha completado o join
        // Usuários em pendingJoin nunca foram oficialmente adicionados ao room tick
        if (!roomEntity.pendingJoin) {
            room.gameManager.onEntityLeaveRoom(roomEntity)
            room.addTask(UserPartRoomTask(roomEntity))
        }
    }

    /**
     * O dono saiu de um quarto que não é dele: os mascotes que trouxe voltam ao inventário (artigo Pet Training, 2009:
     * "When you leave a room, your pet is automatically placed back into your Inventory"). No próprio quarto ficam.
     */
    private fun returnVisitingPets(userId: Int) {
        if (room.roomData.ownerId == userId) return
        entities.values.filterIsInstance<RoomPet>()
            .filter { it.petData.userId == userId }
            .forEach { returnPetToOwner(it) }
    }

    private fun handleUserDisconnectionMessages(
        session: HabboSession,
        notifyClient: Boolean,
        kickNotification: Boolean
    ) {
        if (kickNotification) {
            session.sendResponse(
                Outgoing.MISC_GENERIC_ERROR,
                OutgoingR63A.MISC_GENERIC_ERROR,
                MiscGenericErrorResponse.MiscGenericError.ROOM_KICKED
            )
        }

        if (notifyClient) {
            session.sendResponse(Outgoing.ROOM_EXIT, OutgoingR63A.ROOM_EXIT)
        }
    }

    fun updateGroupInfo() {
        room.group?.let { g ->
            entities.values.filterIsInstance<RoomUser>().map { it.habboSession }.forEach { session ->
                session.sendHabboResponse(
                    Outgoing.GROUP_INFO,
                    session.userInformation.id,
                    session.userStats.favoriteGroupId == g.groupData.id,
                    g,
                    false
                )
            }
        }
    }

    fun updateGroupRights() {
        val currentGroup = room.group ?: return

        entities.values.filterIsInstance<RoomUser>()
            .filter { it.habboSession.userInformation.id != currentGroup.groupData.ownerId }
            .forEach { roomUser ->
                val session = roomUser.habboSession
                val hasPermission = hasRights(session, false)
                val statusKey = "flatctrl"

                if (hasPermission) {
                    roomUser.addStatus(statusKey, "1")
                    dispatchRightsResponse(session, 1)
                } else if (roomUser.statusMap.containsKey(statusKey)) {
                    roomUser.removeStatus(statusKey)
                    dispatchRightsResponse(session, 0)
                }
            }
    }

    private fun dispatchRightsResponse(session: HabboSession, level: Int) {
        session.sendResponse(
            Outgoing.ROOM_RIGHT_LEVEL,
            if (level > 0) OutgoingR63A.ROOM_RIGHT else null,
            RoomRightLevelData(rightLevel = level, roomId = room.roomData.id)
        )
    }
}
