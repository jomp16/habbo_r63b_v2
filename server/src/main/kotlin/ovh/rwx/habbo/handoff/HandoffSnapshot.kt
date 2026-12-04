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

package ovh.rwx.habbo.handoff

import com.fasterxml.jackson.databind.JsonNode

/**
 * Tudo o que a instância nova precisa para recriar o cenário idêntico ao da antiga.
 *
 * Compatibilidade: a instância NOVA lê o payload da ANTIGA (código mais velho). Todo campo novo tem default, e o
 * mapper ignora campos desconhecidos (rollback para um build anterior continua lendo o payload).
 */
data class HandoffPayload(
    val schemaVersion: Int = 1,
    val listenerTypes: List<String>,
    val sessions: List<SessionSnapshot>,
    val rooms: List<RoomSnapshot>,
    val global: GlobalSnapshot? = null,
)

/** Estado fora das salas: fotos ainda não compradas, depósitos em baú, lobbies do SnowWar. */
data class GlobalSnapshot(
    val cameraPictures: List<CameraPictureSnapshot> = emptyList(),
    val chestTrades: List<ChestTradeSnapshot> = emptyList(),
    val snowWarLobbies: List<SnowWarLobbySnapshot> = emptyList(),
    val snowWarNextLobbyId: Int = 0,
)

data class CameraPictureSnapshot(val username: String, val takenAt: String, val url: String)

data class ChestTradeSnapshot(
    val userId: Int,
    val chestItemId: Int,
    val isDonation: Boolean,
    val selectedItemIds: List<Int>,
)

data class SnowWarLobbySnapshot(
    val gameId: Int,
    val levelName: String,
    val gameType: Int,
    val fieldTypeId: Int,
    val numberOfTeams: Int,
    val maximumPlayers: Int,
    val owningPlayerName: String,
    val players: List<SnowWarLobbyPlayerSnapshot>,
    /** null = sem contagem; senão o que falta (ms) para a partida começar. */
    val countdownRemainingMs: Long? = null,
)

/** Jogador real (só [userId]) ou bot (com os dados do bot). */
data class SnowWarLobbyPlayerSnapshot(
    val userId: Int,
    val team: Int,
    val botName: String? = null,
    val botFigure: String? = null,
    val botGender: String? = null,
    val botMission: String? = null,
)

data class CryptoSnapshot(
    val type: String,
    val state: IntArray? = null,
    val x: Int = 0,
    val y: Int = 0,
    val innerState: IntArray? = null,
    val innerI: Int = 0,
    val innerJ: Int = 0,
    val outerState: IntArray? = null,
    val outerI: Int = 0,
    val outerJ: Int = 0,
    val rngSeed: Int = 0,
    val rngModulus: Int = 65536,
)

data class SessionSnapshot(
    val fdIndex: Int,
    val isWebSocket: Boolean,
    val userId: Int,
    val release: String,
    val protocolEra: String,
    val habboVersionIso: String,
    val habboVersionBuild: Int,
    val habboVersionPlatform: String = "UNKNOWN",
    val habboVersionReleaseString: String = "",
    /** ClientHello (4000); defaults: a JVM nova lê o payload da antiga. Enums pelo nome. */
    val clientType: String = "",
    val clientPlatform: String = "UNKNOWN",
    val clientDeviceCategory: String = "UNKNOWN",
    val clientFeatures: List<String> = emptyList(),
    val uniqueId: String,
    val osInformation: String,
    val isBot: Boolean,
    val cryptoIn: CryptoSnapshot?,
    val cryptoOut: CryptoSnapshot?,
    val expectedBase64Length: Int,
    val pendingRc4BytesB64: String,
    val pendingDecoderBytesB64: String,
    val currentRoomId: Int?,
    val roomUser: RoomUserSnapshot?,
    /** Teleporte entre salas em curso (o mobi de destino está em outra sala). */
    val targetTeleportId: Int = -1,
    val teleportRoomId: Int? = null,
    val gameSSOToken: String = "",
)

/** Um `IRoomTask` que se reagenda (delay de wired, puck, teleporte do Banzai...): tipo + estado próprio. */
data class TaskSnapshot(val type: String, val data: JsonNode)

data class Vector3Snapshot(val x: Int, val y: Int, val z: Double)

/** Status com prazo: guarda o que FALTA (ms), não o instante absoluto. -1 = sem prazo. */
data class StatusSnapshot(val key: String, val value: String, val remainingMs: Long = -1)

/**
 * Estado interno da entidade (usuário ou mascote) além de posição/visual: prazos, bloqueios, contadores de ociosidade,
 * alvo da caminhada. Os campos de humanoide ficam no default para mascotes.
 */
