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

package ovh.rwx.habbo.communication.outgoing.room.pet

import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.Response
import ovh.rwx.habbo.communication.ResponseR63A
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.game.pet.PetCommand
import ovh.rwx.habbo.game.pet.PetData

/** Botões do painel de treino: todos os comandos do tipo e os já liberados pelo nível. */
data class PetCommandsData(val petId: Int, val allCommands: List<Int>, val enabledCommands: List<Int>) {
    companion object {
        fun of(petData: PetData): PetCommandsData {
            val commands = PetCommand.forType(petData.type)
            return PetCommandsData(
                petData.id,
                commands.map { it.id },
                commands.filter { petData.level >= it.levelRequired }.map { it.id }
            )
        }
    }
}

/** PetCommandsMessageEvent: `petId`, LOOP `allCommands`, LOOP `enabledCommands` (igual de 2009 a 2026). */
@Suppress("unused", "UNUSED_PARAMETER")
class PetCommandsResponse {
    @Response(Outgoing.PET_COMMANDS)
    @ResponseR63A(OutgoingR63A.PET_COMMANDS)
    fun response(habboResponse: HabboResponse, data: PetCommandsData) {
        habboResponse.apply {
            writeInt(data.petId)
            writeInt(data.allCommands.size)
            data.allCommands.forEach { writeInt(it) }
            writeInt(data.enabledCommands.size)
            data.enabledCommands.forEach { writeInt(it) }
        }
    }
}
