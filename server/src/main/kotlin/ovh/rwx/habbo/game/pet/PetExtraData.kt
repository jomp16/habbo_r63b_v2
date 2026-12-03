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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

/**
 * Cavalo (`users_pets.extra_data`). Crina e rabo (camadas 3 e 2 do `horse.swf`) usam a mesma peça e paleta, como os
 * produtos da Sulake (`15 2,3 …`); peça -1 = a padrão do asset. A sela é a camada 4: [saddlePart]/[saddlePalette]
 * e o efeito de avatar ao montar ([saddleEffect]) vêm do `customparams` do mobi de sela, guardado em [saddleFurni]
 * para devolvê-lo ao tirar a sela. Campos novos sempre com default (lê o JSON antigo).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class HorseExtraData(
    var hairStyle: Int = -1,
    var hairColor: Int = 0,
    var hasSaddle: Boolean = false,
    var anyoneCanRide: Boolean = false,
    var saddleItemId: Int = 0,
    var saddlePart: Int = 9,
    var saddlePalette: Int = 0,
    var saddleEffect: Int = 77,
    var saddleFurni: String = "horse_saddle1"
) {
    /** Partes customizadas da figura: (camada, peça, paleta). */
    fun customParts(): List<Triple<Int, Int, Int>> = buildList {
        add(Triple(2, hairStyle, hairColor))
        add(Triple(3, hairStyle, hairColor))
        if (hasSaddle) add(Triple(4, saddlePart, saddlePalette))
    }
}

/**
 * Planta monstro (`users_pets.extra_data`, regras em [MonsterPlants]). [mpType] = forma (peça 1..12 da camada body do
 * `monsterplant.swf`), [mpColor] = cor (paleta 0..10); olhos, nariz e boca são peça + paleta aleatórias. O tempo é
 * guardado como instantes (epoch em segundos), então crescimento e bem-estar seguem certos com a sala descarregada,
 * depois de um restart e de um handoff: [plantedAt] (o adubo o recua) e [lastTreatedAt] (tratar o renova).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class MonsterPlantExtraData(
    /** Ainda pode cruzar (uma vez por planta; a poção de recruzamento devolve). */
    var breedable: Boolean = true,
    /** "Pode reproduzir": outros donos podem convidar esta planta. */
    var allowBreed: Boolean = false,
    var isDead: Boolean = false,
    /** Quando morreu (epoch s); 0 viva. */
    var deathTimestamp: Long = 0,
    var rarity: Int = 0,
    var mpType: Int = 0,
    var mpColor: Int = 0,
    var mpNose: Int = 0,
    var mpNoseColor: Int = 0,
    var mpEyes: Int = 0,
    var mpEyesColor: Int = 0,
    var mpMouth: Int = 0,
    var mpMouthColor: Int = 0,
    var plantedAt: Long = 0,
    var lastTreatedAt: Long = 0,
    /** Base (epoch s) do crescimento acelerado pelo adubo (0 = sem adubo): avança 1 estágio a cada 4 s. */
    var fertilizedAt: Long = 0,
)
