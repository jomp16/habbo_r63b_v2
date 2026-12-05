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
import ovh.rwx.habbo.game.item.interactors.BreedingNestItemInteractor
import ovh.rwx.habbo.game.item.room.RoomItem
import ovh.rwx.habbo.game.room.user.RoomPet
import ovh.rwx.habbo.game.room.user.RoomUser
import ovh.rwx.habbo.handoff.PetAiSnapshot
import ovh.rwx.habbo.util.Direction
import ovh.rwx.habbo.util.Vector2
import kotlin.math.abs
import kotlin.random.Random

/**
 * Comportamento do mascote, um passo por tick maior da sala (500 ms), sempre na thread da sala.
 *
 * Regras (artigo "Pet Training" de 2009 e FAQ de mascotes da Sulake):
 * - comando obedecido dá XP (a estrela do PET_EXPERIENCE) e cansa; cansado, com fome ou com sede, ele desobedece;
 * - quanto maior o nível, mais obediente;
 * - comer recupera energia e cada comida rende várias porções; água, brinquedo e ninho são usados sozinhos;
 * - faminto, fica fraco e triste e dorme o tempo todo; dorme no ninho se houver um na sala.
 *
 * As posturas e gestos são os do asset do cachorro (`dog.swf`): posturas `std sit lay beg ded jmp pla spk eat snf scr`,
 * gestos (`gst`) `sml sad agr puz joy`. Não existe postura de sono nem de beber: dorme deitado e bebe com `eat`.
 */
class PetAI(private val pet: RoomPet) {
    /** O que o mascote está fazendo agora. */
    private enum class Activity { IDLE, ROAM, GO_TO_ITEM, EAT, DRINK, PLAY, SLEEP, POSE, GO_TO_OWNER, RIDDEN, BREED }

    /** Ordem do dono que vale até "livre": parado no lugar ou seguindo (lado: -1 esquerda, 0 atrás, 1 direita). */
    private enum class Mode { FREE, STAY, FOLLOW }

    private var activity = Activity.IDLE
    private var mode = Mode.FREE
    private var followSide = 0
    private var silent = false

    /** Ticks restantes da atividade atual (pose, comer, beber, brincar) ou até a próxima decisão (parado). */
    private var ticksLeft = randomIdle()
    private var decayCounter = 0
    private var saveCounter = 0

    /** Mobi alvo (comida, água, brinquedo, ninho, bola) e o que fazer ao chegar. */
    private var targetItemId = 0
    private var targetActivity = Activity.IDLE

    /** Sem comida/água/ninho na sala: não procura de novo a cada tick. */
    private var searchCooldown = 0

    /**
     * Ticks de espera depois de mandar andar: o moveTo só agenda o UserMoveTask (roda no próximo tick da sala), então
     * logo após o pedido o mascote ainda parece parado e a IA concluiria que já chegou.
     */
    private var walkGrace = 0

    /**
     * Planta monstro: id da planta de outro dono que esta convidou para cruzar ([MonsterPlantCare.requestBreed]), até
     * ele aceitar ou recusar; 0 sem convite. Vai no handoff.
     */
    var plantBreedTarget = 0

    private val data get() = pet.petData
    private val room get() = pet.room

    private val isStarving get() = data.hunger >= STARVING
    private val isTired get() = data.energy <= data.maxEnergy * TIRED_PERCENT / 100

    // region Tick

    fun tick() {
        if (++decayCounter >= DECAY_TICKS) {
            decayCounter = 0
            decayNeeds()
        }
        if (++saveCounter >= SAVE_TICKS) {
            saveCounter = 0
            pet.save()
        }
        if (searchCooldown > 0) searchCooldown--
        val settling = walkGrace > 0
        if (settling) walkGrace--

        when (activity) {
            Activity.SLEEP -> tickSleep()
            Activity.EAT, Activity.DRINK, Activity.PLAY, Activity.POSE -> if (--ticksLeft <= 0) finishTimedActivity()
            Activity.GO_TO_ITEM, Activity.GO_TO_OWNER -> if (!settling && !pet.walking) arrivedWithoutTrigger()
            Activity.ROAM -> if (!settling && !pet.walking) becomeIdle()
            // montado sem cavaleiro (não deveria acontecer): volta a ser livre
            Activity.RIDDEN -> if (pet.rider == null) becomeIdle()
            Activity.BREED -> tickBreed()
            Activity.IDLE -> {}
        }

        if (activity == Activity.IDLE || activity == Activity.ROAM) decide()
        if (mode == Mode.FOLLOW && activity != Activity.SLEEP) tickFollow()
    }

