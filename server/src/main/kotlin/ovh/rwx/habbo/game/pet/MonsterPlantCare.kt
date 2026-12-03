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

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.room.pet.PetBreedingData
import ovh.rwx.habbo.communication.outgoing.room.pet.PetBreedingResultData
import ovh.rwx.habbo.communication.outgoing.room.pet.PetLevelData
import ovh.rwx.habbo.communication.outgoing.room.pet.PetStatusData
import ovh.rwx.habbo.communication.outgoing.room.pet.PlantBreedingState
import ovh.rwx.habbo.communication.outgoing.room.pet.PlantSeedResult
import ovh.rwx.habbo.database.item.ItemDao
import ovh.rwx.habbo.database.item.ItemPurchaseData
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.game.user.HabboSession
import kotlin.random.Random

/**
 * A planta monstro na sala (sempre na thread da sala: o tick do [RoomPet] e as [ovh.rwx.habbo.game.room.tasks.PetRoomTask]
 * dos handlers). As regras ficam em [MonsterPlants]; aqui só aplica, grava, avisa os clients e conta as conquistas.
 */
object MonsterPlantCare {
    const val SEED_ITEM = "mnstr_seed"
    const val RARE_SEED_ITEM = "mnstr_seed_rare"
    const val COMPOST_ITEM = "mnstr_compost"

    /** Para os testes trocarem o relógio e o acaso. */
    @Volatile
    var clock: () -> Long = { System.currentTimeMillis() / 1000 }

    @Volatile
    var random: Random = Random.Default

    /** Sessão online do usuário (o dono da semente pode ter saído da sala ou do hotel). */
    @Volatile
    var sessionOf: (Int) -> HabboSession? = { HabboServer.habboSessionManager.getHabboSessionById(it) }

    /** Põe o mobi novo no chão (o `setFloorItem` busca o nome do dono no banco). */
    @Volatile
    var placeFloorItem: (Room, RoomItem, Int, Int, Int) -> Boolean = { room, item, x, y, rot ->
        room.itemManager.setFloorItem(item, ovh.rwx.habbo.util.Vector2(x, y), rot, null)
    }

    private fun now() = clock()

    // region Plantar

    /**
     * Semente usada (clique duplo + confirmação no client): vira uma planta do dono da semente no lugar dela. A semente
     * de cruzamento traz a raridade no extradata ([seedRarity]); a rara garante [MonsterPlants.RARE_SEED_MIN_RARITY].
     */
    fun plantSeed(room: Room, user: RoomUser, seed: RoomItem): RoomPet? {
        val ownerId = user.habboSession.userInformation.id
        if (seed.userId != ownerId) return null
        PetLimits.placeError(room, ownerId)?.let { error ->
            user.habboSession.sendResponse(Outgoing.ROOM_PET_ERROR_NOTIFICATION, OutgoingR63A.ROOM_PET_ERROR_NOTIFICATION, error)
            return null
        }

        val now = now()
        val plant = MonsterPlants.create(
            now, random,
            rarity = seedRarity(seed.extraData),
            minRarity = if (seed.itemName.startsWith(RARE_SEED_ITEM)) MonsterPlants.RARE_SEED_MIN_RARITY else 0,
        )
        val position = seed.position.vector2
        if (room.itemManager.removeItem(null, seed)) ItemDao.deleteItems(listOf(seed.id)) else return null

        val pet = PetDao.insertPet(ownerId, MonsterPlants.nameOf(plant), MonsterPlants.TYPE, 0, "FFFFFF", PetDao.ORIGIN_SEED)
        pet.extraDataJson = PetData.encodeExtraData(plant)
        pet.roomId = room.roomData.id
        pet.x = position.x
        pet.y = position.y
        pet.z = room.roomGamemap.getAbsoluteHeight(position)
        pet.rot = seed.rotation.coerceIn(2, 4).let { if (it == 3) 2 else it }
        PetDao.savePet(pet)

        room.userManager.addPet(pet)
        val roomPet = room.userManager.getPet(pet.id) ?: return null
        onCollectionChanged(room, ownerId)
        return roomPet
    }

