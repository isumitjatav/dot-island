package com.nothing.island.ai.gamemode

import android.app.Notification
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.telecom.Call
import com.nothing.island.ai.engine.DownloadProgressState
import com.nothing.island.ai.engine.IslandEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit test suite for [GameModeDetector] foreground game detection and auto-hide resolution.
 */
class GameModeDetectorTest {

    private lateinit var detector: GameModeDetector

    private val gamePackages = setOf(
        "com.epicgames.fortnite",
        "com.supercell.clashofclans",
        "com.miHoYo.GenshinImpact",
        "com.mojang.minecraftpe"
    )

    private val nonGamePackages = setOf(
        "com.whatsapp",
        "com.spotify.music",
        "com.google.android.youtube",
        "com.android.chrome"
    )

    @Before
    fun setUp() {
        detector = GameModeDetector(
            ownPackageName = "com.nothing.island.ai",
            packageCategoryResolver = { pkg ->
                if (gamePackages.contains(pkg)) {
                    ApplicationInfo.CATEGORY_GAME
                } else if (nonGamePackages.contains(pkg)) {
                    ApplicationInfo.CATEGORY_UNDEFINED
                } else {
                    null
                }
            },
            launcherPackagesProvider = {
                setOf("com.nothing.launcher", "com.google.android.apps.nexuslauncher")
            }
        )
    }

    // =========================================================================
    // 1. CATEGORY_GAME DETECTION
    // =========================================================================

    @Test
    fun testCategoryGame_hidesOverlay_whenAutoHideEnabled() {
        val isGame = detector.isGame("com.epicgames.fortnite", Configuration.ORIENTATION_PORTRAIT)
        assertTrue("Fortnite must be detected as a game via CATEGORY_GAME", isGame)

        val shouldHide = detector.shouldHideOverlay(
            autoHideInGames = true,
            foregroundPackage = "com.epicgames.fortnite",
            orientation = Configuration.ORIENTATION_PORTRAIT
        )
        assertTrue("Overlay must hide when autoHideInGames = true and game is foreground", shouldHide)
    }

    @Test
    fun testCategoryGame_leavesVisible_whenAutoHideDisabled() {
        val shouldHide = detector.shouldHideOverlay(
            autoHideInGames = false,
            foregroundPackage = "com.epicgames.fortnite",
            orientation = Configuration.ORIENTATION_PORTRAIT
        )
        assertFalse("Overlay must stay visible when autoHideInGames = false even if game is foreground", shouldHide)
    }

    // =========================================================================
    // 2. LANDSCAPE IMMERSIVE FULLSCREEN DETECTION
    // =========================================================================

    @Test
    fun testLandscapeFullscreen_hidesOverlay_whenAutoHideEnabled() {
        // Non-game app running in landscape orientation
        val isGameOrFullscreen = detector.isGame("com.spotify.music", Configuration.ORIENTATION_LANDSCAPE)
        assertTrue("Landscape orientation for non-system app must trigger game-mode fullscreen", isGameOrFullscreen)

        val shouldHide = detector.shouldHideOverlay(
            autoHideInGames = true,
            foregroundPackage = "com.spotify.music",
            orientation = Configuration.ORIENTATION_LANDSCAPE
        )
        assertTrue("Overlay must hide during landscape fullscreen when autoHideInGames = true", shouldHide)
    }

    @Test
    fun testLandscapeFullscreen_leavesVisible_whenAutoHideDisabled() {
        val shouldHide = detector.shouldHideOverlay(
            autoHideInGames = false,
            foregroundPackage = "com.spotify.music",
            orientation = Configuration.ORIENTATION_LANDSCAPE
        )
        assertFalse("Overlay must stay visible during landscape fullscreen when autoHideInGames = false", shouldHide)
    }

    // =========================================================================
    // 3. EXIT GAME / RESTORE OVERLAY
    // =========================================================================

    @Test
    fun testExitGame_toLauncher_restoresOverlay() {
        // Step 1: In game -> hidden
        assertTrue(detector.shouldHideOverlay(true, "com.miHoYo.GenshinImpact", Configuration.ORIENTATION_LANDSCAPE))

        // Step 2: User presses home -> launcher active
        val shouldHideOnHome = detector.shouldHideOverlay(
            autoHideInGames = true,
            foregroundPackage = "com.nothing.launcher",
            orientation = Configuration.ORIENTATION_PORTRAIT
        )
        assertFalse("Exiting game to Nothing Launcher must immediately restore overlay", shouldHideOnHome)
    }

