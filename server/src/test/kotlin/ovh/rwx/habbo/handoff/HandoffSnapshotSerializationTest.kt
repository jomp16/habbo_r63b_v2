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

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class HandoffSnapshotSerializationTest {
    private val mapper = ObjectMapper().registerKotlinModule()

    @Test
    fun `round trip preserves RC4, Wedgie, AIR platform, room user statuses and pets`() {
        val rc4State = IntArray(256) { (it * 7 + 3) and 0xFF }
        val payload = HandoffPayload(
            schemaVersion = 1,
            listenerTypes = listOf("habbo-tcp", "habbo-ws", "fastfood-tcp", "fastfood-ws"),
            sessions = listOf(
                SessionSnapshot(
                    fdIndex = 0,
                    isWebSocket = true,
                    userId = 4,
                    release = "WIN63-202605181200-123456789",
                    protocolEra = "SHUFFLED",
                    habboVersionIso = "2026-05-18T12:00",
                    habboVersionBuild = 63,
                    habboVersionPlatform = "AIR",
                    habboVersionReleaseString = "WIN63-202605181200-123456789",
                    uniqueId = "uid-air-1",
                    osInformation = "Linux",
                    isBot = false,
                    cryptoIn = CryptoSnapshot(type = "RC4", state = rc4State, x = 12, y = 99),
                    cryptoOut = CryptoSnapshot(
                        type = "WEDGIE",
                        innerState = rc4State, innerI = 1, innerJ = 2,
                        outerState = rc4State, outerI = 3, outerJ = 4,
                        rngSeed = 42, rngModulus = 65536
                    ),
                    expectedBase64Length = 16,
                    pendingRc4BytesB64 = "AQID",
                    pendingDecoderBytesB64 = "BAUG",
                    currentRoomId = 14,
                    roomUser = RoomUserSnapshot(
                        virtualId = 7,
                        x = 5,
                        y = 8,
                        z = 1.5,
                        headRotation = 2,
                        bodyRotation = 4,
                        idle = true,
                        danceId = 3,
                        handItem = 9,
                        effectId = 25,
                        statuses = mapOf("sit" to "1.0", "mv" to "5,8,1.5"),
                        objectiveX = 9,
                        objectiveY = 10,
                        objectiveRotation = 4
                    )
                )
            ),
            rooms = listOf(
                RoomSnapshot(
                    roomId = 14,
                    tickCounter = 6,
                    rollerCounter = 2,
                    roomTimer = 120,
                    pets = listOf(
                        PetSnapshot(petId = 11, virtualId = 8, x = 3, y = 4, z = 0.0, headRotation = 0, bodyRotation = 2)
                    )
                )
            )
        )

        val json = mapper.writeValueAsString(payload)
        val restored: HandoffPayload = mapper.readValue(json)

        assertEquals(payload.listenerTypes, restored.listenerTypes)
        assertEquals(1, restored.sessions.size)
        val s = restored.sessions[0]
        assertEquals("AIR", s.habboVersionPlatform)
        assertEquals("WIN63-202605181200-123456789", s.habboVersionReleaseString)
        assertArrayEquals(rc4State, s.cryptoIn?.state)
        assertEquals(42, s.cryptoOut?.rngSeed)
        assertEquals(mapOf("sit" to "1.0", "mv" to "5,8,1.5"), s.roomUser?.statuses)
        assertEquals(9, s.roomUser?.objectiveX)
        assertEquals(10, s.roomUser?.objectiveY)
        assertEquals(4, s.roomUser?.objectiveRotation)
        assertEquals(1, restored.rooms[0].pets.size)
        assertEquals(8, restored.rooms[0].pets[0].virtualId)
    }

    private data class SampleComponentState(val running: Boolean, val ticks: Int, val ids: List<Int>)

    @Test
    fun `v2 room state round trips through the handoff mapper`() {
        val payload = HandoffPayload(
            schemaVersion = 2,
            listenerTypes = listOf("habbo-tcp"),
            sessions = emptyList(),
            rooms = listOf(
                RoomSnapshot(
                    roomId = 14,
                    tickCounter = 6,
                    rollerCounter = 2,
                    roomTimer = 120,
                    pets = emptyList(),
                    items = listOf(
                        ItemStateSnapshot(
                            id = 99, x = 1, y = 2, z = 0.5, rotation = 2, wallPosition = "", extraData = "-1",
                            ticks = 40, currentTick = 3, interactingUsers = mapOf(1 to 7),
                            interactorState = HandoffCodec.encode(SampleComponentState(true, 12, listOf(1, 2))),
                            wiredState = HandoffCodec.encode(true),
                        )
                    ),
                    trades = listOf(
                        TradeSnapshot(7, 8, "CONFIRMING", listOf(1), listOf(2, 3), true, true, true, false)
                    ),
                    games = listOf(RoomGameSnapshot("BATTLE_BANZAI", true, false, 60, mapOf("RED" to 10))),
                    tasks = listOf(TaskSnapshot("wired_delay", HandoffCodec.encode(mapOf("counter" to 3)))),
                    variables = WiredVariablesSnapshot(
                        users = listOf(
                            VariableValueSnapshot(
                                "v1", HandoffCodec.typed(5_000_000_000L), "2026-12-01T10:00", "2026-12-01T10:05",
                                4, "USER"
                            )
                        )
                    ),
                )
            ),
            global = GlobalSnapshot(snowWarLobbies = emptyList(), snowWarNextLobbyId = 9),
        )

        val restored: HandoffPayload = HandoffCodec.mapper.readValue(HandoffCodec.mapper.writeValueAsString(payload))
        val room = restored.rooms.single()
        val item = room.items.single()

        assertEquals(mapOf(1 to 7), item.interactingUsers)
        assertEquals(SampleComponentState(true, 12, listOf(1, 2)), HandoffCodec.decode<SampleComponentState>(item.interactorState!!))
        assertEquals(true, item.wiredState!!.asBoolean())
        assertEquals(listOf(2, 3), room.trades.single().user2Items)
        assertEquals(10, room.games.single().teamScores["RED"])
        assertEquals(3, room.tasks.single().data["counter"].asInt())
        // Long continua Long (o JSON puro devolveria Int ou Long conforme o valor)
        assertEquals(5_000_000_000L, HandoffCodec.untyped(room.variables!!.users.single().value))
        assertEquals(9, restored.global?.snowWarNextLobbyId)
    }

    @Test
    fun `typed values keep the exact numeric type`() {
        listOf<Any>(1, 2L, 3.5, true, "x").forEach { value ->
            val restored = HandoffCodec.untyped(HandoffCodec.typed(value))
            assertEquals(value, restored)
            assertEquals(value.javaClass, restored.javaClass)
        }
    }

    @Test
    fun `payload from an older instance (v1) still parses with empty defaults`() {
        val v1 = """
            {"schemaVersion":1,"listenerTypes":["habbo-tcp"],"sessions":[],
             "rooms":[{"roomId":3,"tickCounter":1,"rollerCounter":0,"roomTimer":9,
                       "pets":[{"petId":1,"virtualId":2,"x":0,"y":0,"z":0.0,"headRotation":0,"bodyRotation":0}]}]}
        """.trimIndent()

        val restored: HandoffPayload = HandoffCodec.mapper.readValue(v1)

        assertEquals(null, restored.global)
        assertEquals(emptyList<ItemStateSnapshot>(), restored.rooms.single().items)
        assertEquals(null, restored.rooms.single().pets.single().state)
    }

    @Test
    fun `unknown fields from a newer instance are ignored (rollback)`() {
        val newer = """{"schemaVersion":9,"listenerTypes":[],"sessions":[],"rooms":[],"somethingNew":{"a":1}}"""

        val restored: HandoffPayload = HandoffCodec.mapper.readValue(newer)

        assertEquals(9, restored.schemaVersion)
    }
}