    /**
     * Montado: o cavalo só acompanha o cavaleiro ([ovh.rwx.habbo.game.room.user.RoomPet.followRider]). Cansa mais que
     * andando sozinho e, sem energia, o cavaleiro desce ("o cavalo precisa de alguma energia para ser montado").
     */
    fun tickRidden() {
        if (++decayCounter >= DECAY_TICKS) {
            decayCounter = 0
            needs(hunger = 1, thirst = 1)
            data.energy = (data.energy - (data.maxEnergy * RIDING_ENERGY_PERCENT / 100).coerceAtLeast(1)).coerceAtLeast(0)
        }
        if (++saveCounter >= SAVE_TICKS) {
            saveCounter = 0
            pet.save()
        }
        if (data.energy <= 0) {
            pet.rider?.let { HorseRiding.dismount(it) }
            return
        }
        tickRiddenWill()
    }

    /**
     * Montado com o cavaleiro parado, o cavalo anda sozinho e leva o cavaleiro junto (guia "Conquistas | Mascotes":
     * o "upador" de pulos é só o cavalo montado num cercado com obstáculo, comida, água e brinquedo, e ele "para de
     * pular" quando a energia zera): com sede ou fome vai à água/comida, às vezes ao brinquedo, senão passeia. Quem anda
     * é o cavaleiro ([RoomUser.moveTo], sem `actingItem`: o clique no pote é o "encher" do dono), então o pulo nos
     * obstáculos e o cavalo acompanhando funcionam como numa caminhada pedida pelo usuário.
     *
     * Estado: [targetActivity] = o que fazer ao chegar (ROAM = só passear; IDLE = nada pendente), [targetItemId] o
     * mobi e [ticksLeft] a espera até a próxima vontade; os três já vão no handoff ([captureHandoff]).
     */
    private fun tickRiddenWill() {
        val rider = pet.rider ?: return
        if (walkGrace > 0) {
            walkGrace--
            return
        }
        if (rider.walking) {
            // o cavaleiro está conduzindo: a vontade do cavalo espera ele parar
            if (targetActivity == Activity.IDLE) ticksLeft = randomRiddenIdle()
            return
        }
        if (targetActivity != Activity.IDLE) {
            arriveRidden()
            return
        }
        if (--ticksLeft > 0) return
        decideRidden(rider)
    }

    private fun decideRidden(rider: RoomUser) {
        ticksLeft = randomRiddenIdle()
        val wanted = when {
            data.thirst >= THIRSTY -> nearestItem(InteractionType.PET_DRINK) { usable(it, InteractionType.PET_DRINK) }
                ?.let { it to Activity.DRINK }

            data.hunger >= HUNGRY -> nearestItem(InteractionType.PET_FOOD)?.let { it to Activity.EAT }
            Random.nextInt(3) == 0 && data.energy > data.maxEnergy / 2 ->
                nearestItem(InteractionType.PET_TOY)?.let { it to Activity.PLAY }

            else -> null
        }
        if (wanted != null) {
            val (item, then) = wanted
            targetItemId = item.id
            targetActivity = then
            if (isNear(item)) arriveRidden() else riderWalk(rider, item.position.vector2)
            return
        }
        val tile = randomFreeTile() ?: return
        targetActivity = Activity.ROAM
        riderWalk(rider, tile)
    }

    private fun riderWalk(rider: RoomUser, target: Vector2) {
        if (rider.moveTo(target.x, target.y)) {
            walkGrace = WALK_GRACE_TICKS
        } else {
            targetItemId = 0
            targetActivity = Activity.IDLE
        }
    }

    /** A caminhada que o cavalo pediu acabou: usa o mobi se chegou ao lado (o cavaleiro pode ter mudado o rumo). */
    private fun arriveRidden() {
        val item = room.itemManager.items[targetItemId]
        val then = targetActivity
        targetItemId = 0
        targetActivity = Activity.IDLE
        ticksLeft = randomRiddenIdle()
        if (item == null || !isNear(item)) return

        when (then) {
            Activity.EAT -> eat(item)
            Activity.DRINK -> if (!isEmptyBowl(item)) drink(item)
            Activity.PLAY -> {
                changeHappiness(10)
                data.energy = (data.energy - data.maxEnergy * 5 / 100).coerceAtLeast(0)
                say(PetVocals.Category.PLAYING)
                pet.gesture("joy", "sml")
            }

            else -> {}
        }
    }

    private fun isNear(item: RoomItem): Boolean {
        val pos = pet.currentVector3
        return item.affectedTiles.any { abs(it.x - pos.x) <= 1 && abs(it.y - pos.y) <= 1 }
    }

    /** Alguém vem montar: fica parado em pé até ele chegar (o Arcturus segura o cavalo com `setWalkTimeOut`). */
    fun holdForRider() {
        if (activity == Activity.SLEEP || activity == Activity.RIDDEN) return
        mode = Mode.FREE
        pose("std", MOUNT_HOLD_TICKS)
    }

