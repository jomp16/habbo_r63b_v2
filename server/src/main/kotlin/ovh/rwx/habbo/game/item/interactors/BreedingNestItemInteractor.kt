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

package ovh.rwx.habbo.game.item.interactors

import com.fasterxml.jackson.databind.JsonNode
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.room.pet.BreedingRequestData
import ovh.rwx.habbo.communication.outgoing.room.pet.BreedingResultData
import ovh.rwx.habbo.communication.outgoing.room.pet.NestBreedingSuccessData
import ovh.rwx.habbo.database.item.ItemDao
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.ItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.pet.PetAchievements
import ovh.rwx.habbo.game.pet.PetBreeding
import ovh.rwx.habbo.game.pet.PetLimits
import ovh.rwx.habbo.game.pet.PetNames
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.user.RoomEntity
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.handoff.HandoffCodec
import java.util.concurrent.ConcurrentHashMap

/**
 * Caixa de criação (`pet_breeding_<espécie>`, [PetBreeding]). O comando "Cruzar" leva o mascote até a caixa da
 * espécie dele ([ovh.rwx.habbo.game.pet.PetAI]), que sobe nela e chama [join]. Com o casal na caixa, o dono da caixa
 * (no quarto, com client que conhece o pacote) recebe a janela de confirmação (`PET_BREEDING_CONFIRM_REQUEST`).
 * Confirmado ([confirm]): o filhote nasce na sala, no lugar da caixa, para o dono da caixa, e a caixa some. Cancelado,
 * fora do prazo ou um dos pais saindo: os pais voltam ao normal.
 *
 * Estado do mobi (`furniture_multistate` do asset): 0 vazia, 1 um mascote, 2 o casal (animação de cruzamento).
 * Tudo roda na thread da sala; o estado vive só em RAM e vai no handoff ([captureHandoffState]).
 */
@Suppress("unused")
class BreedingNestItemInteractor : ItemInteractor() {
    override val interactionType = listOf(InteractionType.PET_BREEDING_NEST)

    private val states = ConcurrentHashMap<Int, NestState>()

    private class NestState {
        val petIds = mutableListOf<Int>()

        /** Janela enviada ao dono da caixa e ainda sem resposta. */
        var requested = false

        /** Ciclos (500 ms) até desistir: da janela sem resposta, ou do mascote sozinho esperando o par. */
        var ticksLeft = 0
    }

    override fun onPlace(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem) {
        super.onPlace(room, roomEntity, roomItem)
        states.remove(roomItem.id)
        roomItem.extraData = EMPTY
    }

    override fun onRemove(room: Room, roomEntity: RoomEntity?, roomItem: RoomItem) {
        super.onRemove(room, roomEntity, roomItem)
        val state = states.remove(roomItem.id) ?: return
        state.petIds.forEach { room.userManager.getPet(it)?.ai?.releaseFromNest() }
    }

    override fun processTick(room: Room, roomItem: RoomItem) {
        val state = states[roomItem.id] ?: return
        prune(room, roomItem, state)

        when {
            state.petIds.size == 2 && !state.requested -> sendRequest(room, roomItem, state)
            state.petIds.size < 2 && state.requested -> state.requested = false
        }
        if (state.petIds.isNotEmpty() && --state.ticksLeft <= 0) {
            release(room, roomItem, state)
            return
        }
        refresh(roomItem, state)
        if (state.petIds.isEmpty()) states.remove(roomItem.id) else roomItem.requestTicks(1)
    }

    // region Usado pela IA do mascote

    /** O mascote pode ir para esta caixa: é da espécie dela e há lugar (ou ele já está nela). */
    fun accepts(roomItem: RoomItem, pet: RoomPet): Boolean {
        if (PetBreeding.nestSpecies(roomItem.itemName) != pet.petData.type) return false
        val ids = states[roomItem.id]?.petIds ?: return true
        return pet.petData.id in ids || ids.size < 2
    }

    fun contains(roomItem: RoomItem, pet: RoomPet): Boolean = states[roomItem.id]?.petIds?.contains(pet.petData.id) == true

    /** O mascote chegou e subiu na caixa. `false` = não cabe (outro casal, outra espécie). */
    fun join(room: Room, roomItem: RoomItem, pet: RoomPet): Boolean {
        if (!accepts(roomItem, pet)) return false
        val state = states.getOrPut(roomItem.id) { NestState() }
        if (pet.petData.id !in state.petIds) {
            state.petIds += pet.petData.id
            state.ticksLeft = if (state.petIds.size == 2) CONFIRM_TICKS else WAIT_TICKS
        }
        if (state.petIds.size == 2) sendRequest(room, roomItem, state)
        refresh(roomItem, state)
        roomItem.requestTicks(1)
        return true
    }