    /** Raridade da semente de cruzamento (`extra_data` = o número); vazio ou outro valor = sorteada. */
    fun seedRarity(extraData: String): Int? =
        extraData.trim().toIntOrNull()?.takeIf { it in 0..MonsterPlants.MAX_RARITY }

    /**
     * Prepara a planta antes do broadcast de entrada (`ROOM_USERS` + `ROOM_USERS_STATUSES`): aplica morte vencida e já
     * preenche a postura (`grw1`..`grw6` / `rip`) no `statusMap`, para não sair `//` (`std` crescida) até o próximo tick.
     */
    fun prepareForRoom(pet: RoomPet) {
        val plant = pet.petData.monsterPlantData ?: return
        val now = now()
        if (MonsterPlants.shouldDie(plant, now)) {
            MonsterPlants.die(plant)
            pet.save()
            PetAchievements.onPlantDied(pet.petData.userId)
        }
        pet.setPosture(MonsterPlants.posture(plant, now))
        pet.updateNeeded = false
    }

    // endregion

    // region Tick

    /**
     * Cada tick da sala: morre quando o bem-estar zera e muda de estágio enquanto cresce. Tudo vem dos instantes
     * gravados, então uma sala que ficou descarregada acerta a planta no primeiro tick.
     */
    fun tick(pet: RoomPet) {
        val plant = pet.petData.monsterPlantData ?: return
        val now = now()
        var changed = false
        if (MonsterPlants.shouldDie(plant, now)) {
            MonsterPlants.die(plant)
            pet.save()
            PetAchievements.onPlantDied(pet.petData.userId)
            onCollectionChanged(pet.room, pet.petData.userId)
            changed = true
        }

        val expected = MonsterPlants.posture(plant, now)
        val current = pet.statusMap.keys.firstOrNull { it == "rip" || it.startsWith("grw") }
        val postureChanged = expected != current

        val expectedFertGesture = MonsterPlants.fertilizeGesture(plant, now)
        val gestureChanged = expectedFertGesture != null && expectedFertGesture != pet.statusMap["gst"]?.second

        if (postureChanged || gestureChanged) {
            if (postureChanged) pet.setPosture(expected)
            if (expectedFertGesture != null) pet.gesture(expectedFertGesture)
            pet.room.sendResponse(
                Outgoing.ROOM_USERS_STATUSES, OutgoingR63A.ROOM_USERS_STATUSES, listOf(pet)
            )
            // ao virar adulta pelo adubo, manda `hpy` depois do `//` para o client sair de `grw6` antes do gesto único
            if (postureChanged && !plant.isDead && plant.fertilizedAt > 0 && expected == null) {
                pet.gesture("hpy")
                pet.room.sendResponse(
                    Outgoing.ROOM_USERS_STATUSES, OutgoingR63A.ROOM_USERS_STATUSES, listOf(pet)
                )
            }
            pet.updateNeeded = false
            if (postureChanged && !plant.isDead) {
                pet.room.sendHabboResponse(
                    Outgoing.PET_LEVEL_UPDATE, PetLevelData(pet.virtualID, pet.petData.id, pet.petData.level)
                )
            }
            changed = true
        }
        if (changed) broadcastStatus(pet)
    }

    fun statusOf(pet: RoomPet): PetStatusData {
        val plant = pet.petData.monsterPlantData
        return PetStatusData(
            roomIndex = pet.virtualID,
            petId = pet.petData.id,
            canBreed = plant?.let { MonsterPlants.canBreed(it, now()) } ?: false,
            canHarvest = false,
            canRevive = plant?.isDead ?: false,
            hasBreedingPermission = plant?.allowBreed ?: false,
        )
    }

    fun broadcastStatus(pet: RoomPet) {
        pet.room.sendHabboResponse(Outgoing.PET_STATUS_UPDATE, statusOf(pet))
    }

    private fun refreshInfo(user: RoomUser, pet: RoomPet) {
        val session = user.habboSession
        session.sendResponse(Outgoing.PET_INFO, OutgoingR63A.PET_INFO, pet.petData, session.userInformation.id)
    }

    // endregion

    // region Cuidar

