package com.nothing.island.ai.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nothing.island.ai.CutoutDetector
import com.nothing.island.ai.CutoutType

data class ExpandedNotchConfig(
    val notchWidthDp: Float = 38f,
    val notchDepthDp: Float = 28f,
    val physicalCameraCenterXPx: Float? = null,
    val expandedCardLeftXPx: Float? = null,
    val expandedOffsetXDp: Float = 0f,
)

val LocalExpandedNotchConfig = compositionLocalOf<ExpandedNotchConfig?> { null }
val LocalIslandCutoutType = compositionLocalOf { CutoutType.PUNCH_HOLE }

/**
 * Resolves the canonical expanded card shape for [cutoutType] and [isCameraCutoutEnabled],
 * using `topStart = 8.dp, topEnd = 8.dp, bottomStart = 20.dp, bottomEnd = 20.dp` in Waterdrop mode
 * so cards drop flush from the top bezel without corner slivers.
 */
@Composable
fun resolvedExpandedCardShape(
    isCameraCutoutEnabled: Boolean,
    punchHoleCornerRadiusDp: Float = 26f,
    cutoutType: CutoutType = LocalIslandCutoutType.current,
): Shape = when {
    isCameraCutoutEnabled && cutoutType == CutoutType.WATERDROP -> currentNotchedCardShape(
        topCornerRadiusDp = CutoutDetector.WATERDROP_EXPANDED_TOP_CORNER_RADIUS_DP,
        bottomCornerRadiusDp = CutoutDetector.WATERDROP_EXPANDED_BOTTOM_CORNER_RADIUS_DP,
    )
    isCameraCutoutEnabled -> currentNotchedCardShape(cornerRadiusDp = punchHoleCornerRadiusDp)
    cutoutType == CutoutType.WATERDROP -> CutoutDetector.capsuleShape(
        cutoutType = CutoutType.WATERDROP,
        bottomCornerRadiusDp = CutoutDetector.WATERDROP_EXPANDED_BOTTOM_CORNER_RADIUS_DP,
        isExpanded = true,
    )
    else -> RoundedCornerShape(punchHoleCornerRadiusDp.dp)
}

/**
 * Resolves a compact capsule [RoundedCornerShape] respecting [cutoutType].
 */
@Composable
fun resolvedCompactCapsuleShape(
    bottomCornerRadiusDp: Float = 18f,
    cutoutType: CutoutType = LocalIslandCutoutType.current,
): RoundedCornerShape = CutoutDetector.capsuleShape(
    cutoutType = cutoutType,
    bottomCornerRadiusDp = if (cutoutType == CutoutType.WATERDROP) {
        maxOf(bottomCornerRadiusDp, CutoutDetector.WATERDROP_COMPACT_CORNER_RADIUS_DP)
    } else {
        bottomCornerRadiusDp
    },
    isExpanded = false,
)

/**
 * Computes the screen-space left X of a horizontally centered card of width [cardWidthPx]
 * within a display of width [screenWidthPx].
 */
fun computeCenteredCardLeftXPx(
    screenWidthPx: Float,
    cardWidthPx: Float,
): Float = ((screenWidthPx - cardWidthPx) / 2f).coerceAtLeast(0f)

/**
 * Resolves physical top camera center X in pixels, guarding against stale landscape
 * side-cutout coordinates when displaying a portrait top-edge expanded card.
 */
fun computeSafeExpandedPhysicalCameraCenterXPx(
    geometryCenterXPx: Float,
    geometrySafeTopPx: Int,
    screenWidthPx: Float,
    screenHeightPx: Float,
): Float {
    val isPortrait = screenWidthPx > 0f && screenWidthPx <= screenHeightPx
    if (isPortrait && (geometrySafeTopPx <= 0 || geometryCenterXPx <= 0f || geometryCenterXPx >= screenWidthPx)) {
        return screenWidthPx / 2f
    }
    return geometryCenterXPx
}

/**
 * Computes the U-notch X center inside an expanded card strictly from the physical camera center
 * relative to the expanded card's left edge, plus the calibrated X offset, clamped away from corners.
 */
fun computeNotchCenterXPx(
    physicalCameraCenterX: Float,
    expandedCardLeftX: Float,
    expandedOffsetXPx: Float,
    cardWidthPx: Float,
    notchWidthPx: Float,
    cornerRadiusPx: Float,
): Float {
    val minCenter = cornerRadiusPx + (notchWidthPx / 2f)
    val maxCenter = (cardWidthPx - cornerRadiusPx - (notchWidthPx / 2f)).coerceAtLeast(minCenter)
    val raw = (physicalCameraCenterX - expandedCardLeftX) + expandedOffsetXPx
    return raw.coerceIn(minCenter, maxCenter)
}