    /** O mascote saiu por conta própria (outro comando, recolhido): a caixa volta a esperar. */
    fun leave(roomItem: RoomItem, pet: RoomPet) {
        val state = states[roomItem.id] ?: return
        if (!state.petIds.remove(pet.petData.id)) return
        state.requested = false
        state.ticksLeft = WAIT_TICKS
        refresh(roomItem, state)
    }

    // endregion

    // region Janela de confirmação (dono da caixa)

    /** "Não, obrigado" ou fechar a janela: os pais saem da caixa. */
    fun cancel(room: Room, user: RoomUser, roomItem: RoomItem) {
        if (roomItem.userId != user.habboSession.userInformation.id) return
        val state = states[roomItem.id] ?: return
        release(room, roomItem, state)
    }

    /**
     * "Vamos cruzar" com o nome do filhote. Devolve o resultado do `ConfirmBreedingResult` do client: 0 nasceu, 1 sem
     * caixa, 2 os pais não estão mais nela, 3 nome inválido; ou [RESULT_PET_LIMIT] (já respondido aqui). Cada pai perde
     * a energia do cruzamento ([PetBreeding.energyCost]).
     */
    fun confirm(room: Room, user: RoomUser, roomItem: RoomItem, name: String, pet1Id: Int, pet2Id: Int): Int {
        val session = user.habboSession
        val ownerId = session.userInformation.id
        if (roomItem.userId != ownerId) return RESULT_NO_NEST
        val state = states[roomItem.id] ?: return RESULT_PETS_MISSING
        prune(room, roomItem, state)
        if (state.petIds.size != 2 || pet1Id !in state.petIds || pet2Id !in state.petIds) return RESULT_PETS_MISSING
        if (PetNames.validate(name) != PetNames.OK) return RESULT_INVALID_NAME

        // a sala encheu de mascotes depois da janela: avisa, fecha a janela (0 só a fecha no client) e solta os pais
        if (petLimitReached(room, roomItem, state)) {
            session.sendHabboResponse(Outgoing.PET_BREEDING_CONFIRM_RESULT, BreedingResultData(roomItem.id, RESULT_OK))
            return RESULT_PET_LIMIT
        }

        val parents = state.petIds.mapNotNull { room.userManager.getPet(it) }
        val species = PetBreeding.nestSpecies(roomItem.itemName) ?: return RESULT_NO_NEST
        val babyType = PetBreeding.BABY_OF[species] ?: return RESULT_NO_NEST
        val outcome = game.petManager.breeding
            .roll(babyType, parents[0].petData.level, parents[1].petData.level) ?: return RESULT_NO_NEST

        // o filhote nasce no lugar da caixa: o client procura na sala o mascote do NestBreedingSuccess
        val baby = PetDao.insertPet(ownerId, name, babyType, outcome.breedId, PetBreeding.BABY_COLOR, PetDao.ORIGIN_BREEDING)
        baby.roomId = room.roomData.id
        baby.x = roomItem.position.x
        baby.y = roomItem.position.y
        baby.z = room.roomGamemap.getAbsoluteHeight(roomItem.position.vector2)
        baby.rot = roomItem.rotation
        PetDao.savePet(baby)

        states.remove(roomItem.id)
        parents.forEach {
            it.petData.energy = (it.petData.energy - PetBreeding.energyCost(it.petData)).coerceAtLeast(0)
            it.save()
            it.ai.releaseFromNest()
        }
        if (room.itemManager.removeItem(null, roomItem)) ItemDao.deleteItems(listOf(roomItem.id))
        room.userManager.addPet(baby)

        session.sendHabboResponse(Outgoing.PET_BREEDING_CONFIRM_RESULT, BreedingResultData(roomItem.id, RESULT_OK))
        session.sendHabboResponse(
            Outgoing.PET_BREEDING_NEST_SUCCESS, NestBreedingSuccessData(baby.id, outcome.rarityCategory)
        )
        PetAchievements.onPetBred(ownerId, baby)
        return RESULT_OK
    }

    // endregion

    /** Tira da lista quem não está mais na sala ou desceu da caixa. */
    private fun prune(room: Room, roomItem: RoomItem, state: NestState) {
        val removed = state.petIds.removeAll { id ->
            val pet = room.userManager.getPet(id)
            pet == null || pet.currentVector3.vector2 != roomItem.position.vector2
        }
        if (removed) {
            state.requested = false
            if (state.petIds.isNotEmpty()) state.ticksLeft = WAIT_TICKS
        }
    }