    @Test
    fun testExitGame_toNormalApp_restoresOverlay() {
        // Step 1: In game -> hidden
        assertTrue(detector.shouldHideOverlay(true, "com.mojang.minecraftpe", Configuration.ORIENTATION_LANDSCAPE))

        // Step 2: Switch to messaging app in portrait
        val shouldHideOnChat = detector.shouldHideOverlay(
            autoHideInGames = true,
            foregroundPackage = "com.whatsapp",
            orientation = Configuration.ORIENTATION_PORTRAIT
        )
        assertFalse("Switching from game to WhatsApp portrait must restore overlay", shouldHideOnChat)
    }

    // =========================================================================
    // 4. EXCLUSIONS
    // =========================================================================

    @Test
    fun testExclusions_ownPackageNeverHides() {
        assertFalse(
            "Own app must never trigger game hide in portrait",
            detector.shouldHideOverlay(true, "com.nothing.island.ai", Configuration.ORIENTATION_PORTRAIT)
        )
        assertFalse(
            "Own app must never trigger game hide in landscape",
            detector.shouldHideOverlay(true, "com.nothing.island.ai", Configuration.ORIENTATION_LANDSCAPE)
        )
    }

    @Test
    fun testExclusions_launchersNeverHide() {
        assertFalse(
            "Nothing Launcher must never trigger game hide in portrait",
            detector.shouldHideOverlay(true, "com.nothing.launcher", Configuration.ORIENTATION_PORTRAIT)
        )
        assertFalse(
            "Nothing Launcher must never trigger game hide in landscape",
            detector.shouldHideOverlay(true, "com.nothing.launcher", Configuration.ORIENTATION_LANDSCAPE)
        )
        assertFalse(
            "Nexus Launcher must never trigger game hide",
            detector.shouldHideOverlay(true, "com.google.android.apps.nexuslauncher", Configuration.ORIENTATION_PORTRAIT)
        )
    }

    @Test
    fun testExclusions_systemPackagesNeverHide() {
        assertFalse(
            "Android framework must never trigger game hide",
            detector.shouldHideOverlay(true, "android", Configuration.ORIENTATION_PORTRAIT)
        )
        assertFalse(
            "SystemUI must never trigger game hide even in landscape",
            detector.shouldHideOverlay(true, "com.android.systemui", Configuration.ORIENTATION_LANDSCAPE)
        )
    }

    @Test
    fun testExclusions_nullOrBlankPackageNeverHides() {
        assertFalse("Null package must not hide overlay", detector.shouldHideOverlay(true, null))
        assertFalse("Blank package must not hide overlay", detector.shouldHideOverlay(true, ""))
        assertFalse("Whitespace package must not hide overlay", detector.shouldHideOverlay(true, "   "))
    }

    @Test
    fun testTransientSystemWindowsIgnored_gameModePersists() {
        assertTrue(GameModeDetector.isTransientSystemWindow("com.android.systemui"))
        assertTrue(GameModeDetector.isTransientSystemWindow("com.nothing.gamemode"))
        assertTrue(GameModeDetector.isTransientSystemWindow("com.nothing.ntgamedashboard"))
        assertTrue(GameModeDetector.isTransientSystemWindow("com.google.android.inputmethod.latin"))
        assertFalse(GameModeDetector.isTransientSystemWindow("com.pubg.imobile"))
    }

