package com.nothing.island.ai.notifications

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityParserUnitTest {

    @Test
    fun googleMapsTurnByTurnNavigation_extractsDirectionAndDistance() {
        val parsed = LiveActivityParser.parse(
            packageName = "com.google.android.apps.maps",
            category = Notification.CATEGORY_NAVIGATION,
            isOngoing = true,
            title = "Turn right onto MG Road",
            text = "250 m",
            subText = "12 min",
        )
        assertEquals(LiveActivityKind.NAVIGATION, parsed.kind)
        assertEquals(NavDirection.RIGHT, parsed.navDirection)
        assertEquals("250 m", parsed.compactLabel)
    }

    @Test
    fun offlineMapDownload_isNotClassifiedAsNavigation() {
        val parsed = LiveActivityParser.parse(
            packageName = "com.google.android.apps.maps",
            category = Notification.CATEGORY_PROGRESS,
            isOngoing = true,
            title = "Downloading offline map",
            text = "45%",
        )
        assertEquals(LiveActivityKind.NONE, parsed.kind)
    }

    @Test
    fun clockCountdownTimer_computesLiveLabelFromChronometer() {
        val now = 1_000_000L
        val target = now + 95_000L
        val parsed = LiveActivityParser.parse(
            packageName = "com.google.android.deskclock",
            category = Notification.CATEGORY_ALARM,
            isOngoing = true,
            title = "Timer",
            text = "01:35 remaining",
            whenMs = target,
            usesChronometer = true,
            isCountDown = true,
            nowMs = now,
        )
        assertEquals(LiveActivityKind.TIMER, parsed.kind)
        assertEquals("01:35", parsed.compactLabel)
        assertTrue(parsed.usesChronometer)
        assertTrue(parsed.isCountDown)
        assertEquals(target, parsed.chronometerBaseMs)
    }

    @Test
    fun stopwatchPaused_preservesStaticLabelWithoutChronometerTick() {
        val parsed = LiveActivityParser.parse(
            packageName = "com.nothing.clock",
            category = null,
            isOngoing = true,
            title = "Stopwatch",
            text = "Paused • 04:12",
            whenMs = 500_000L,
            usesChronometer = true,
            isCountDown = false,
            nowMs = 700_000L,
        )
        assertEquals(LiveActivityKind.STOPWATCH, parsed.kind)
        assertEquals("04:12", parsed.compactLabel)
        assertFalse(parsed.usesChronometer)
    }
}
