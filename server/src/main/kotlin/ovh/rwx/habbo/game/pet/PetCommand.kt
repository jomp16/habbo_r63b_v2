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

import java.text.Normalizer
import java.util.Locale

/**
 * Comandos de treino. [id] é o do client (`pet.command.<id>` no external_flash_texts; o botão do painel de treino
 * fala no chat "<nome do mascote> <texto localizado>", e o client pede a lista por `PET_COMMANDS`).
 *
 * [levelRequired] e [experience]: tabela `pet_commands_data` do dump-base do Arcturus 3.0 (prior art; a Sulake não
 * publica). [energyCost] é do servidor (o Arcturus guarda 0): todo comando obedecido cansa.
 *
 * Quais tipos entendem cada comando sai do asset ([PetAssets]): o comando exige uma das posturas de [anyOf] (vazio =
 * comando de movimento, vale para todos). Conferido com a única lista por tipo do Arcturus (dragão): mesma lista.
 * [posture] é a pose que o comando faz, quando é uma pose simples.
 */
enum class PetCommand(
    val id: Int,
    val levelRequired: Int,
    val experience: Int,
    val energyCost: Int,
    val anyOf: List<String>,
    val posture: String?,
    /** Palavras aceitas quando o external_flash_texts não pôde ser lido (pt-BR do hotel + inglês do Arcturus). */
    vararg val fallbackWords: String
) {
    FREE(0, 1, 5, 0, emptyList(), null, "livre", "free"),
    SIT(1, 1, 5, 3, listOf("sit"), "sit", "senta", "sit"),
    DOWN(2, 2, 10, 3, listOf("lay"), "lay", "deita", "down"),
    HERE(3, 2, 10, 4, emptyList(), null, "vem", "here"),
    BEG(4, 2, 10, 5, listOf("beg"), "beg", "pede", "beg"),
    PLAY_DEAD(5, 3, 15, 5, listOf("ded"), "ded", "finge de morto", "play dead"),
    STAY(6, 4, 10, 4, emptyList(), null, "fica", "stay"),
    FOLLOW(7, 5, 15, 6, emptyList(), null, "segue", "follow"),
    STAND(8, 6, 15, 2, listOf("std"), null, "parado", "stand"),
    JUMP(9, 6, 15, 8, listOf("jmp"), "jmp", "pula", "jump"),
    SPEAK(10, 7, 10, 6, listOf("spk"), "spk", "fala", "speak"),
    PLAY(11, 8, 5, 8, listOf("pla"), "pla", "brinca", "play"),
    SILENT(12, 8, 5, 4, listOf("spk"), null, "cala", "silent"),
    NEST(13, 5, 5, 4, listOf("lay", "slp"), null, "descansa", "nest"),
    DRINK(14, 4, 5, 4, listOf("eat"), null, "bebe", "drink"),
    FOLLOW_LEFT(15, 15, 15, 8, emptyList(), null, "esquerda", "follow left"),
    FOLLOW_RIGHT(16, 15, 15, 8, emptyList(), null, "direita", "follow right"),
    PLAY_FOOTBALL(17, 10, 5, 10, listOf("rdy"), null, "jogar futebol", "play football"),
    BOUNCE(19, 9, 5, 6, listOf("bnc"), "bnc", "saltar", "bounce"),
    FLAT(20, 11, 5, 4, listOf("flt"), "flt", "deitar", "flat"),
    DANCE(21, 12, 5, 8, listOf("dan"), "dan", "dançar", "dance"),
    SPIN(22, 10, 5, 6, listOf("spn", "trn"), null, "girar", "spin"),
    RELAX(27, 13, 5, 2, listOf("rlx"), "rlx", "relaxa", "relax"),
    CROAK(28, 14, 5, 4, listOf("crk"), "crk", "coacha", "croak"),
    DIP(29, 14, 5, 6, listOf("dip"), "dip", "treme", "dip"),
    WAVE(30, 5, 5, 4, listOf("wav"), "wav", "onda", "wave"),
    CHICKEN_DANCE(33, 7, 5, 8, listOf("dnc"), "dnc", "dança dança", "chicken dance"),
    TRIPLE_JUMP(34, 9, 5, 10, listOf("trj"), "trj", "salto triplo", "triple jump"),
    SPREAD_WINGS(35, 8, 5, 6, listOf("wng"), "wng", "abrir asas", "spread wings"),
    BREATHE_FIRE(36, 10, 5, 10, listOf("flm"), "flm", "soprar fogo", "breathe fire"),
    HANG(37, 12, 5, 6, listOf("hg"), "hg", "segurar", "hang"),
    TORCH(38, 6, 5, 6, listOf("grn"), "grn", "acender", "torch"),
    ROLL(41, 10, 5, 6, listOf("rll"), "rll", "rolar", "roll"),
    RING_OF_FIRE(42, 20, 5, 15, listOf("rng"), "rng", "anel de fogo", "ring of fire"),
    WAG_TAIL(44, 4, 5, 3, listOf("wag"), "wag", "sacudir rabo", "wag tail"),

    /**
     * "Cruzar": vai até a caixa de criação da espécie e sobe nela ([PetBreeding]). Só as 5 espécies que têm caixa; o
     * client mostra o botão no menu do mascote (e no painel de treino) se `nest.breeding.<espécie>.enabled`.
     */
    BREED(46, 1, 0, 0, emptyList(), null, "cruzar", "breed");

    /** O asset do tipo tem o necessário para este comando. */
    fun availableFor(petType: Int): Boolean {
        // a planta monstro não treina (o client nem mostra o "Treinar")
        if (petType == MonsterPlants.TYPE) return false
        if (this == BREED) return PetBreeding.canBreed(petType)
        val actions = PetAssets.of(petType)
        return anyOf.isEmpty() || anyOf.any { actions.has(it) }
    }

    /** Pose que o tipo faz para este comando; "girar" usa `spn` na aranha e `trn` no dragão e no macaco. */
    fun postureFor(petType: Int): String? =
        if (this == SPIN) anyOf.firstOrNull { PetAssets.of(petType).has(it) } else posture

    companion object {
        private val byId = entries.associateBy { it.id }

        fun fromId(id: Int): PetCommand? = byId[id]

        /** Comandos que o tipo de mascote entende, na ordem dos botões do painel. */
        fun forType(petType: Int): List<PetCommand> = entries.filter { it.availableFor(petType) }

        /** Texto como o client compara: sem acento, minúsculo, um espaço entre palavras. */
        fun normalize(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .trim()
            .replace(Regex("\\s+"), " ")
    }
}

/**
 * Texto do chat → comando. Montado no boot a partir de `pet.command.<id>` do external_flash_texts (é o texto que o
 * painel de treino manda) e completado pelas [PetCommand.fallbackWords]. A mesma palavra pode servir a mais de um
 * comando (no pt-BR, "girar" é o 22 e o 40): vale o que o mascote entende.
 */
class PetCommandWords(localized: Map<Int, String>) {
    private val byWord: Map<String, Set<PetCommand>> = buildMap<String, MutableSet<PetCommand>> {
        fun add(word: String, command: PetCommand) {
            val key = PetCommand.normalize(word)
            if (key.isNotEmpty()) getOrPut(key) { linkedSetOf() } += command
        }
        localized.forEach { (id, text) -> PetCommand.fromId(id)?.let { add(text, it) } }
        PetCommand.entries.forEach { command -> command.fallbackWords.forEach { add(it, command) } }
    }

    val size: Int get() = byWord.size

    /** Comando do texto que o tipo de mascote entende (`null` se a palavra não é comando dele). */
    fun find(text: String, petType: Int): PetCommand? =
        byWord[PetCommand.normalize(text)]?.firstOrNull { it.availableFor(petType) }
}
