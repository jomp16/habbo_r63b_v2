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

package ovh.rwx.habbo.game.room.games.banzai

import io.mockk.every
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ovh.rwx.habbo.config.BanzaiConfig
import ovh.rwx.habbo.config.GameConfig
import ovh.rwx.habbo.game.HabboGame
import ovh.rwx.habbo.game.item.InteractionType
import ovh.rwx.habbo.game.item.WiredData
import ovh.rwx.habbo.game.item.interactors.TimerItemInteractor
import ovh.rwx.habbo.game.item.wired.WiredHarness
import ovh.rwx.habbo.game.item.wired.trigger.triggers.WiredTriggerScoreAchieved
import ovh.rwx.habbo.game.room.games.GameTeam
import ovh.rwx.habbo.game.room.games.RoomGameType
import ovh.rwx.habbo.util.Vector2
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

class BattleBanzaiGameTest : WiredHarness() {
    private val timerInteractor = TimerItemInteractor()

    @Before
    fun setUpBanzai() {
        furnishing("bb_patch", InteractionType.BATTLE_BANZAI_TILE)
        furnishing("bb_red_gate", InteractionType.BATTLE_BANZAI_GATE_RED)
        furnishing("bb_puck", InteractionType.BATTLE_BANZAI_PUCK)
        furnishing("bb_counter", InteractionType.BATTLE_BANZAI_COUNTER)
        furnishing("bb_score_r", InteractionType.BATTLE_BANZAI_SCOREBOARD_RED)
        furnishing("wall_block", InteractionType.DEFAULT)

        itemManager.furniInteractor[InteractionType.BATTLE_BANZAI_COUNTER] = timerInteractor
        every { HabboGame.instance!!.config!!.gameConfig } returns GameConfig(banzai = BanzaiConfig(strict = true))
    }

    @Test
    fun `registra jogo sob demanda ao interagir com mobi banzai colocado apos abrir sala`() {
        val tile = item(100, "bb_patch", 2, 2)
        assertNotNull(room.gameManager.getGameForItem(tile))
        assertTrue(room.gameManager.getGame(RoomGameType.BATTLE_BANZAI) is BattleBanzaiGame)
    }

    @Test
    fun `tick nao encerra jogo imediatamente quando sala nao tem tiles banzai`() {
        val game = room.gameManager.registerGame(RoomGameType.BATTLE_BANZAI) as BattleBanzaiGame
        game.start()
        assertTrue(game.running)

        game.tick()
        assertTrue("Jogo sem tiles não deve parar sozinho no primeiro tick", game.running)
    }

    @Test
    fun `pausar e retomar pelo timer preserva placar e restaura tiles neutros para 1`() {
        val timer = item(200, "bb_counter", 1, 1).apply { extraData = "30" }
        val tile = item(201, "bb_patch", 2, 2).apply { extraData = "0" }
        initGamemap()

        timerInteractor.onTrigger(room, null, timer, hasRights = true, request = 1)
        val game = room.gameManager.getGame(RoomGameType.BATTLE_BANZAI) as BattleBanzaiGame
        assertTrue(game.running)
        assertEquals("1", tile.extraData)

        game.addScore(GameTeam.RED, 5)

        // Pausa
        timerInteractor.onTrigger(room, null, timer, hasRights = true, request = 1)
        assertFalse(game.running)
        assertTrue(game.paused)
        assertEquals("0", tile.extraData)

        // Retoma
        timerInteractor.onTrigger(room, null, timer, hasRights = true, request = 1)
        assertTrue(game.running)
        assertFalse(game.paused)
        assertEquals("1", tile.extraData)
        assertEquals("Placar deve ser preservado ao retomar da pausa", 5, game.teamScores[GameTeam.RED])
    }

    @Test
    fun `sair da sala atualiza contador do portao e strict mode nao vaza vaga em gateAssignments`() {
        val gate1 = item(300, "bb_red_gate", 2, 2).apply { extraData = "0" }
        val gate2 = item(301, "bb_red_gate", 3, 2).apply { extraData = "0" }
        initGamemap()
        val game = room.gameManager.getGameForItem(gate1) as BattleBanzaiGame

        // 5 jogadores entram pelo gate1 -> time RED cheio (strict = true)
        val users = (1..6).map { roomUser(it, 2, 2) }
        users.take(5).forEach { game.onUserWalksOn(it, gate1) }
        assertEquals("5", gate1.extraData)

        // 6º jogador tenta entrar pelo gate2 -> bloqueado por strict, não pode ocupar vaga fantasma no gate2
        game.onUserWalksOn(users[5], gate2)
        assertEquals("5", gate2.extraData)

        // 1º jogador sai da sala -> contador cai para 4 e 6º jogador consegue entrar pelo gate2
        game.onEntityLeaveRoom(users[0])
        assertEquals("4", gate1.extraData)
        assertEquals("4", gate2.extraData)

        game.onUserWalksOn(users[5], gate2)
        assertEquals("5", gate2.extraData)
    }

