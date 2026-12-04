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

import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.communication.HabboResponse
import ovh.rwx.habbo.communication.isAir
import ovh.rwx.habbo.communication.isVersionAtLeast
import ovh.rwx.habbo.communication.isVersionBefore
import ovh.rwx.habbo.communication.negotiatesFeatures
import ovh.rwx.habbo.communication.hasClientFeature
import ovh.rwx.habbo.communication.ClientFeature
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.RoomChatMessageBubbles
import ovh.rwx.habbo.game.room.RoomChatType
import ovh.rwx.habbo.game.room.tasks.UserChatTask
import ovh.rwx.habbo.handoff.EntityStateSnapshot
import ovh.rwx.habbo.game.user.HabboSession
import ovh.rwx.habbo.util.Vector2
import ovh.rwx.habbo.util.Vector3
import java.util.*

/** O cavaleiro fica 1 acima do cavalo (prior art: Arcturus/Morningstar `RoomUnitRidePet`, z do cavalo + 1). */
const val RIDER_HEIGHT = 1.0

class RoomUser(
    val habboSession: HabboSession,
    room: Room,
    virtualID: Int,
    currentVector3: Vector3,
    headRotation: Int,
    bodyRotation: Int
) : RoomHumanoid(room, virtualID, currentVector3, headRotation, bodyRotation) {

    /**
     * Se o cliente já tem o quarto aberto: só então recebe os broadcasts do quarto (RoomNetworkDispatcher). Quem
     * entra (RoomUserManager.addUser) começa fechado até o UserJoinRoomTask enfileirar o ROOM_OPEN e o resto da
     * carga inicial: um ROOM_USERS de outro usuário antes do ROOM_OPEN derruba o cliente (CoreCommunicationManager,
     * `client.init.core.fail`), o que acontecia quando dois entravam juntos no mesmo quarto.
     */
    @Volatile
    var roomOpened: Boolean = true

    /** Cavalo em que está montado ([ovh.rwx.habbo.game.pet.HorseRiding]); anda 1 acima do chão e o cavalo acompanha. */
    var ridingPet: RoomPet? = null

    /** Pulos limpos seguidos montado ([ovh.rwx.habbo.game.pet.HorseJumping]); zera ao derrubar ou desmontar. */
    var horseJumpStreak: Int = 0

    override val stepHeightOffset: Double get() = if (ridingPet != null) RIDER_HEIGHT else 0.0

    override fun captureHandoffState(): EntityStateSnapshot =
        super.captureHandoffState().copy(horseJumpStreak = horseJumpStreak)

    override fun restoreHandoffState(state: EntityStateSnapshot) {
        super.restoreHandoffState(state)
        horseJumpStreak = state.horseJumpStreak
    }

    override fun onStepPlanned(step: Vector2) {
        ridingPet?.followRider(step, bodyRotation)
    }

    override fun onStoppedWalking() {
        ridingPet?.syncWithRider(this)
    }

    override fun onMovementStepCommitted() {
        ridingPet?.commitRiderStep()
        HabboGame.instance?.achievementManager?.progress(habboSession, "ACH_LegDay", 1, accumulate = true)
        // Por dar uma volta pelo Hotel (primeiro passo em um quarto)
        HabboGame.instance?.achievementManager?.progress(habboSession, "ACH_Tutorial1", 1)
    }

    fun chat(
        virtualID: Int,
        message: String,
        bubble: RoomChatMessageBubbles,
        type: RoomChatType,
        skipCommands: Boolean
    ) {
        room.addTask(UserChatTask(this, virtualID, message, bubble, type, skipCommands))
    }

    /**
     * Serialização unificada (UsersMessageEvent / header pré-shuffle 28) — evolução completa
     * do wire por bissecção AS3 + habbo-timeline:
     * - campos comuns: id, name, motto, figure, roomIndex, x, y, z, dir, entityType.
     * - seção user pré-shuffle (≤2011-10-04): sex, xp, groupId, groupStatus, poolFigure,
     *   [achievementScore ≥ 2010-12-03]. A String depois do groupStatus é a roupa de natação
     *   ("ch=s01/<cor>"), não o nome do grupo: não vazia, o client acrescenta ".bds-10001-<pele>.ss-…" ao
     *   visual e veste o corpo de piscina, que esconde bd/lh/rh (os braços somem fora da piscina).
     * - 2011-10-05 (1º pós-shuffle): +groupName entre groupStatus e poolFigure.
     * - 2011-10-17: xp morre (extinto entre os builds 10-05 e 10-17).
     * - 2014-01-30: +isModerator (Boolean) — o AS3 chama de isModerator; escrever
     *   hasBuildersClub ali era valor trocado.
     * - 2026-05-18 (AIR): +badgesRank (Int).
     * - classic-js (web/Electron, 2026-12, features no ClientHello): depois do isModerator, String reservada +
     *   collectibles (String, nº, itens de 3 Int); depois do badgesRank, Int reservado.
     */
    override fun serializeHabboResponse(habboResponse: HabboResponse, vararg params: Any) {
        habboResponse.apply {
            writeInt(habboSession.userInformation.id)
            writeUTF(habboSession.userInformation.username)
            writeUTF(habboSession.userInformation.motto)
            writeUTF(habboSession.userInformation.figure)
            writeInt(virtualID)
            writeInt(currentVector3.x)
            writeInt(currentVector3.y)
            writeUTF(currentVector3.z.toString())
            writeInt(bodyRotation) // dir no entry — campo 9 do objeto comum em todas as eras
            writeInt(1) // 1 for user, 2 for pet, 3 for bot.
            writeUTF(habboSession.userInformation.gender.lowercase(Locale.getDefault()))

            if (isVersionBefore(2011, 10, 17)) {
                writeInt(-1) // xp — campo extinto entre os builds 2011-10-05 e 2011-10-17
            }

            val group = habboSession.userStats.favoriteGroup

            writeInt(group?.groupData?.id ?: -1)
            writeInt(0) // groupStatus

            if (isVersionAtLeast(2011, 10, 5)) {
                writeUTF(group?.groupData?.name ?: "") // groupName — antes de 2011-10-05 não existe
            }

            writeUTF("") // poolFigure: vazia fora da piscina (senão o client veste o corpo de natação)

            if (isVersionAtLeast(2010, 12, 3)) {
                writeInt(habboSession.userStats.achievementScore)
            }

            if (isVersionAtLeast(2014, 1, 30)) {
                writeBoolean(habboSession.hasPermission("acc_mod_tools")) // isModerator
            }

            // classic-js: String reservada (lida e descartada; sem feature associada) e, com a feature
            // "avatar_collectibles", os colecionáveis do avatar: String + nº de itens + itens de 3 Int. O emulador
            // ainda não tem colecionáveis: vai vazio.
            if (negotiatesFeatures) {
                writeUTF("")
            }
            if (hasClientFeature(ClientFeature.AVATAR_COLLECTIBLES)) {
                writeUTF("") // collectibles: nome/estilo
                writeInt(0) // collectibles: nº de itens
            }

            if (isAir && isVersionAtLeast(2026, 5, 18)) {
                writeInt(0) // badgesRank
            }

            if (negotiatesFeatures) {
                writeInt(0) // reservado: lido e descartado pelo classic-js
            }
        }
    }
}