    /**
     * "Tratar" (o pacote do carinho, `PET_RESPECT`, sem gastar respeito): qualquer pessoa, se a planta está viva e o
     * bem-estar não está cheio. Conta ACH_MonsterPlantTreater para quem tratou.
     */
    fun treat(user: RoomUser, pet: RoomPet): Boolean {
        val plant = pet.petData.monsterPlantData ?: return false
        val now = now()
        if (!MonsterPlants.canTreat(plant, now)) return false
        MonsterPlants.treat(plant, now)
        pet.save()
        // `hpy` desenha corpo/rosto adultos (frame 2400) sobre a muda; crescendo usa `sml` (só o coração na camada 5)
        pet.gesture(if (MonsterPlants.isGrown(plant, now)) "hpy" else "sml")
        PetAchievements.onPlantTreated(user.habboSession)
        broadcastStatus(pet)
        refreshInfo(user, pet)
        return true
    }

    /**
     * Produto de planta (`PET_USE_PRODUCT`): revitalizador (morta), adubo (crescendo) e poções de recruzamento (já
     * cruzou, raridade na faixa da poção). Só o dono da planta, com mobi dele ou direitos (como os do cavalo). O mobi
     * some ao usar.
     */
    fun useProduct(user: RoomUser, pet: RoomPet, item: RoomItem, product: PetProduct): Boolean {
        val plant = pet.petData.monsterPlantData ?: return false
        val now = now()
        val applied = when (product) {
            is PetProduct.PlantRevival -> plant.isDead.also { if (it) MonsterPlants.revive(plant, now) }
            is PetProduct.PlantFertilizer -> MonsterPlants.fertilize(plant, now)
            is PetProduct.PlantRebreed -> {
                val range = MonsterPlants.rebreedRange(item.itemName.removeSuffix("_nt"))
                (!plant.isDead && !plant.breedable && range != null && plant.rarity in range)
                    .also { if (it) plant.breedable = true }
            }
            else -> false
        }
        if (!applied) return false

        if (pet.room.itemManager.removeItem(null, item)) ItemDao.deleteItems(listOf(item.id))
        pet.save()
        when (product) {
            is PetProduct.PlantRevival -> {
                pet.gesture("rev")
                PetAchievements.onPlantRevived(user.habboSession)
                onCollectionChanged(pet.room, pet.petData.userId)
            }
            is PetProduct.PlantFertilizer -> {
                // 1ª seta (`spd`) já no estágio atual; as demais saem no `tick` a cada estágio (4 s)
                pet.setPosture(MonsterPlants.posture(plant, now))
                pet.gesture("spd")
                pet.room.sendResponse(Outgoing.ROOM_USERS_STATUSES, OutgoingR63A.ROOM_USERS_STATUSES, listOf(pet))
                pet.updateNeeded = false
            }
            else -> {}
        }
        tick(pet)
        broadcastStatus(pet)
        refreshInfo(user, pet)
        return true
    }

    /** "Pode reproduzir" (`PET_TOGGLE_BREEDING`): só o dono. */
    fun toggleBreeding(user: RoomUser, pet: RoomPet): Boolean {
        val plant = pet.petData.monsterPlantData ?: return false
        if (pet.petData.userId != user.habboSession.userInformation.id) return false
        plant.allowBreed = !plant.allowBreed
        pet.save()
        broadcastStatus(pet)
        refreshInfo(user, pet)
        return true
    }

    /**
     * "Mover" / "Girar" (`PET_MOVE`): quem tem direitos na sala pode reposicionar ou girar uma planta monstro.
     * Atualiza a posição na entidade, no gamemap, no banco e avisa a sala (`ROOM_USERS_STATUSES`) para não voltar
     * ao tile antigo no próximo status/adubo.
     */
    fun move(user: RoomUser, pet: RoomPet, x: Int, y: Int, rot: Int): Boolean {
        if (!pet.petData.isMonsterPlant) return false
        val room = pet.room
        if (!room.userManager.hasRights(user.habboSession)) return false
        val target = ovh.rwx.habbo.util.Vector2(x, y)
        val oldPos = pet.currentVector3.vector2
        if (target == room.roomModel.doorVector3.vector2) return false
        if (target != oldPos && room.roomGamemap.isBlocked(target)) return false

        val direction = if (rot in 0..7) rot else pet.bodyRotation
        val z = room.roomGamemap.getAbsoluteHeight(target)
        pet.currentVector3 = ovh.rwx.habbo.util.Vector3(x, y, z)
        pet.headRotation = direction
        pet.bodyRotation = direction
        if (target != oldPos) {
            room.roomGamemap.updateRoomEntityMovement(pet, oldPos, target)
        }
        pet.save()
        room.sendResponse(Outgoing.ROOM_USERS_STATUSES, OutgoingR63A.ROOM_USERS_STATUSES, listOf(pet))
        return true
    }

