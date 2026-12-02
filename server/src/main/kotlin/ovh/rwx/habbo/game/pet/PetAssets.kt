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
 * O que cada asset de mascote sabe desenhar: `<posture id>` e `<gesture id>` do XML de visualização de
 * `gordon/flash-assets-PRODUCTION-202611031958-150051680/<tipo>.swf` (tipo = índice em `pet.configuration`).
 * O de 2013 (RELEASE63-201305221112) tem os mesmos ids para os tipos que já existiam.
 *
 * Postura que o asset não tem o client não desenha: os comandos ([PetCommand.forType]) e as poses da IA saem daqui.
 */
object PetAssets {
    class Actions(postures: String, gestures: String) {
        val postures: Set<String> = postures.split(' ').filter { it.isNotBlank() }.toSet()
        val gestures: Set<String> = gestures.split(' ').filter { it.isNotBlank() }.toSet()

        fun has(posture: String) = posture in postures
    }

    private const val CLASSIC_POSTURES = "beg bnd ded eat jmp lay mv pla rdy scr sit snf spk std"
    private const val CLASSIC_GESTURES = "agr crz eyb joy mis puz sad sml srp tng wav"
    private const val SPIDER_GESTURES = "exp hng lov nrg plf que sad sml thr trd und"
    private const val ANIMAL_GESTURES = "hng plf sad sml thr trd"
    private const val PIGEON_POSTURES = "ded dnc eat eyb fly hij jmp mv pla sit slp std trj"
    private const val MONKEY_POSTURES =
        "ams beg dan ded ded-in ded-out eat eat-in eyb jmp mv pla pla-in pla-out sit sit-in sit-out slp slp-in " +
            "slp-out spk srp srp-in std swm trn"
    private const val BUNNY_POSTURES = "eat eyb mv pla slp spk std"
    private const val GNOME_POSTURES = "eat eyb lay lay-in lay-out mv scr sit std trn use ywn"

    private val byType: Map<Int, Actions> = mapOf(
        0 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // dog
        1 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // cat
        2 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // croco
        3 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // terrier
        4 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // bear
        5 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // pig
        6 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // lion
        7 to Actions(CLASSIC_POSTURES, CLASSIC_GESTURES), // rhino
        8 to Actions(
            "agr bll bll-in bnc dan ded ded-in eat eyb eyr flt flt-in htn jmp lay lay-in mv pla rdy shk spk spn std",
            SPIDER_GESTURES
        ), // spider
        9 to Actions(
            "agr ded eat eyb fll flt hit htn lay lay-in lay-out mv pla rll spk srp std stn stn-in stn-out swm",
            ANIMAL_GESTURES
        ), // turtle
        10 to Actions(PIGEON_POSTURES, SPIDER_GESTURES), // chicken
        11 to Actions("beg crk dan ded dip eat eyb jmp lay mv rlx sit std wav", "exp lov nrg que sad sml und"), // frog
        12 to Actions("ded eat flm grn hg jmp lay mv pla rll rng spk std swg trn wng", ANIMAL_GESTURES), // dragon
        13 to Actions("mv std", ""), // monster
        14 to Actions(MONKEY_POSTURES, ANIMAL_GESTURES), // monkey
        15 to Actions("eat eyb jmp jmp-in jmp-out kck lay lay-in lay-out mv std wag", ANIMAL_GESTURES), // horse
        16 to Actions(
            "agr eyb frw grw1 grw1ill grw2 grw2ill grw3 grw3ill grw4 grw4ill grw5 grw5ill grw6 grw6ill hpy ill rev rip spd std",
            "eat frw hng hpy lgh plf reb rev sad sml spd thr trd ywn"
        ), // monsterplant
        17 to Actions(BUNNY_POSTURES, ""), // bunnyeaster
        18 to Actions(BUNNY_POSTURES, ""), // bunnyevil
        19 to Actions(BUNNY_POSTURES, ""), // bunnydepressed
        20 to Actions(BUNNY_POSTURES, ""), // bunnylove
        21 to Actions(PIGEON_POSTURES, SPIDER_GESTURES), // pigeongood
        22 to Actions(PIGEON_POSTURES, SPIDER_GESTURES), // pigeonevil
        23 to Actions(MONKEY_POSTURES, ANIMAL_GESTURES), // demonmonkey
        24 to Actions("beg eat eyb htn int lay mv pla sit slp spk std", ""), // bearbaby
        25 to Actions("agr ded eat eyb htn jmp lay mv pla rdy sit spk srp std wlk", ""), // terrierbaby
        26 to Actions(GNOME_POSTURES, ""), // gnome
        27 to Actions(GNOME_POSTURES, ""), // leprechaun (asset gnome)
        28 to Actions("beg eat lay mv pla rst sit std trn use wag", ""), // kittenbaby
        29 to Actions("beg eat lay mv pla rst sit std swm trn use wag", ""), // puppybaby
        30 to Actions("beg ear eat lay mv pla rst sit std swm trn use", ""), // pigletbaby
        31 to Actions(GNOME_POSTURES, ""), // haloompa
        32 to Actions(
            "ded ded-in ded-out dnc eat jmp jmp-in jmp-out lay lay-in lay-out mv pla sit srp srp-in srp-out std swm", ""
        ), // fools
        33 to Actions("beg blk eat lay lay-in lay-out mv mv-in mv-out pla rst spk std trn use", ""), // pterosaur
        34 to Actions(
            "ams dnc eat eat-in eat-out eyb lay lay-in lay-out mv play play-in play-out sil sit sit-in sit-out spk std trn use use-in use-out",
            ANIMAL_GESTURES
        ), // velociraptor
        35 to Actions("beg blk eat eyb lay lay-in lay-out mv rmn std trn use wag wag2", ""), // cow
    )

    /** Tipo sem asset conhecido: só ficar parado e andar. */
    private val UNKNOWN = Actions("mv std", "")

    fun of(petType: Int): Actions = byType[petType] ?: UNKNOWN

    /** Dormir: deitado (`lay`), ou `slp` nos assets que têm postura própria de sono (pintinho, macaco, coelhos…). */
    fun sleepPosture(petType: Int): String? = of(petType).let {
        when {
            it.has("slp") -> "slp"
            it.has("lay") -> "lay"
            else -> null
        }
    }

    /** Gesto se o asset tiver; senão nenhum (o client ignoraria). */
    fun gesture(petType: Int, vararg preferred: String): String? = preferred.firstOrNull { it in of(petType).gestures }

    /** Poses à toa da IA (sentar, deitar, farejar, coçar), só as que o asset tem. */
    fun idlePostures(petType: Int): List<String> =
        listOf("sit", "lay", "snf", "scr", "rlx", "wag").filter { of(petType).has(it) }

    const val HORSE = 15

    /**
     * `COLOR_TAGS` do client (`private static const` no AS3, igual de 2013 a 2026): o índice é o `colortag` da paleta
     * no asset (`pet_breeds.color_tag`); o shampoo (`horse_dye_*`, "15 Beige") diz a cor pelo nome.
     */
    val COLOR_TAGS = listOf(
        "Null", "Black", "White", "Grey", "Red", "Orange", "Pink", "Green", "Lime", "Blue", "Light-Blue", "Dark-Blue",
        "Yellow", "Brown", "Dark-Brown", "Beige", "Cyan", "Purple", "Gold"
    )

    fun colorTag(colorName: String): Int? =
        COLOR_TAGS.indexOfFirst { it.equals(colorName, ignoreCase = true) }.takeIf { it > 0 }
}