    /** Alguém montou: larga o que estava fazendo. */
    fun onMounted() {
        becomeIdle()
        mode = Mode.FREE
        if (pet.walking) pet.stopWalking()
        pet.setPosture(null)
        activity = Activity.RIDDEN
    }

    fun onDismounted() {
        if (activity == Activity.RIDDEN) becomeIdle()
    }

    /** Necessidades a cada [DECAY_TICKS]: acordado gasta, dormindo recupera energia. */
    private fun decayNeeds() {
        if (activity == Activity.SLEEP) {
            val inNest = pet.standingOn(InteractionType.PET_NEST)
            val gain = (data.maxEnergy * (if (inNest) 10 else 5) / 100).coerceAtLeast(1)
            // faminto não recupera além de 1/4: fica fraco
            val cap = if (isStarving) data.maxEnergy / 4 else data.maxEnergy
            if (data.energy < cap) data.energy = (data.energy + gain).coerceAtMost(cap)
            if (Random.nextInt(2) == 0) needs(hunger = 1, thirst = 1)
            return
        }

        needs(hunger = 1, thirst = 1)
        if (activity == Activity.ROAM || mode == Mode.FOLLOW) data.energy = (data.energy - 1).coerceAtLeast(0)

        val unhappy = data.hunger >= HUNGRY || data.thirst >= THIRSTY
        if (unhappy || Random.nextInt(4) == 0) changeHappiness(-1)
    }

    private fun needs(hunger: Int, thirst: Int) {
        data.hunger = (data.hunger + hunger).coerceIn(0, PetLevel.MAX_NEED)
        data.thirst = (data.thirst + thirst).coerceIn(0, PetLevel.MAX_NEED)
    }

    private fun changeHappiness(delta: Int) {
        data.happiness = (data.happiness + delta).coerceIn(0, PetLevel.MAX_HAPPINESS)
    }

    /** Parado ou passeando: escolhe o próximo comportamento pela prioridade das necessidades. */
    private fun decide() {
        // faminto come antes de qualquer coisa; sem comida na sala, dorme (fraco e triste)
        if (isStarving && searchCooldown == 0 && goToItem(InteractionType.PET_FOOD, Activity.EAT)) return
        if (isTired || isStarving) {
            goSleep()
            return
        }
        // com fome ou sede ele larga o "fica"/"segue" e vai comer/beber: com fome ele ignora todo comando (inclusive o
        // "livre"), então só procurar comida em modo livre o deixava parado, sem comer, até passar de STARVING
        if (searchCooldown == 0) {
            if (data.thirst >= THIRSTY && goToItem(InteractionType.PET_DRINK, Activity.DRINK)) {
                mode = Mode.FREE
                say(PetVocals.Category.THIRSTY)
                return
            }
            if (data.hunger >= HUNGRY && goToItem(InteractionType.PET_FOOD, Activity.EAT)) {
                mode = Mode.FREE
                say(PetVocals.Category.HUNGRY)
                return
            }
            if (data.hunger >= HUNGRY || data.thirst >= THIRSTY) searchCooldown = DECAY_TICKS
        }
        if (activity != Activity.IDLE || --ticksLeft > 0) return

        val roll = Random.nextInt(100)
        when {
            mode != Mode.FREE -> idleGesture()
            roll < 55 -> roam()
            roll < 65 && data.energy > data.maxEnergy / 2 && goToItem(InteractionType.PET_TOY, Activity.PLAY) -> {}
            roll < 80 && PetAssets.idlePostures(data.type).isNotEmpty() ->
                pose(PetAssets.idlePostures(data.type).random(), Random.nextInt(8, 20))
            else -> idleGesture()
        }
        if (activity == Activity.IDLE) ticksLeft = randomIdle()
    }

    private fun idleGesture() {
        val talk = Random.nextInt(IDLE_TALK_CHANCE) == 0
        when {
            data.happiness >= 70 -> {
                pet.gesture("sml")
                if (talk) say(PetVocals.Category.GENERIC_HAPPY)
            }

            data.happiness < 30 || isStarving -> {
                pet.gesture("sad")
                if (talk) say(PetVocals.Category.GENERIC_SAD)
            }

            talk -> say(PetVocals.Category.GENERIC_NEUTRAL)
        }
        ticksLeft = randomIdle()
    }

    private fun roam() {
        val target = randomFreeTile() ?: return
        walk(target.x, target.y)
        activity = Activity.ROAM
    }

    private fun walk(x: Int, y: Int, item: RoomItem? = null) {
        pet.walkTo(x, y, item)
        walkGrace = WALK_GRACE_TICKS
    }

