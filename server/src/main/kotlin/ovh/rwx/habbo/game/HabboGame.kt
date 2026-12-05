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

package ovh.rwx.habbo.game

import kotlinx.coroutines.*
import org.jasypt.util.password.PasswordEncryptor
import org.jasypt.util.password.StrongPasswordEncryptor
import org.slf4j.LoggerFactory
import ovh.rwx.habbo.HabboServer
import ovh.rwx.habbo.communication.HabboHandler
import ovh.rwx.habbo.config.HabboConfig
import ovh.rwx.habbo.game.achievement.AchievementManager
import ovh.rwx.habbo.game.badge.BadgeManager
import ovh.rwx.habbo.game.effect.EffectManager
import ovh.rwx.habbo.game.camera.CameraManager
import ovh.rwx.habbo.game.catalog.CatalogManager
import ovh.rwx.habbo.game.chest.ChestManager
import ovh.rwx.habbo.game.figure.FigureManager
import ovh.rwx.habbo.game.group.GroupManager
import ovh.rwx.habbo.game.campaign.CampaignCalendarManager
import ovh.rwx.habbo.game.gamecenter.GameCenterManager
import ovh.rwx.habbo.game.habbicon.HabbiconManager
import ovh.rwx.habbo.game.item.ItemManager
import ovh.rwx.habbo.game.landing.LandingManager
import ovh.rwx.habbo.game.moderation.ModerationManager
import ovh.rwx.habbo.game.navigator.NavigatorManager
import ovh.rwx.habbo.game.permission.PermissionManager
import ovh.rwx.habbo.game.pet.PetManager
import ovh.rwx.habbo.game.room.Room
import ovh.rwx.habbo.game.room.RoomManager
import ovh.rwx.habbo.game.snowwar.SnowWarManager
import ovh.rwx.habbo.game.user.HabboSessionManager
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

class HabboGame : AutoCloseable {
    private val log = LoggerFactory.getLogger(javaClass)

    var habboHandler: HabboHandler? = null
    var sessionManager: HabboSessionManager? = null
    var config: HabboConfig? = null

    val gameJob = SupervisorJob()
    val gameScope = CoroutineScope(Dispatchers.Default + gameJob)

    val passwordEncryptor: PasswordEncryptor = StrongPasswordEncryptor()
    val landingManager: LandingManager = LandingManager()
    val roomManager: RoomManager = RoomManager()
    val itemManager: ItemManager = ItemManager()
    val catalogManager: CatalogManager = CatalogManager()
    val navigatorManager: NavigatorManager = NavigatorManager()
    val permissionManager: PermissionManager = PermissionManager()
    val moderationManager: ModerationManager = ModerationManager()
    val groupManager: GroupManager = GroupManager()
    val cameraManager: CameraManager = CameraManager()
    val achievementManager: AchievementManager = AchievementManager()
    val figureManager: FigureManager = FigureManager()
    val petManager: PetManager = PetManager()
    val badgeManager: BadgeManager = BadgeManager()
    val effectManager: EffectManager = EffectManager()
    val habbiconManager: HabbiconManager = HabbiconManager()
    val chestManager: ChestManager = ChestManager()
    val snowWarManager: SnowWarManager = SnowWarManager()
    val campaignCalendarManager: CampaignCalendarManager = CampaignCalendarManager()
    val gameCenterManager: GameCenterManager = GameCenterManager()

    private val loadJobs = mutableListOf<Job>()

    @Volatile
    var pausedForHandoff: Boolean = false

    init {
        // o external_variables (furnidata, figuredata, Habbicons) já foi lido pelo HabboServer antes daqui
        loadJobs += gameScope.launch { landingManager.load() }
        loadJobs += gameScope.launch { itemManager.load() }
        loadJobs += gameScope.launch { catalogManager.load() }
        loadJobs += gameScope.launch { navigatorManager.load() }
        loadJobs += gameScope.launch { permissionManager.load() }
        loadJobs += gameScope.launch { moderationManager.load() }
        loadJobs += gameScope.launch { groupManager.load() }
        loadJobs += gameScope.launch { achievementManager.load() }
        loadJobs += gameScope.launch { figureManager.load() }
        loadJobs += gameScope.launch { petManager.load() }
        loadJobs += gameScope.launch { badgeManager.load() }
        loadJobs += gameScope.launch { effectManager.load() }
        loadJobs += gameScope.launch { habbiconManager.load() }
        loadJobs += gameScope.launch { snowWarManager.load() }
        loadJobs += gameScope.launch { campaignCalendarManager.load() }
        loadJobs += gameScope.launch { gameCenterManager.load() }

        // 1. Guardamos a referência do Job do RoomManager
        val roomJob = gameScope.launch { roomManager.load() }
        loadJobs += roomJob

        // 2. Lançamos o CameraManager, mas mandamos ele esperar o RoomManager terminar
        loadJobs += gameScope.launch {
            roomJob.join() // Suspende essa coroutine até que roomManager.load() termine
            cameraManager.load()
        }

        launchPeriodic(TimeUnit.MINUTES.toMillis(1)) {
            HabboServer.habboSessionManager.habboSessions.values
                .filter { it.authenticated && !it.handshaking && !it.habboSubscription.validUserSubscription }
                .forEach { it.habboSubscription.clearHabboClub() }
        }

        if (HabboServer.habboConfig.timerConfig.creditsSeconds > 0) {
            launchPeriodic(TimeUnit.SECONDS.toMillis(HabboServer.habboConfig.timerConfig.creditsSeconds.toLong())) {
                HabboServer.habboSessionManager.habboSessions.values
                    .filter { it.authenticated && !it.handshaking }
                    .forEach { it.rewardUser() }
            }
        }

        launchPeriodic(TimeUnit.MINUTES.toMillis(1)) {
            HabboServer.habboSessionManager.habboSessions.values
                .filter { it.authenticated && !it.handshaking }
                .forEach { it.processPeriodicAchievements() }
        }

        launchPeriodic(TimeUnit.SECONDS.toMillis(HabboServer.habboConfig.roomTaskConfig.saveItemSeconds.toLong())) {
            roomManager.rooms.values.filter { it.running }.forEach(Room::saveRoom)

            HabboServer.habboSessionManager.habboSessions.values
                .filter { it.authenticated && !it.handshaking }
                .forEach { it.saveAllQueuedStuffs() }

            achievementManager.saveQueuedAchievements()
        }
    }

    /** Bloqueia até todos os loads paralelos terminarem (chamado antes do bind do Netty). */
    fun awaitLoaded() = runBlocking { loadJobs.joinAll() }

    private fun launchPeriodic(intervalMs: Long, initialDelayMs: Long = 0L, action: suspend () -> Unit): Job =
        gameScope.launch {
            if (initialDelayMs > 0L) delay(initialDelayMs.milliseconds)
            while (isActive) {
                try {
                    if (!pausedForHandoff) action()
                } catch (e: CancellationException) {
                    break
                } catch (e: Exception) {
                    log.error("Error executing periodic task in HabboGame", e)
                }
                delay(intervalMs.milliseconds)
            }
        }

    override fun close() {
        gameJob.cancel()
    }

    companion object {
        /**
         * Seam do grafo de jogo: o servidor atribui no boot (HabboServer delega
         * [ovh.rwx.habbo.HabboServer.habboGame] para cá); testes unitários atribuem um
         * grafo leve sem disparar o init do HabboServer (que roda Flyway/DB).
         */
        @JvmStatic
        var instance: HabboGame? = null
    }
}