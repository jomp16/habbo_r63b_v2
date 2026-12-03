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

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.outgoing.room.RoomPetErrorNotificationResponse.RoomPetErrorNotification
import ovh.rwx.habbo.config.PetConfig
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomPet

/** Quantos mascotes cabem numa sala (`pets` do config.yaml): ao colocar do inventário e ao nascer um filhote. */
object PetLimits {
    fun config(): PetConfig = HabboServer.habboConfig.petConfig

    /**
     * Erro ao colocar um mascote de [userId] em [room], ou `null` se cabe: a sala cheia (todos os donos) ou o teto de
     * mascotes do mesmo dono (no próprio quarto ou visitando).
     */
    fun placeError(room: Room, userId: Int): RoomPetErrorNotification? {
        val config = config()
        val own = if (room.roomData.ownerId == userId) config.maxOwnPetsPerRoom else config.maxOwnPetsVisiting
        return error(room, userId, own)
    }

    /**
     * Erro ao nascer um filhote de [userId] (o dono da caixa) em [room], ou `null` se cabe ("você já tem o máximo de
     * mascotes", FAQ dos filhotes). Conta a sala cheia e o teto do dono no próprio quarto, mesmo visitando: o filhote
     * nasce, não é trazido, e o teto de visita (1) impediria o dono da caixa de cruzar o próprio mascote com o de um amigo.
     */
    fun birthError(room: Room, userId: Int): RoomPetErrorNotification? = error(room, userId, config().maxOwnPetsPerRoom)

    private fun error(room: Room, userId: Int, maxOwn: Int): RoomPetErrorNotification? {
        val pets = room.userManager.entities.values.filterIsInstance<RoomPet>()
        return when {
            pets.size >= config().maxPetsPerRoom -> RoomPetErrorNotification.MAX_PETS
            pets.count { it.petData.userId == userId } >= maxOwn -> RoomPetErrorNotification.MAX_NUMBER_OF_OWN_PETS
            else -> null
        }
    }
}
