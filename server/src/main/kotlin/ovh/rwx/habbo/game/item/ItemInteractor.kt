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

package ovh.rwx.habbo.game.item

import com.fasterxml.jackson.databind.JsonNode
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomEntity

abstract class ItemInteractor {
    abstract val interactionType: List<InteractionType>

    open fun onPlace(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem) {
    }

    open fun onRemove(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem) {
    }

    open fun onTrigger(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem, hasRights: Boolean, request: Int) {
    }

    open fun processTick(room: Room, roomItem: RoomItem) {
    }

    open fun onUserWalksOn(room: Room, roomEntity: RoomEntity, roomItem: RoomItem) {
    }

    open fun onUserWalksOff(room: Room, roomEntity: RoomEntity, roomItem: RoomItem) {
    }

    /**
     * Handoff: estado do interactor para [roomItem] que não está no próprio item (extradata, ticks e
     * `interactingUsers` já viajam com o mobi). Interactors são compartilhados entre salas: guarde só o do item.
     */
    open fun captureHandoffState(roomItem: RoomItem): JsonNode? = null

    /** Chamado com as entidades já restauradas e antes do loop da sala voltar. */
    open fun restoreHandoffState(room: Room, roomItem: RoomItem, state: JsonNode) {
    }
}