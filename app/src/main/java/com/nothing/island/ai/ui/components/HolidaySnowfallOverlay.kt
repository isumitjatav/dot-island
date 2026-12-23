package com.nothing.island.ai.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

internal data class SnowflakeSpec(
    val xFraction: Float,
    val yOffsetFraction: Float,
    val sizeDp: Float,
    val speedMultiplier: Float,
    val driftDp: Float,
    val driftCycles: Float,
    val alpha: Float,
    val isCrossFlake: Boolean,
    val isIceTinted: Boolean,
)

internal data class ComputedSnowflake(
    val xPx: Float,
    val yPx: Float,
    val visible: Boolean,
)

internal fun buildSnowflakeSpecs(count: Int): List<SnowflakeSpec> {
    var seed = 0x51A7F00DL
    fun nextFloat(): Float {
        seed = (seed * 6364136223846793005L + 1442695040888963407L)
        val raw = ((seed ushr 16) and 0xFFFFL).toFloat() / 65535f
        return raw.coerceIn(0f, 1f)
    }

    return List(count) { idx ->
        val baseX = (idx + 0.5f) / count.toFloat()
        val jitterX = (nextFloat() - 0.5f) * (0.65f / count.toFloat())
        val size = 1.25f + nextFloat() * 1.15f
        SnowflakeSpec(
            xFraction = (baseX + jitterX).coerceIn(0.03f, 0.97f),
            yOffsetFraction = nextFloat(),
            sizeDp = size,
            speedMultiplier = if (idx % 3 == 0) 2f else 1f,
            driftDp = 1.5f + nextFloat() * 3.0f,
            driftCycles = 1f + (idx % 2),
            alpha = 0.34f + nextFloat() * 0.46f,
            isCrossFlake = size >= 2.05f && idx % 4 == 0,
            isIceTinted = idx % 5 == 0,
        )
    }
}

internal fun computeSnowflakePosition(
    spec: SnowflakeSpec,
    phase: Float,
    widthPx: Float,
    heightPx: Float,
    driftPx: Float,
    avoidCenterCutoutWidthPx: Float = 0f,
): ComputedSnowflake {
    if (widthPx <= 0f || heightPx <= 0f) {
        return ComputedSnowflake(0f, 0f, visible = false)
    }
    val wrappedY = ((spec.yOffsetFraction + phase * spec.speedMultiplier) % 1f + 1f) % 1f
    val sway = sin(((phase * spec.driftCycles + spec.yOffsetFraction) * 2.0 * PI)).toFloat() * driftPx
    val rawX = spec.xFraction * widthPx + sway
    val xPx = rawX.coerceIn(1f, (widthPx - 1f).coerceAtLeast(1f))
    val yPx = wrappedY * heightPx
    val clearsCutout = avoidCenterCutoutWidthPx <= 0f ||
        abs(xPx - widthPx * 0.5f) >= (avoidCenterCutoutWidthPx * 0.5f)
    return ComputedSnowflake(xPx = xPx, yPx = yPx, visible = clearsCutout)
}

/**
 * Crisp AMOLED-friendly falling pixel snowflakes clipped inside the active capsule or dashboard card.
 * Skips the central camera cutout clearance zone when [skipCenterCutout] is enabled so flakes fall
 * cleanly across the pill wings without colliding with the hardware lens cutout.
 */
@Composable
fun HolidaySnowfallOverlay(
    isCompact: Boolean,
    skipCenterCutout: Boolean,
    reducedMotionEnabled: Boolean,
    lightSurface: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val specs = remember(isCompact) {
        buildSnowflakeSpecs(if (isCompact) 14 else 28)
    }

    val phase = if (reducedMotionEnabled) {
        0.35f
    } else {
        val infinite = rememberInfiniteTransition(label = if (isCompact) "pillSnow" else "dashSnow")
        val animated by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (isCompact) 9500 else 13500,
                    easing = LinearEasing,
                ),
                repeatMode = RepeatMode.Restart,
            ),
            label = "snowPhase",
        )
        animated
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val cutoutAvoidPx = if (skipCenterCutout && w > 96.dp.toPx()) 44.dp.toPx() else 0f
        val baseWhite = if (lightSurface) Color(0xFF475569) else Color(0xFFFFFFFF)
        val baseIce = if (lightSurface) Color(0xFF0284C7) else Color(0xFFBAE6FD)

        for (spec in specs) {
            val pos = computeSnowflakePosition(
                spec = spec,
                phase = phase,
                widthPx = w,
                heightPx = h,
                driftPx = spec.driftDp.dp.toPx(),
                avoidCenterCutoutWidthPx = cutoutAvoidPx,
            )
            if (!pos.visible) continue

            val pxSize = floor(spec.sizeDp.dp.toPx()).coerceAtLeast(2f)
            val color = (if (spec.isIceTinted) baseIce else baseWhite).copy(alpha = spec.alpha)
            val rx = floor(pos.xPx)
            val ry = floor(pos.yPx)

            if (spec.isCrossFlake) {
                val unit = (pxSize * 0.55f).coerceAtLeast(1.5f)
                drawRect(color = color, topLeft = Offset(rx, ry - unit), size = Size(unit, unit * 3f))
                drawRect(color = color, topLeft = Offset(rx - unit, ry), size = Size(unit * 3f, unit))
            } else {
                drawRect(color = color, topLeft = Offset(rx, ry), size = Size(pxSize, pxSize))
            }
        }
    }
}
