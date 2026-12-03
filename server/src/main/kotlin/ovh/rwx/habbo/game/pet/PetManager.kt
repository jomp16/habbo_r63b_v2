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

import org.slf4j.LoggerFactory
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.game.gamedata.ExternalVariables
import ovh.rwx.habbo.kotlin.urlUserAgent

class PetManager {
    private val log = LoggerFactory.getLogger(javaClass)

    var breeds: Map<Int, List<PetBreed>> = emptyMap()
        private set

    /** Texto do chat → comando de treino (ver [PetCommandWords]). */
    @Volatile
    var commandWords: PetCommandWords = PetCommandWords(emptyMap())
        private set

    /** Falas por tipo e categoria (ver [PetVocals]). */
    @Volatile
    var vocals: PetVocals = PetVocals(emptyMap())
        private set

    /** Cores e chances do cruzamento nas caixas de criação (ver [PetBreeding]). */
    @Volatile
    var breeding: PetBreeding = PetBreeding(emptyList(), emptyList())
        private set

    fun load() {
        breeds = PetDao.getPetBreeds()
        breeding = PetBreeding(PetDao.getBreedingRaces(), PetDao.getBreedingRarities())
        log.info("Loaded {} pet breeding colors", breeding.size)
        val texts = loadPetTexts()
        commandWords = PetCommandWords(
            texts.mapNotNull { (key, value) ->
                key.removePrefix(COMMAND_PREFIX).takeIf { key.startsWith(COMMAND_PREFIX) }?.toIntOrNull()?.let { it to value }
            }.toMap()
        )
        vocals = PetVocals.fromTexts(texts)

        log.info("Loaded {} pet breed types with {} total breeds", breeds.size, breeds.values.sumOf { it.size })
        log.info("Loaded {} pet command words and {} pet vocals", commandWords.size, vocals.size)
    }

    /**
     * `pet.command.<id>` e `pet.vocals.*` do external_flash_texts que os clients recebem (URL `external.texts.txt` das
     * external variables): o texto que o painel de treino fala no chat e as falas dos mascotes. Sem ele, valem as
     * palavras de [PetCommand] e ninguém fala. Bloqueia (rede): roda no carregamento do jogo, fora do Netty.
     */
    private fun loadPetTexts(): Map<String, String> {
        val url = ExternalVariables.snapshot()?.get(TEXTS_KEY)?.takeIf { it.isNotBlank() } ?: run {
            log.warn("{} not found in external variables: pet commands use the built-in words", TEXTS_KEY)
            return emptyMap()
        }

        return runCatching {
            val connection = urlUserAgent(url).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
            }
            connection.inputStream.bufferedReader().useLines { lines ->
                lines.mapNotNull { line ->
                    if (!line.startsWith(COMMAND_PREFIX) && !line.startsWith(VOCALS_PREFIX)) return@mapNotNull null
                    val separator = line.indexOf('=')
                    if (separator <= 0) return@mapNotNull null
                    line.substring(0, separator).trim() to line.substring(separator + 1).trim()
                }.toMap()
            }
        }.onFailure {
            log.warn("Could not read pet texts from {}: using the built-in command words", url, it)
        }.getOrDefault(emptyMap())
    }

    /** Raça do asset para a paleta (cavalo: 1-4); 0 quando a paleta não está em `pet_breeds`. */
    fun breedOf(petType: Int, paletteId: Int): Int =
        breeds[petType]?.firstOrNull { it.paletteId == paletteId }?.breedId ?: 0

    /** Shampoo: a paleta da cor [colorName] que mantém a raça atual; `null` se não houver paleta dessa cor. */
    fun paletteForColor(petType: Int, currentPalette: Int, colorName: String): Int? =
        paletteForColor(breeds[petType].orEmpty(), currentPalette, colorName)

    fun getBreedsForType(productCode: String): List<PetBreed>? {
        val petType = extractPetType(productCode) ?: return null
        return breeds[petType]
    }

    fun extractPetType(productCode: String): Int? {
        // "a0 pet0" → 0, "a0 pet15" → 15
        val idx = productCode.indexOf("pet")
        if (idx == -1) return null
        return productCode.substring(idx + 3).toIntOrNull()
    }

    companion object {
        /** Shampoo, regra pura: paleta com o `color_tag` da cor e a mesma raça da paleta atual. */
        fun paletteForColor(typeBreeds: List<PetBreed>, currentPalette: Int, colorName: String): Int? {
            val colorTag = PetAssets.colorTag(colorName) ?: return null
            val breed = typeBreeds.firstOrNull { it.paletteId == currentPalette }?.breedId
            return typeBreeds.firstOrNull { it.colorTag == colorTag && (breed == null || it.breedId == breed) }?.paletteId
        }

        private const val TEXTS_KEY = "external.texts.txt"
        private const val COMMAND_PREFIX = "pet.command."
        private const val VOCALS_PREFIX = "pet.vocals."
        private const val TIMEOUT_MS = 15_000
    }
}