    @Test
    fun `addScore dispara WiredTriggerScoreAchieved com pontuacao acumulada`() {
        val triggerItem = item(400, "bb_score_r", 1, 1)
        wiredDataByItem[triggerItem.id] = WiredData(triggerItem.id, 0, emptyList(), "", listOf(3, GameTeam.RED.color), "")
        val trigger = WiredTriggerScoreAchieved(room, triggerItem)
        val game = room.gameManager.registerGame(RoomGameType.BATTLE_BANZAI) as BattleBanzaiGame

        val triggeredField = WiredTriggerScoreAchieved::class.java.getDeclaredField("triggered").apply { isAccessible = true }
        room.itemManager.wiredHandler.addWiredItem(Vector2(1, 1), trigger)

        game.addScore(GameTeam.RED, 1)
        assertFalse("Com 1 ponto não deve atingir meta 3", triggeredField.getBoolean(trigger))

        game.addScore(GameTeam.RED, 1)
        assertFalse("Com 2 pontos não deve atingir meta 3", triggeredField.getBoolean(trigger))

        game.addScore(GameTeam.RED, 1)
        assertTrue("Com 3 pontos acumulados deve disparar meta 3", triggeredField.getBoolean(trigger))
    }

    @Test
    fun `puck encurralado entre dois bloqueios encerra sem StackOverflowError`() {
        val puck = item(500, "bb_puck", 4, 4).apply { extraData = "1" }
        // Bloqueia norte (4,3) e sul (4,5)
        item(501, "wall_block", 4, 3)
        item(502, "wall_block", 4, 5)
        initGamemap()

        val user = roomUser(1, 4, 4).apply { bodyRotation = 0 } // olhando para o norte
        val game = room.gameManager.getGameForItem(puck) as BattleBanzaiGame

        game.handlePuckKick(user, puck, velocity = 6)
        assertEquals("0", puck.extraData)
        assertEquals(Vector2(4, 4), puck.position.vector2)
    }

    @Test
    fun `floodFill iterativo trava area cercada e para o timer quando arena inteira trava`() {
        val timer = item(600, "bb_counter", 0, 0).apply { extraData = "30" }
        val tiles = mutableMapOf<Pair<Int, Int>, ovh.rwx.habbo.game.item.room.RoomItem>()
        var id = 601
        for (x in 2..4) {
            for (y in 2..4) {
                tiles[x to y] = item(id++, "bb_patch", x, y).apply { extraData = "1" }
            }
        }
        initGamemap()

        val gate = item(700, "bb_red_gate", 1, 1)
        val user = roomUser(1, 1, 1)
        val game = room.gameManager.getGameForItem(gate) as BattleBanzaiGame
        game.onUserWalksOn(user, gate)

        timerInteractor.onTrigger(room, null, timer, hasRights = true, request = 1)
        assertTrue(game.running)

        // Trava 7 das 8 bordas da arena 3x3 (RED = color 1 -> locked = 5), deixando (3,2) para o golpe final
        val borderCoords = listOf(2 to 2, 4 to 2, 2 to 3, 4 to 3, 2 to 4, 3 to 4, 4 to 4)
        borderCoords.forEach { coord -> tiles[coord]!!.extraData = "5" }
        tiles[3 to 2]!!.extraData = "4"

        game.onUserWalksOn(user, tiles[3 to 2]!!)
        game.tick()

        assertEquals("5", tiles[3 to 3]!!.extraData)
        assertFalse("Jogo deve encerrar quando todos os tiles travam", game.running)
        assertEquals("Relógio deve zerar ao encerrar por arena completa", "0", timer.extraData)
    }

    @Test
    fun `acesso concorrente entre entrada no portao, saida da sala e tick nao lanca excecao`() {
        val gate = item(800, "bb_red_gate", 2, 2)
        val tile = item(801, "bb_patch", 3, 3).apply { extraData = "1" }
        initGamemap()
        val game = room.gameManager.getGameForItem(gate) as BattleBanzaiGame
        game.start()

        val users = (1..8).map { roomUser(it, 2, 2) }
        val pool = Executors.newFixedThreadPool(4)
        val latch = CountDownLatch(4)
        val failure = AtomicReference<Throwable?>(null)

        fun runWorker(block: () -> Unit) {
            pool.submit {
                try {
                    block()
                } catch (t: Throwable) {
                    failure.compareAndSet(null, t)
                } finally {
                    latch.countDown()
                }
            }
        }

        runWorker { repeat(200) { i -> game.onUserWalksOn(users[i % users.size], gate) } }
        runWorker { repeat(200) { i -> game.onEntityLeaveRoom(users[i % users.size]) } }
        runWorker { repeat(200) { i -> game.onUserWalksOn(users[i % users.size], tile) } }
        runWorker { repeat(200) { game.tick() } }

        latch.await()
        pool.shutdown()

        val err = failure.get()
        if (err != null) throw AssertionError("Erro de concorrência no BattleBanzaiGame", err)
    }
}
