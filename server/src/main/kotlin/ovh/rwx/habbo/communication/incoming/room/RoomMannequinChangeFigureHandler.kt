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

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.HabboRequest
import ovh.rwx.habbo.communication.Handler
import ovh.rwx.habbo.communication.incoming.Incoming
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.stuff.MannequinData
import ovh.rwx.habbo.game.user.HabboSession
import java.util.Locale.getDefault

@Suppress("unused", "UNUSED_PARAMETER")
class RoomMannequinChangeFigureHandler {
    @Handler(Incoming.ROOM_MANNEQUIN_CHANGE_FIGURE)
    fun handle(habboSession: HabboSession, habboRequest: HabboRequest) {
        val room = habboSession.currentRoom ?: return
        if (!room.userManager.hasRights(habboSession)) return
        val itemId = habboRequest.readInt()
        val roomItem = room.itemManager.items[itemId] ?: return

        if (roomItem.furnishing.interactionType != InteractionType.MANNEQUIN) return

        val userFigure = habboSession.userInformation.figure
        val userGender = habboSession.userInformation.gender
        if (!HabboServer.habboGame.figureManager.isValidFigure(userFigure, userGender, habboSession)) return

        val outfitFigure = userFigure.split('.')
            .filter { it.isNotBlank() && it.substringBefore('-').lowercase(getDefault()) !in HEAD_PARTS }
            .joinToString(".")
        if (outfitFigure.isBlank()) return

        val current = MannequinData.parse(roomItem.extraData)
        roomItem.extraData = MannequinData(
            gender = userGender.lowercase(getDefault()),
            figure = outfitFigure,
            outfitName = current.outfitName,
        ).toExtraData()

        roomItem.update(updateDb = true, updateClient = true)
    }

    companion object {
        private val HEAD_PARTS = setOf("hr", "hd", "he", "ea", "ha")
    }
}