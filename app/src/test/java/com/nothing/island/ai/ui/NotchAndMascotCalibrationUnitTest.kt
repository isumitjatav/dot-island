package com.nothing.island.ai.ui

import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.data.IslandPreferences
import com.nothing.island.ai.shouldShowIdleMascot
import com.nothing.island.ai.ui.components.ChibiState
import com.nothing.island.ai.ui.components.ChibiVariant
import com.nothing.island.ai.ui.components.MascotSprites
import com.nothing.island.ai.ui.components.computeCenteredCardLeftXPx
import com.nothing.island.ai.ui.components.computeCompactStageWindowSpec
import com.nothing.island.ai.ui.components.computeSafeExpandedPhysicalCameraCenterXPx
import com.nothing.island.ai.ui.components.computeIdlePatrolPose
import com.nothing.island.ai.ui.components.computeNotchCenterXPx
import com.nothing.island.ai.ui.components.resolveChibiVariant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for decoupled expanded U-notch calibration math & defaults
 * and idle capsule mascot visibility gating.
 */
class NotchAndMascotCalibrationUnitTest {

    @Test
    fun expandedCalibrationDefaults_areDecoupledFromCompactPill() {
        val prefs = IslandPreferences(
            horizontalOffsetDp = 12f,
            topMarginDp = 15f,
            expandedOffsetX = -8f,
            expandedOffsetY = 6f,
            expandedNotchWidth = 42f,
            expandedNotchDepth = 30f,
        )
        assertEquals(12f, prefs.horizontalOffsetDp, 0.001f)
        assertEquals(-8f, prefs.expandedOffsetX, 0.001f)
        assertEquals(6f, prefs.expandedOffsetY, 0.001f)
        assertEquals(42f, prefs.expandedNotchWidth, 0.001f)
        assertEquals(30f, prefs.expandedNotchDepth, 0.001f)
    }

    @Test
    fun computeNotchCenterX_tracksPhysicalCameraRelativeToCardLeftPlusOffset() {
        // Screen width 1224px, camera at 612px, card 1170px centered -> leftX = 27px
        val centered = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = 27f,
            expandedOffsetXPx = 0f,
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        assertEquals(585f, centered, 0.001f)

        val shiftedRight = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = 27f,
            expandedOffsetXPx = 18f,
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        assertEquals(603f, shiftedRight, 0.001f)
    }

    @Test
    fun computeNotchCenterX_clampsSafelyAwayFromCornerRadii() {
        val clampedLeft = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = 27f,
            expandedOffsetXPx = -1000f,
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        // cornerRadiusPx (84) + notchWidthPx/2 (57) = 141
        assertEquals(141f, clampedLeft, 0.001f)

        val clampedRight = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = 27f,
            expandedOffsetXPx = 1000f,
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        // cardWidthPx (1170) - 84 - 57 = 1029
        assertEquals(1029f, clampedRight, 0.001f)
    }

    @Test
    fun idleMascotShowsWheneverEnabledAndIdle_andHidesOnActivePills() {
        assertTrue(
            shouldShowIdleMascot(
                isExpanded = false,
                isDualPill = false,
                isCallActive = false,
                isEarbudEvent = false,
                isSystemAlertActive = false,
                hasActiveNotification = false,
                isMusicPlaying = false,
                isBatteryActive = false,
                isChargingPillVisible = false,
                hasDownloadProgress = false,
                mascotEnabled = true,
            )
        )

        assertFalse(
            shouldShowIdleMascot(
                isExpanded = false,
                isDualPill = false,
                isCallActive = false,
                isEarbudEvent = false,
                isSystemAlertActive = false,
                hasActiveNotification = false,
                isMusicPlaying = true,
                isBatteryActive = false,
                isChargingPillVisible = false,
                hasDownloadProgress = false,
                mascotEnabled = true,
            )
        )
    }

