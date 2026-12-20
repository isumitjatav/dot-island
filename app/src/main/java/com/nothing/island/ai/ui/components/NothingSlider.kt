package com.nothing.island.ai.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.ui.theme.LocalAppTheme
import com.nothing.island.ai.ui.theme.NothingTokens

/**
 * Nothing OS 3.x Inspired High-Precision Slider
 *
 * Implements a high-contrast slider with a technical monospace value display,
 * tactile haptic tick feedback, and surgical Nothing Red progress fill.
 */
@Composable
fun NothingSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    label: String? = null,
    formattedValue: String? = null,
    steps: Int = 0,
    enabled: Boolean = true,
    activeColor: Color = LocalAppTheme.current.accent
) {
    val appTheme = LocalAppTheme.current
    var isInteracting by remember { mutableStateOf(false) }
    val badgeScale by animateFloatAsState(
        targetValue = if (isInteracting) 1.08f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "SliderBadgeScale",
    )
    val badgeBg by animateColorAsState(
        targetValue = if (isInteracting) activeColor.copy(alpha = 0.22f) else appTheme.elevatedSurface,
        animationSpec = tween(durationMillis = 150),
        label = "SliderBadgeBg",
    )
    val badgeBorder by animateColorAsState(
        targetValue = if (isInteracting) activeColor else appTheme.borderSubtle,
        animationSpec = tween(durationMillis = 150),
        label = "SliderBadgeBorder",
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
                        color = if (enabled) appTheme.textPrimary else appTheme.textMuted,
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
                            color = if (enabled) appTheme.textPrimary else appTheme.textMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        NothingAnimatedSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            activeColor = activeColor,
            onInteractionActiveChanged = { isInteracting = it },
        )
    }
}