    /**
     * Compostagem (`PET_COMPOST`): planta morta, só o dono do quarto (é o que o client oferece). A planta some (sala e
     * banco) e no lugar fica o mobi [COMPOST_ITEM] do dono do quarto.
     */
    fun compost(user: RoomUser, pet: RoomPet): Boolean {
        val plant = pet.petData.monsterPlantData ?: return false
        val room = pet.room
        val session = user.habboSession
        if (!plant.isDead || room.roomData.ownerId != session.userInformation.id) return false

        val position = pet.currentVector3.vector2
        val rotation = pet.bodyRotation
        room.userManager.removeEntity(pet, notifyClient = true, kickNotification = false)
        PetDao.deletePet(pet.petData.id)

        val furnishing = HabboGame.instance!!.itemManager.furnishings[COMPOST_ITEM] ?: return true
        val userItem = ItemDao.addItems(
            session.userInformation.id, listOf(ItemPurchaseData(furnishing, "0", limited = false, buildersClub = false))
        ).firstOrNull() ?: return true
        val roomItem = HabboGame.instance!!.itemManager.getRoomItemFromUserItem(room.roomData.id, userItem)
        if (!placeFloorItem(room, roomItem, position.x, position.y, rotation)) {
            // não coube (alguém em cima): vai para o inventário do dono do quarto
            session.habboInventory.addItems(listOf(userItem))
        }
        return true
    }

    // endregion

    // region Cruzar

