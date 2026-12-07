package com.nothing.island.ai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nothing.island.ai.ui.theme.NothingTokens

/**
 * Adds immediate tactile spring compression on press and crisp bouncy release feedback.
 */
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    pressedAlpha: Float = 0.90f,
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "TactilePressScale",
    )
    val alpha by animateFloatAsState(
        targetValue = if (enabled && isPressed) pressedAlpha else 1f,
        animationSpec = tween(durationMillis = 80),
        label = "TactilePressAlpha",
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
        this.alpha = alpha
    }
}

/**
 * Drop-in replacement for raw `.clickable` that animates every button/chip with
 * spring press squash/recoil and optional tactile haptic feedback.
 */
fun Modifier.tactileClickable(
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    pressedAlpha: Float = 0.90f,
    hapticFeedback: Boolean = false,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    this
        .pressScale(
            interactionSource = interactionSource,
            enabled = enabled,
            pressedScale = pressedScale,
            pressedAlpha = pressedAlpha,
        )
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = role,
        ) {
            if (hapticFeedback) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onClick()
        }
}

/**
 * Animated Material3 Slider with smooth spring value gliding for step/reset updates,
 * spring-scaled thumb & glowing ring on touch/drag, and expanding active track thickness.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NothingAnimatedSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    onValueChangeFinished: (() -> Unit)? = null,
    steps: Int = 0,
    enabled: Boolean = true,
    activeColor: Color = NothingTokens.NothingRed,
    inactiveTrackColor: Color = NothingTokens.NothingSurfaceHighest,
    thumbColor: Color = NothingTokens.NothingTextPrimary,
    hapticStepFraction: Float = 0f,
    onInteractionActiveChanged: ((Boolean) -> Unit)? = null,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActive = enabled && (isDragged || isPressed)

    LaunchedEffect(isActive) {
        onInteractionActiveChanged?.invoke(isActive)
    }

    val coercedTarget = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val animatedValue by animateFloatAsState(
        targetValue = coercedTarget,
        animationSpec = if (isDragged) {
            snap()
        } else {
            spring(
                dampingRatio = 0.80f,
                stiffness = 560f,
            )
        },
        label = "SliderValueGlide",
    )

    val thumbScale by animateFloatAsState(
        targetValue = if (isActive) 1.24f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "SliderThumbScale",
    )
    val trackHeight by animateDpAsState(
        targetValue = if (isActive) 7.dp else 4.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "SliderTrackHeight",
    )
    val resolvedActiveTrack by animateColorAsState(
        targetValue = when {
            !enabled -> NothingTokens.NothingSurfaceMedium
            isActive -> activeColor
            else -> activeColor.copy(alpha = 0.90f)
        },
        animationSpec = tween(durationMillis = 150),
        label = "SliderActiveTrackColor",
    )
    val resolvedThumbRing by animateColorAsState(
        targetValue = if (isActive) activeColor else NothingTokens.NothingBorderProminent,
        animationSpec = tween(durationMillis = 150),
        label = "SliderThumbRingColor",
    )

    var lastHapticFraction by remember { mutableFloatStateOf(-1f) }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)

    Slider(
        value = if (isDragged) coercedTarget else animatedValue,
        onValueChange = { nextVal ->
            val currentFraction = ((nextVal - valueRange.start) / span).coerceIn(0f, 1f)
            if (hapticStepFraction > 0f) {
                if (lastHapticFraction < 0f || kotlin.math.abs(currentFraction - lastHapticFraction) >= hapticStepFraction) {
                    lastHapticFraction = currentFraction
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            } else if (nextVal != value) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            onValueChange(nextVal)
        },
        onValueChangeFinished = {
            lastHapticFraction = -1f
            onValueChangeFinished?.invoke()
        },
        valueRange = valueRange,
        steps = steps,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier,
        colors = SliderDefaults.colors(
            thumbColor = thumbColor,
            activeTrackColor = resolvedActiveTrack,
            inactiveTrackColor = inactiveTrackColor,
            disabledThumbColor = NothingTokens.NothingTextDisabled,
            disabledActiveTrackColor = NothingTokens.NothingSurfaceMedium,
            disabledInactiveTrackColor = NothingTokens.NothingSurfaceLow,
        ),
        thumb = {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(activeColor.copy(alpha = 0.24f))
                    )
                }
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (enabled) thumbColor else NothingTokens.NothingTextDisabled)
                        .border(1.5.dp, resolvedThumbRing, CircleShape)
                )
            }
        },
        track = { sliderState ->
            val fraction = ((sliderState.value - sliderState.valueRange.start) / span).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (enabled) inactiveTrackColor else NothingTokens.NothingSurfaceLow),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(trackHeight)
                        .clip(RoundedCornerShape(4.dp))
                        .background(resolvedActiveTrack)
                )
            }
        },
    )
}