    @Test
    fun testOsGameModeSignal_hidesPortraitOrUncategorizedGamesWhenEnabled() {
        // Portrait game without manifest CATEGORY_GAME (like com.tallteam.citychase) where Nothing OS nt_game_mode_gaming=1
        assertTrue(
            "OS Game Mode active signal must hide overlay even for portrait app without CATEGORY_GAME",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.tallteam.citychase",
                orientation = Configuration.ORIENTATION_PORTRAIT,
                isSystemGameModeActive = true,
            ),
        )
        assertTrue(
            "OS Game Mode active signal must hide overlay even before foreground package arrives",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = null,
                orientation = Configuration.ORIENTATION_PORTRAIT,
                isSystemGameModeActive = true,
            ),
        )
        assertFalse(
            "Launcher exclusion still applies even if OS signal lags",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.nothing.launcher",
                orientation = Configuration.ORIENTATION_PORTRAIT,
                isSystemGameModeActive = true,
            ),
        )
    }

    @Test
    fun testKnownGamePrefixesDetectedEvenWithoutCategory() {
        assertTrue(detector.isGame("com.pubg.imobile", Configuration.ORIENTATION_PORTRAIT))
        assertTrue(detector.isGame("com.tencent.ig", Configuration.ORIENTATION_PORTRAIT))
        assertTrue(detector.isGame("com.dts.freefireth", Configuration.ORIENTATION_PORTRAIT))
        assertTrue(detector.isGame("com.activision.callofduty.shooter", Configuration.ORIENTATION_PORTRAIT))
    }

    // =========================================================================
    // 5. FULLSCREEN / GAME BREAKTHROUGH & RE-HIDE POLICY
    // =========================================================================

    @Test
    fun testGameMode_keepsAmbientAndPromotionalStatesHidden() {
        val noisyAppHighImportance = IslandEvent.NotificationPosted(
            id = "noisy_non_msg",
            packageName = "com.example.store",
            title = "Flash Deal Live",
            text = "Open app for 10% off",
            category = null,
            importance = 4, // IMPORTANCE_HIGH on marketing channel, NOT a message/alert
            notificationPriority = 1,
            isMessagingStyle = false,
            isStarredOrPriorityContact = false,
        )

        val ambientEvents: List<IslandEvent?> = listOf(
            null, // IDLE / Mascot
            IslandEvent.MediaPlaybackChanged(
                id = "m1",
                packageName = "com.spotify.music",
                trackTitle = "Song",
                artistName = "Artist",
                isPlaying = true,
            ),
            IslandEvent.ChargingConnected(
                id = "c1",
                batteryLevel = 65,
                chargeType = "WARP",
                isFastCharging = true,
            ),
            IslandEvent.BatteryStateChanged(
                id = "b1",
                batteryLevel = 80,
                isCharging = true,
            ),
            noisyAppHighImportance,
            IslandEvent.NotificationPosted(
                id = "promo1",
                packageName = "com.shopping.app",
                title = "50% Off Flash Sale",
                text = "Tap to shop now",
                category = Notification.CATEGORY_PROMO,
                importance = 4,
                notificationPriority = 1,
            ),
            IslandEvent.NotificationPosted(
                id = "low1",
                packageName = "com.whatsapp",
                title = "Muted group",
                text = "New photo",
                category = Notification.CATEGORY_MESSAGE,
                importance = 2, // IMPORTANCE_LOW
                notificationPriority = -1,
            ),
            IslandEvent.NotificationPosted(
                id = "prog1",
                packageName = "com.android.chrome",
                title = "Downloading file.zip",
                text = "45%",
                category = Notification.CATEGORY_PROGRESS,
                hasProgress = true,
                progress = 45,
                maxProgress = 100,
                progressState = DownloadProgressState.DOWNLOADING,
                importance = 4,
            ),
        )

        ambientEvents.forEach { event ->
            assertTrue(
                "Ambient/promo event ${event?.id} must stay hidden in BGMI fullscreen game",
                detector.resolveShouldHideOverlay(
                    autoHideInGames = true,
                    foregroundPackage = "com.pubg.imobile",
                    orientation = Configuration.ORIENTATION_LANDSCAPE,
                    activeEvent = event,
                    allowCallsInGames = true,
                    allowPriorityMessagesInGames = true,
                )
            )
        }
    }

    @Test
    fun testGameMode_callsBreakThrough_andReHideWhenCallEnds() {
        val ringing = IslandEvent.IncomingCallRinging(
            id = "call_1",
            callId = "call_1",
            callerDisplayName = "Mom",
        )
        assertFalse(
            "Incoming ringing call must break through fullscreen game",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = ringing,
                allowCallsInGames = true,
            )
        )

        val connected = IslandEvent.CallConnected(
            id = "call_1_conn",
            callId = "call_1",
            callerDisplayName = "Mom",
            durationSeconds = 12L,
        )
        assertFalse(
            "Ongoing call must stay visible in fullscreen game",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = connected,
                allowCallsInGames = true,
            )
        )

        assertFalse(
            "Telecom active/waiting call must break through even before event sync",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = null,
                telecomCallState = Call.STATE_RINGING,
                hasIncomingWaitingCall = true,
                allowCallsInGames = true,
            )
        )

        assertFalse(
            "VoIP CATEGORY_CALL notification must break through immediately before async event sync",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = null,
                telecomCallState = Call.STATE_DISCONNECTED,
                hasActiveCallNotification = true,
                allowCallsInGames = true,
            )
        )

        // Call ends -> immediately re-engage fullscreen game suppression (no lingering CallEnded or music pill)
        val ended = IslandEvent.CallEnded(id = "call_1_end", callId = "call_1")
        assertTrue(
            "Ended call must immediately re-hide overlay in fullscreen game",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = ended,
                telecomCallState = Call.STATE_DISCONNECTED,
                hasActiveCallNotification = false,
                allowCallsInGames = true,
            )
        )

        val fallbackMusic = IslandEvent.MediaPlaybackChanged(
            id = "m_resume",
            packageName = "com.spotify.music",
            trackTitle = "Track",
            artistName = "Artist",
            isPlaying = true,
        )
        assertTrue(
            "Music fallback after call end must stay hidden in fullscreen game",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = fallbackMusic,
                allowCallsInGames = true,
            )
        )

        // Toggle off "Allow Calls in Games" -> call stays hidden
        assertTrue(
            "Call must stay hidden in game when allowCallsInGames = false",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.pubg.imobile",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = ringing,
                allowCallsInGames = false,
            )
        )
    }

    @Test
    fun testGameMode_priorityMessagesAndCriticalAlertsBreakThrough_whenEnabledOnly() {
        val whatsappHighMsg = IslandEvent.NotificationPosted(
            id = "wa_1",
            packageName = "com.whatsapp",
            title = "Alex",
            text = "Hop on now",
            category = Notification.CATEGORY_MESSAGE,
            importance = 4, // IMPORTANCE_HIGH
            notificationPriority = 1, // PRIORITY_HIGH
            isMessagingStyle = true,
        )
        val messagingStyleDefault = IslandEvent.NotificationPosted(
            id = "ig_dm",
            packageName = "com.instagram.android",
            title = "Sam",
            text = "Sent you a message",
            category = null,
            importance = 3,
            isMessagingStyle = true,
        )
        val starredContact = IslandEvent.NotificationPosted(
            id = "starred_1",
            packageName = "org.telegram.messenger",
            title = "Mom",
            text = "Call me",
            importance = 3,
            isStarredOrPriorityContact = true,
        )
        val alarmAlert = IslandEvent.NotificationPosted(
            id = "alarm_1",
            packageName = "com.google.android.deskclock",
            title = "Alarm",
            text = "06:30 AM",
            category = Notification.CATEGORY_ALARM,
            importance = 4,
        )
        val otpAlert = IslandEvent.NotificationPosted(
            id = "otp_1",
            packageName = "com.google.android.apps.messaging",
            title = "Bank",
            text = "Your OTP is 492811",
            extractedOtpCode = "492811",
            importance = 3,
        )

        listOf(whatsappHighMsg, messagingStyleDefault, starredContact, alarmAlert, otpAlert).forEach { msg ->
            assertFalse(
                "Priority alert ${msg.id} must break through when allowPriorityMessagesInGames = true",
                detector.resolveShouldHideOverlay(
                    autoHideInGames = true,
                    foregroundPackage = "com.tencent.ig",
                    orientation = Configuration.ORIENTATION_LANDSCAPE,
                    activeEvent = msg,
                    allowPriorityMessagesInGames = true,
                )
            )
            assertTrue(
                "Priority alert ${msg.id} must stay hidden when allowPriorityMessagesInGames = false",
                detector.resolveShouldHideOverlay(
                    autoHideInGames = true,
                    foregroundPackage = "com.tencent.ig",
                    orientation = Configuration.ORIENTATION_LANDSCAPE,
                    activeEvent = msg,
                    allowPriorityMessagesInGames = false,
                )
            )
        }

        // Message expires/dismisses -> returns to IDLE -> hides immediately
        assertTrue(
            "Overlay must immediately re-hide once priority message dismisses",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.tencent.ig",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = null,
                allowPriorityMessagesInGames = true,
            )
        )

        // Message dismisses while background music is playing -> music fallback must also stay hidden
        val backgroundMusic = IslandEvent.MediaPlaybackChanged(
            id = "bg_spotify",
            packageName = "com.spotify.music",
            trackTitle = "Boss Fight",
            artistName = "OST",
            isPlaying = true,
        )
        assertTrue(
            "Overlay must re-hide immediately when priority message dismisses into background music",
            detector.resolveShouldHideOverlay(
                autoHideInGames = true,
                foregroundPackage = "com.tencent.ig",
                orientation = Configuration.ORIENTATION_LANDSCAPE,
                activeEvent = backgroundMusic,
                allowPriorityMessagesInGames = true,
            )
        )
    }
}
