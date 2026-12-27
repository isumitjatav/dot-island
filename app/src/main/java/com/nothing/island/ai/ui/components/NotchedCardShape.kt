package com.nothing.island.ai.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.nothing.island.ai.CutoutDetector
import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.ui.theme.PillThemeMode
import com.nothing.island.ai.ui.theme.ResolvedPillStyle

enum class ExpandedPillShape(val displayName: String) {
    STANDARD("Standard"),
    CURVED_DROP("Curved Drop"),
    ;

    companion object {
        fun fromId(raw: String?): ExpandedPillShape =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: STANDARD
    }
}

data class ExpandedNotchConfig(
    val notchWidthDp: Float = 38f,
    val notchDepthDp: Float = 28f,
    val physicalCameraCenterXPx: Float? = null,
    val expandedCardLeftXPx: Float? = null,
    val expandedOffsetXDp: Float = 0f,
)

val LocalExpandedNotchConfig = compositionLocalOf<ExpandedNotchConfig?> { null }
val LocalIslandCutoutType = compositionLocalOf { CutoutType.PUNCH_HOLE }
val LocalExpandedPillShape = compositionLocalOf { ExpandedPillShape.STANDARD }

internal fun resolvedCurvedDropBorderColor(
    style: ResolvedPillStyle,
    expandedPillShape: ExpandedPillShape,
): Color? = if (expandedPillShape == ExpandedPillShape.CURVED_DROP && style.mode == PillThemeMode.PITCH_BLACK) {
    Color.White.copy(alpha = 0.14f)
} else {
    null
}

/**
 * Resolves the canonical expanded card shape for [cutoutType], [isCameraCutoutEnabled],
 * and [expandedPillShape]. Keeps Standard rounded rectangle untouched by default, and returns
 * [CurvedDropShape] when `ExpandedPillShape.CURVED_DROP` is selected.
 */
@Composable
fun resolvedExpandedCardShape(
    isCameraCutoutEnabled: Boolean,
    punchHoleCornerRadiusDp: Float = 26f,
    cutoutType: CutoutType = LocalIslandCutoutType.current,
    expandedPillShape: ExpandedPillShape = LocalExpandedPillShape.current,
): Shape {
    if (expandedPillShape == ExpandedPillShape.CURVED_DROP) {
        return currentCurvedDropShape(
            isCameraCutoutEnabled = isCameraCutoutEnabled,
            cutoutType = cutoutType,
        )
    }
    return when {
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
}

@Composable
fun currentCurvedDropShape(
    isCameraCutoutEnabled: Boolean,
    cutoutType: CutoutType = LocalIslandCutoutType.current,
): Shape {
    val cfg = LocalExpandedNotchConfig.current
    val topCornerDp = if (cutoutType == CutoutType.WATERDROP) {
        CutoutDetector.WATERDROP_EXPANDED_TOP_CORNER_RADIUS_DP
    } else if (isCameraCutoutEnabled) {
        12f
    } else {
        16f
    }
    return CurvedDropShape(
        topCornerRadiusDp = topCornerDp,
        withTopNotch = isCameraCutoutEnabled,
        notchWidthDp = cfg?.notchWidthDp ?: 38f,
        notchDepthDp = cfg?.notchDepthDp ?: 28f,
        physicalCameraCenterXPx = cfg?.physicalCameraCenterXPx,
        expandedCardLeftXPx = cfg?.expandedCardLeftXPx,
        expandedOffsetXDp = cfg?.expandedOffsetXDp ?: 0f,
    )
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
                appendTopEdgeWithOptionalNotch(
                    w = w,
                    h = h,
                    topR = topR,
                    withNotch = true,
                    nw = nw,
                    nd = nd,
                    cx = cx,
                    shoulderR = shoulderR,
                    bottomR = bottomR,
                )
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

/**
 * Optional expanded silhouette anchored cleanly to the top status edge (and top bezel in Waterdrop
 * mode) while curving the bottom into a smooth, deep semi-circular U-arc underneath expanded content.
 */
class CurvedDropShape(
    private val topCornerRadiusDp: Float = 14f,
    private val withTopNotch: Boolean = false,
    private val notchWidthDp: Float = 38f,
    private val notchDepthDp: Float = 28f,
    private val physicalCameraCenterXPx: Float? = null,
    private val expandedCardLeftXPx: Float? = null,
    private val expandedOffsetXDp: Float = 0f,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val w = size.width
        val h = size.height
        return with(density) {
            val topR = topCornerRadiusDp.dp.toPx().coerceAtMost(minOf(w, h) / 3f)
            val nw = notchWidthDp.dp.toPx().coerceAtMost((w - 2f * topR).coerceAtLeast(8f))
            val nd = if (withTopNotch) notchDepthDp.dp.toPx().coerceAtMost(h * 0.45f) else 0f
            val offsetXPx = expandedOffsetXDp.dp.toPx()
            val cx = if (withTopNotch && physicalCameraCenterXPx != null && expandedCardLeftXPx != null) {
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
            val shoulderR = 6.dp.toPx().coerceAtMost(nw / 4f)
            val bottomSpan = nw - 2f * shoulderR
            val notchBottomR = (bottomSpan / 2f).coerceAtMost((nd - shoulderR).coerceAtLeast(0f))

            val sideCurveStartY = maxOf(
                topR + 8.dp.toPx(),
                nd + 8.dp.toPx(),
                h * 0.48f,
            ).coerceAtMost(h * 0.62f)
            val rx = w / 2f
            val ry = (h - sideCurveStartY).coerceAtLeast(1f)

            val path = Path().apply {
                appendTopEdgeWithOptionalNotch(
                    w = w,
                    h = h,
                    topR = topR,
                    withNotch = withTopNotch,
                    nw = nw,
                    nd = nd,
                    cx = cx,
                    shoulderR = shoulderR,
                    bottomR = notchBottomR,
                )
                lineTo(w, sideCurveStartY)
                cubicTo(
                    w, sideCurveStartY + ry * 0.62f,
                    w / 2f + rx * 0.72f, h,
                    w / 2f, h,
                )
                cubicTo(
                    w / 2f - rx * 0.72f, h,
                    0f, sideCurveStartY + ry * 0.62f,
                    0f, sideCurveStartY,
                )
                close()
            }
            Outline.Generic(path)
        }
    }
}

private fun Path.appendTopEdgeWithOptionalNotch(
    w: Float,
    h: Float,
    topR: Float,
    withNotch: Boolean,
    nw: Float,
    nd: Float,
    cx: Float,
    shoulderR: Float,
    bottomR: Float,
) {
    moveTo(0f, topR)
    quadraticTo(0f, 0f, topR, 0f)
    if (withNotch && nd > 0f) {
        val notchLeft = cx - nw / 2f
        val notchRight = cx + nw / 2f
        lineTo(notchLeft, 0f)
        quadraticTo(notchLeft + shoulderR, 0f, notchLeft + shoulderR, shoulderR)
        if (nd > shoulderR + bottomR) {
            lineTo(notchLeft + shoulderR, nd - bottomR)
        }
        quadraticTo(notchLeft + shoulderR, nd, cx, nd)
        quadraticTo(
            notchRight - shoulderR, nd,
            notchRight - shoulderR, if (nd > shoulderR + bottomR) nd - bottomR else shoulderR,
        )
        if (nd > shoulderR + bottomR) {
            lineTo(notchRight - shoulderR, shoulderR)
        }
        quadraticTo(notchRight - shoulderR, 0f, notchRight, 0f)
    }
    lineTo(w - topR, 0f)
    quadraticTo(w, 0f, w, topR)
}
