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

package ovh.rwx.habbo.communication.outgoing.room.pet

import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.Response
import ovh.rwx.habbo.communication.ResponseR63A
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.isVersionBefore
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.game.pet.MonsterPlants
import ovh.rwx.habbo.game.pet.PetData
import ovh.rwx.habbo.game.pet.PetLevel

/**
 * PetInfoMessageEvent, unificado (habbo-timeline, 2009-2026; estável desde 2012-04-18):
 * `id, name, level, maxLevel, experience, experienceGoal, energy, maxEnergy, nutrition, maxNutrition` e:
 * - figura (String) até 2011-08-17;
 * - `respect, ownerId`, depois `age, ownerName` (as builds de 2009-11-19 a 2009-11-27 liam `ownerName, age`);
 * - 2011-09-14: rarityLevel (Int); 2011-10-03: hasSaddle, isRiding; 2012-02-03: skillTresholds (LOOP Int);
 *   2012-02-22: accessRights (quem pode montar); 2012-03-23: canBreed; 2012-03-29: canHarvest;
 *   2012-04-11: canRevive, rarityLevel, maxWellBeingSeconds, remainingWellBeingSeconds;
 *   2012-04-12: remainingGrowingSeconds; 2012-04-18: hasBreedingPermission.
 *
 * O client mostra `nutrition` na barra de felicidade do infostand: é a felicidade do mascote.
 */
@Suppress("unused", "UNUSED_PARAMETER")
class PetInfoResponse {
    @Response(Outgoing.PET_INFO)
    @ResponseR63A(OutgoingR63A.PET_INFO)
    fun response(habboResponse: HabboResponse, petData: PetData, viewingUserId: Int) {
        val horse = petData.horseData
        val plant = petData.monsterPlantData
        val now = ovh.rwx.habbo.game.pet.MonsterPlantCare.clock()
        // planta: a "energia" é o bem-estar (o client só mostra "Tratar" com energy/energyMax < 0.98 e energy > 0)
        val wellBeing = plant?.let { MonsterPlants.remainingWellBeingSeconds(it, now) } ?: 0
        val maxWellBeing = plant?.let { MonsterPlants.maxWellBeingSeconds(it, now) } ?: 0

        habboResponse.apply {
            writeInt(petData.id)
            writeUTF(petData.name)
            writeInt(petData.level)
            writeInt(petData.maxLevel)
            writeInt(if (plant != null) 0 else petData.experience)
            writeInt(if (plant != null) 1 else petData.experienceGoal)
            writeInt(if (plant != null) wellBeing else petData.energy)
            writeInt(if (plant != null) maxWellBeing else petData.maxEnergy)
            writeInt(if (plant != null) PetLevel.MAX_HAPPINESS else petData.happiness)
            writeInt(PetLevel.MAX_HAPPINESS)

            if (isVersionBefore(2011, 8, 17)) writeUTF(petData.look)

            writeInt(petData.respect)
            writeInt(petData.userId)

            if (isVersionBefore(2009, 11, 27)) {
                writeUTF(petData.ownerName)
                writeInt(petData.age)
            } else {
                writeInt(petData.age)
                writeUTF(petData.ownerName)
            }

            if (isVersionAtLeast(2011, 9, 14)) writeInt(petData.rarityLevel)
            if (isVersionAtLeast(2011, 10, 3)) {
                writeBoolean(horse?.hasSaddle ?: false)
                writeBoolean(petData.ridden) // isRiding
            }
            if (isVersionAtLeast(2012, 2, 3)) {
                val thresholds = PetLevel.thresholds
                writeInt(thresholds.size)
                thresholds.forEach { writeInt(it) }
            }
            if (isVersionAtLeast(2012, 2, 22)) writeInt(if (horse?.anyoneCanRide == true) 1 else 0)
            if (isVersionAtLeast(2012, 3, 23)) writeBoolean(plant?.let { MonsterPlants.canBreed(it, now) } ?: false)
            if (isVersionAtLeast(2012, 3, 29)) writeBoolean(false) // canHarvest
            if (isVersionAtLeast(2012, 4, 11)) {
                writeBoolean(plant?.isDead ?: false) // canRevive
                writeInt(plant?.rarity ?: 0) // rarityLevel (planta monstro)
                writeInt(maxWellBeing)
                writeInt(wellBeing)
            }
            if (isVersionAtLeast(2012, 4, 12)) {
                writeInt(plant?.let { MonsterPlants.remainingGrowingSeconds(it, now) } ?: 0)
            }
            if (isVersionAtLeast(2012, 4, 18)) writeBoolean(plant?.allowBreed ?: false) // hasBreedingPermission
        }
    }
}
