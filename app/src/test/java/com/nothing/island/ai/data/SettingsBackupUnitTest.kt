package com.nothing.island.ai.data

import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.battery.BatteryPreferences
import com.nothing.island.ai.ui.theme.AppThemeMode
import com.nothing.island.ai.ui.theme.PillThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupUnitTest {

    @Test
    fun exportAndParseBackup_roundTripsGeometryThemesAndBatteryTargets() {
        val original = IslandPreferencesRepository.HARDWARE_DEFAULTS.copy(
            compactWidthDp = 148f,
            expandedNotchWidth = 42f,
            cutoutType = CutoutType.WATERDROP,
            appTheme = AppThemeMode.NOTHING_LIGHT,
            pillTheme = PillThemeMode.WINTER_FROST,
            mascotEnabled = true,
            mascotPatrolEnabled = false,
            holidaySnowfallEnabled = true,
            holidaySantaHatEnabled = true,
            secureScreenEnabled = true,
        )
        val battery = BatteryPreferences(
            lowBatteryThreshold = 15,
            chargeTargetAlertPercent = 80,
        )

        val json = SettingsBackupManager.exportToJson(original, battery)
        val parsed = SettingsBackupManager.parseFromJson(json)
        assertNotNull(parsed)
        parsed!!
        assertEquals(148f, parsed.island.compactWidthDp, 0.01f)
        assertEquals(42f, parsed.island.expandedNotchWidth, 0.01f)
        assertEquals(CutoutType.WATERDROP, parsed.island.cutoutType)
        assertEquals(AppThemeMode.NOTHING_LIGHT, parsed.island.appTheme)
        assertEquals(PillThemeMode.WINTER_FROST, parsed.island.pillTheme)
        assertTrue(parsed.island.mascotEnabled)
        assertEquals(false, parsed.island.mascotPatrolEnabled)
        assertTrue(parsed.island.holidaySnowfallEnabled)
        assertTrue(parsed.island.holidaySantaHatEnabled)
        assertTrue(parsed.island.secureScreenEnabled)
        assertEquals(80, parsed.chargeTargetAlertPercent)
        assertEquals(15, parsed.lowBatteryThreshold)
    }

    @Test
    fun parseBackup_rejectsInvalidPayloadsAndSafelyFallsBackOnUnknownEnums() {
        assertNull(SettingsBackupManager.parseFromJson("not-json"))
        assertNull(SettingsBackupManager.parseFromJson("""{"unrelated": true}"""))

        val withUnknownTheme = """
            {
              "formatVersion": 1,
              "appTheme": "UNKNOWN_THEME",
              "pillTheme": "UNKNOWN_PILL",
              "cutoutType": "UNKNOWN_CUTOUT"
            }
        """.trimIndent()
        val parsed = SettingsBackupManager.parseFromJson(withUnknownTheme)
        assertNotNull(parsed)
        assertEquals(AppThemeMode.NOTHING_DARK, parsed!!.island.appTheme)
        assertEquals(PillThemeMode.PITCH_BLACK, parsed.island.pillTheme)
        assertEquals(CutoutType.PUNCH_HOLE, parsed.island.cutoutType)
    }
}
