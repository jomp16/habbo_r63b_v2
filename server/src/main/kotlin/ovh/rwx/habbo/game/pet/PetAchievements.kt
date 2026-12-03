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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.game.user.HabboSession

/**
 * Gatilhos de conquistas de mascote. O dono do mascote pode estar offline (o progresso vai ao banco), então tudo roda
 * em IO, fora das threads de rede e de sala.
 *
 * Regras conferidas com o guia "Como upar conquistas de Mascotes" (fansite, 2026), sobre o Habbo oficial:
 * - RespectGiver: quem acaricia ganha mesmo no próprio mascote; RespectReceiver só com carinho de OUTRO jogador;
 * - Feeding: os pontos vão ao dono da COMIDA (não do mascote) e são a energia que ela deu ("pontos de comida");
 * - LevelUp: níveis treinados (o nível 1 já vem: até 19 por mascote);
 * - Breeders: filhotes da espécie em cores diferentes, comprados ou cruzados;
 * - HorseRent: alguém monta no seu cavalo.
 */
object PetAchievements {
    /** Filhote → grupo "Criador de ..." (tipos do [PetAssets]). */
    val BREEDER_GROUPS: Map<Int, String> = mapOf(
        24 to "ACH_BearBreeder", // bearbaby
        25 to "ACH_TerrierBreeder", // terrierbaby
        28 to "ACH_CatBreeder", // kittenbaby
        29 to "ACH_DogBreeder", // puppybaby
        30 to "ACH_PigBreeder", // pigletbaby
    )

    private fun progressOwner(ownerId: Int, name: String, amount: Int, accumulate: Boolean = true) {
        HabboServer.applicationScope.launch(Dispatchers.IO) {
            HabboServer.habboGame.achievementManager.progress(
                HabboServer.habboSessionManager.getHabboSessionById(ownerId), ownerId, name, amount, accumulate
            )
        }
    }

    /** Mascote comprado: +1 no ACH_PetLover; filhote, recontagem das cores dele (o mesmo que o backfill faz). */
    fun onPetAcquired(ownerId: Int, petType: Int) {
        progressOwner(ownerId, "ACH_PetLover", 1)
        BREEDER_GROUPS[petType]?.let { group ->
            HabboServer.applicationScope.launch(Dispatchers.IO) {
                HabboServer.habboGame.achievementManager.progress(
                    HabboServer.habboSessionManager.getHabboSessionById(ownerId), ownerId, group,
                    PetDao.countDistinctRaces(ownerId, petType), accumulate = false
                )
            }
        }
    }

    /**
     * Filhote nascido numa caixa de criação: só a recontagem de cores do `ACH_*Breeder` (o cruzado não conta no
     * ACH_PetLover). A contagem lê o banco, então entra na fila do próprio filhote, depois do INSERT dele.
     */
    fun onPetBred(ownerId: Int, baby: PetData) {
        val group = BREEDER_GROUPS[baby.type] ?: return
        WriteBehindManager.queue(WriteKey.pet(baby.id)) {
            HabboServer.applicationScope.launch(Dispatchers.IO) {
                HabboServer.habboGame.achievementManager.progress(
                    HabboServer.habboSessionManager.getHabboSessionById(ownerId), ownerId, group,
                    PetDao.countDistinctRaces(ownerId, baby.type), accumulate = false
                )
            }
        }
    }

    /** Carinho: quem dá sempre ganha (até no próprio mascote); o dono só ganha quando o carinho é de outra pessoa. */
    fun onPetRespected(giver: HabboSession, petData: PetData) {
        progressOwner(giver.userInformation.id, "ACH_PetRespectGiver", 1)
        if (petData.userId != giver.userInformation.id) progressOwner(petData.userId, "ACH_PetRespectReceiver", 1)
    }

    /** Uma porção comida: [points] = energia que a comida deu ao mascote, para o dono da comida. */
    fun onPetFed(foodOwnerId: Int, points: Int) {
        if (foodOwnerId > 0 && points > 0) progressOwner(foodOwnerId, "ACH_PetFeeding", points)
    }

    /** O mascote subiu de nível: o dono acumula os níveis treinados. */
    fun onPetLevelUp(petData: PetData, oldLevel: Int) {
        val gained = petData.level - oldLevel
        if (gained > 0) progressOwner(petData.userId, "ACH_PetLevelUp", gained)
    }

    /** Outra pessoa montou no cavalo: o dono ganha (o dono montando no próprio não conta). */
    fun onHorseMounted(riderId: Int, petData: PetData) {
        if (riderId != petData.userId) progressOwner(petData.userId, "ACH_HorseRent", 1)
    }

