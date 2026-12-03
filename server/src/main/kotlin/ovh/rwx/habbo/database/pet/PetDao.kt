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

package ovh.rwx.habbo.database.pet

import ovh.rwx.habbo.game.pet.PetBreed
import ovh.rwx.habbo.game.pet.PetBreedingRace
import ovh.rwx.habbo.game.pet.PetBreedingRarity
import ovh.rwx.habbo.game.pet.PetData

import ovh.rwx.habbo.database.sequence.HiLoSequence
import ovh.rwx.habbo.database.writebehind.WriteBehindManager
import ovh.rwx.habbo.database.writebehind.WriteKey
import ovh.rwx.habbo.database.*
import org.slf4j.LoggerFactory

object PetDao {
    private val log = LoggerFactory.getLogger(javaClass)
    val petSequence = HiLoSequence("users_pets", blockSize = 100)

    const val ORIGIN_CATALOG = "catalog"
    const val ORIGIN_BREEDING = "breeding"

    /** Planta monstro plantada de uma semente (não conta no ACH_PetLover, que é só a Habbo Loja). */
    const val ORIGIN_SEED = "seed"

    /** Some de vez (planta monstro compostada). */
    fun deletePet(petId: Int) = WriteBehindManager.queue(WriteKey.pet(petId)) {
        db { update("DELETE FROM `users_pets` WHERE `id` = :id", mapOf("id" to petId)) }
    }

    fun getPetBreeds(): Map<Int, List<PetBreed>> = db {
        query<PetBreed>("SELECT * FROM `pet_breeds` ORDER BY `pet_type`, `breed_id`, `palette_id`")
            .groupBy { it.petType }
    }

    /** Cores que o cruzamento pode dar e a raridade de cada uma (V44). */
    fun getBreedingRaces(): List<PetBreedingRace> = db {
        query<PetBreedingRace>("SELECT * FROM `pet_breeding_races` ORDER BY `pet_type`, `breed_id`")
    }

    /** Chance de cada raridade nos níveis 1 e 20 (V44). */
    fun getBreedingRarities(): List<PetBreedingRarity> = db {
        query<PetBreedingRarity>("SELECT * FROM `pet_breeding_rarities` ORDER BY `rarity_level`")
    }

    /**
     * Mascote novo, no inventário. [origin]: [ORIGIN_CATALOG] (Habbo Loja) ou [ORIGIN_BREEDING] (filhote de caixa de
     * criação), coluna da V42.
     */
    fun insertPet(userId: Int, name: String, type: Int, race: Int, color: String, origin: String = ORIGIN_CATALOG): PetData {
        val petId = petSequence.nextId()
        val pet = PetData(
            id = petId,
            userId = userId,
            roomId = 0,
            name = name,
            race = race,
            type = type,
            color = color,
            happiness = 100,
            experience = 0,
            energy = 100,
            hunger = 0,
            thirst = 0,
            respect = 0,
            createdAt = System.currentTimeMillis() / 1000,
            x = 0,
            y = 0,
            z = 0.0,
            rot = 0,
        )
        WriteBehindManager.queue(WriteKey.pet(petId)) {
            db {
                update(
                    "INSERT INTO `users_pets` (`id`, `user_id`, `name`, `type`, `race`, `color`, `origin`) VALUES (:id, :user_id, :name, :type, :race, :color, :origin)",
                    mapOf("id" to petId, "user_id" to userId, "name" to name, "type" to type, "race" to race, "color" to color, "origin" to origin)
                )
            }
        }
        return pet
    }

    fun getPetById(petId: Int): PetData? = db {
        queryOne<PetDataDto>(
            "SELECT * FROM `users_pets` WHERE `id` = :id",
            mapOf("id" to petId)
        )?.toDomain()
    }

    fun getPetsByRoomId(roomId: Int): List<PetData> = db {
        query<PetDataDto>(
            "SELECT * FROM `users_pets` WHERE `room_id` = :room_id",
            mapOf("room_id" to roomId)
        ).map { it.toDomain() }
    }