    /** Saindo da atividade atual: o brinquedo interrompido no meio da brincadeira volta ao estado parado. */
    private fun leaveActivity() {
        if (activity == Activity.BREED) {
            room.itemManager.items[targetItemId]?.let { nest -> BreedingNestItemInteractor.of(nest)?.leave(nest, pet) }
            return
        }
        if (activity != Activity.PLAY) return
        room.itemManager.items[targetItemId]
            ?.takeIf { it.furnishing.interactionType == InteractionType.PET_TOY && it.furnishing.interactionModesCount > 1 }
            ?.let { pet.setItemState(it, "0") }
    }

    private fun becomeIdle() {
        leaveActivity()
        activity = Activity.IDLE
        ticksLeft = randomIdle()
        targetItemId = 0
        targetActivity = Activity.IDLE
    }

    // endregion

    // region Necessidades e mobis

    /** Vai até o mobi mais próximo do tipo; o [ovh.rwx.habbo.game.item.interactors.PetItemInteractor] avisa a chegada. */
    private fun goToItem(type: InteractionType, then: Activity): Boolean {
        val item = nearestItem(type) { usable(it, type) } ?: return false
        leaveActivity()
        targetItemId = item.id
        targetActivity = then
        activity = Activity.GO_TO_ITEM
        // já junto do mobi (ao lado ou EM CIMA dele): não há caminhada, então o interactor nunca avisaria a chegada e o
        // mascote ficava parado ao lado da comida sem comer
        if (type != InteractionType.PET_NEST && isNear(item)) {
            onReachedItem(item)
            return true
        }
        // ninho: anda até ele e sobe ao chegar; o resto: para ao lado e o interactor avisa a chegada
        walk(item.position.x, item.position.y, item.takeIf { type != InteractionType.PET_NEST })
        return true
    }

    private fun usable(item: RoomItem, type: InteractionType): Boolean = when (type) {
        InteractionType.PET_DRINK -> !isEmptyBowl(item)
        else -> true
    }

    private fun nearestItem(type: InteractionType, filter: (RoomItem) -> Boolean = { true }): RoomItem? {
        val pos = pet.currentVector3
        return room.itemManager.items.values.asSequence()
            .filter { it.furnishing.interactionType == type && filter(it) }
            .minByOrNull { abs(it.position.x - pos.x) + abs(it.position.y - pos.y) }
    }

    /** Chegou ao lado do mobi pedido (chamado pelo interactor quando a caminhada termina). */
    fun onReachedItem(item: RoomItem) {
        if (activity != Activity.GO_TO_ITEM || item.id != targetItemId) return
        val pos = pet.currentVector3
        val near = item.affectedTiles.any { abs(it.x - pos.x) <= 1 && abs(it.y - pos.y) <= 1 }
        if (!near) {
            becomeIdle()
            return
        }

        pet.face(item.position.x, item.position.y)
        when (targetActivity) {
            Activity.EAT -> startTimed(Activity.EAT, "eat", EAT_TICKS)
            Activity.DRINK -> if (isEmptyBowl(item)) becomeIdle() else startTimed(Activity.DRINK, "eat", DRINK_TICKS)
            Activity.PLAY -> {
                startTimed(Activity.PLAY, "pla", PLAY_TICKS)
                say(PetVocals.Category.PLAYING)
                if (item.furnishing.interactionModesCount > 1) pet.setItemState(item, "1")
            }

            else -> becomeIdle()
        }
    }

    /** A caminhada acabou sem o interactor chamar (ninho, dono, bola, caminho bloqueado). */
    private fun arrivedWithoutTrigger() {
        when {
            activity == Activity.GO_TO_OWNER -> {
                pet.ownerInRoom()?.let { pet.face(it.currentVector3.x, it.currentVector3.y) }
                pose("sit", 10)
            }

            targetActivity == Activity.BREED -> arriveAtNest()

            targetActivity == Activity.SLEEP -> {
                room.itemManager.items[targetItemId]?.takeIf { it.furnishing.interactionType == InteractionType.PET_NEST }
                    ?.let { pet.stepOnto(it) }
                startSleep()
            }

            else -> becomeIdle()
        }
    }

    private fun startTimed(newActivity: Activity, posture: String, ticks: Int) {
        if (activity != newActivity) leaveActivity()
        activity = newActivity
        ticksLeft = ticks
        pet.setPosture(posture)
    }

    private fun finishTimedActivity() {
        val item = room.itemManager.items[targetItemId]
        when (activity) {
            Activity.EAT -> item?.let { eat(it) }
            Activity.DRINK -> item?.let { drink(it) }
            Activity.PLAY -> {
                changeHappiness(10)
                data.energy = (data.energy - data.maxEnergy * 5 / 100).coerceAtLeast(0)
                if (item != null && item.furnishing.interactionModesCount > 1) pet.setItemState(item, "0")
                pet.gesture("joy", "sml")
            }

            else -> {}
        }
        pet.setPosture(null)
        becomeIdle()
    }

