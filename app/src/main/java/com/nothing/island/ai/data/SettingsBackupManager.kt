package com.nothing.island.ai.data

import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.battery.BatteryPreferences
import com.nothing.island.ai.ui.theme.AppThemeMode
import com.nothing.island.ai.ui.theme.PillThemeMode

data class SettingsBackupPayload(
    val island: IslandPreferences,
    val chargeTargetAlertPercent: Int = 0,
    val lowBatteryThreshold: Int = 20,
)

/**
 * Pure Kotlin local JSON backup serializer/parser for Dot Island user preferences.
 * Requires zero Android org.json stubs and stays 100% offline.
 */
object SettingsBackupManager {

    private val ENTRY_REGEX = Regex(""""([^"\\]+)"\s*:\s*("([^"\\]|\\.)*"|-?\d+(?:\.\d+)?|true|false)""")

    fun exportToJson(
        prefs: IslandPreferences,
        batteryPrefs: BatteryPreferences = BatteryPreferences.DEFAULTS,
    ): String {
        fun esc(v: String): String = v
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")

        return buildString {
            appendLine("{")
            appendLine("""  "formatVersion": 1,""")
            appendLine("""  "compactWidthDp": ${prefs.compactWidthDp},""")
            appendLine("""  "compactHeightDp": ${prefs.compactHeightDp},""")
            appendLine("""  "expandedWidthDp": ${prefs.expandedWidthDp},""")
            appendLine("""  "expandedHeightDp": ${prefs.expandedHeightDp},""")
            appendLine("""  "horizontalOffsetDp": ${prefs.horizontalOffsetDp},""")
            appendLine("""  "topMarginDp": ${prefs.topMarginDp},""")
            appendLine("""  "expandedTopMarginDp": ${prefs.expandedTopMarginDp},""")
            appendLine("""  "cornerRadiusDp": ${prefs.cornerRadiusDp},""")
            appendLine("""  "expandedOffsetX": ${prefs.expandedOffsetX},""")
            appendLine("""  "expandedOffsetY": ${prefs.expandedOffsetY},""")
            appendLine("""  "expandedNotchWidth": ${prefs.expandedNotchWidth},""")
            appendLine("""  "expandedNotchDepth": ${prefs.expandedNotchDepth},""")
            appendLine("""  "cutoutType": "${esc(prefs.cutoutType.name)}",""")
            appendLine("""  "isCameraCutoutEnabled": ${prefs.isCameraCutoutEnabled},""")
            appendLine("""  "isPulsing": ${prefs.isPulsing},""")
            appendLine("""  "hapticFeedbackEnabled": ${prefs.hapticFeedbackEnabled},""")
            appendLine("""  "reducedMotionEnabled": ${prefs.reducedMotionEnabled},""")
            appendLine("""  "appTheme": "${esc(prefs.appTheme.name)}",""")
            appendLine("""  "pillTheme": "${esc(prefs.pillTheme.name)}",""")
            appendLine("""  "syncPillAccentWithAppTheme": ${prefs.syncPillAccentWithAppTheme},""")
            appendLine("""  "presetName": "${esc(prefs.presetName)}",""")
            appendLine("""  "accentColorHex": ${prefs.accentColorHex},""")
            appendLine("""  "pillBackgroundColorHex": ${prefs.pillBackgroundColorHex},""")
            appendLine("""  "mascotEnabled": ${prefs.mascotEnabled},""")
            appendLine("""  "mascotSpriteName": "${esc(prefs.mascotSpriteName)}",""")
            appendLine("""  "mascotPatrolEnabled": ${prefs.mascotPatrolEnabled},""")
            appendLine("""  "holidaySnowfallEnabled": ${prefs.holidaySnowfallEnabled},""")
            appendLine("""  "holidaySantaHatEnabled": ${prefs.holidaySantaHatEnabled},""")
            appendLine("""  "autoHideInGames": ${prefs.autoHideInGames},""")
            appendLine("""  "allowCallsInGames": ${prefs.allowCallsInGames},""")
            appendLine("""  "allowPriorityMessagesInGames": ${prefs.allowPriorityMessagesInGames},""")
            appendLine("""  "secureScreenEnabled": ${prefs.secureScreenEnabled},""")
            appendLine("""  "chargeTargetAlertPercent": ${batteryPrefs.chargeTargetAlertPercent},""")
            appendLine("""  "lowBatteryThreshold": ${batteryPrefs.lowBatteryThreshold}""")
            append("}")
        }
    }

