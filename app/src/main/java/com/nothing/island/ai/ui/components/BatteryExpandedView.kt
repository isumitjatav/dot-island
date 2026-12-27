package com.nothing.island.ai.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.NothingBlack
import com.nothing.island.ai.NothingBorder
import com.nothing.island.ai.NothingDarkGray
import com.nothing.island.ai.NothingMutedText
import com.nothing.island.ai.NothingWhite
import com.nothing.island.ai.battery.BatteryPreferences
import com.nothing.island.ai.battery.BatteryState
import com.nothing.island.ai.switcher.SwipeDirection
import com.nothing.island.ai.ui.charging.ChargingAnimationHost

/**
 * State D: Battery & Charging Expanded View
 *
 * Interactive charging intelligence presentation within Nothing Island's 350dp x 210dp window.
 * Displays live charging animations, verified honest telemetry (temperature, voltage, wattage, ETA),
 * and supports Activity Switcher horizontal gestures.
 */
@Composable
fun BatteryExpandedView(
    batteryState: BatteryState,
    preferences: BatteryPreferences = BatteryPreferences(),
    onCollapse: () -> Unit,
    onSwipe: (SwipeDirection) -> Unit = {},
    topClearanceDp: Dp = 48.dp,
    modifier: Modifier = Modifier,
    isCameraCutoutEnabled: Boolean = false
) {
    val cutoutType = LocalIslandCutoutType.current
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val cardShape = resolvedExpandedCardShape(isCameraCutoutEnabled = isCameraCutoutEnabled, punchHoleCornerRadiusDp = 28f, cutoutType = cutoutType)
    val accentColor = Color(preferences.accentColorHex)

    var totalDrag by remember { mutableFloatStateOf(0f) }
    val swipeThresholdPx = 40f

    val isCharging = batteryState.isCharging
    val isLowBattery = batteryState.isLowBattery
    val isOverheat = batteryState.isOverheating

    val borderColor = when {
        isOverheat -> Color(0xFFFF5252)
        isLowBattery -> Color(0xFFFFB300)
        isCharging && preferences.glowIntensity > 0f -> accentColor.copy(alpha = (0.5f * preferences.glowIntensity).coerceIn(0.2f, 0.8f))
        else -> NothingBorder
    }

    // Animata-style Luminous Perimeter Comet for Charging
    val infiniteTransition = rememberInfiniteTransition(label = "charging_border_anim")
    val trailPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "charging_trail_phase"
    )

    val theme = com.nothing.island.ai.ui.theme.LocalIslandTheme.current
    val pillStyle = com.nothing.island.ai.ui.theme.LocalResolvedPillStyle.current
    val expandedPillShape = LocalExpandedPillShape.current
    val isCurvedDrop = expandedPillShape == ExpandedPillShape.CURVED_DROP

    Box(
        modifier = com.nothing.island.ai.ui.theme.PillThemeResolver.applySurface(
            modifier = modifier.fillMaxSize(),
            style = pillStyle,
            shape = cardShape,
            overrideBorderColor = resolvedCurvedDropBorderColor(pillStyle, expandedPillShape),
            showActiveGlyphDot = isCharging,
        )
            .drawWithContent {
                drawContent()
                if (isCharging && !preferences.reducedMotion) {
                    val strokeWidthPx = if (isCurvedDrop) 1.5.dp.toPx() else 2.dp.toPx()
                    val shapeOutline = cardShape.createOutline(size, layoutDirection, this)
                    val perimeterPath = when (shapeOutline) {
                        is androidx.compose.ui.graphics.Outline.Generic -> shapeOutline.path
                        is androidx.compose.ui.graphics.Outline.Rounded -> Path().apply {
                            addRoundRect(shapeOutline.roundRect)
                        }
                        is androidx.compose.ui.graphics.Outline.Rectangle -> Path().apply {
                            addRect(shapeOutline.rect)
                        }
                    }
                    val pathMeasure = PathMeasure()
                    pathMeasure.setPath(perimeterPath, false)
                    val totalLength = pathMeasure.length
                    if (totalLength > 0f) {
                        val cometLength = totalLength * 0.22f
                        val start = trailPhase * totalLength
                        val end = start + cometLength
                        val dst = Path()
                        if (end <= totalLength) {
                            pathMeasure.getSegment(start, end, dst, true)
                        } else {
                            pathMeasure.getSegment(start, totalLength, dst, true)
                            pathMeasure.getSegment(0f, end - totalLength, dst, true)
                        }
                        if (!isCurvedDrop) {
                            // Soft glow aura underlayer
                            drawPath(
                                path = dst,
                                color = accentColor.copy(alpha = 0.35f),
                                style = Stroke(width = strokeWidthPx * 2.2f, cap = StrokeCap.Round)
                            )
                        }
                        // Crisp laser beam foreground hugging exact cardShape outline
                        drawPath(
                            path = dst,
                            color = accentColor.copy(alpha = if (isCurvedDrop) 0.80f else 0.90f),
                            style = Stroke(width = strokeWidthPx, cap = StrokeCap.Round)
                        )
                    }
                }
            }
            .pointerInput(Unit) {
                var dragX = 0f
                var dragY = 0f
                detectDragGestures(
                    onDragStart = {
                        dragX = 0f
                        dragY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragX += dragAmount.x
                        dragY += dragAmount.y
                    },
                    onDragEnd = {
                        val absX = kotlin.math.abs(dragX)
                        val absY = kotlin.math.abs(dragY)
                        if (absY > absX && dragY > swipeThresholdPx) {
                            onSwipe(SwipeDirection.DOWN)
                        } else if (absY > absX && dragY < -swipeThresholdPx) {
                            onCollapse()
                        } else if (absX > absY && dragX > swipeThresholdPx) {
                            onSwipe(SwipeDirection.RIGHT)
                        } else if (absX > absY && dragX < -swipeThresholdPx) {
                            onSwipe(SwipeDirection.LEFT)
                        }
                        dragX = 0f
                        dragY = 0f
                    },
                    onDragCancel = {
                        dragX = 0f
                        dragY = 0f
                    }
                )
            }
            .padding(
                start = if (isCurvedDrop) 24.dp else 14.dp,
                end = if (isCurvedDrop) 24.dp else 14.dp,
                top = 8.dp,
                bottom = if (isCurvedDrop) 38.dp else 8.dp,
            )
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Top Punch-Hole Clearance Spacer (36dp camera punch hole + 6dp safety margin)
            val effectiveTopClearance = 42.dp
            Spacer(modifier = Modifier.height(effectiveTopClearance))

            // 2. Header Row: Title, Status Badge, and Collapse Chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Text(
                        text = if (isCurvedDrop) {
                            if (isCharging) "CHARGING" else "BATTERY"
                        } else {
                            if (isCharging) "CHARGING INTELLIGENCE" else "BATTERY INTELLIGENCE"
                        },
                        color = pillStyle.textPrimary,
                        fontSize = if (isCurvedDrop) 11.sp else 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = if (isCurvedDrop) 0.5.sp else 1.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )

                    Spacer(modifier = Modifier.width(if (isCurvedDrop) 5.dp else 6.dp))

                    // Status Pill
                    val wattage = batteryState.wattageW
                    val isFast = wattage != null && wattage >= 18f
                    val statusText = when {
                        isOverheat -> "OVERHEAT"
                        isLowBattery -> "LOW BATTERY"
                        batteryState.isFullyCharged -> "FULLY CHARGED"
                        isFast -> "FAST CHARGING"
                        isCharging -> "CHARGING"
                        else -> "DISCHARGING"
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(
                                when {
                                    isOverheat -> Color(0x33FF5252)
                                    isLowBattery -> Color(0x33FFB300)
                                    isCharging -> accentColor.copy(alpha = 0.2f)
                                    else -> NothingDarkGray
                                }
                            )
                            .padding(horizontal = if (isCurvedDrop) 5.dp else 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = statusText,
                            color = when {
                                isOverheat -> Color(0xFFFF5252)
                                isLowBattery -> Color(0xFFFFB300)
                                isCharging -> accentColor
                                else -> NothingMutedText
                            },
                            fontSize = if (isCurvedDrop) 8.sp else 8.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.width(if (isCurvedDrop) 6.dp else 8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isCurvedDrop) 4.dp else 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NothingDarkGray)
                            .tactileClickable(hapticFeedback = true) { onSwipe(SwipeDirection.RIGHT) }
                            .padding(horizontal = if (isCurvedDrop) 7.dp else 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "ALERTS",
                            color = NothingWhite,
                            fontSize = if (isCurvedDrop) 10.sp else 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NothingDarkGray)
                            .tactileClickable(hapticFeedback = true) { onCollapse() }
                            .padding(horizontal = if (isCurvedDrop) 8.dp else 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "COLLAPSE",
                            color = NothingWhite,
                            fontSize = if (isCurvedDrop) 10.sp else 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 3. Center Stage: Active Compose Charging Visualizer + Monospace Level
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(NothingDarkGray)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Animation Canvas
                Box(
                    modifier = Modifier
                        .size(80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    ChargingAnimationHost(
                        style = preferences.animationStyle,
                        percentage = batteryState.percentage,
                        isCharging = isCharging,
                        accentColor = accentColor,
                        speed = preferences.animationSpeed,
                        intensity = preferences.animationIntensity,
                        glowIntensity = preferences.glowIntensity,
                        reducedMotion = preferences.reducedMotion,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Level Readout & Subtitle
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${batteryState.percentage}",
                            color = NothingWhite,
                            fontSize = 32.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-1).sp
                        )
                        Text(
                            text = "%",
                            color = accentColor,
                            fontSize = 18.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }

                    Text(
                        text = batteryState.sourceLabel,
                        color = NothingMutedText,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 4. Telemetry Shelf (4 Honest Metrics: Temp, Voltage, Wattage, ETA)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = if (isCurvedDrop) 14.dp else 0.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF181818))
                    .border(1.dp, NothingBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = if (isCurvedDrop) 6.dp else 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TelemetryMetricItem(
                    label = "TEMP",
                    value = batteryState.formattedTemperature,
                    valueColor = if (isOverheat) Color(0xFFFF5252) else NothingWhite
                )

                TelemetryMetricItem(
                    label = "VOLTAGE",
                    value = batteryState.formattedVoltage
                )

                val currentWattage = batteryState.wattageW
                TelemetryMetricItem(
                    label = "WATTAGE",
                    value = batteryState.formattedWattage,
                    valueColor = if (currentWattage != null && currentWattage >= 18f) accentColor else NothingWhite
                )

                TelemetryMetricItem(
                    label = "EST. ETA",
                    value = batteryState.formattedEta,
                    valueColor = if (isCharging) accentColor else NothingMutedText
                )
            }
        }
    }
}

@Composable
private fun TelemetryMetricItem(
    label: String,
    value: String,
    valueColor: Color = NothingWhite,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            color = NothingMutedText,
            fontSize = 8.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            softWrap = false
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false
        )
    }
}