    /** Uma porção: a comida tem `interaction_modes_count` porções (estado = porções comidas) e some ao acabar. */
    private fun eat(item: RoomItem) {
        data.hunger = (data.hunger - FOOD_NUTRITION).coerceAtLeast(0)
        val energyBefore = data.energy
        if (!isStarving) data.energy = (data.energy + data.maxEnergy * 15 / 100).coerceAtMost(data.maxEnergy)
        changeHappiness(5)
        pet.gesture("sml")
        say(PetVocals.Category.EATING)
        // os "pontos de comida" são a energia que a porção deu (o nível do mascote limita quanto ele absorve)
        PetAchievements.onPetFed(item.userId, data.energy - energyBefore)

        val portions = item.furnishing.interactionModesCount.coerceAtLeast(1)
        val eaten = (item.extraData.toIntOrNull() ?: 0) + 1
        if (eaten >= portions) pet.consumeItem(item) else pet.setItemState(item, eaten.toString())
    }

    /**
     * Água: o pote com vários estados esvazia um nível por gole (o dono enche de novo); o de um estado não acaba. O
     * estado é o nível da água como o asset desenha: 0 = vazio (waterbowl_basic não tem a camada da água no quadro 0),
     * `interactionModesCount - 1` = cheio (a lâmina cresce do quadro 1 ao 5).
     */
    private fun drink(item: RoomItem) {
        data.thirst = (data.thirst - WATER_NUTRITION).coerceAtLeast(0)
        say(PetVocals.Category.DRINKING)
        data.energy = (data.energy + data.maxEnergy * 5 / 100).coerceAtMost(data.maxEnergy)
        changeHappiness(3)

        if (item.furnishing.interactionModesCount > 1) {
            val level = ((item.extraData.toIntOrNull() ?: 0) - 1).coerceAtLeast(0)
            pet.setItemState(item, level.toString())
        }
    }

    private fun isEmptyBowl(item: RoomItem): Boolean =
        item.furnishing.interactionModesCount > 1 && (item.extraData.toIntOrNull() ?: 0) <= 0

    // endregion

    // region Sono

    private fun goSleep() {
        if (activity == Activity.SLEEP) return
        if (!(activity == Activity.GO_TO_ITEM && targetActivity == Activity.SLEEP)) {
            if (!pet.standingOn(InteractionType.PET_NEST) && goToItem(InteractionType.PET_NEST, Activity.SLEEP)) return
        }
        startSleep()
    }

    private fun startSleep() {
        leaveActivity()
        say(if (isStarving) PetVocals.Category.HUNGRY else PetVocals.Category.SLEEPING)
        activity = Activity.SLEEP
        targetItemId = 0
        targetActivity = Activity.IDLE
        pet.setPosture(PetAssets.sleepPosture(data.type))
    }

    /** Acorda descansado; faminto, só acorda quando aparece comida na sala (conferido a cada [DECAY_TICKS]). */
    private fun tickSleep() {
        if (isStarving) {
            if (decayCounter == 0 && nearestItem(InteractionType.PET_FOOD) != null) wakeUp()
        } else if (data.energy >= data.maxEnergy * 90 / 100) {
            wakeUp()
        }
    }

    private fun wakeUp() {
        pet.setPosture(null)
        becomeIdle()
    }

    // endregion

    // region Seguir o dono

    private fun tickFollow() {
        val owner = pet.ownerInRoom() ?: run {
            mode = Mode.FREE
            return
        }
        if (walkGrace > 0 || pet.walking || activity == Activity.POSE) return

        val target = followTarget(owner) ?: return
        val pos = pet.currentVector3
        if (pos.x == target.x && pos.y == target.y) return
        if (abs(pos.x - owner.currentVector3.x) <= 1 && abs(pos.y - owner.currentVector3.y) <= 1 && followSide == 0) return

        becomeIdle()
        walk(target.x, target.y)
    }

    /** Atrás do dono, ou ao lado esquerdo/direito dele (relativo para onde ele olha). */
    private fun followTarget(owner: RoomUser): Vector2? {
        val rotation = when (followSide) {
            -1 -> (owner.bodyRotation + 6) % 8
            1 -> (owner.bodyRotation + 2) % 8
            else -> (owner.bodyRotation + 4) % 8
        }
        val tile = neighbour(owner.currentVector3.vector2, rotation)
        return tile.takeIf { !room.roomGamemap.isBlocked(it, ignoreUsers = false) } ?: owner.currentVector3.vector2
    }