    /** Janela ao dono da caixa, se ele está no quarto e o client dele conhece o pacote; senão espera (até o prazo). */
    private fun sendRequest(room: Room, roomItem: RoomItem, state: NestState) {
        if (state.requested) return
        val owner = ownerIn(room, roomItem) ?: return
        val session = owner.habboSession
        val handler = game.habboHandler ?: HabboServer.habboHandler
        if (!handler.hasOutgoing(session, Outgoing.PET_BREEDING_CONFIRM_REQUEST)) return

        val pets = state.petIds.mapNotNull { room.userManager.getPet(it) }
        if (pets.size != 2) return
        val species = PetBreeding.nestSpecies(roomItem.itemName) ?: return
        val babyType = PetBreeding.BABY_OF[species] ?: return
        val categories = game.petManager.breeding
            .categories(babyType, pets[0].petData.level, pets[1].petData.level)
        if (categories.isEmpty()) return
        // o filhote não caberia na sala: nem abre a janela
        if (petLimitReached(room, roomItem, state)) return

        state.requested = true
        state.ticksLeft = CONFIRM_TICKS
        session.sendHabboResponse(
            Outgoing.PET_BREEDING_CONFIRM_REQUEST,
            BreedingRequestData(roomItem.id, pets[0].petData, pets[1].petData, categories, babyType)
        )
    }

    /**
     * O filhote nasce na sala para o dono da caixa ([PetLimits.birthError]): sem lugar, o dono (se está no quarto)
     * recebe o aviso de mascotes do client ("sala cheia" / "máximo de mascotes seus") e os pais saem da caixa.
     */
    private fun petLimitReached(room: Room, roomItem: RoomItem, state: NestState): Boolean {
        val error = PetLimits.birthError(room, roomItem.userId) ?: return false
        ownerIn(room, roomItem)?.habboSession
            ?.sendResponse(Outgoing.ROOM_PET_ERROR_NOTIFICATION, OutgoingR63A.ROOM_PET_ERROR_NOTIFICATION, error)
        release(room, roomItem, state)
        return true
    }

    private fun ownerIn(room: Room, roomItem: RoomItem): RoomUser? = room.userManager.entities.values
        .firstOrNull { it is RoomUser && it.habboSession.userInformation.id == roomItem.userId } as RoomUser?

    private fun release(room: Room, roomItem: RoomItem, state: NestState) {
        states.remove(roomItem.id)
        state.petIds.forEach { room.userManager.getPet(it)?.ai?.releaseFromNest() }
        state.petIds.clear()
        refresh(roomItem, state)
    }

    private fun refresh(roomItem: RoomItem, state: NestState) {
        val extraData = state.petIds.size.coerceAtMost(2).toString()
        if (roomItem.extraData == extraData) return
        roomItem.extraData = extraData
        roomItem.update(updateDb = false, updateClient = true)
    }

    // region Handoff

    internal data class NestHandoff(
        val petIds: List<Int> = emptyList(),
        val requested: Boolean = false,
        val ticksLeft: Int = 0,
    )

    override fun captureHandoffState(roomItem: RoomItem): JsonNode? {
        val state = states[roomItem.id] ?: return null
        return HandoffCodec.encode(NestHandoff(state.petIds.toList(), state.requested, state.ticksLeft))
    }

    override fun restoreHandoffState(room: Room, roomItem: RoomItem, state: JsonNode) {
        val snapshot = HandoffCodec.decode<NestHandoff>(state)
        if (snapshot.petIds.isEmpty()) return
        states[roomItem.id] = NestState().apply {
            petIds += snapshot.petIds
            requested = snapshot.requested
            ticksLeft = snapshot.ticksLeft.coerceAtLeast(1)
        }
        roomItem.requestTicks(1)
    }

    // endregion

    companion object {
        const val EMPTY = "0"

        /** A janela fica aberta até 60 s sem resposta. */
        const val CONFIRM_TICKS = 120

        /** Sozinho na caixa, o mascote espera o par por até 2 min. */
        const val WAIT_TICKS = 240

        const val RESULT_OK = 0
        const val RESULT_NO_NEST = 1
        const val RESULT_PETS_MISSING = 2
        const val RESULT_INVALID_NAME = 3

        /** Só do servidor: o filhote não cabe na sala; o aviso e o fechar da janela já foram mandados. */
        const val RESULT_PET_LIMIT = -1

        /** Resultados que o handler manda ao client (o 0 vai junto do NestBreedingSuccess). */
        fun isClientError(result: Int): Boolean = result in RESULT_NO_NEST..RESULT_INVALID_NAME

        /** O jogo pelo [HabboGame.instance] (o objeto HabboServer não sobe nos testes). */
        private val game: HabboGame get() = HabboGame.instance ?: error("HabboGame não inicializado")

        fun of(roomItem: RoomItem): BreedingNestItemInteractor? =
            roomItem.furnishing.interactor as? BreedingNestItemInteractor
    }
}
