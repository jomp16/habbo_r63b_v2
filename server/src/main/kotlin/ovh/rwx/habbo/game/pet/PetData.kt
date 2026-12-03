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

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.*
import ovh.rwx.habbo.database.user.UserInformationDao

data class PetData(
    val id: Int,
    val userId: Int,
    var roomId: Int,
    val name: String,
    /** Paleta do asset (o shampoo do cavalo troca). */
    var race: Int,
    val type: Int,
    val color: String,
    var happiness: Int,
    var experience: Int,
    var energy: Int,
    var hunger: Int,
    var thirst: Int,
    var respect: Int,
    val createdAt: Long,
    var x: Int,
    var y: Int,
    var z: Double,
    var rot: Int,
    var extraDataJson: String = "{}"
) : IHabboResponseSerialize {
    val ownerName: String by lazy { UserInformationDao.getUserInformationById(userId)?.username ?: "" }

    /** Nível de treino (XP); a planta monstro não treina: o nível dela é o estágio de crescimento (1..7). */
    val level: Int
        get() = monsterPlantData?.let { MonsterPlants.level(it, System.currentTimeMillis() / 1000) }
            ?: PetLevel.getLevel(experience)

    /** Nível máximo no PetInfo: 7 para a planta (o client só deixa cruzar com `level == levelMax`). */
    val maxLevel: Int get() = if (isMonsterPlant) MonsterPlants.ADULT_LEVEL else PetLevel.MAX_LEVEL

    /** Raridade (0..11) da planta; os outros tipos mandam 1, como antes. */
    val rarityLevel: Int get() = monsterPlantData?.rarity ?: 1

    val experienceGoal: Int get() = PetLevel.getExperienceGoal(level)

    val maxEnergy: Int get() = PetLevel.getMaxEnergy(level)

    val age: Int
        get() {
            val now = System.currentTimeMillis() / 1000
            return ((now - createdAt) / 86400).toInt()
        }

    val look: String get() = "$type $race $color"

    val isHorse: Boolean get() = type == PetAssets.HORSE

    val isMonsterPlant: Boolean get() = type == MonsterPlants.TYPE

    /** Alguém está montado (só em memória; o cavaleiro fica no [ovh.rwx.habbo.game.room.user.RoomPet]). */
    @Volatile
    var ridden: Boolean = false

    // Lazy-parsed typed extra data
    val horseData: HorseExtraData? by lazy {
        if (!isHorse) null else mapper.readValue(extraDataJson.ifBlank { "{}" })
    }

    val monsterPlantData: MonsterPlantExtraData? by lazy {
        if (!isMonsterPlant) null else mapper.readValue(extraDataJson.ifBlank { "{}" })
    }

    /** Partes customizadas da figura (camada, peça, paleta): crina, rabo e sela do cavalo; forma, cor e rosto da planta. */
    val customParts: List<Triple<Int, Int, Int>>
        get() = horseData?.customParts() ?: monsterPlantData?.let { MonsterPlants.customParts(it) }.orEmpty()

    /** Figura em string (UsersMessageEvent): "tipo paleta cor [N camada peça paleta ...]". */
    val figureString: String
        get() {
            val parts = customParts
            if (parts.isEmpty()) return look
            return "$look ${parts.size} " + parts.joinToString(" ") { "${it.first} ${it.second} ${it.third}" }
        }

    fun serializeExtraData(): String = when {
        isHorse -> horseData?.let { mapper.writeValueAsString(it) } ?: "{}"
        isMonsterPlant -> monsterPlantData?.let { mapper.writeValueAsString(it) } ?: "{}"
        else -> "{}"
    }

    override fun serializeHabboResponse(habboResponse: HabboResponse, vararg params: Any) {
        habboResponse.apply {
            writeInt(id)
            writeUTF(name)

            writePetFigureData()

            if (isVersionAtLeast(2012, 4, 30)) {
                writeInt(level)
            }

            if (isAir && isVersionAtLeast(2026, 5, 18)) {
                writeInt(monsterPlantData?.rarity ?: 0) // rarityLevel
            }
        }
    }


    /** Figura do mascote no formato da release (inventário, compra, aviso de nível). */
    fun HabboResponse.writePetFigureData() {
        // Pré-2011: Protocolo legado baseado em string de look
        if (isVersionBefore(2011, 2, 15)) {
            writeUTF(look)
            if (isVersionAtLeast(2009, 11, 13)) {
                writeInt(type)
            }
            return
        }

        // Base comum a partir de 2011-02-15
        writeInt(type)
        writeInt(race)
        writeUTF(color)

        // A partir de 2011-09-14 foi adicionado o breedId antes das partes customizadas
        if (isVersionAtLeast(2011, 9, 14)) {
            writeInt(if (isHorse) HabboServer.habboGame.petManager.breedOf(type, race) else 0)
        }

        // A partir de 2011-09-08 foi introduzido o count de custom parts: (camada, peça, paleta)
        if (isVersionAtLeast(2011, 9, 8)) {
            val parts = customParts
            writeInt(parts.size)
            parts.forEach { (layer, part, palette) ->
                writeInt(layer)
                writeInt(part)
                writeInt(palette)
            }
        }
    }

    companion object {
        private val mapper = jacksonObjectMapper()

        /** JSON do `extra_data` (para montar o [extraDataJson] de um mascote novo antes do primeiro acesso aos dados). */
        fun encodeExtraData(data: Any): String = mapper.writeValueAsString(data)
    }
}

object PetLevel {
    private val experienceThresholds = intArrayOf(
        100, 200, 400, 600, 900, 1300, 1800, 2400, 3200,
        4300, 5700, 7600, 10100, 13300, 17500, 23000, 30200, 39600, 51900
    )

    const val MAX_LEVEL = 20
    const val MAX_HAPPINESS = 100

    /** Fome e sede vão de 0 (satisfeito) a [MAX_NEED] (faminto/sedento). */
    const val MAX_NEED = 100

    /** Limiares de XP por nível (o client mostra em `skillTresholds` desde 2012-02). */
    val thresholds: List<Int> get() = experienceThresholds.toList()

    /** Energia cresce com o nível: um mascote treinado aguenta mais comandos antes de cansar. */
    fun getMaxEnergy(level: Int): Int = 100 + (level.coerceIn(1, MAX_LEVEL) - 1) * 20

    fun getLevel(experience: Int): Int {
        for (i in experienceThresholds.indices) {
            if (experience < experienceThresholds[i]) return i + 1
        }
        return MAX_LEVEL
    }

    fun getExperienceGoal(level: Int): Int {
        val index = (level - 1).coerceIn(experienceThresholds.indices)
        return experienceThresholds[index]
    }
}