@Composable
fun currentNotchedCardShape(
    defaultNotchWidthDp: Float = 38f,
    defaultNotchDepthDp: Float = 28f,
    cornerRadiusDp: Float = 28f,
    topCornerRadiusDp: Float = cornerRadiusDp,
    bottomCornerRadiusDp: Float = cornerRadiusDp,
): Shape {
    val cfg = LocalExpandedNotchConfig.current
    val effectiveTopR = if (LocalIslandCutoutType.current == CutoutType.WATERDROP) {
        minOf(topCornerRadiusDp, CutoutDetector.WATERDROP_EXPANDED_TOP_CORNER_RADIUS_DP)
    } else {
        topCornerRadiusDp
    }
    val effectiveBotR = if (LocalIslandCutoutType.current == CutoutType.WATERDROP) {
        CutoutDetector.WATERDROP_EXPANDED_BOTTOM_CORNER_RADIUS_DP
    } else {
        bottomCornerRadiusDp
    }
    return if (cfg != null) {
        notchedCardShape(
            notchWidthDp = cfg.notchWidthDp,
            notchDepthDp = cfg.notchDepthDp,
            cornerRadiusDp = cornerRadiusDp,
            topCornerRadiusDp = effectiveTopR,
            bottomCornerRadiusDp = effectiveBotR,
            physicalCameraCenterXPx = cfg.physicalCameraCenterXPx,
            expandedCardLeftXPx = cfg.expandedCardLeftXPx,
            expandedOffsetXDp = cfg.expandedOffsetXDp,
        )
    } else {
        notchedCardShape(
            notchWidthDp = defaultNotchWidthDp,
            notchDepthDp = defaultNotchDepthDp,
            cornerRadiusDp = cornerRadiusDp,
            topCornerRadiusDp = effectiveTopR,
            bottomCornerRadiusDp = effectiveBotR,
        )
    }
}

/**
 * Expanded card shape with an authentic, hardware-aligned U-shaped notch
 * smoothly carved out of the top edge around the camera lens.
 */
fun notchedCardShape(
    notchWidthDp: Float = 38f,
    notchDepthDp: Float = 28f,
    cornerRadiusDp: Float = 28f,
    topCornerRadiusDp: Float = cornerRadiusDp,
    bottomCornerRadiusDp: Float = cornerRadiusDp,
    physicalCameraCenterXPx: Float? = null,
    expandedCardLeftXPx: Float? = null,
    expandedOffsetXDp: Float = 0f,
): Shape = object : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val w = size.width
        val h = size.height
        return with(density) {
            val topR = topCornerRadiusDp.dp.toPx().coerceAtMost(minOf(w, h) / 2f)
            val botR = bottomCornerRadiusDp.dp.toPx().coerceAtMost(minOf(w, h) / 2f)
            val nw = notchWidthDp.dp.toPx().coerceAtMost((w - 2f * topR).coerceAtLeast(8f))
            val nd = notchDepthDp.dp.toPx().coerceAtMost(h * 0.6f)
            val offsetXPx = expandedOffsetXDp.dp.toPx()
            val cx = if (physicalCameraCenterXPx != null && expandedCardLeftXPx != null) {
                computeNotchCenterXPx(
                    physicalCameraCenterX = physicalCameraCenterXPx,
                    expandedCardLeftX = expandedCardLeftXPx,
                    expandedOffsetXPx = offsetXPx,
                    cardWidthPx = w,
                    notchWidthPx = nw,
                    cornerRadiusPx = topR,
                )
            } else {
                val minCenter = topR + nw / 2f
                val maxCenter = (w - topR - nw / 2f).coerceAtLeast(minCenter)
                (w / 2f + offsetXPx).coerceIn(minCenter, maxCenter)
            }
            val notchLeft = cx - nw / 2f
            val notchRight = cx + nw / 2f

            // Smooth shoulder and bottom radii
            val shoulderR = (6f).dp.toPx().coerceAtMost(nw / 4f)
            val bottomSpan = nw - 2f * shoulderR
            val bottomR = (bottomSpan / 2f).coerceAtMost(nd - shoulderR)

            val path = Path().apply {
                // Start at top-left after the top corner radius
                moveTo(0f, topR)
                // Top-left corner arc
                quadraticTo(0f, 0f, topR, 0f)
                // Top edge up to the notch
                lineTo(notchLeft, 0f)

                // Left shoulder: smoothly curve down from top horizontal line
                quadraticTo(
                    notchLeft + shoulderR, 0f,
                    notchLeft + shoulderR, shoulderR
                )

                // Left wall straight run down to bottom arc if needed
                if (nd > shoulderR + bottomR) {
                    lineTo(notchLeft + shoulderR, nd - bottomR)
                }

                // Bottom rounded arc hugging the camera lens
                quadraticTo(
                    notchLeft + shoulderR, nd,
                    cx, nd
                )
                quadraticTo(
                    notchRight - shoulderR, nd,
                    notchRight - shoulderR, if (nd > shoulderR + bottomR) nd - bottomR else shoulderR
                )

                // Right shoulder: straight run up then curve smoothly to top horizontal line
                if (nd > shoulderR + bottomR) {
                    lineTo(notchRight - shoulderR, shoulderR)
                }
                quadraticTo(
                    notchRight - shoulderR, 0f,
                    notchRight, 0f
                )

                // Continue top edge to top-right corner
                lineTo(w - topR, 0f)
                quadraticTo(w, 0f, w, topR)
                // Right edge down
                lineTo(w, h - botR)
                quadraticTo(w, h, w - botR, h)
                // Bottom edge
                lineTo(botR, h)
                quadraticTo(0f, h, 0f, h - botR)
                // Left edge up
                close()
            }
            Outline.Generic(path)
        }
    }
}
