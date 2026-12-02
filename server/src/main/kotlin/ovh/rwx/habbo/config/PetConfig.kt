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

package ovh.rwx.habbo.config

import com.fasterxml.jackson.annotation.JsonProperty

data class PetConfig(
    @param:JsonProperty("name_min_length")
    val nameMinLength: Int = 2,
    @param:JsonProperty("name_max_length")
    val nameMaxLength: Int = 15,
    /** Teto de mascotes numa sala, de todos os donos (erro "sala cheia"). */
    @param:JsonProperty("max_pets_per_room")
    val maxPetsPerRoom: Int = 15,
    /** Mascotes do mesmo dono no próprio quarto (FAQ da Sulake: "até cinco dos seus mascotes num quarto"). */
    @param:JsonProperty("max_own_pets_per_room")
    val maxOwnPetsPerRoom: Int = 5,
    /** Visitando o quarto de outro usuário (artigo Pet Training, 2009: "um mascote por vez"). */
    @param:JsonProperty("max_own_pets_visiting")
    val maxOwnPetsVisiting: Int = 1
)