    // endregion

    // region Comandos

    /**
     * Comando do dono pelo chat ("<nome> <comando>"). Desobedece se não aprendeu, se está dormindo, cansado, com fome
     * ou com sede, ou se perder no sorteio de obediência (cresce com nível e felicidade). Para cruzar, também precisa
     * estar feliz e ter a energia que o cruzamento gasta ([PetBreeding.energyCost]).
     */
    fun handleCommand(command: PetCommand, owner: RoomUser) {
        if (!command.availableFor(data.type)) return
        if (data.level < command.levelRequired) {
            pet.gesture("puz", "que", "sad")
            say(PetVocals.Category.UNKNOWN_COMMAND)
            return
        }
        if (activity == Activity.SLEEP && command != PetCommand.FREE) {
            say(PetVocals.Category.SLEEPING)
            return
        }

        val breed = command == PetCommand.BREED
        // cruzar gasta muita energia (FAQ dos filhotes): sem metade da energia, o mascote recusa
        val tooTired = data.energy < command.energyCost || (breed && data.energy < PetBreeding.energyCost(data))
        // "com fome demais" ou "infeliz" não cruza (FAQ dos filhotes; a fome já vale para todo comando)
        val hungry = data.hunger >= HUNGRY
        val thirsty = data.thirst >= THIRSTY
        val sad = breed && data.happiness < BREED_MIN_HAPPINESS
        if (tooTired || hungry || thirsty || sad || Random.nextDouble() > obedienceChance()) {
            when {
                tooTired -> say(PetVocals.Category.TIRED)
                hungry -> say(PetVocals.Category.HUNGRY)
                thirsty -> say(PetVocals.Category.THIRSTY)
                sad -> say(PetVocals.Category.GENERIC_SAD)
                else -> say(PetVocals.Category.DISOBEY)
            }
            if (tooTired || hungry || thirsty || sad) pet.gesture("sad") else pet.gesture("agr", "thr", "sad")
            return
        }

        if (!perform(command, owner)) {
            pet.gesture("puz", "que", "sad")
            say(PetVocals.Category.UNKNOWN_COMMAND)
            return
        }

        data.energy = (data.energy - command.energyCost).coerceAtLeast(0)
        if (command.experience > 0) pet.addExperience(command.experience)
    }

    /** Fala por conta própria, exceto depois do comando "cala" (o "fala" ainda funciona, como no habboxwiki). */
    private fun say(category: PetVocals.Category) {
        if (!silent) pet.speak(category)
    }

    private fun obedienceChance(): Double = (0.55 + data.level * 0.02 + data.happiness * 0.002).coerceAtMost(0.98)

    /** Executa o comando; `false` = não dá para cumprir agora (sem pote, sem ninho, sem bola…). */
    private fun perform(command: PetCommand, owner: RoomUser): Boolean {
        when (command) {
            PetCommand.FREE -> {
                mode = Mode.FREE
                silent = false
                if (activity == Activity.SLEEP) wakeUp() else stopAndStand()
            }

            PetCommand.STAND -> stopAndStand()
            PetCommand.SPEAK -> {
                if (silent) return false
                pose("spk", COMMAND_POSE_TICKS)
                // "fala: o mascote fala (balão) na hora" (habboxwiki)
                pet.speak(
                    if (data.happiness >= 70) PetVocals.Category.GENERIC_HAPPY else PetVocals.Category.GENERIC_NEUTRAL
                )
            }

            PetCommand.PLAY -> if (!goToItem(InteractionType.PET_TOY, Activity.PLAY)) pose("pla", 10)
            PetCommand.SILENT -> {
                say(PetVocals.Category.MUTED)
                silent = true
            }
            PetCommand.HERE -> {
                mode = Mode.FREE
                val front = frontOf(owner) ?: return false
                stopAndStand()
                activity = Activity.GO_TO_OWNER
                walk(front.x, front.y)
            }

            PetCommand.STAY -> {
                mode = Mode.STAY
                stopAndStand()
            }

            PetCommand.FOLLOW, PetCommand.FOLLOW_LEFT, PetCommand.FOLLOW_RIGHT -> {
                mode = Mode.FOLLOW
                followSide = when (command) {
                    PetCommand.FOLLOW_LEFT -> -1
                    PetCommand.FOLLOW_RIGHT -> 1
                    else -> 0
                }
                stopAndStand()
            }

            PetCommand.NEST -> {
                val nest = nearestItem(InteractionType.PET_NEST) ?: return false
                stopAndStand()
                targetItemId = nest.id
                targetActivity = Activity.SLEEP
                activity = Activity.GO_TO_ITEM
                walk(nest.position.x, nest.position.y)
            }

            PetCommand.DRINK -> {
                stopAndStand()
                if (!goToItem(InteractionType.PET_DRINK, Activity.DRINK)) return false
            }

            PetCommand.BREED -> return goBreed()

            PetCommand.PLAY_FOOTBALL -> {
                // a bola de futebol não tem interactor próprio (o "football" do banco não é um InteractionType)
                val pos = pet.currentVector3
                val ball = room.itemManager.items.values
                    .filter { it.itemName.startsWith("fball_ball") }
                    .minByOrNull { abs(it.position.x - pos.x) + abs(it.position.y - pos.y) } ?: return false
                stopAndStand()
                activity = Activity.ROAM
                walk(ball.position.x, ball.position.y)
            }

            // poses simples (sentar, deitar, pedir, fingir de morto, pular, dançar, coaxar, soprar fogo…)
            else -> pose(command.postureFor(data.type) ?: return false, COMMAND_POSE_TICKS)
        }
        return true
    }