data class EntityStateSnapshot(
    val statuses: List<StatusSnapshot> = emptyList(),
    val effectId: Int = 0,
    val effectDuration: Int = 0,
    val frozen: Boolean = false,
    val walkingBlocked: Boolean = false,
    val ignoreBlocking: Boolean = false,
    val overrideBlocking: Boolean = false,
    val rollerId: Int = -1,
    val blockedTicks: Int = 0,
    val pendingTeleport: Vector3Snapshot? = null,
    val pendingTeleportRotation: Int = -1,
    val objectiveX: Int? = null,
    val objectiveY: Int? = null,
    val objectiveRotation: Int = 0,
    val objectiveItemId: Int? = null,
    val idle: Boolean = false,
    val idleCount: Int = 0,
    val ticks: Int = 0,
    val currentTick: Int = 0,
    val handItemTicks: Int = 0,
    val handItemCurrentTick: Int = 0,
    val headResetTick: Int = 0,
    val handleVendingId: Int = -1,
    val typing: Boolean = false,
    val danceId: Int = 0,
    val handItem: Int = 0,
    /** Pulos de cavalo limpos seguidos (RoomUser). */
    val horseJumpStreak: Int = 0,
)

data class RoomUserSnapshot(
    val virtualId: Int,
    val x: Int,
    val y: Int,
    val z: Double,
    val headRotation: Int,
    val bodyRotation: Int,
    val idle: Boolean,
    val danceId: Int,
    val handItem: Int,
    val effectId: Int,
    val statuses: Map<String, String>,
    val objectiveX: Int? = null,
    val objectiveY: Int? = null,
    val objectiveRotation: Int = -1,
    /** Payloads antigos não têm: cai no caminho legado (statuses sem prazo, efeito sem duração). */
    val state: EntityStateSnapshot? = null,
)

data class RoomSnapshot(
    val roomId: Int,
    val tickCounter: Int,
    val rollerCounter: Int,
    val roomTimer: Int,
    val pets: List<PetSnapshot>,
    val emptyCounter: Int = 0,
    val hostingCounter: Int = 0,
    val items: List<ItemStateSnapshot> = emptyList(),
    val trades: List<TradeSnapshot> = emptyList(),
    val games: List<RoomGameSnapshot> = emptyList(),
    val tasks: List<TaskSnapshot> = emptyList(),
    val variables: WiredVariablesSnapshot? = null,
)

/**
 * O mobi como está em memória. A sala nova lê os itens do banco e sobrepõe isto: posição/extradata mudados só em
 * memória (`updateDb = false`: pisos do Banzai, relógios, dado rolando, mobis movidos por wired) e ticks pendentes.
 */
data class ItemStateSnapshot(
    val id: Int,
    val x: Int,
    val y: Int,
    val z: Double,
    val rotation: Int,
    val wallPosition: String,
    val extraData: String,
    val ticks: Int = 0,
    val currentTick: Int = 0,
    /** slot do `interactingUsers` → virtualId da entidade (teleporte, portão, máquina de venda). */
    val interactingUsers: Map<Int, Int> = emptyMap(),
    val interactorState: JsonNode? = null,
    val wiredState: JsonNode? = null,
)

data class TradeSnapshot(
    val user1VirtualId: Int,
    val user2VirtualId: Int,
    val state: String,
    val user1Items: List<Int>,
    val user2Items: List<Int>,
    val user1Accepted: Boolean,
    val user2Accepted: Boolean,
    val user1Confirmed: Boolean,
    val user2Confirmed: Boolean,
)

data class RoomGameSnapshot(
    val type: String,
    val running: Boolean,
    val paused: Boolean,
    val configuredTime: Int,
    val teamScores: Map<String, Int>,
    val data: JsonNode? = null,
)

/** Um valor de variável wired com o tipo explícito (o JSON sozinho não distingue Int de Long). */
data class TypedValue(val type: String, val value: String)

data class VariableValueSnapshot(
    val variableId: String,
    val value: TypedValue,
    val createdAt: String,
    val updatedAt: String,
    val ownerId: Int,
    val ownerType: String,
)

data class WiredVariablesSnapshot(
    val room: List<VariableValueSnapshot> = emptyList(),
    val users: List<VariableValueSnapshot> = emptyList(),
    val furni: List<VariableValueSnapshot> = emptyList(),
)

data class PetSnapshot(
    val petId: Int,
    val virtualId: Int,
    val x: Int,
    val y: Int,
    val z: Double,
    val headRotation: Int,
    val bodyRotation: Int,
    val state: EntityStateSnapshot? = null,
    val ai: PetAiSnapshot? = null,
)

/** Estado do [ovh.rwx.habbo.game.pet.PetAI]. Nomes desconhecidos (payload antigo) voltam parado e livre. */
data class PetAiSnapshot(
    val state: String,
    val mode: String = "FREE",
    val ticksLeft: Int = 0,
    val followSide: Int = 0,
    val silent: Boolean = false,
    val searchCooldown: Int = 0,
    val decayCounter: Int = 0,
    val saveCounter: Int = 0,
    val targetItemId: Int = 0,
    val targetActivity: String = "IDLE",
    /** Cavalo montado: virtualId do cavaleiro, religado na etapa 2 (os usuários voltam depois dos mascotes). */
    val riderVirtualId: Int = 0,
    /** Planta monstro: convite de cruzamento pendente (id da planta convidada; 0 nenhum). */
    val plantBreedTarget: Int = 0,
)
