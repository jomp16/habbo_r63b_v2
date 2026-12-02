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

package ovh.rwx.habbo.game.item.wired.addon.addons

import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.WiredData
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.item.wired.WiredItemInteractor
import ovh.rwx.habbo.game.item.wired.addon.WiredAddon
import ovh.rwx.habbo.game.item.wired.addon.WiredAddonType
import ovh.rwx.habbo.game.item.wired.effect.WiredEffect
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.item.wired.WiredDefaultDataFactory

@Suppress("unused")
@WiredItemInteractor(InteractionType.WIRED_EXTRA_UNSEEN)
class WiredAddonUnseen(room: Room, roomItem: RoomItem) : WiredAddon(room, roomItem) {
    override val addonType = WiredAddonType.UNSEEN
    private val seenEffects = mutableSetOf<Int>()

    override fun captureHandoffState() = ovh.rwx.habbo.handoff.HandoffCodec.encode(seenEffects.toList())

    override fun restoreHandoffState(state: com.fasterxml.jackson.databind.JsonNode) {
        seenEffects.clear()
        state.forEach { seenEffects.add(it.asInt()) }
    }

    fun selectEffect(effects: List<WiredEffect>): WiredEffect? {
        if (effects.isEmpty()) return null
        val unseen = effects.filter { it.roomItem.id !in seenEffects }
        val selected = if (unseen.isNotEmpty()) {
            unseen.first()
        } else {
            seenEffects.clear()
            effects.first()
        }
        seenEffects.add(selected.roomItem.id)
        return selected
    }

    companion object : WiredDefaultDataFactory {
        @Suppress("unused")
        override fun getDefaultWiredData(): WiredData {
            return WiredData(0, 0, emptyList(), "", emptyList(), "")
        }
    }
}
