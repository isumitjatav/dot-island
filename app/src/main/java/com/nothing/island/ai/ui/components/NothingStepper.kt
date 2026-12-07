package com.nothing.island.ai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.ui.theme.NothingTokens

/**
 * Nothing OS 3.x Stepper Slider
 *
 * Flanks the track with tactile (-) and (+) stepper buttons for exact numerical tuning.
 */
@Composable
fun NothingStepperSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    stepSize: Float,
    modifier: Modifier = Modifier,
    label: String? = null,
    formattedValue: String? = null,
    enabled: Boolean = true,
    activeColor: Color = NothingTokens.NothingRed
) {
    val haptic = LocalHapticFeedback.current
    val canDecrement = enabled && value > valueRange.start
    val canIncrement = enabled && value < valueRange.endInclusive
    var isSliderInteracting by remember { mutableStateOf(false) }

    val badgeScale by animateFloatAsState(
        targetValue = if (isSliderInteracting) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "StepperBadgeScale",
    )
    val badgeBg by animateColorAsState(
        targetValue = if (isSliderInteracting) activeColor.copy(alpha = 0.22f) else NothingTokens.NothingSurfaceMedium,
        animationSpec = tween(durationMillis = 150),
        label = "StepperBadgeBg",
    )
    val badgeBorder by animateColorAsState(
        targetValue = if (isSliderInteracting) activeColor else NothingTokens.NothingBorderSubtle,
        animationSpec = tween(durationMillis = 150),
        label = "StepperBadgeBorder",
    )

    Column(
        modifier = modifier.fillMaxWidth()
    ) {
        if (label != null || formattedValue != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (label != null) {
                    Text(
                        text = label,
                        color = if (enabled) NothingTokens.NothingTextPrimary else NothingTokens.NothingTextDisabled,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.SansSerif,
                        fontWeight = FontWeight.Medium
                    )
                }

                if (formattedValue != null) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = badgeScale
                                scaleY = badgeScale
                            }
                            .clip(RoundedCornerShape(4.dp))
                            .background(badgeBg)
                            .border(1.dp, badgeBorder, RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = formattedValue,
                            color = if (enabled) NothingTokens.NothingTextPrimary else NothingTokens.NothingTextDisabled,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Decrement Button (-)
            NothingStepperButton(
                symbol = "−",
                enabled = canDecrement,
                onClick = {
                    val nextVal = (value - stepSize).coerceAtLeast(valueRange.start)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onValueChange(nextVal)
                }
            )

            Spacer(modifier = Modifier.width(8.dp))

            // Center Animated Slider Track
            Box(
                modifier = Modifier.weight(1f)
            ) {
                NothingAnimatedSlider(
                    value = value,
                    onValueChange = onValueChange,
                    valueRange = valueRange,
                    enabled = enabled,
                    activeColor = activeColor,
                    onInteractionActiveChanged = { isSliderInteracting = it },
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            // Increment Button (+)
            NothingStepperButton(
                symbol = "+",
                enabled = canIncrement,
                onClick = {
                    val nextVal = (value + stepSize).coerceAtMost(valueRange.endInclusive)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onValueChange(nextVal)
                }
            )
        }
    }
}

/**
 * Tactile Stepper Button (+ / -)
 */
@Composable
fun NothingStepperButton(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val backgroundColor by animateColorAsState(
        targetValue = when {
            !enabled -> NothingTokens.NothingSurfaceLow
            isPressed -> NothingTokens.NothingSurfaceHighest
            else -> NothingTokens.NothingSurfaceMedium
        },
        animationSpec = tween(durationMillis = 120),
        label = "StepperBg"
    )

    val borderColor by animateColorAsState(
        targetValue = when {
            !enabled -> Color.Transparent
            isPressed -> NothingTokens.NothingRed
            else -> NothingTokens.NothingBorderSubtle
        },
        animationSpec = tween(durationMillis = 120),
        label = "StepperBorder"
    )

    val contentColor by animateColorAsState(
        targetValue = if (enabled) NothingTokens.NothingTextPrimary else NothingTokens.NothingTextDisabled,
        animationSpec = tween(durationMillis = 150),
        label = "StepperText"
    )

    Box(
        modifier = modifier
            .size(36.dp)
            .pressScale(
                interactionSource = interactionSource,
                enabled = enabled,
                pressedScale = 0.88f,
            )
            .clip(RoundedCornerShape(NothingTokens.ControlRadius))
            .background(backgroundColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(NothingTokens.ControlRadius)
            )
            .semantics { role = Role.Button }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            color = contentColor,
            fontSize = 18.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold
        )
    }
}
