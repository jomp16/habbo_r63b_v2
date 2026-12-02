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

/**
 * Falas do mascote (`pet.vocals.<tipo>.<CATEGORIA>.<n>` do external_flash_texts do hotel, já no idioma dele; hoje o
 * gamedata tem para o cavalo e a vaca). As categorias são as mesmas da tabela `pet_vocals` do Arcturus/Morningstar.
 * Tipo sem frases não fala (o cachorro e os outros clássicos só fazem a pose `spk`).
 */
class PetVocals(private val byType: Map<Int, Map<Category, List<String>>>) {
    enum class Category {
        DISOBEY, DRINKING, EATING, GENERIC_HAPPY, GENERIC_NEUTRAL, GENERIC_SAD, GREET_OWNER, HUNGRY, LEVEL_UP, MUTED,
        PLAYFUL, PLAYING, SLEEPING, THIRSTY, TIRED, UNKNOWN_COMMAND
    }

    val size: Int get() = byType.values.sumOf { it.values.sumOf(List<String>::size) }

    fun random(petType: Int, category: Category): String? = byType[petType]?.get(category)?.randomOrNull()

    companion object {
        private val KEY = Regex("^pet\\.vocals\\.(\\d+)\\.([A-Z_]+)\\.\\d+$")

        /** De pares chave/valor do external_flash_texts (as outras chaves são ignoradas). */
        fun fromTexts(texts: Map<String, String>): PetVocals {
            val result = HashMap<Int, MutableMap<Category, MutableList<String>>>()
            texts.forEach { (key, value) ->
                val match = KEY.matchEntire(key) ?: return@forEach
                val category = Category.entries.firstOrNull { it.name == match.groupValues[2] } ?: return@forEach
                if (value.isBlank()) return@forEach
                result.getOrPut(match.groupValues[1].toInt()) { HashMap() }.getOrPut(category) { ArrayList() } += value
            }
            return PetVocals(result)
        }
    }
}