    @Test
    fun mascotRoster_onlyContainsMatrixDotCatPlus11ChibiAnime_andClearsBothCutouts() {
        assertEquals(12, MascotSprites.ALL.size)
        assertEquals(12, ChibiVariant.values().size)
        assertEquals(ChibiVariant.MATRIX_DOT_CAT, MascotSprites.ALL.first().variant)

        val expectedNames = setOf(
            "MATRIX_DOT_CAT",
            "KITSUNE_SHRINE",
            "NEKO_CAFE",
            "CYBER_NETRUNNER",
            "MECHA_PILOT",
            "MAGICAL_STAR_GIRL",
            "SAMURAI_RONIN",
            "SHINOBI_SHADOW",
            "ALCHEMIST_WITCH",
            "ONI_HORNED",
            "SPACE_ASTRONAUT",
            "LOFI_STUDY",
        )
        assertEquals(expectedNames, MascotSprites.ALL.map { it.name }.toSet())

        // Removed legacy mascots fall back safely
        listOf("GLYPH_ORB", "TAPE_BUDDY", "GHOST", "ROBOT", "FOX", "OWL", "SLIME", "ALIEN", "BEE").forEach { oldName ->
            assertEquals(ChibiVariant.MATRIX_DOT_CAT, resolveChibiVariant(oldName))
        }

        // Valid stage bounds for every mascot under both Punch-Hole and Waterdrop cutouts
        MascotSprites.ALL.forEach { sprite ->
            assertEquals(sprite.variant, resolveChibiVariant(sprite.name))
            listOf(CutoutType.PUNCH_HOLE, CutoutType.WATERDROP).forEach { cutout ->
                val spec = computeCompactStageWindowSpec(
                    compactWidthDp = if (cutout == CutoutType.WATERDROP) 156f else 124f,
                    compactHeightDp = if (cutout == CutoutType.WATERDROP) 40f else 36f,
                    mascotEnabled = true,
                    isDualPill = false,
                    isEarbudActive = false,
                    isSystemAlertActive = false,
                    isCallActive = false,
                    hasActiveNotification = false,
                    isMusicPlaying = true,
                    isChargingActive = false,
                    cutoutType = cutout,
                )
                assertTrue("Stage width should stay >= 200dp", spec.widthDp >= 200f)
                assertTrue("Stage height should stay >= 40dp", spec.heightDp >= 40f)
                val (_, x, y) = computeIdlePatrolPose(
                    cycleElapsedMs = 6_600L,
                    cutoutType = cutout,
                )
                assertTrue("Mascot X bounds should stay finite ($x)", x.isFinite())
                assertTrue("Mascot Y should never clip above top edge ($y)", y >= 0f)
            }
        }
    }

    @Test
    fun centeredCardLeftX_tracksScreenCoordinatesAcrossCompactAndExpandedWidths() {
        // Nothing Phone (4a): screenWidthPx = 1224f (density 3.0), expanded card = 390dp (1170px)
        val expandedLeft = computeCenteredCardLeftXPx(
            screenWidthPx = 1224f,
            cardWidthPx = 1170f,
        )
        assertEquals(27f, expandedLeft, 0.001f)

        // Centered physical camera (612px) aligns directly at expanded card midpoint (585px)
        val notchCenter = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = expandedLeft,
            expandedOffsetXPx = 0f,
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        assertEquals(585f, notchCenter, 0.001f)

        // Mid-expansion width still keeps physical camera locked horizontally without 0f drift
        val midWidth = 750f
        val midLeft = computeCenteredCardLeftXPx(
            screenWidthPx = 1224f,
            cardWidthPx = midWidth,
        )
        assertEquals(237f, midLeft, 0.001f)
        val midNotchCenter = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = midLeft,
            expandedOffsetXPx = 0f,
            cardWidthPx = midWidth,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        assertEquals(midWidth / 2f, midNotchCenter, 0.001f)
    }

    @Test
    fun expandedNotchXSlider_shiftsNotchCenterSymmetricallyAndClampsSafely() {
        val leftOffsetCenter = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = 27f,
            expandedOffsetXPx = -18f, // -6dp @ 3.0 density
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        val rightOffsetCenter = computeNotchCenterXPx(
            physicalCameraCenterX = 612f,
            expandedCardLeftX = 27f,
            expandedOffsetXPx = 18f, // +6dp @ 3.0 density
            cardWidthPx = 1170f,
            notchWidthPx = 114f,
            cornerRadiusPx = 84f,
        )
        assertEquals(585f - 18f, leftOffsetCenter, 0.001f)
        assertEquals(585f + 18f, rightOffsetCenter, 0.001f)
    }

    @Test
    fun safeExpandedCameraCenter_guardsAgainstStaleLandscapeCutoutInPortrait() {
        // Stale landscape geometry: safeInsetTop=0 and left-edge center=81px on 1224x2720 portrait viewport
        val guardedCenter = computeSafeExpandedPhysicalCameraCenterXPx(
            geometryCenterXPx = 81f,
            geometrySafeTopPx = 0,
            screenWidthPx = 1224f,
            screenHeightPx = 2720f,
        )
        assertEquals(612f, guardedCenter, 0.001f)

        // Valid portrait DisplayCutout API geometry (e.g. off-center camera at 240px, safeTop=120px) is preserved
        val validOffCenter = computeSafeExpandedPhysicalCameraCenterXPx(
            geometryCenterXPx = 240f,
            geometrySafeTopPx = 120,
            screenWidthPx = 1224f,
            screenHeightPx = 2720f,
        )
        assertEquals(240f, validOffCenter, 0.001f)
    }
}
