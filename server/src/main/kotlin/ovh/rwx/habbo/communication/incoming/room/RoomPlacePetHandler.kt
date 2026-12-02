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

package ovh.rwx.habbo.communication.incoming.room

import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.HandlerR63A
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.communication.incoming.IncomingR63A
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.room.RoomPetErrorNotificationResponse.RoomPetErrorNotification
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.util.Direction
import ovh.rwx.habbo.util.Vector2

@Suppress("unused", "UNUSED_PARAMETER")
class RoomPlacePetHandler {
    @Handler(Incoming.ROOM_PLACE_PET)
    @HandlerR63A(IncomingR63A.ROOM_PLACE_PET)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val room = habboSession.currentRoom ?: return
        val petId = habboRequest.readInt()
        val x = habboRequest.readInt()
        val y = habboRequest.readInt()

        val userId = habboSession.userInformation.id
        val isRoomOwner = room.userManager.hasRights(habboSession, ownerRight = true)
        if (!habboSession.habboInventory.pets.containsKey(petId)) return

        val error = when {
            !room.roomData.allowPets && !isRoomOwner -> RoomPetErrorNotification.PETS_FORBIDDEN_IN_ROOM
            else -> {
                val config = HabboServer.habboConfig.petConfig
                val pets = room.userManager.entities.values.filterIsInstance<RoomPet>()
                val own = pets.count { it.petData.userId == userId }
                when {
                    pets.size >= config.maxPetsPerRoom -> RoomPetErrorNotification.MAX_PETS
                    own >= (if (room.roomData.ownerId == userId) config.maxOwnPetsPerRoom else config.maxOwnPetsVisiting) ->
                        RoomPetErrorNotification.MAX_NUMBER_OF_OWN_PETS

                    else -> null
                }
            }
        }
        if (error != null) {
            habboSession.sendResponse(Outgoing.ROOM_PET_ERROR_NOTIFICATION, OutgoingR63A.ROOM_PET_ERROR_NOTIFICATION, error)
            return
        }

        // o ladrilho escolhido; senão, como no artigo de 2009, um ladrilho livre na frente do dono
        val requested = Vector2(x, y)
        val tile = requested.takeIf { isFree(room, it) } ?: freeTileNear(room, habboSession.roomUser?.currentVector3?.vector2)
        if (tile == null) {
            val code = if (habboSession.roomUser == null) RoomPetErrorNotification.SELECTED_TILE_NOT_FREE_FOR_PET
            else RoomPetErrorNotification.NO_FREE_TILES_FOR_PET
            habboSession.sendResponse(Outgoing.ROOM_PET_ERROR_NOTIFICATION, OutgoingR63A.ROOM_PET_ERROR_NOTIFICATION, code)
            return
        }

        val petData = habboSession.habboInventory.removePet(petId) ?: return

        petData.roomId = room.roomData.id
        petData.x = tile.x
        petData.y = tile.y
        petData.z = room.roomGamemap.getAbsoluteHeight(tile)
        petData.rot = habboSession.roomUser?.currentVector3?.let { Direction.calculate(tile.x, tile.y, it.x, it.y) } ?: 2
        PetDao.savePet(petData)

        room.userManager.addPet(petData)
    }

    private fun isFree(room: Room, tile: Vector2): Boolean =
        !room.roomGamemap.isBlocked(tile) && tile != room.roomModel.doorVector3.vector2

    private fun freeTileNear(room: Room, center: Vector2?): Vector2? {
        center ?: return null
        return (0..7).asSequence()
            .map { val (dx, dy) = Direction.fromCode(it).getOffset(); Vector2(center.x + dx, center.y + dy) }
            .firstOrNull { isFree(room, it) }
    }
}
