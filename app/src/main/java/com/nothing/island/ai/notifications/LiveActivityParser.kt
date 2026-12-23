package com.nothing.island.ai.notifications

import android.app.Notification

enum class LiveActivityKind {
    NONE,
    TIMER,
    STOPWATCH,
    NAVIGATION,
}

enum class NavDirection {
    NONE,
    STRAIGHT,
    LEFT,
    RIGHT,
    UTURN,
    ARRIVE,
}

data class LiveActivityMetadata(
    val kind: LiveActivityKind = LiveActivityKind.NONE,
    val compactLabel: String? = null,
    val navDirection: NavDirection = NavDirection.NONE,
    val chronometerBaseMs: Long = 0L,
    val isCountDown: Boolean = false,
    val usesChronometer: Boolean = false,
)

/**
 * Pure offline parser extracting real-time Timer, Stopwatch, and Turn-by-Turn Navigation
 * cues from ongoing Android notifications without adding network permissions.
 */
object LiveActivityParser {

    private val CLOCK_PACKAGES = setOf(
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.nothing.clock",
        "com.sec.android.app.clockpackage",
        "com.oneplus.deskclock",
        "com.coloros.alarmclock",
    )

    private val NAV_PACKAGES = setOf(
        "com.google.android.apps.maps",
        "com.waze",
        "net.osmand",
        "net.osmand.plus",
        "com.mapfactor.navigator",
        "com.here.app.maps",
    )

    private val TIME_TOKEN_REGEX = Regex("""\b(\d{1,2}:\d{2}(?::\d{2})?)\b""")
    private val DISTANCE_TOKEN_REGEX = Regex("""\b(\d+(?:[.,]\d+)?\s?(?:km|mi|ft|yd|m))\b""", RegexOption.IGNORE_CASE)
    private val ETA_TOKEN_REGEX = Regex("""\b(\d+\s?(?:hr|hrs|h|min|m))\b""", RegexOption.IGNORE_CASE)

    fun parse(
        packageName: String,
        category: String?,
        isOngoing: Boolean,
        title: String,
        text: String,
        subText: String? = null,
        whenMs: Long = 0L,
        usesChronometer: Boolean = false,
        isCountDown: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
    ): LiveActivityMetadata {
        if (!isOngoing) return LiveActivityMetadata()

        val pkgLower = packageName.lowercase()
        val combined = listOf(title, text, subText.orEmpty()).joinToString(" ").trim()
        val lowerCombined = combined.lowercase()

        // 1. Turn-by-Turn Maps Navigation
        val isNavCategory = category == Notification.CATEGORY_NAVIGATION
        val isNavPackage = pkgLower in NAV_PACKAGES
        val hasNavKeywords = lowerCombined.contains("turn ") ||
            lowerCombined.contains("head ") ||
            lowerCombined.contains("keep left") ||
            lowerCombined.contains("keep right") ||
            lowerCombined.contains("roundabout") ||
            lowerCombined.contains("exit") ||
            lowerCombined.contains("u-turn") ||
            lowerCombined.contains("rerouting") ||
            lowerCombined.contains("eta") ||
            lowerCombined.contains("arriving") ||
            DISTANCE_TOKEN_REGEX.containsMatchIn(combined)
        val isMapDownload = lowerCombined.contains("downloading") && lowerCombined.contains("offline map")

        if (!isMapDownload && (isNavCategory || (isNavPackage && hasNavKeywords))) {
            val direction = resolveNavDirection(lowerCombined)
            val distMatch = DISTANCE_TOKEN_REGEX.find(combined)?.groupValues?.getOrNull(1)
            val etaMatch = ETA_TOKEN_REGEX.find(subText ?: text)?.groupValues?.getOrNull(1)
            val compact = distMatch
                ?: etaMatch
                ?: title.takeIf { it.isNotBlank() }?.take(12)
                ?: "NAV"
            return LiveActivityMetadata(
                kind = LiveActivityKind.NAVIGATION,
                compactLabel = compact,
                navDirection = direction,
            )
        }

        // 2. Clock Timer / Stopwatch
        val isClockPkg = pkgLower in CLOCK_PACKAGES || pkgLower.contains("deskclock") || pkgLower.endsWith(".clock")
        val isTimerKeyword = lowerCombined.contains("timer") || (usesChronometer && isCountDown) || category == "stopwatch"
        val isStopwatchKeyword = lowerCombined.contains("stopwatch") || (usesChronometer && !isCountDown && isClockPkg)
        val isAlarmCategoryTimer = category == Notification.CATEGORY_ALARM && (usesChronometer || lowerCombined.contains("timer") || lowerCombined.contains("stopwatch"))

        if (isClockPkg || isAlarmCategoryTimer || isTimerKeyword || isStopwatchKeyword) {
            val isPaused = lowerCombined.contains("paused")
            val isStopwatch = isStopwatchKeyword && !lowerCombined.contains("timer") && !isCountDown
            val kind = if (isStopwatch) LiveActivityKind.STOPWATCH else LiveActivityKind.TIMER

            val parsedClock = TIME_TOKEN_REGEX.find(combined)?.groupValues?.getOrNull(1)
            val formattedLive = if (!isPaused && usesChronometer && whenMs > 0L) {
                formatChronometerDelta(whenMs = whenMs, isCountDown = (kind == LiveActivityKind.TIMER), nowMs = nowMs)
            } else {
                null
            }
            val label = when {
                isPaused && parsedClock != null -> parsedClock
                formattedLive != null -> formattedLive
                parsedClock != null -> parsedClock
                kind == LiveActivityKind.STOPWATCH -> "00:00"
                else -> "TIMER"
            }
            if (isClockPkg || isAlarmCategoryTimer || parsedClock != null || usesChronometer) {
                return LiveActivityMetadata(
                    kind = kind,
                    compactLabel = label,
                    chronometerBaseMs = if (!isPaused) whenMs else 0L,
                    isCountDown = (kind == LiveActivityKind.TIMER),
                    usesChronometer = usesChronometer && !isPaused && whenMs > 0L,
                )
            }
        }

        return LiveActivityMetadata()
    }

    internal fun formatChronometerDelta(
        whenMs: Long,
        isCountDown: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val diffMs = if (isCountDown) (whenMs - nowMs).coerceAtLeast(0L) else (nowMs - whenMs).coerceAtLeast(0L)
        val totalSeconds = diffMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }

    internal fun resolveNavDirection(lowerText: String): NavDirection = when {
        lowerText.contains("u-turn") || lowerText.contains("u turn") -> NavDirection.UTURN
        lowerText.contains("left") -> NavDirection.LEFT
        lowerText.contains("right") -> NavDirection.RIGHT
        lowerText.contains("arrive") || lowerText.contains("destination") -> NavDirection.ARRIVE
        lowerText.contains("straight") || lowerText.contains("continue") || lowerText.contains("head ") -> NavDirection.STRAIGHT
        else -> NavDirection.STRAIGHT
    }
}
