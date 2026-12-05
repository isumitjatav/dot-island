package com.nothing.island.ai.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.ui.theme.NothingTokens

/**
 * Tactile segmented selector between [CutoutType.PUNCH_HOLE] and [CutoutType.WATERDROP]
 * with a spring-animated sliding thumb matching Dot Island's primary motion seed.
 */
@Composable
fun CutoutTypeSegmentedSelector(
    selected: CutoutType,
    onSelect: (CutoutType) -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val options = CutoutType.values()
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(NothingTokens.NothingSurfaceMedium)
            .border(1.dp, NothingTokens.NothingBorderSubtle, RoundedCornerShape(12.dp))
            .padding(4.dp),
    ) {
        val segmentWidth = (maxWidth - 4.dp) / options.size.coerceAtLeast(1)
        val thumbOffset by animateDpAsState(
            targetValue = (segmentWidth + 4.dp) * selectedIndex,
            animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
            label = "cutoutSelectorThumbOffset",
        )

        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .height(38.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(NothingTokens.NothingRed)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEach { option ->
                val isSelected = option == selected
                val textColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White else NothingTokens.NothingTextSecondary,
                    animationSpec = tween(160),
                    label = "cutoutSelectorLabelColor",
                )
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .clickable {
                            if (option != selected) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelect(option)
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CutoutGlyphIcon(
                        cutoutType = option,
                        tint = textColor,
                        modifier = Modifier.size(width = 20.dp, height = 14.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = option.displayLabel.uppercase(),
                        color = textColor,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                    )
                }
            }
        }
    }
}

/** Mini icon depicting either a floating punch-hole dot or a top-edge teardrop bezel cutout. */
@Composable
fun CutoutGlyphIcon(
    cutoutType: CutoutType,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawLine(
            color = tint.copy(alpha = 0.45f),
            start = Offset(0f, 1.dp.toPx()),
            end = Offset(w, 1.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )
        if (cutoutType == CutoutType.PUNCH_HOLE) {
            drawCircle(
                color = tint,
                radius = (minOf(w, h) * 0.24f),
                center = Offset(w / 2f, h * 0.62f),
            )
        } else {
            val path = Path().apply {
                moveTo(w * 0.16f, 1.dp.toPx())
                cubicTo(
                    w * 0.34f, 1.dp.toPx(),
                    w * 0.33f, h * 0.90f,
                    w * 0.50f, h * 0.90f,
                )
                cubicTo(
                    w * 0.67f, h * 0.90f,
                    w * 0.66f, 1.dp.toPx(),
                    w * 0.84f, 1.dp.toPx(),
                )
                close()
            }
            drawPath(path = path, color = tint)
        }
    }
}

/** Draws a top-edge teardrop/waterdrop notch bezel silhouette for live preview canvases. */
@Composable
fun WaterdropNotchBezelOverlay(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        Canvas(modifier = Modifier.size(width = 76.dp, height = 34.dp)) {
            val w = size.width
            val h = size.height
            val path = Path().apply {
                moveTo(0f, 0f)
                cubicTo(
                    w * 0.22f, 0f,
                    w * 0.23f, h * 0.88f,
                    w * 0.50f, h * 0.88f,
                )
                cubicTo(
                    w * 0.77f, h * 0.88f,
                    w * 0.78f, 0f,
                    w, 0f,
                )
                close()
            }
            drawPath(path = path, color = Color(0xFF030303))
            drawPath(
                path = path,
                color = Color(0x45FFFFFF),
                style = Stroke(width = 1.dp.toPx()),
            )
            // Subtle lens housing & glass reflection inside the teardrop tip
            drawCircle(
                color = Color(0xFF10131A),
                radius = 5.5.dp.toPx(),
                center = Offset(w / 2f, h * 0.56f),
            )
            drawCircle(
                color = Color(0x994070A0),
                radius = 2.dp.toPx(),
                center = Offset(w / 2f, h * 0.56f),
            )
        }
    }
}

/**
 * Non-intrusive prompt surfaced when a hardware Waterdrop/U-notch is detected via `DisplayCutout`
 * while the user is not yet using the Waterdrop preset.
 */
@Composable
fun WaterdropDetectedBanner(
    visible: Boolean,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(200)),
        exit = shrinkVertically(animationSpec = tween(180)) + fadeOut(animationSpec = tween(140)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF191213))
                .border(1.dp, NothingTokens.NothingRed.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(NothingTokens.NothingRed)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = "Waterdrop notch detected — Apply preset",
                        color = NothingTokens.NothingTextPrimary,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "156×40dp flush top anchor • avoids screen slivers",
                        color = NothingTokens.NothingTextTertiary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(NothingTokens.NothingRed)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onApply()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "APPLY",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(NothingTokens.NothingSurfaceMedium)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "×",
                        color = NothingTokens.NothingTextSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}
