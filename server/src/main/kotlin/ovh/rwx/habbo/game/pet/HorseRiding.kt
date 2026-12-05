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

package ovh.rwx.habbo.game.pet

import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.room.pet.PetFigureUpdateData
import ovh.rwx.habbo.game.room.IRoomTask
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RIDER_HEIGHT
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.room.user.RoomUserEffect
import ovh.rwx.habbo.util.Direction
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.util.Vector3
import kotlin.math.abs
import kotlin.math.max

/**
 * Montar no cavalo (FAQ da Sulake + prior art do Arcturus/Morningstar `MountPetEvent`/`RoomUnitRidePet`):
 * - precisa de sela e de alguma energia; monta o dono ou, se ele permitiu ("outros podem montar"), qualquer um;
 * - o usuário anda até um ladrilho ao lado do cavalo e então sobe: mesmo ladrilho e rotação do cavalo, 1 acima, com o
 *   efeito de avatar da sela (77 "Riding", 103 na segunda sela);
 * - andando, o cavalo vai junto, passo a passo ([RoomUser.onStepPlanned] → [RoomPet.followRider]);
 * - desmontar: sem efeito, de volta ao chão e um passo para um ladrilho livre ao lado.
 *
 * Tudo na thread da sala (handlers enfileiram em [IRoomTask]).
 */
object HorseRiding {
    /** Ladrilhos de distância (Chebyshev) para subir sem andar. */
    private const val MOUNT_REACH = 1

    /**
     * Ticks de 500 ms esperando o usuário chegar ao lado do cavalo. O Arcturus tenta 3 vezes, mas aqui o usuário anda
     * 1 ladrilho por tick e pode vir do outro lado da sala: espera enquanto ele anda, até 30 s.
     */
    private const val MOUNT_RETRIES = 60

    fun canRide(user: RoomUser, pet: RoomPet): Boolean {
        val horse = pet.petData.horseData ?: return false
        if (!horse.hasSaddle || pet.petData.energy <= 0 || pet.rider != null) return false
        return pet.petData.userId == user.habboSession.userInformation.id || horse.anyoneCanRide
    }

    /** Pedido de montar: sobe na hora se estiver do lado, senão anda até lá e tenta por [MOUNT_RETRIES] ticks. */
    fun requestMount(user: RoomUser, pet: RoomPet) {
        user.ridingPet?.let { current ->
            dismount(user)
            if (current === pet) return
        }
        if (!canRide(user, pet)) return

        if (isNear(user, pet)) {
            mount(user, pet)
            return
        }
        val tile = freeTileAround(pet.room, pet.currentVector3.vector2) ?: return
        pet.ai.holdForRider()
        user.moveTo(tile.x, tile.y)
        pet.room.addTask(MountTask(user, pet, MOUNT_RETRIES))
    }

    fun mount(user: RoomUser, pet: RoomPet) {
        if (!canRide(user, pet) || user.ridingPet != null) return
        val room = pet.room
        if (user.walking) user.stopWalking()
        pet.ai.onMounted()

        user.ridingPet = pet
        pet.rider = user
        pet.petData.ridden = true

        val target = pet.currentVector3.vector2
        val old = user.currentVector3.vector2
        user.removeEntityStatuses()
        user.currentVector3 = Vector3(target, pet.currentVector3.z + RIDER_HEIGHT)
        room.roomGamemap.updateRoomEntityMovement(user, old, target)
        user.bodyRotation = pet.bodyRotation
        user.headRotation = pet.bodyRotation
        user.effect = RoomUserEffect(pet.petData.horseData?.saddleEffect ?: PetProduct.RIDING_EFFECT, 0)
        user.updateNeeded = true
        pet.updateNeeded = true

        broadcastFigure(pet)
        PetAchievements.onHorseMounted(user.habboSession.userInformation.id, pet.petData)
    }

    /** Desce do cavalo; [removing] = saindo da sala (não anda para o lado). */
    fun dismount(user: RoomUser, removing: Boolean = false) {
        val pet = user.ridingPet ?: return
        val room = user.room
        user.ridingPet = null
        user.horseJumpStreak = 0
        user.jumpingPower = 0
        pet.jumpingPower = 0
        pet.rider = null
        pet.petData.ridden = false
        pet.ai.onDismounted()

        if (user.walking) user.stopWalking()
        pet.clearRiderStep()
        pet.removeStatus("mv")
        user.effect = null
        user.currentVector3 = Vector3(user.currentVector3.vector2, room.roomGamemap.getAbsoluteHeight(user.currentVector3.vector2))
        user.updateNeeded = true
        pet.updateNeeded = true

        if (!removing) {
            freeTileAround(room, user.currentVector3.vector2)?.let { user.moveTo(it.x, it.y) }
            broadcastFigure(pet)
        }
    }

    /** Religa cavaleiro e cavalo depois de um handoff (efeito e posição já vieram no estado da entidade). */
    fun relink(user: RoomUser, pet: RoomPet) {
        user.ridingPet = pet
        pet.rider = user
        pet.petData.ridden = true
        pet.ai.onMounted()
    }

    fun broadcastFigure(pet: RoomPet) {
        pet.room.sendHabboResponse(Outgoing.PET_FIGURE_UPDATE, PetFigureUpdateData(pet.virtualID, pet.petData))
    }

    private fun isNear(user: RoomUser, pet: RoomPet): Boolean {
        val a = user.currentVector3
        val b = pet.currentVector3
        return max(abs(a.x - b.x), abs(a.y - b.y)) <= MOUNT_REACH
    }

    private fun freeTileAround(room: Room, center: Vector2): Vector2? = (0..7).asSequence()
        .map { val (dx, dy) = Direction.fromCode(it).getOffset(); Vector2(center.x + dx, center.y + dy) }
        .firstOrNull { !room.roomGamemap.isBlocked(it) && it != room.roomModel.doorVector3.vector2 }

    /** Espera o usuário chegar ao lado do cavalo (cada execução = um tick de 500 ms). */
    private class MountTask(val user: RoomUser, val pet: RoomPet, val retries: Int) : IRoomTask {
        override fun executeTask(room: Room) {
            if (user.room !== room || pet.room !== room || !room.userManager.entities.containsKey(user.virtualID)) return
            if (!room.userManager.entities.containsKey(pet.virtualID) || user.ridingPet != null) return
            when {
                isNear(user, pet) && !user.walking -> mount(user, pet)
                // parou longe (desistiu, caminho bloqueado): sem montar. O primeiro tick ainda espera o UserMoveTask.
                !user.walking && retries < MOUNT_RETRIES - 1 -> return
                retries > 0 -> room.addTask(MountTask(user, pet, retries - 1))
            }
        }
    }
}
