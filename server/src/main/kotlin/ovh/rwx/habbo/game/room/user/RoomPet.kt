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

package ovh.rwx.habbo.game.room.user

import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.outgoing.Outgoing
import ovh.rwx.habbo.communication.outgoing.OutgoingR63A
import ovh.rwx.habbo.communication.outgoing.room.pet.PetCommandsData
import ovh.rwx.habbo.database.item.ItemDao
import ovh.rwx.habbo.database.pet.PetDao
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.pet.HorseJumping
import ovh.rwx.habbo.game.pet.MonsterPlantCare
import ovh.rwx.habbo.game.pet.MonsterPlants
import ovh.rwx.habbo.game.pet.PetAI
import ovh.rwx.habbo.game.pet.PetAchievements
import ovh.rwx.habbo.game.pet.PetAssets
import ovh.rwx.habbo.game.pet.PetData
import ovh.rwx.habbo.game.pet.PetVocals
import ovh.rwx.habbo.communication.outgoing.room.RoomUserChatData
import ovh.rwx.habbo.game.room.RoomChatMessageBubbles
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.util.Direction
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.util.Vector3

class RoomPet(
    val petData: PetData,
    room: Room,
    virtualID: Int,
    currentVector3: Vector3,
    headRotation: Int,
    bodyRotation: Int
) : RoomEntity(room, virtualID, currentVector3, headRotation, bodyRotation) {

    val ai = PetAI(this)

    /** Quem está montado (cavalo). Só em memória; o handoff leva o virtualId ([PetAI.captureHandoff]). */
    var rider: RoomUser? = null

    override fun onEffectChanged(effectId: Int) {}

    override fun processEntityTimers() {
        // a planta não anda nem obedece: só cresce, perde bem-estar e morre (MonsterPlantCare)
        if (petData.isMonsterPlant) {
            MonsterPlantCare.tick(this)
            return
        }
        val currentRider = rider
        if (currentRider != null) {
            followRiderIdle(currentRider)
            ai.tickRidden()
        } else {
            ai.tick()
        }
    }

    /**
     * Passo do cavaleiro que o cavalo acompanha. Não vai para o [nextStepVector]: o cavalo comitaria no próprio tick
     * (que pode rodar logo depois do do cavaleiro) e ficaria meio passo à frente; ele muda de ladrilho junto com o
     * cavaleiro ([commitRiderStep]).
     */
    private var riderStep: Vector2? = null

    /** Resultado do pulo em curso, sorteado quando o passo entrou na pista; vale até o cavalo sair do obstáculo. */
    private var jumpRoll: HorseJumping.Roll? = null

    /** O resultado do pulo em curso, uma vez só (quando o cavaleiro chega ao obstáculo): a pontuação não repete a cada ladrilho. */
    fun claimJump(): HorseJumping.Roll? = jumpRoll?.takeIf { !it.scored }?.also { it.scored = true }

    /**
     * O cavaleiro decidiu o próximo passo: o cavalo anuncia o mesmo `mv`. Andando pela pista de um obstáculo
     * ([HorseJumping]) ele pula: `jmp` e arco (`jumpingPower`, no cavalo e no cavaleiro, que sobem juntos) do passo que
     * entra até o último dentro (o client desenha a última postura da lista, e o `mv` vai primeiro). O resultado
     * (limpo ou derrubou, que muda a altura do arco) é sorteado na entrada.
     */
    fun followRider(step: Vector2, rotation: Int) {
        val z = room.roomGamemap.getAbsoluteHeight(step)
        val obstacle = HorseJumping.obstacleAt(room, step)
        val entering = obstacle != null && HorseJumping.crossing(obstacle.affectedTiles, currentVector3.vector2, step) != null
        val inside = obstacle != null && currentVector3.vector2 in obstacle.affectedTiles
        // dentro do obstáculo só segue pulando quem entrou pela pista (quem entrou de lado anda, sem arco)
        val jumping = entering || (inside && jumpRoll != null)
        if (entering) jumpRoll = HorseJumping.roll(petData)
        val power = if (jumping) jumpRoll?.power ?: 0 else 0
        if (!jumping) jumpRoll = null
        riderStep = step
        setPosture(if (jumping) JUMP_POSTURE else null)
        addStatus("mv", "${step.x},${step.y},$z")
        jumpingPower = power
        rider?.jumpingPower = power
        bodyRotation = rotation
        headRotation = rotation
        updateNeeded = true
    }

    /** O cavaleiro comitou o passo: o cavalo chega ao mesmo ladrilho no mesmo instante. */
    fun commitRiderStep() {
        val step = riderStep ?: return
        riderStep = null
        val old = currentVector3.vector2
        currentVector3 = Vector3(step, room.roomGamemap.getAbsoluteHeight(step))
        room.roomGamemap.updateRoomEntityMovement(this, old, step)
        updateNeeded = true
    }

    fun clearRiderStep() {
        riderStep = null
    }

    /**
     * O cavaleiro parou (chamado do stopWalking dele, no mesmo tick): o passo planejado não vai mais ser comitado, então
     * o cavalo para no ladrilho e na rotação do cavaleiro agora, e não no próprio tick (que pode vir antes do dele e
     * deixava o `mv` e a direção antiga por mais 500 ms).
     */
    fun syncWithRider(rider: RoomUser) {
        riderStep = null
        followRiderIdle(rider)
    }

    /** Cavaleiro parado: tira o `mv` e corrige qualquer diferença de ladrilho ou rotação. */
    private fun followRiderIdle(rider: RoomUser) {
        if (riderStep != null) return
        if (!rider.walking && statusMap.containsKey("mv")) {
            removeStatus("mv")
            updateNeeded = true
        }
        // parou (pouso bloqueado, desmontou em cima): não fica pulando parado
        if (!rider.walking && statusMap.containsKey(JUMP_POSTURE)) setPosture(null)
        val target = rider.currentVector3.vector2
        if (currentVector3.vector2 != target && !rider.walking) {
            val old = currentVector3.vector2
            currentVector3 = Vector3(target, room.roomGamemap.getAbsoluteHeight(target))
            room.roomGamemap.updateRoomEntityMovement(this, old, target)
            updateNeeded = true
        }
        if (bodyRotation != rider.bodyRotation) {
            bodyRotation = rider.bodyRotation
            headRotation = rider.bodyRotation
            updateNeeded = true
        }
    }

    // region Ações usadas pela IA

    private val actions get() = PetAssets.of(petData.type)

    /**
     * Cavalo selado não deita: o horse.swf não tem a sela deitada (a camada 4 só tem os quadros 0, 6, 100..300, 500..700,
     * 1000 e 1100, nenhum 400) e a animação `lay` desenha a sela do quadro 0, em pé, flutuando sobre o cavalo deitado.
     * Dormindo, com fome ou mandado deitar, ele fica em pé.
     */
    private val saddled: Boolean get() = petData.horseData?.hasSaddle == true

    /**
     * Troca a postura (posturas são exclusivas); `null` = em pé. Postura que o asset do tipo não tem vira em pé (o client
     * não a desenharia).
     */
    fun setPosture(posture: String?) {
        val target = posture?.takeIf { actions.has(it) && it != "std" && it != "mv" && !(saddled && it.startsWith("lay")) }
        statusMap.keys.filter { it != target && it in actions.postures && it != "mv" }.forEach { removeStatus(it) }
        if (target != null) addStatus(target, if (target == "sit" || target == "lay") heightOnTile() else "")
        updateNeeded = true
    }

    /** Gesto curto (status `gst` que expira sozinho): o primeiro de [preferred] que o asset tem. */
    fun gesture(vararg preferred: String) {
        val gesture = PetAssets.gesture(petData.type, *preferred) ?: return
        addStatus("gst", gesture, GESTURE_MS)
    }

    /** Fala do tipo para a categoria ([PetVocals]); nada se a sala silenciou os mascotes ou o tipo não tem falas. */
    fun speak(category: PetVocals.Category) {
        if (room.roomData.muteAllPets) return
        val message = HabboServer.habboGame.petManager.vocals.random(petData.type, category) ?: return
        room.sendResponse(
            Outgoing.ROOM_USER_CHAT,
            OutgoingR63A.ROOM_USER_CHAT,
            RoomUserChatData(virtualId = virtualID, message = message, emotion = 0, bubble = RoomChatMessageBubbles.NORMAL)
        )
    }

    fun walkTo(x: Int, y: Int, item: RoomItem? = null) {
        setPosture(null)
        moveTo(x, y, actingItem = item)
    }

    fun face(x: Int, y: Int) {
        val rotation = Direction.calculate(currentVector3.x, currentVector3.y, x, y)
        bodyRotation = rotation
        headRotation = rotation
        updateNeeded = true
    }

    fun standingOn(type: InteractionType): Boolean =
        room.roomGamemap.getHighestItem(currentVector3.vector2)?.furnishing?.interactionType == type

    /**
     * Sobe no ninho (o ninho pode não ser andável: o mascote entra mesmo assim, como na cama). Com [sharedWithPet] (caixa
     * de criação) aceita um outro mascote no mesmo ladrilho: o casal fica junto na caixa. Devolve `true` se está nele.
     */
    fun stepOnto(item: RoomItem, sharedWithPet: Boolean = false): Boolean {
        val target = item.position.vector2
        if (currentVector3.vector2 == target) return true
        val others = room.roomGamemap.getEntitiesFromVector2(target).filter { it !== this }
        if (others.isNotEmpty() && !(sharedWithPet && others.size == 1 && others[0] is RoomPet)) return false

        val old = currentVector3.vector2
        currentVector3 = Vector3(target, room.roomGamemap.getAbsoluteHeight(target))
        room.roomGamemap.updateRoomEntityMovement(this, old, target)
        bodyRotation = item.rotation
        headRotation = item.rotation
        updateNeeded = true
        return true
    }

    fun ownerInRoom(): RoomUser?= room.userManager.entities.values
        .firstOrNull { it is RoomUser && it.habboSession.userInformation.id == petData.userId } as RoomUser?

    fun setItemState(item: RoomItem, state: String) {
        if (item.extraData == state) return
        item.extraData = state
        item.update(updateDb = true, updateClient = true)
    }

    /** A comida acabou: sai da sala e do banco. */
    fun consumeItem(item: RoomItem) {
        if (room.itemManager.removeItem(null, item)) ItemDao.deleteItems(listOf(item.id))
    }

    // endregion

    /**
     * XP para todos na sala (a estrela do PET_EXPERIENCE). Subindo de nível: aviso ao dono (PET_LEVEL_NOTIFICATION),
     * comandos liberados reenviados (o client guarda a lista por mascote) e conquista.
     */
    fun addExperience(amount: Int) {
        val oldLevel = petData.level
        petData.experience += amount

        room.sendResponse(Outgoing.PET_EXPERIENCE, OutgoingR63A.PET_EXPERIENCE, petData.id, virtualID, amount)

        if (petData.level > oldLevel) {
            PetAchievements.onPetLevelUp(petData, oldLevel)
            gesture("joy", "sml")
            speak(PetVocals.Category.LEVEL_UP)
            HabboServer.habboSessionManager.getHabboSessionById(petData.userId)?.let { owner ->
                owner.sendResponse(Outgoing.PET_LEVEL_NOTIFICATION, OutgoingR63A.PET_LEVEL_NOTIFICATION, petData)
                owner.sendResponse(Outgoing.PET_COMMANDS, OutgoingR63A.PET_COMMANDS, PetCommandsData.of(petData))
            }
        }
    }

    /** Grava posição e estado (write-behind por mascote). */
    fun save() {
        syncPosition()
        PetDao.savePet(petData)
    }

    fun syncPosition() {
        petData.x = currentVector3.x
        petData.y = currentVector3.y
        petData.z = currentVector3.z
        petData.rot = bodyRotation
    }

    private fun heightOnTile(): String =
        room.roomGamemap.getHighestItem(currentVector3.vector2)?.height?.toString() ?: ""

    /**
     * Serialização unificada (UsersMessageEvent, ramo pet userType==2) — evolução AS3:
     * pré-shuffle lê só petType; a seção pós-shuffle nasce em 2011-10-05 com
     * ownerId+hasSaddle e cresce por campo (datas do habbo-timeline):
     * isRiding ≥2012-03-23, canBreed ≥2012-03-29, canHarvest ≥2012-04-11,
     * ownerName+rarityLevel+canRevive ≥2012-04-24,
     * hasBreedingPermission+petLevel+petPosture ≥2012-04-30 (estável até 2026).
     */
    override fun serializeHabboResponse(habboResponse: HabboResponse, vararg params: Any) {
        val horse = petData.horseData
        val plant = petData.monsterPlantData
        val now = MonsterPlantCare.clock()

        habboResponse.apply {
            writeInt(petData.id)
            writeUTF(petData.name)
            writeUTF("") // motto
            writeUTF(petData.figureString)
            writeInt(virtualID)
            writeInt(currentVector3.x)
            writeInt(currentVector3.y)
            writeUTF(currentVector3.z.toString())
            writeInt(bodyRotation)
            writeInt(2) // entity type: pet
            writeInt(petData.type) // petType — único campo do ramo pet pré-shuffle

            if (isVersionAtLeast(2011, 10, 5)) {
                writeInt(petData.userId) // ownerId

                if (isVersionAtLeast(2012, 4, 24)) {
                    writeUTF(petData.ownerName)
                    writeInt(petData.rarityLevel)
                }

                writeBoolean(horse?.hasSaddle ?: false)

                // canBreed/hasBreedingPermission: a lista do "Reproduzir" (planta monstro) filtra a sala por eles
                if (isVersionAtLeast(2012, 3, 23)) writeBoolean(petData.ridden) // isRiding
                if (isVersionAtLeast(2012, 3, 29)) writeBoolean(plant?.let { MonsterPlants.canBreed(it, now) } ?: false)
                if (isVersionAtLeast(2012, 4, 11)) writeBoolean(false) // canHarvest
                if (isVersionAtLeast(2012, 4, 24)) writeBoolean(plant?.isDead ?: false) // canRevive

                if (isVersionAtLeast(2012, 4, 30)) {
                    writeBoolean(plant?.allowBreed ?: false) // hasBreedingPermission
                    writeInt(petData.level) // petLevel
                    writeUTF(plant?.let { MonsterPlants.posture(it, now) } ?: "") // petPosture
                }
            }
        }
    }

    companion object {
        private const val GESTURE_MS = 3000

        /** Postura de pulo do horse.swf (o asset também tem `jmp-in`/`jmp-out`). */
        private const val JUMP_POSTURE = "jmp"
    }
}
