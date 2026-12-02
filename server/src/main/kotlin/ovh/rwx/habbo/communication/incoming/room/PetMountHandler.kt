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
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.game.pet.HorseRiding
import ovh.rwx.habbo.game.room.tasks.PetRoomTask
import ovh.rwx.habbo.game.user.HabboSession

/**
 * MountPetMessageComposer (`petId`, `mount`): montar (true) ou descer (false). Os botões `mount`/`dismount` do menu
 * do mascote mandam o mesmo composer; só pós-shuffle (o cavalo é de 2011-10).
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetMountHandler {
    @Handler(Incoming.PET_MOUNT)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val petId = habboRequest.readInt()
        val mount = habboRequest.readBoolean()

        PetRoomTask.queue(habboSession, petId) { user, pet ->
            if (mount) HorseRiding.requestMount(user, pet)
            else if (user.ridingPet === pet) HorseRiding.dismount(user)
        }
    }
}
