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

package ovh.rwx.habbo.game.item.interactors

import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.ItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.pet.HorseJumping
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.util.Direction
import ovh.rwx.habbo.util.Vector2

/**
 * Obstáculo de hipismo ([HorseJumping]). O `onEntityWalksOn` chega para o cavaleiro (o cavalo só acompanha o passo
 * dele), já no ladrilho novo e virado para onde andou: o ladrilho de onde veio é o de trás.
 * O mobi não liga com clique (o estado é só a animação do último pulo).
 */
@Suppress("unused")
class HorseObstacleItemInteractor : ItemInteractor() {
    override val interactionType = listOf(InteractionType.HORSE_OBSTACLE)

    override fun onPlace(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem) {
        super.onPlace(room, roomEntity, roomItem)
        roomItem.extraData = HorseJumping.IDLE_STATE
    }

    override fun onUserWalksOn(room: Room, roomEntity: RoomEntity, roomItem: RoomItem) {
        if (roomEntity !is RoomUser || roomEntity.ridingPet == null) return
        val (dx, dy) = Direction.fromCode(roomEntity.bodyRotation).getOffset()
        val here = roomEntity.currentVector3.vector2
        HorseJumping.onRiderEntered(room, roomEntity, roomItem, Vector2(here.x - dx, here.y - dy))
    }

    override fun processTick(room: Room, roomItem: RoomItem) {
        roomItem.extraData = HorseJumping.IDLE_STATE
        roomItem.update(updateDb = false, updateClient = true)
    }
}
