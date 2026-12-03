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

import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.util.Vector2
import kotlin.random.Random

/**
 * Pulo de cavalo nos obstáculos da linha "horse" (`obstacle_oxer*`, `obstacle_water*`, `obstacle_bush`,
 * `obstacle_fring`; 2×3, pisáveis, `interaction_type` `obstacle`):
 * - o cavaleiro montado entra no obstáculo pelo lado comprido (o passo cruza a barra): o cavalo mostra a postura `jmp`
 *   enquanto atravessa ([ovh.rwx.habbo.game.room.user.RoomPet.followRider]) e o mobi anima o resultado;
 * - estados do asset (`furniture_multistate`, conferidos nos quadros do `.nitro`): 0 parado, 1..3 derrubou (varas
 *   caindo / respingo, variações), 4 pulo limpo (brilhos). Volta a 0 depois de [RESET_TICKS];
 * - ninguém para em cima do obstáculo: quem terminaria o caminho nele segue até o ladrilho depois da barra (o
 *   Arcturus empurra quem fica nos ladrilhos do meio, `InteractionObstacle.cycle`);
 * - conquistas (guia "Conquistas | Mascotes"): todo pulo conta no `ACH_HorseJumping` do cavaleiro e no
 *   `ACH_RoomHorseJumpCount` do dono do quarto ("sediar"); pulos limpos seguidos, no `ACH_HorseConsecutiveJumpsCount`.
 *
 * A chance de pulo limpo é nossa (não há fonte da Sulake): o Arcturus sorteia o estado (≈44% limpo), o que torna os 35
 * seguidos do último nível praticamente impossíveis. Aqui ela cresce com o nível do cavalo e cai com ele cansado.
 */
object HorseJumping {
    /** Pulo limpo (brilhos); 1..3 = derrubou. */
    const val CLEAN_STATE = 4

    const val IDLE_STATE = "0"

    /** Ticks de 500 ms até o obstáculo voltar ao estado parado (as animações duram menos de 1 s). */
    const val RESET_TICKS = 4

    private const val BASE_CHANCE = 0.60
    private const val CHANCE_PER_LEVEL = 0.02
    private const val MAX_CHANCE = 0.98

    /** Abaixo disto (fração da energia máxima) o cavalo cansado derruba mais. */
    private const val TIRED_ENERGY = 0.25
    private const val TIRED_PENALTY = 0.15

    fun obstacleAt(room: Room, tile: Vector2): RoomItem? =
        room.roomGamemap.getHighestItem(tile)?.takeIf { it.furnishing.interactionType == InteractionType.HORSE_OBSTACLE }

    /**
     * O passo [from] → [to] entra no obstáculo cruzando a barra? A barra corre no eixo comprido; cruzar é andar no eixo
     * curto (reto ou na diagonal), vindo de fora. Devolve o ladrilho de pouso (logo depois do obstáculo, na mesma
     * linha do passo) ou `null` se o passo não é um pulo (entrou pela ponta, já estava dentro ou não entrou).
     */
    fun crossing(tiles: Collection<Vector2>, from: Vector2, to: Vector2): Vector2? {
        if (tiles.isEmpty() || to !in tiles || from in tiles) return null
        val minX = tiles.minOf { it.x }
        val maxX = tiles.maxOf { it.x }
        val minY = tiles.minOf { it.y }
        val maxY = tiles.maxOf { it.y }
        val acrossX = (maxX - minX) < (maxY - minY)
        val delta = if (acrossX) to.x - from.x else to.y - from.y
        if (delta == 0) return null
        return if (acrossX) Vector2(if (delta > 0) maxX + 1 else minX - 1, to.y)
        else Vector2(to.x, if (delta > 0) maxY + 1 else minY - 1)
    }

    /** Chance de pulo limpo: 62% no nível 1 até 98% no 19+, menos [TIRED_PENALTY] com pouca energia. */
    fun cleanChance(level: Int, energy: Int, maxEnergy: Int): Double {
        val base = (BASE_CHANCE + CHANCE_PER_LEVEL * level).coerceAtMost(MAX_CHANCE)
        val tired = maxEnergy > 0 && energy < maxEnergy * TIRED_ENERGY
        return if (tired) base - TIRED_PENALTY else base
    }

    /** Estado do obstáculo para o resultado: limpo = 4; derrubou = uma das variações 1..3. */
    fun stateFor(clean: Boolean, random: Random = Random): Int = if (clean) CLEAN_STATE else random.nextInt(1, CLEAN_STATE)

    /**
     * O cavaleiro entrou no obstáculo: sorteia o resultado, anima o mobi, conta as conquistas e, se ele ia parar em
     * cima, manda seguir até o pouso. Roda na thread da sala ([RoomItem.onEntityWalksOn]).
     */
    fun onRiderEntered(room: Room, rider: RoomUser, obstacle: RoomItem, from: Vector2, random: Random = Random) {
        val horse = rider.ridingPet ?: return
        val to = rider.currentVector3.vector2
        val landing = crossing(obstacle.affectedTiles, from, to) ?: return
        val data = horse.petData

        val clean = random.nextDouble() < cleanChance(data.level, data.energy, data.maxEnergy)
        obstacle.extraData = stateFor(clean, random).toString()
        obstacle.update(updateDb = false, updateClient = true)
        obstacle.requestTicks(RESET_TICKS)

        rider.horseJumpStreak = if (clean) rider.horseJumpStreak + 1 else 0
        PetAchievements.onHorseJump(rider.habboSession, room.roomData.ownerId, rider.horseJumpStreak)

        // não para em cima: quem terminaria o caminho no obstáculo pousa do outro lado (se der)
        val objective = rider.objectiveVector2
        if ((objective == null || objective in obstacle.affectedTiles) && !room.roomGamemap.isBlocked(landing)) {
            rider.moveTo(landing.x, landing.y)
        }
    }
}