    /**
     * Pedido de cruzamento (`PET_BREED`, estado 0) de [ownPetId] (do pedinte) com [otherPetId]. Plantas do mesmo dono
     * cruzam na hora; de outro dono, a outra precisa de "Pode reproduzir" e o dono dela recebe o convite (estado 3).
     */
    fun requestBreed(user: RoomUser, ownPetId: Int, otherPetId: Int) {
        val room = user.room
        val userId = user.habboSession.userInformation.id
        val own = room.userManager.getPet(ownPetId) ?: return
        val other = room.userManager.getPet(otherPetId) ?: return
        if (own.petData.userId != userId || !breedable(own) || !breedable(other) || own === other) {
            return cancelFor(user, ownPetId, otherPetId)
        }
        if (other.petData.userId == userId) {
            breed(room, own, other)
            return
        }
        val otherOwner = ownerInRoom(room, other.petData.userId)
        if (other.petData.monsterPlantData?.allowBreed != true || otherOwner == null) {
            return cancelFor(user, ownPetId, otherPetId)
        }
        own.ai.plantBreedTarget = other.petData.id
        otherOwner.habboSession.sendHabboResponse(
            Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.INVITE, other.petData.id, own.petData.id)
        )
    }

    /**
     * Resposta ao convite (`PET_BREED` 2 aceita, 1 cancela). Quem responde manda a própria planta primeiro: o dono
     * convidado (sua planta, a do pedinte) ou o pedinte desistindo na espera (a dele, a convidada).
     */
    fun answerBreed(user: RoomUser, accept: Boolean, ownPetId: Int, otherPetId: Int) {
        val room = user.room
        val userId = user.habboSession.userInformation.id
        val own = room.userManager.getPet(ownPetId)
        val other = room.userManager.getPet(otherPetId)

        // convidado respondendo: o convite está na planta do pedinte ([other]) apontando para a dele
        val invited = own != null && other != null && own.petData.userId == userId &&
                other.ai.plantBreedTarget == own.petData.id
        // pedinte desistindo: o convite está na própria planta
        val requester = own != null && own.petData.userId == userId && own.ai.plantBreedTarget == otherPetId
        if (!invited && !requester) return

        if (invited) {
            val requesterPlant = other!!
            requesterPlant.ai.plantBreedTarget = 0
            val requesterUser = ownerInRoom(room, requesterPlant.petData.userId)
            if (accept && breedable(own!!) && breedable(requesterPlant)) {
                requesterUser?.habboSession?.sendHabboResponse(
                    Outgoing.PET_BREEDING,
                    PetBreedingData(PlantBreedingState.ACCEPTED, requesterPlant.petData.id, own.petData.id)
                )
                breed(room, requesterPlant, own)
            } else {
                requesterUser?.let { cancelFor(it, requesterPlant.petData.id, own!!.petData.id) }
            }
            return
        }

        own!!.ai.plantBreedTarget = 0
        if (other != null) ownerInRoom(room, other.petData.userId)?.let { cancelFor(it, other.petData.id, own.petData.id) }
    }

    private fun breedable(pet: RoomPet): Boolean =
        pet.petData.monsterPlantData?.let { MonsterPlants.canBreed(it, now()) } == true

    private fun cancelFor(user: RoomUser, ownPetId: Int, otherPetId: Int) {
        user.habboSession.sendHabboResponse(
            Outgoing.PET_BREEDING, PetBreedingData(PlantBreedingState.CANCELLED, ownPetId, otherPetId)
        )
    }

    private fun ownerInRoom(room: Room, userId: Int): RoomUser? = room.userManager.entities.values
        .firstOrNull { it is RoomUser && it.habboSession.userInformation.id == userId } as RoomUser?

    /**
     * Cruza [a] e [b]: as duas deixam de poder cruzar, as sementes vão ao inventário dos donos (a raridade no
     * extradata) e todos os donos veem o resultado. ACH_MonsterPlantBreeder para cada dono; quem ficou sem semente,
     * ACH_MonsterPlantUnluckyGardener.
     */
    fun breed(room: Room, a: RoomPet, b: RoomPet) {
        val plantA = a.petData.monsterPlantData ?: return
        val plantB = b.petData.monsterPlantData ?: return
        val outcome = MonsterPlants.breed(a.petData.userId, plantA.rarity, b.petData.userId, plantB.rarity, random)

        listOf(a, b).forEach {
            it.petData.monsterPlantData?.breedable = false
            it.ai.plantBreedTarget = 0
            it.save()
            it.gesture("reb")
            broadcastStatus(it)
        }

        val furnishing = HabboGame.instance!!.itemManager.furnishings[SEED_ITEM]
        val results = outcome.seeds.mapNotNull { seed ->
            if (furnishing == null) return@mapNotNull null
            val item = ItemDao.addItems(
                seed.ownerId,
                listOf(ItemPurchaseData(furnishing, seed.rarity.toString(), limited = false, buildersClub = false))
            ).firstOrNull() ?: return@mapNotNull null
            val session = sessionOf(seed.ownerId)
            session?.habboInventory?.addItems(listOf(item))
            val name = session?.userInformation?.username
                ?: (if (seed.ownerId == a.petData.userId) a.petData.ownerName else b.petData.ownerName)
            PlantSeedResult(item.id, furnishing.spriteId, furnishing.itemName, seed.ownerId, name, seed.rarity, seed.mutation)
        }

        val data = PetBreedingResultData(
            results.getOrElse(0) { PlantSeedResult.NONE },
            results.getOrElse(1) { PlantSeedResult.NONE },
        )
        setOf(a.petData.userId, b.petData.userId).forEach { ownerId ->
            ownerInRoom(room, ownerId)?.habboSession?.sendHabboResponse(Outgoing.PET_BREEDING_RESULT, data)
            PetAchievements.onPlantBred(ownerId)
        }
        outcome.unlucky.forEach { PetAchievements.onPlantBreedFailed(it) }
    }

    // endregion

    // region Coleção

    /** Formas/cores vivas do dono neste quarto (só sobe: accumulate = false). */
    fun onCollectionChanged(room: Room, ownerId: Int) {
        val plants = room.userManager.entities.values.asSequence()
            .filterIsInstance<RoomPet>()
            .filter { it.petData.userId == ownerId }
            .mapNotNull { it.petData.monsterPlantData }
            .toList()
        if (plants.isEmpty()) return
        PetAchievements.onPlantCollection(
            ownerId, MonsterPlants.distinctShapes(plants), MonsterPlants.distinctColors(plants)
        )
    }

    // endregion
}