    fun getPetsByUserId(userId: Int): List<PetData> = db {
        query<PetDataDto>(
            "SELECT * FROM `users_pets` WHERE `user_id` = :user_id AND `room_id` IS NULL",
            mapOf("user_id" to userId)
        ).map { it.toDomain() }
    }

    /**
     * Mascotes do usuário comprados na Habbo Loja, no inventário ou em salas (backfill de ACH_PetLover: filhote de
     * cruzamento e mascote de pack não contam; `origin`, V42).
     */
    fun countPetsByUserId(userId: Int): Int = db {
        queryOne<Int>(
            "SELECT COUNT(*) FROM `users_pets` WHERE `user_id` = :user_id AND `origin` = 'catalog'",
            mapOf("user_id" to userId)
        ) ?: 0
    }

    /** Experiência de cada mascote do usuário (backfill de ACH_PetLevelUp: os níveis treinados de cada um). */
    fun getExperiencesByUserId(userId: Int): List<Int> = db {
        query<Int>(
            "SELECT `experience` FROM `users_pets` WHERE `user_id` = :user_id",
            mapOf("user_id" to userId)
        )
    }

    /** Cores (raças) diferentes que o usuário tem de um tipo de mascote (ACH_*Breeder, filhotes de várias cores). */
    fun countDistinctRaces(userId: Int, type: Int): Int = db {
        queryOne<Int>(
            "SELECT COUNT(DISTINCT `race`) FROM `users_pets` WHERE `user_id` = :user_id AND `type` = :type",
            mapOf("user_id" to userId, "type" to type)
        ) ?: 0
    }

    /** Plantas monstro do usuário colocadas em salas (backfill de ACH_MonsterPlantShape/ColorCollector). */
    fun getPlacedMonsterPlantsByUserId(userId: Int): List<PetData> = db {
        query<PetDataDto>(
            "SELECT * FROM `users_pets` WHERE `user_id` = :user_id AND `type` = :type AND `room_id` IS NOT NULL",
            mapOf("user_id" to userId, "type" to ovh.rwx.habbo.game.pet.MonsterPlants.TYPE)
        ).map { it.toDomain() }
    }

    fun savePet(pet: PetData) = WriteBehindManager.queue(WriteKey.pet(pet.id)) {
        db {
        update(
            """UPDATE `users_pets` SET 
                `room_id` = :room_id, `race` = :race, `experience` = :experience, `energy` = :energy,
                `happiness` = :happiness, `hunger` = :hunger, `thirst` = :thirst,
                `respect` = :respect, `x` = :x, `y` = :y, `z` = :z, `rot` = :rot,
                `extra_data` = :extra_data
                WHERE `id` = :id""",
            mapOf(
                "id" to pet.id,
                "room_id" to if (pet.roomId == 0) null else pet.roomId,
                "race" to pet.race,
                "experience" to pet.experience,
                "energy" to pet.energy,
                "happiness" to pet.happiness,
                "hunger" to pet.hunger,
                "thirst" to pet.thirst,
                "respect" to pet.respect,
                "x" to pet.x,
                "y" to pet.y,
                "z" to pet.z,
                "rot" to pet.rot,
                "extra_data" to pet.serializeExtraData()
            )
        )
    }
}
}


data class PetDataDto(
    val id: Int,
    val userId: Int,
    val roomId: Int? = 0,
    val name: String,
    val race: Int,
    val type: Int,
    val color: String,
    val happiness: Int = 100,
    val experience: Int = 0,
    val energy: Int = 100,
    val hunger: Int = 0,
    val thirst: Int = 0,
    val respect: Int = 0,
    val createdAt: java.sql.Timestamp,
    val x: Int = 0,
    val y: Int = 0,
    val z: Double = 0.0,
    val rot: Int = 0,
    val extraData: String = ""
) {
    fun toDomain() = PetData(
        id = id,
        userId = userId,
        roomId = roomId ?: 0,
        name = name,
        race = race,
        type = type,
        color = color,
        happiness = happiness,
        experience = experience,
        energy = energy,
        hunger = hunger,
        thirst = thirst,
        respect = respect,
        createdAt = createdAt.time / 1000,
        x = x,
        y = y,
        z = z,
        rot = rot,
        extraDataJson = extraData
    )
}