    /**
     * Interrompe a caminhada antes da pose. Fica parado ANTES do stopWalking: o stopWalking dispara o interactor do mobi
     * alvo, e o [onReachedItem] ignora a chegada quando a atividade já não é ir até o mobi.
     */
    private fun pose(posture: String, ticks: Int) {
        becomeIdle()
        if (pet.walking) pet.stopWalkingAtStep()
        startTimed(Activity.POSE, posture, ticks)
    }

    private fun stopAndStand() {
        becomeIdle()
        if (pet.walking) pet.stopWalkingAtStep()
        pet.setPosture(null)
    }

    /** Ladrilho livre à frente do dono, ou o primeiro livre em volta dele. */
    private fun frontOf(owner: RoomUser): Vector2? {
        val center = owner.currentVector3.vector2
        return (0..7).asSequence()
            .map { neighbour(center, (owner.bodyRotation + it) % 8) }
            .firstOrNull { !room.roomGamemap.isBlocked(it) }
    }

    private fun neighbour(center: Vector2, rotation: Int): Vector2 {
        val (dx, dy) = Direction.fromCode(rotation).getOffset()
        return Vector2(center.x + dx, center.y + dy)
    }

    // region Cruzamento (caixa de criação)

    /**
     * "Cruzar": vai até a caixa da espécie mais próxima que tem lugar ([BreedingNestItemInteractor.accepts]). Se o par
     * já está na caixa, para ao lado e entra ao chegar (o ladrilho ocupado não tem caminho).
     */
    private fun goBreed(): Boolean {
        val pos = pet.currentVector3
        val nest = room.itemManager.items.values.asSequence()
            .filter { it.furnishing.interactionType == InteractionType.PET_BREEDING_NEST }
            .filter { BreedingNestItemInteractor.of(it)?.accepts(it, pet) == true }
            .minByOrNull { abs(it.position.x - pos.x) + abs(it.position.y - pos.y) } ?: return false
        if (activity == Activity.BREED && targetItemId == nest.id) return true

        mode = Mode.FREE
        stopAndStand()
        targetItemId = nest.id
        targetActivity = Activity.BREED
        activity = Activity.GO_TO_ITEM
        val tile = nest.position.vector2
        val target = if (room.roomGamemap.getEntitiesFromVector2(tile).none { it !== pet }) tile
        else (0..7).asSequence().map { neighbour(tile, it) }
            .firstOrNull { it == pos.vector2 || !room.roomGamemap.isBlocked(it) } ?: return false
        if (isNear(nest) && target == pos.vector2) arriveAtNest() else walk(target.x, target.y)
        return true
    }

    /** Chegou ao lado da caixa: sobe nela (dividindo o ladrilho com o par) e avisa a caixa. */
    private fun arriveAtNest() {
        val nest = room.itemManager.items[targetItemId]
        val interactor = nest?.let { BreedingNestItemInteractor.of(it) }
        if (nest == null || interactor == null || !isNear(nest) || !interactor.accepts(nest, pet) ||
            !pet.stepOnto(nest, sharedWithPet = true) || !interactor.join(room, nest, pet)
        ) {
            becomeIdle()
            return
        }
        activity = Activity.BREED
        targetActivity = Activity.IDLE
        pet.setPosture(null)
    }

    /** Na caixa: fica até a caixa liberar ([releaseFromNest]); se ela sumiu ou não o conta mais, sai sozinho. */
    private fun tickBreed() {
        val nest = room.itemManager.items[targetItemId]
        if (nest == null || BreedingNestItemInteractor.of(nest)?.contains(nest, pet) != true) releaseFromNest()
    }

