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
 * - o cavaleiro montado entra pela ponta da pista (o eixo comprido do mobi, no sentido em que ele aponta, reto ou na
 *   diagonal): o cavalo mostra a postura `jmp` e sobe em arco (`jumpingPower`) enquanto atravessa
 *   ([ovh.rwx.habbo.game.room.user.RoomPet.followRider]) e o mobi anima o resultado. Entrar de lado não é pulo;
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

    private const val BASE_POWER = 240
    private const val POWER_PER_LEVEL = 8
    private const val MAX_POWER = 400
    private const val KNOCK_POWER = 140

    /** Abaixo disto (fração da energia máxima) o cavalo cansado derruba mais. */
    private const val TIRED_ENERGY = 0.25
    private const val TIRED_PENALTY = 0.15

    fun obstacleAt(room: Room, tile: Vector2): RoomItem? =
        room.roomGamemap.getHighestItem(tile)?.takeIf { it.furnishing.interactionType == InteractionType.HORSE_OBSTACLE }

    /**
     * O passo [from] → [to] entra na pista do obstáculo? A pista é o eixo COMPRIDO do mobi (a direção em que ele
     * "aponta": 3 ladrilhos de corrida, barra e pouso); o cavalo pula andando por ela, de uma ponta à outra, e nunca de
     * lado. Vale o passo que vem de fora, anda nesse eixo (reto ou na diagonal) e cai no ladrilho da ponta de onde
     * vem. Devolve o ladrilho de pouso (logo depois da ponta oposta, na mesma fileira) ou `null` se o passo não é um
     * pulo (entrou de lado, já estava dentro ou não entrou; mobi quadrado não tem pista).
     */
    fun crossing(tiles: Collection<Vector2>, from: Vector2, to: Vector2): Vector2? {
        if (tiles.isEmpty() || to !in tiles || from in tiles) return null
        val minX = tiles.minOf { it.x }
        val maxX = tiles.maxOf { it.x }
        val minY = tiles.minOf { it.y }
        val maxY = tiles.maxOf { it.y }
        val laneAlongX = (maxX - minX) > (maxY - minY)
        if (!laneAlongX && (maxX - minX) == (maxY - minY)) return null
        val delta = if (laneAlongX) to.x - from.x else to.y - from.y
        if (delta == 0) return null
        val nearTip = if (laneAlongX) (if (delta > 0) minX else maxX) else (if (delta > 0) minY else maxY)
        if ((if (laneAlongX) to.x else to.y) != nearTip) return null
        return if (laneAlongX) Vector2(if (delta > 0) maxX + 1 else minX - 1, to.y)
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
     * Resultado de um pulo, sorteado quando o cavalo começa a entrar na pista (o `jumpingPower` do passo já precisa
     * dele) e usado quando o cavaleiro chega ([onRiderEntered]): [clean] = não derrubou a barra; [power] = o
     * `jumpingPower` dos passos sobre o obstáculo.
     */
    class Roll(val clean: Boolean, val power: Int) {
        /** Já contou (mobi animado, conquistas): um pulo vale uma vez, mesmo com vários ladrilhos de pista. */
        var scored = false
    }

    fun roll(data: PetData, random: Random = Random): Roll {
        val clean = random.nextDouble() < cleanChance(data.level, data.energy, data.maxEnergy)
        return Roll(clean, jumpingPower(data.level, clean))
    }

    /**
     * Força do arco (`jumpingPower`, ver [ovh.rwx.habbo.game.room.user.RoomEntity.jumpingPower]): o pico do pulo é
     * força/100 × passo/4 de altura, então 240 passa rente à barra e 400 a sobrevoa. Cresce com o nível (cavalo mais
     * treinado salta mais alto, [POWER_PER_LEVEL] por nível até [MAX_POWER]); quem derruba a barra só a raspa
     * ([KNOCK_POWER]).
     */
    fun jumpingPower(level: Int, clean: Boolean): Int =
        if (clean) (BASE_POWER + POWER_PER_LEVEL * (level - 1).coerceAtLeast(0)).coerceAtMost(MAX_POWER) else KNOCK_POWER

    /**
     * O cavaleiro entrou no obstáculo: usa o resultado já sorteado na entrada (ou sorteia agora, se o passo não veio
     * do cavalo), anima o mobi, conta as conquistas e, se ele ia parar em cima, manda seguir até o pouso. Roda na
     * thread da sala ([RoomItem.onEntityWalksOn]).
     */
    fun onRiderEntered(room: Room, rider: RoomUser, obstacle: RoomItem, from: Vector2, random: Random = Random) {
        val horse = rider.ridingPet ?: return
        val to = rider.currentVector3.vector2
        val landing = crossing(obstacle.affectedTiles, from, to) ?: return
        val data = horse.petData

        val clean = (horse.claimJump() ?: roll(data, random)).clean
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