    /**
     * Pulo num obstáculo: o cavaleiro conta todo pulo (ACH_HorseJumping) e a sequência de limpos
     * (ACH_HorseConsecutiveJumpsCount, valor absoluto: só sobe); o dono do quarto "sedia" o pulo
     * (ACH_RoomHorseJumpCount), mesmo offline. O cavaleiro está online: vai direto, como o ACH_LegDay.
     */
    fun onHorseJump(rider: HabboSession, roomOwnerId: Int, cleanStreak: Int) {
        val manager = HabboServer.habboGame.achievementManager
        manager.progress(rider, "ACH_HorseJumping", 1)
        if (cleanStreak > 0) manager.progress(rider, "ACH_HorseConsecutiveJumpsCount", cleanStreak, accumulate = false)
        if (roomOwnerId > 0) progressOwner(roomOwnerId, "ACH_RoomHorseJumpCount", 1)
    }

    // region Planta monstro (níveis do habbonews 2023-08 = os do banco)

    /** Quem trata a planta (qualquer pessoa): ACH_MonsterPlantTreater. */
    fun onPlantTreated(treater: HabboSession) {
        progressOwner(treater.userInformation.id, "ACH_MonsterPlantTreater", 1)
    }

    /** A planta morreu (o dono pode estar offline, ou a sala ter ficado descarregada): ACH_MonsterPlantGardenOfDeath. */
    fun onPlantDied(ownerId: Int) = progressOwner(ownerId, "ACH_MonsterPlantGardenOfDeath", 1)

    /** Revitalizador usado: ACH_MonsterPlantHealer de quem usou (o dono). */
    fun onPlantRevived(user: HabboSession) = progressOwner(user.userInformation.id, "ACH_MonsterPlantHealer", 1)

    /** Cada dono que participou de um cruzamento: ACH_MonsterPlantBreeder. */
    fun onPlantBred(ownerId: Int) = progressOwner(ownerId, "ACH_MonsterPlantBreeder", 1)

    /** Ficou sem semente no cruzamento: ACH_MonsterPlantUnluckyGardener. */
    fun onPlantBreedFailed(ownerId: Int) = progressOwner(ownerId, "ACH_MonsterPlantUnluckyGardener", 1)

    /** Formas e cores diferentes vivas no quarto (valor absoluto: só sobe). */
    fun onPlantCollection(ownerId: Int, shapes: Int, colors: Int) {
        progressOwner(ownerId, "ACH_MonsterPlantShapeCollector", shapes, accumulate = false)
        progressOwner(ownerId, "ACH_MonsterPlantColorCollector", colors, accumulate = false)
    }

    // endregion

    /** Níveis treinados de todos os mascotes: o nível 1 vem de graça, então cada um conta `nível - 1`. */
    fun trainedLevels(experiences: List<Int>): Int = experiences.sumOf { PetLevel.getLevel(it) - 1 }

    /** Melhor contagem de formas e cores distintas vivas do usuário em um mesmo quarto (backfill dos colecionadores). */
    fun bestPlantCollection(plantsByRoom: Map<Int, List<MonsterPlantExtraData>>): Pair<Int, Int> {
        var maxShapes = 0
        var maxColors = 0
        for (plants in plantsByRoom.values) {
            maxShapes = maxOf(maxShapes, MonsterPlants.distinctShapes(plants))
            maxColors = maxOf(maxColors, MonsterPlants.distinctColors(plants))
        }
        return maxShapes to maxColors
    }

    /**
     * Backfill no login (já em IO): o que deriva dos mascotes no banco. `accumulate = false` só sobe, então nunca
     * desfaz o que os gatilhos ao vivo somaram.
     */
    fun backfill(session: HabboSession) {
        val manager = HabboServer.habboGame.achievementManager
        val userId = session.userInformation.id
        manager.progress(session, "ACH_PetLover", PetDao.countPetsByUserId(userId), accumulate = false)
        manager.progress(session, "ACH_PetLevelUp", trainedLevels(PetDao.getExperiencesByUserId(userId)), accumulate = false)
        BREEDER_GROUPS.forEach { (type, group) ->
            manager.progress(session, group, PetDao.countDistinctRaces(userId, type), accumulate = false)
        }
        val plantsByRoom = PetDao.getPlacedMonsterPlantsByUserId(userId)
            .groupBy({ it.roomId }, { it.monsterPlantData })
            .mapValues { (_, list) -> list.filterNotNull() }
        val (shapes, colors) = bestPlantCollection(plantsByRoom)
        if (shapes > 0) manager.progress(session, "ACH_MonsterPlantShapeCollector", shapes, accumulate = false)
        if (colors > 0) manager.progress(session, "ACH_MonsterPlantColorCollector", colors, accumulate = false)
    }
}
