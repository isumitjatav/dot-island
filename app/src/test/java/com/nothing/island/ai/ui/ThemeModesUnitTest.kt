package com.nothing.island.ai.ui

import androidx.compose.ui.graphics.Color
import com.nothing.island.ai.ui.theme.AppThemeMode
import com.nothing.island.ai.ui.theme.IslandSignatureTheme
import com.nothing.island.ai.ui.theme.PillThemeMode
import com.nothing.island.ai.ui.theme.PillThemeResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeModesUnitTest {

    @Test
    fun fromIdResolvesAllAppAndPillThemesWithSafeFallbacks() {
        assertEquals(AppThemeMode.NOTHING_DARK, AppThemeMode.fromId(null))
        assertEquals(AppThemeMode.NOTHING_DARK, AppThemeMode.fromId("unknown_mode"))
        assertEquals(AppThemeMode.NOTHING_LIGHT, AppThemeMode.fromId("nothing_light"))
        assertEquals(AppThemeMode.GLASS_SLATE, AppThemeMode.fromId("GLASS_SLATE"))
        assertEquals(AppThemeMode.MIDNIGHT_CYBER, AppThemeMode.fromId("Midnight Cyber"))
        assertEquals(AppThemeMode.WARM_TITANIUM, AppThemeMode.fromId("warm_titanium"))

        assertEquals(PillThemeMode.PITCH_BLACK, PillThemeMode.fromId(null))
        assertEquals(PillThemeMode.PITCH_BLACK, PillThemeMode.fromId("unknown_pill"))
        assertEquals(PillThemeMode.NOTHING_GLYPH, PillThemeMode.fromId("nothing_glyph"))
        assertEquals(PillThemeMode.FROSTED_GLASS, PillThemeMode.fromId("frosted_glass"))
        assertEquals(PillThemeMode.DOT_MATRIX, PillThemeMode.fromId("dot_matrix"))
        assertEquals(PillThemeMode.MATTE_CERAMIC, PillThemeMode.fromId("matte_ceramic"))
        assertEquals(PillThemeMode.WINTER_FROST, PillThemeMode.fromId("winter_frost"))

        // Legacy stored Pill Theme IDs migrate seamlessly
        assertEquals(PillThemeMode.NOTHING_GLYPH, PillThemeMode.fromId("BORDER_ACCENT"))
        assertEquals(PillThemeMode.DOT_MATRIX, PillThemeMode.fromId("Neon Matrix"))
        assertEquals(PillThemeMode.MATTE_CERAMIC, PillThemeMode.fromId("matte_graphite"))
    }

    @Test
    fun resolverProducesDistinctHardwareTokensForAllFivePillThemes() {
        // 1. PITCH_BLACK: pure #000000 with zero border
        val pitchBlack = PillThemeResolver.resolve(
            pillTheme = PillThemeMode.PITCH_BLACK,
            appTheme = AppThemeMode.NOTHING_DARK,
            syncPillAccentWithAppTheme = false,
            customAccentHex = 0xFFD71920L,
        )
        assertEquals(Color(0xFF000000), pitchBlack.backgroundColor)
        assertEquals(0f, pitchBlack.borderWidthDp)
        assertEquals(Color.Transparent, pitchBlack.topBorderColor)

        // 2. NOTHING_GLYPH: #000000 with crisp specular rim + Nothing Red active dot
        val glyph = PillThemeResolver.resolve(
            pillTheme = PillThemeMode.NOTHING_GLYPH,
            appTheme = AppThemeMode.MIDNIGHT_CYBER,
            syncPillAccentWithAppTheme = true,
            customAccentHex = 0xFFD71920L,
        )
        assertEquals(Color(0xFF000000), glyph.backgroundColor)
        assertEquals(1f, glyph.borderWidthDp)
        assertEquals(Color(0x8CE5E5E5), glyph.topBorderColor)
        assertTrue(glyph.hasGlyphIndicator)
        assertEquals(Color(0xFFD71921), glyph.glyphDotColor)
        assertEquals(AppThemeMode.MIDNIGHT_CYBER.accent, glyph.accentColor)

        // 3. FROSTED_GLASS: smoked #141416 at 0.78f alpha + dual-layer white rim
        val frosted = PillThemeResolver.resolve(
            pillTheme = PillThemeMode.FROSTED_GLASS,
            appTheme = AppThemeMode.NOTHING_LIGHT,
            syncPillAccentWithAppTheme = false,
            customAccentHex = 0xFFD71920L,
            fallbackSignatureTheme = IslandSignatureTheme.HIGH_CONTRAST_INVERTED,
        )
        assertTrue(frosted.isFrostedGlass)
        assertEquals(Color(0xC7141416), frosted.backgroundColor)
        assertEquals(Color(0x38FFFFFF), frosted.topBorderColor)
        assertEquals(Color(0x0FFFFFFF), frosted.bottomBorderColor)
        assertEquals(Color.White, frosted.textPrimary)

        // 4. DOT_MATRIX: #000000 with subtle dot grid & #2A2A2E rim, zero glow bleed
        val dotMatrix = PillThemeResolver.resolve(
            pillTheme = PillThemeMode.DOT_MATRIX,
            appTheme = AppThemeMode.NOTHING_DARK,
            syncPillAccentWithAppTheme = false,
            customAccentHex = 0xFFD71920L,
        )
        assertTrue(dotMatrix.hasDotMatrixTexture)
        assertEquals(Color(0xFF000000), dotMatrix.backgroundColor)
        assertEquals(Color(0xFF2A2A2E), dotMatrix.borderColor)

        // 5. MATTE_CERAMIC: soft alabaster #F2F2F4 light pill with dark ink #111113
        val ceramic = PillThemeResolver.resolve(
            pillTheme = PillThemeMode.MATTE_CERAMIC,
            appTheme = AppThemeMode.NOTHING_LIGHT,
            syncPillAccentWithAppTheme = false,
            customAccentHex = 0xFFD71920L,
        )
        assertTrue(ceramic.isLightSurface)
        assertFalse(ceramic.isFrostedGlass)
        assertEquals(Color(0xFFF2F2F4), ceramic.backgroundColor)
        assertEquals(Color(0xFF111113), ceramic.textPrimary)
        assertEquals(Color(0x1A000000), ceramic.borderColor)

        // 6. WINTER_FROST: glacial #070B12 with icy frost rim
        val winterFrost = PillThemeResolver.resolve(
            pillTheme = PillThemeMode.WINTER_FROST,
            appTheme = AppThemeMode.NOTHING_DARK,
            syncPillAccentWithAppTheme = false,
            customAccentHex = 0xFFD71920L,
        )
        assertTrue(winterFrost.hasFrostRim)
        assertEquals(Color(0xFF070B12), winterFrost.backgroundColor)
        assertEquals(Color(0xCCDFEEFF), winterFrost.topBorderColor)
        assertEquals(Color(0x387DD3FC), winterFrost.bottomBorderColor)
    }

    @Test
    fun holidaySnowflakePlacementRespectsBoundsAndClearsCenterCameraCutout() {
        val specs = com.nothing.island.ai.ui.components.buildSnowflakeSpecs(14)
        assertEquals(14, specs.size)

        val width = 400f
        val height = 72f
        val centerCutoutWidth = 88f
        specs.forEach { spec ->
            val computed = com.nothing.island.ai.ui.components.computeSnowflakePosition(
                spec = spec,
                phase = 0.42f,
                widthPx = width,
                heightPx = height,
                driftPx = 4f,
                avoidCenterCutoutWidthPx = centerCutoutWidth,
            )
            if (computed.visible) {
                assertTrue(computed.xPx in 1f..(width - 1f))
                assertTrue(computed.yPx in 0f..height)
                assertTrue(
                    "Visible pill flake must clear central camera cutout",
                    kotlin.math.abs(computed.xPx - width * 0.5f) >= centerCutoutWidth * 0.5f,
                )
            }
        }
    }
}