    fun parseFromJson(
        json: String,
        fallback: IslandPreferences = IslandPreferencesRepository.HARDWARE_DEFAULTS,
    ): SettingsBackupPayload? {
        val trimmed = json.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null

        val map = mutableMapOf<String, String>()
        for (match in ENTRY_REGEX.findAll(trimmed)) {
            val key = match.groupValues[1]
            val rawVal = match.groupValues[2]
            map[key] = rawVal
        }
        if (map.isEmpty() || !map.containsKey("formatVersion")) return null

        fun str(k: String, default: String): String {
            val raw = map[k] ?: return default
            if (!raw.startsWith("\"") || !raw.endsWith("\"") || raw.length < 2) return default
            return raw.substring(1, raw.length - 1)
                .replace("\\\"", "\"")
                .replace("\\\\", "\\")
        }

        fun flt(k: String, default: Float): Float = map[k]?.toFloatOrNull() ?: default
        fun lng(k: String, default: Long): Long = map[k]?.toLongOrNull() ?: default
        fun intVal(k: String, default: Int): Int = map[k]?.toIntOrNull() ?: default
        fun boolVal(k: String, default: Boolean): Boolean = when (map[k]) {
            "true" -> true
            "false" -> false
            else -> default
        }

        val cutout = try {
            CutoutType.valueOf(str("cutoutType", fallback.cutoutType.name))
        } catch (_: Exception) {
            fallback.cutoutType
        }

        val restored = fallback.copy(
            compactWidthDp = flt("compactWidthDp", fallback.compactWidthDp),
            compactHeightDp = flt("compactHeightDp", fallback.compactHeightDp),
            expandedWidthDp = flt("expandedWidthDp", fallback.expandedWidthDp),
            expandedHeightDp = flt("expandedHeightDp", fallback.expandedHeightDp),
            horizontalOffsetDp = flt("horizontalOffsetDp", fallback.horizontalOffsetDp),
            topMarginDp = flt("topMarginDp", fallback.topMarginDp),
            expandedTopMarginDp = flt("expandedTopMarginDp", fallback.expandedTopMarginDp),
            cornerRadiusDp = flt("cornerRadiusDp", fallback.cornerRadiusDp),
            expandedOffsetX = flt("expandedOffsetX", fallback.expandedOffsetX),
            expandedOffsetY = flt("expandedOffsetY", fallback.expandedOffsetY),
            expandedNotchWidth = flt("expandedNotchWidth", fallback.expandedNotchWidth),
            expandedNotchDepth = flt("expandedNotchDepth", fallback.expandedNotchDepth),
            cutoutType = cutout,
            isCameraCutoutEnabled = boolVal("isCameraCutoutEnabled", fallback.isCameraCutoutEnabled),
            isPulsing = boolVal("isPulsing", fallback.isPulsing),
            hapticFeedbackEnabled = boolVal("hapticFeedbackEnabled", fallback.hapticFeedbackEnabled),
            reducedMotionEnabled = boolVal("reducedMotionEnabled", fallback.reducedMotionEnabled),
            appTheme = AppThemeMode.fromId(str("appTheme", fallback.appTheme.name)),
            pillTheme = PillThemeMode.fromId(str("pillTheme", fallback.pillTheme.name)),
            syncPillAccentWithAppTheme = boolVal("syncPillAccentWithAppTheme", fallback.syncPillAccentWithAppTheme),
            presetName = str("presetName", fallback.presetName),
            accentColorHex = lng("accentColorHex", fallback.accentColorHex),
            pillBackgroundColorHex = lng("pillBackgroundColorHex", fallback.pillBackgroundColorHex),
            mascotEnabled = boolVal("mascotEnabled", fallback.mascotEnabled),
            mascotSpriteName = str("mascotSpriteName", fallback.mascotSpriteName),
            mascotPatrolEnabled = boolVal("mascotPatrolEnabled", fallback.mascotPatrolEnabled),
            holidaySnowfallEnabled = boolVal("holidaySnowfallEnabled", fallback.holidaySnowfallEnabled),
            holidaySantaHatEnabled = boolVal("holidaySantaHatEnabled", fallback.holidaySantaHatEnabled),
            autoHideInGames = boolVal("autoHideInGames", fallback.autoHideInGames),
            allowCallsInGames = boolVal("allowCallsInGames", fallback.allowCallsInGames),
            allowPriorityMessagesInGames = boolVal("allowPriorityMessagesInGames", fallback.allowPriorityMessagesInGames),
            secureScreenEnabled = boolVal("secureScreenEnabled", fallback.secureScreenEnabled),
            hasManualCalibration = true,
        )

        return SettingsBackupPayload(
            island = restored,
            chargeTargetAlertPercent = intVal("chargeTargetAlertPercent", 0).coerceIn(0, 100),
            lowBatteryThreshold = intVal("lowBatteryThreshold", 20).coerceIn(5, 30),
        )
    }
}
