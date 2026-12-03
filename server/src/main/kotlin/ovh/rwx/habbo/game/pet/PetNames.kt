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

/** Regra do nome de mascote: a mesma na compra (`PET_CHECK_NAME`) e no nome do filhote cruzado. */
object PetNames {
    const val OK = 0
    const val TOO_SHORT = 1
    const val TOO_LONG = 2
    const val INVALID_CHARS = 3

    private val nameRegex = Regex("^[a-zA-Z0-9 ]+$")

    /** Código do `PET_CHECK_NAME`: 0 ok, 1 curto, 2 longo, 3 caracteres inválidos. */
    fun validate(name: String): Int {
        val config = HabboServer.habboConfig.petConfig
        return validate(name, config.nameMinLength, config.nameMaxLength)
    }

    fun validate(name: String, minLength: Int, maxLength: Int): Int = when {
        name.length < minLength -> TOO_SHORT
        name.length > maxLength -> TOO_LONG
        !nameRegex.matches(name) -> INVALID_CHARS
        else -> OK
    }
}