    /** A caixa liberou (cruzou, cancelou, prazo vencido, par saiu de vez): volta a ser livre, sem avisar a caixa. */
    fun releaseFromNest() {
        if (activity != Activity.BREED) return
        activity = Activity.IDLE
        targetItemId = 0
        targetActivity = Activity.IDLE
        ticksLeft = randomIdle()
    }

    // endregion

    /** Carinho: fica feliz (a XP vem do [RoomPet.addExperience] no handler). */
    fun onScratched() {
        changeHappiness(SCRATCH_HAPPINESS)
        if (activity != Activity.SLEEP) pet.gesture("sml")
    }

    // endregion

    private fun randomFreeTile(): Vector2? {
        val model = room.roomModel
        val pos = pet.currentVector3
        repeat(10) {
            val x = (pos.x + Random.nextInt(-ROAM_RADIUS, ROAM_RADIUS + 1)).coerceIn(0, model.mapSizeX - 1)
            val y = (pos.y + Random.nextInt(-ROAM_RADIUS, ROAM_RADIUS + 1)).coerceIn(0, model.mapSizeY - 1)
            val vec = Vector2(x, y)
            if ((x != pos.x || y != pos.y) && !room.roomGamemap.isBlocked(vec) && vec != model.doorVector3.vector2) return vec
        }
        return null
    }

    // region Handoff

    internal fun captureHandoff(): PetAiSnapshot = PetAiSnapshot(
        state = activity.name,
        mode = mode.name,
        ticksLeft = ticksLeft,
        followSide = followSide,
        silent = silent,
        searchCooldown = searchCooldown,
        decayCounter = decayCounter,
        saveCounter = saveCounter,
        targetItemId = targetItemId,
        targetActivity = targetActivity.name,
        riderVirtualId = pet.rider?.virtualID ?: 0,
        plantBreedTarget = plantBreedTarget,
    )

    /** Payload da JVM antiga com estados que não existem mais: volta parado e livre. */
    internal fun restoreHandoff(snapshot: PetAiSnapshot) {
        activity = Activity.entries.firstOrNull { it.name == snapshot.state } ?: Activity.IDLE
        mode = Mode.entries.firstOrNull { it.name == snapshot.mode } ?: Mode.FREE
        ticksLeft = snapshot.ticksLeft.takeIf { it > 0 } ?: randomIdle()
        followSide = snapshot.followSide.coerceIn(-1, 1)
        searchCooldown = snapshot.searchCooldown.coerceAtLeast(0)
        decayCounter = snapshot.decayCounter
        saveCounter = snapshot.saveCounter.coerceAtLeast(0)
        targetItemId = snapshot.targetItemId
        targetActivity = Activity.entries.firstOrNull { it.name == snapshot.targetActivity } ?: Activity.IDLE
        silent = snapshot.silent
        plantBreedTarget = snapshot.plantBreedTarget
        // a caminhada em curso é retomada pelo resumeHandoffWalk; ao terminar, o tick trata a chegada
    }

    // endregion

    companion object {
        /** Necessidades mudam a cada 30 s (60 ticks de 500 ms): fome e sede chegam a 100 em ~50 min acordado. */
        const val DECAY_TICKS = 60

        /** Grava o mascote no banco a cada minuto (write-behind) além do recolher/descarregar a sala. */
        const val SAVE_TICKS = 120

        const val HUNGRY = 60
        const val THIRSTY = 60
        const val STARVING = 90
        const val TIRED_PERCENT = 10

        const val FOOD_NUTRITION = 40
        const val WATER_NUTRITION = 50
        const val SCRATCH_HAPPINESS = 10

        /** Abaixo disso o mascote está triste e não aceita cruzar. */
        const val BREED_MIN_HAPPINESS = 30

        const val EAT_TICKS = 8
        const val DRINK_TICKS = 6
        const val PLAY_TICKS = 10
        /** Pose de comando dura 3 s e o mascote volta a fazer o que quer (issue 2490 do Morningstar, sobre o oficial). */
        const val COMMAND_POSE_TICKS = 6
        const val ROAM_RADIUS = 5
        const val WALK_GRACE_TICKS = 2

        /** Quanto o cavalo espera parado o cavaleiro chegar (igual à espera do [HorseRiding]). */
        const val MOUNT_HOLD_TICKS = 60

        /** Parado, 1 em N vezes o mascote comenta como está (só tipos com falas no gamedata). */
        const val IDLE_TALK_CHANCE = 4

        /** Energia gasta por [DECAY_TICKS] com alguém montado (% da máxima): ~25 min até cansar de vez. */
        const val RIDING_ENERGY_PERCENT = 2

        private fun randomIdle() = Random.nextInt(6, 20)

        /** Montado e parado, o cavalo espera 3–8 s antes de seguir a própria vontade. */
        private fun randomRiddenIdle() = Random.nextInt(6, 16)
    }
}
