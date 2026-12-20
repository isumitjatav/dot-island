package com.nothing.island.ai.gamemode

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.telecom.Call
import com.nothing.island.ai.engine.IslandEvent

/**
 * GameModeDetector
 *
 * Evaluates whether an active game or immersive landscape fullscreen session is in the foreground,
 * adhering to the following rules:
 * 1. Category Game Detection:
 *    - ApplicationInfo.category == ApplicationInfo.CATEGORY_GAME (API 26+) or ApplicationInfo.FLAG_IS_GAME.
 * 2. Landscape Immersive Fullscreen Detection:
 *    - Configuration.ORIENTATION_LANDSCAPE while a non-system app is in the foreground.
 * 3. Exclusions:
 *    - Island's own package (com.nothing.island.ai) never triggers game-hide.
 *    - Default launchers (e.g. com.nothing.launcher, system home activities) never trigger game-hide.
 *    - Core system packages (android, com.android.systemui) never trigger game-hide.
 */
class GameModeDetector(
    val ownPackageName: String = "com.nothing.island.ai",
    val packageCategoryResolver: (String) -> Int? = { null },
    val launcherPackagesProvider: () -> Set<String> = { emptySet() }
) {
    constructor(
        context: Context,
        launcherPackagesProvider: () -> Set<String> = { queryDefaultLaunchers(context.packageManager) }
    ) : this(
        ownPackageName = context.packageName,
        packageCategoryResolver = { pkg ->
            try {
                val appInfo = context.packageManager.getApplicationInfo(pkg, 0)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appInfo.category
                } else {
                    if ((appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
                        ApplicationInfo.CATEGORY_GAME
                    } else {
                        ApplicationInfo.CATEGORY_UNDEFINED
                    }
                }
            } catch (_: Exception) {
                null
            }
        },
        launcherPackagesProvider = launcherPackagesProvider
    )

    companion object {
        val SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.google.android.systemui"
        )

        val TRANSIENT_SYSTEM_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.google.android.systemui",
            "com.nothing.gamemode",
            "com.nothing.ntgamedashboard",
            "com.nothing.applocker",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )

        val KNOWN_GAME_PREFIXES = listOf(
            "com.pubg.",
            "com.tencent.ig",
            "com.mojang.",
            "com.activision.",
            "com.garena.",
            "com.dts.freefire",
            "com.supercell.",
            "com.mihoyo."
        )

        val KNOWN_LAUNCHERS = setOf(
            "com.nothing.launcher",
            "com.google.android.apps.nexuslauncher",
            "com.android.launcher3",
            "com.android.launcher"
        )

        private val SUPPRESSED_GAME_CATEGORIES = setOf(
            Notification.CATEGORY_PROMO,
            Notification.CATEGORY_RECOMMENDATION,
            Notification.CATEGORY_SOCIAL,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_STATUS,
        )

        /**
         * Returns true when a notification represents a time-critical or high-priority message
         * that should break through active game-mode / fullscreen suppression:
         * - Alarms, calendar events, reminders, or extracted OTP codes
         * - Direct messaging alerts (`CATEGORY_MESSAGE` or `MessagingStyle`) at default+ importance
         * - High-importance (`>= IMPORTANCE_HIGH`), high-priority (`>= PRIORITY_HIGH`), or starred/DND-bypass contacts
         * Promotional, progress, social-feed, and low-importance/silent notifications remain suppressed.
         */
        fun isPriorityNotificationForGameBreakthrough(event: IslandEvent.NotificationPosted): Boolean {
            val isCriticalSystemAlert = event.category == Notification.CATEGORY_ALARM ||
                event.category == Notification.CATEGORY_EVENT ||
                event.category == Notification.CATEGORY_REMINDER ||
                !event.extractedOtpCode.isNullOrBlank()
            if (isCriticalSystemAlert) {
                return true
            }

            if (event.hasProgress || event.category in SUPPRESSED_GAME_CATEGORIES) {
                return event.isStarredOrPriorityContact
            }

            if (event.isStarredOrPriorityContact) {
                return true
            }

            val isLowImportance = event.importance < 3 || event.notificationPriority < 0
            if (isLowImportance) {
                return false
            }

            return event.category == Notification.CATEGORY_MESSAGE || event.isMessagingStyle
        }

        /**
         * Determines whether the current active event or telecom call state should break through
         * fullscreen game suppression, while leaving ambient states (`IDLE`, `MASCOT`, `MUSIC`, `BATTERY`,
         * ended calls, and standard/low-priority alerts) hidden.
         */
        fun shouldBreakThroughGameMode(
            activeEvent: IslandEvent?,
            telecomCallState: Int = Call.STATE_DISCONNECTED,
            hasIncomingWaitingCall: Boolean = false,
            allowCallsInGames: Boolean = true,
            allowPriorityMessagesInGames: Boolean = true,
            hasActiveCallNotification: Boolean = false,
        ): Boolean {
            if (allowCallsInGames) {
                if (activeEvent is IslandEvent.IncomingCallRinging ||
                    activeEvent is IslandEvent.CallConnected ||
                    hasIncomingWaitingCall ||
                    hasActiveCallNotification ||
                    telecomCallState == Call.STATE_RINGING ||
                    telecomCallState == Call.STATE_DIALING ||
                    telecomCallState == Call.STATE_CONNECTING ||
                    telecomCallState == Call.STATE_ACTIVE
                ) {
                    return true
                }
            }

            if (allowPriorityMessagesInGames &&
                activeEvent is IslandEvent.NotificationPosted &&
                isPriorityNotificationForGameBreakthrough(activeEvent)
            ) {
                return true
            }

            return false
        }

        /**
         * Returns true for transient OS surfaces (SystemUI volume/shade/alerts, IME keyboards,
         * Nothing GameMode HUD overlay, permission dialogs) so foreground changes never break
         * active Game Mode auto-hide state.
         */
        fun isTransientSystemWindow(packageName: String?): Boolean {
            if (packageName.isNullOrBlank()) return true
            val lower = packageName.trim().lowercase()
            if (lower in TRANSIENT_SYSTEM_PACKAGES) return true
            return lower.contains("inputmethod") ||
                lower.contains(".keyboard") ||
                lower.contains("gboard") ||
                lower.contains("swiftkey")
        }

        fun queryDefaultLaunchers(packageManager: PackageManager?): Set<String> {
            if (packageManager == null) return KNOWN_LAUNCHERS
            return try {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val activities = packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                val set = activities.mapNotNull { it.activityInfo?.packageName }.toMutableSet()
                set.addAll(KNOWN_LAUNCHERS)
                set
            } catch (_: Exception) {
                KNOWN_LAUNCHERS
            }
        }
    }

    /**
     * Determines whether the given foreground package / orientation represents an active game or
     * landscape fullscreen session.
     */
    fun isGame(
        foregroundPackage: String?,
        orientation: Int = Configuration.ORIENTATION_PORTRAIT,
        isSystemBarsHidden: Boolean = false,
        isSystemGameModeActive: Boolean = false
    ): Boolean {
        if (foregroundPackage != null &&
            (foregroundPackage == ownPackageName ||
                SYSTEM_PACKAGES.contains(foregroundPackage) ||
                isLauncher(foregroundPackage))
        ) {
            return false
        }

        if (isSystemGameModeActive) {
            return true
        }

        if (foregroundPackage.isNullOrBlank()) return false

        // 1. Check CATEGORY_GAME (API 26+) or known game package prefixes
        val category = packageCategoryResolver(foregroundPackage)
        if (category == ApplicationInfo.CATEGORY_GAME) {
            return true
        }

        val lowerPkg = foregroundPackage.lowercase()
        if (KNOWN_GAME_PREFIXES.any { lowerPkg.startsWith(it) }) {
            return true
        }

        // 2. Immersive fullscreen or landscape non-system app in foreground
        if (isSystemBarsHidden || orientation == Configuration.ORIENTATION_LANDSCAPE) {
            return true
        }

        return false
    }

    fun isLauncher(packageName: String): Boolean {
        if (KNOWN_LAUNCHERS.contains(packageName)) return true
        if (launcherPackagesProvider().contains(packageName)) return true
        return false
    }

    /**
     * Resolves whether Nothing Island overlay should be hidden given current preferences and foreground state.
     */
    fun shouldHideOverlay(
        autoHideInGames: Boolean,
        foregroundPackage: String?,
        orientation: Int = Configuration.ORIENTATION_PORTRAIT,
        isSystemBarsHidden: Boolean = false,
        isSystemGameModeActive: Boolean = false
    ): Boolean {
        if (!autoHideInGames) return false
        return isGame(foregroundPackage, orientation, isSystemBarsHidden, isSystemGameModeActive)
    }

    /**
     * Resolves effective overlay suppression during fullscreen games while allowing configured
     * calls and priority notifications to break through cleanly.
     */
    fun resolveShouldHideOverlay(
        autoHideInGames: Boolean,
        foregroundPackage: String?,
        orientation: Int = Configuration.ORIENTATION_PORTRAIT,
        isSystemBarsHidden: Boolean = false,
        activeEvent: IslandEvent? = null,
        telecomCallState: Int = Call.STATE_DISCONNECTED,
        hasIncomingWaitingCall: Boolean = false,
        allowCallsInGames: Boolean = true,
        allowPriorityMessagesInGames: Boolean = true,
        hasActiveCallNotification: Boolean = false,
        isSystemGameModeActive: Boolean = false,
    ): Boolean {
        if (!shouldHideOverlay(autoHideInGames, foregroundPackage, orientation, isSystemBarsHidden, isSystemGameModeActive)) {
            return false
        }
        return !shouldBreakThroughGameMode(
            activeEvent = activeEvent,
            telecomCallState = telecomCallState,
            hasIncomingWaitingCall = hasIncomingWaitingCall,
            allowCallsInGames = allowCallsInGames,
            allowPriorityMessagesInGames = allowPriorityMessagesInGames,
            hasActiveCallNotification = hasActiveCallNotification,
        )
    }
}
