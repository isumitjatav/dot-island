package com.nothing.island.ai.gamemode

import android.view.accessibility.AccessibilityEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemUiShadeDetectorTest {

    private val ownPkg = "com.nothing.island.ai"

    @Test
    fun shadeWindow_opensAndHidesOverlay_whileVolumeAndHeadsUpStayIgnored() {
        assertEquals(
            SystemShadeTransition.SHADE_OPENED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.shade.NotificationShadeWindowView",
                eventText = "Notification shade.",
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
            )
        )

        // Volume dialog and heads-up banners inside SystemUI must NOT trigger shade-hide
        assertEquals(
            SystemShadeTransition.IGNORE,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.volume.VolumeDialogImpl",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
            )
        )

        assertEquals(
            SystemShadeTransition.IGNORE,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.statusbar.notification.HeadsUpManager",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
            )
        )
    }

    @Test
    fun returningToForegroundAppOrLauncher_closesShadeAndRestoresOverlay() {
        assertEquals(
            SystemShadeTransition.SHADE_CLOSED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.nothing.launcher",
                eventClassName = "com.nothing.launcher.Launcher",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = true,
            )
        )
        assertEquals(
            SystemShadeTransition.SHADE_CLOSED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = ownPkg,
                eventClassName = "com.nothing.island.ai.MainActivity",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = true,
            )
        )

        // Trailing SystemUI Notification shade teardown event 300ms after closing must be ignored
        assertEquals(
            SystemShadeTransition.IGNORE,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "android.view.View",
                eventText = "Notification shade.",
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
                nowMs = 1_300L,
                lastShadeClosedAtMs = 1_000L,
            )
        )

        // Subsequent pull-down after settle window opens cleanly again
        assertEquals(
            SystemShadeTransition.SHADE_OPENED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "android.view.View",
                eventText = "Notification shade.",
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
                nowMs = 2_000L,
                lastShadeClosedAtMs = 1_000L,
            )
        )
    }

    @Test
    fun systemUiAmbientWindowUpdatesAndStatusBarWindow_doNotFalseTriggerShadeOpen() {
        // Ambient TYPE_WINDOWS_CHANGED updates from SystemUI (clock tick, privacy dot, status bar refresh)
        // must never hide Dot Island while no shade opened.
        assertEquals(
            SystemShadeTransition.IGNORE,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.shade.NotificationShadeWindowView",
                eventText = "Notification shade.",
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
            )
        )

        // StatusBarWindow updates without drawer text must not hide the overlay.
        assertEquals(
            SystemShadeTransition.IGNORE,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.statusbar.phone.StatusBarWindowView",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
            )
        )

        // Privacy indicators / collapsed system UI panels stay ignored.
        assertEquals(
            SystemShadeTransition.IGNORE,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.privacy.PrivacyChip",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = false,
            )
        )
    }

    @Test
    fun closingShadeWithoutForegroundReemit_restoresOverlayOnWindowRemovedOrStatusBar() {
        assertEquals(
            SystemShadeTransition.SHADE_CLOSED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                eventPackage = null,
                eventClassName = null,
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = true,
                windowChanges = AccessibilityEvent.WINDOWS_CHANGE_REMOVED,
                eventWindowId = 42,
                lastShadeWindowId = 42,
            )
        )

        assertEquals(
            SystemShadeTransition.SHADE_CLOSED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOWS_CHANGED,
                eventPackage = null,
                eventClassName = null,
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = true,
                windowChanges = AccessibilityEvent.WINDOWS_CHANGE_FOCUSED,
                eventWindowId = 19,
                lastShadeWindowId = 42,
            )
        )

        assertEquals(
            SystemShadeTransition.SHADE_CLOSED,
            SystemUiShadeDetector.detectShadeTransition(
                eventType = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,
                eventPackage = "com.android.systemui",
                eventClassName = "com.android.systemui.statusbar.phone.StatusBarWindowView",
                eventText = null,
                ownPackageName = ownPkg,
                isShadeCurrentlyOpen = true,
            )
        )
    }
}
