package com.nothing.island.ai.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.NothingBlack
import com.nothing.island.ai.NothingBorder
import com.nothing.island.ai.NothingWhite
import com.nothing.island.ai.engine.DownloadProgressState
import com.nothing.island.ai.engine.IslandEvent
import com.nothing.island.ai.islandProgressBorder
import com.nothing.island.ai.ui.theme.NothingPrimaryAccent
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * NotificationCompactView
 *
 * Symmetrical 200dp capsule preview centered on the Nothing Phone (4a) punch-hole:
 * [ Left Wing: 73dp ] [ Punch-Hole Clearance: 54dp ] [ Right Wing: 73dp ] = 200dp
 *
 * Left Wing: App icon (18dp x 18dp) with 12dp start margin.
 * Center Zone: 54dp empty clearance (physical camera).
 * Right Wing: Truncated sender name / title / download percentage (Monospace, 11sp, NothingWhite).
 * Border: Dynamically reflects active download progress tracking around outer capsule perimeter.
 */
@Composable
fun NotificationCompactView(
    event: IslandEvent.NotificationPosted,
    onTap: () -> Unit,
    onSwipeDismiss: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val cutoutType = com.nothing.island.ai.ui.components.LocalIslandCutoutType.current
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val pillShape = com.nothing.island.ai.ui.components.resolvedCompactCapsuleShape(
        bottomCornerRadiusDp = if (isWaterdrop) 20f else 18f,
        cutoutType = cutoutType,
    )
    var totalDrag by remember { mutableFloatStateOf(0f) }
    val swipeThresholdPx = 40f

    val combinedProgressText = "${event.title} ${event.text}"
    val isInstalling = combinedProgressText.contains("install", ignoreCase = true) &&
        !combinedProgressText.contains("installed", ignoreCase = true)
    val rightWingText = if (event.hasProgress && event.progressState == DownloadProgressState.DOWNLOADING && event.maxProgress > 0) {
        val pct = ((event.progress.toFloat() / event.maxProgress.toFloat()) * 100).toInt().coerceIn(0, 100)
        "$pct%"
    } else if (event.hasProgress && event.progressState == DownloadProgressState.INDETERMINATE) {
        if (isInstalling) "INSTALL" else "..."
    } else if (event.hasProgress && event.progressState == DownloadProgressState.PAUSED) {
        "PAUSED"
    } else if (event.hasProgress && event.progressState == DownloadProgressState.COMPLETED) {
        "DONE"
    } else if (event.hasProgress && event.progressState == DownloadProgressState.FAILED) {
        "FAILED"
    } else {
        event.title.ifBlank { event.packageName.substringAfterLast('.') }
    }

    val theme = com.nothing.island.ai.ui.theme.LocalIslandTheme.current
    val pillStyle = com.nothing.island.ai.ui.theme.LocalResolvedPillStyle.current

    val hasOtp = !event.extractedOtpCode.isNullOrBlank()
    val pillWidth = if (hasOtp) 248.dp else 200.dp
    val rightWingWidth = if (hasOtp) 121.dp else 73.dp

    Box(
        modifier = com.nothing.island.ai.ui.theme.PillThemeResolver.applySurface(
            modifier = modifier
                .width(pillWidth)
                .height(if (isWaterdrop) 40.dp else 36.dp),
            style = pillStyle,
            shape = pillShape,
            showActiveGlyphDot = true,
        )
            .islandProgressBorder(
                shape = pillShape,
                baseBorderColor = Color.Transparent,
                progressState = event.progressState,
                progress = event.progress,
                maxProgress = event.maxProgress,
                accentColor = pillStyle.accentColor
            )
            .then(
                if (onSwipeDismiss != null) {
                    Modifier.pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                            },
                            onDragEnd = {
                                if (kotlin.math.abs(totalDrag) > swipeThresholdPx) {
                                    onSwipeDismiss()
                                }
                                totalDrag = 0f
                            },
                            onDragCancel = { totalDrag = 0f }
                        )
                    }
                } else Modifier
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                onTap()
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Left Wing: 73dp (App Icon / Glyph)
            Box(
                modifier = Modifier
                    .width(73.dp)
                    .fillMaxHeight()
                    .padding(start = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                AppNotificationIcon(
                    packageName = event.packageName,
                    fallbackChar = TextBreakUtils.extractSafeFallbackChar(event.title, 'N'),
                    size = 18.dp
                )
            }

            // 2. Centered Punch-Hole Clearance Zone: 54dp
            Spacer(modifier = Modifier.width(54.dp))

            // 3. Right Wing: 73dp standard, or 121dp with OTP Copy Chip
            Box(
                modifier = Modifier
                    .width(rightWingWidth)
                    .fillMaxHeight()
                    .padding(end = 8.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                if (hasOtp) {
                    var isCopied by remember { mutableStateOf(false) }
                    val coroutineScope = rememberCoroutineScope()
                    val context = LocalContext.current
                    val haptic = LocalHapticFeedback.current

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isCopied) NothingSuccess.copy(alpha = 0.25f) else NothingPrimaryAccent)
                            .border(
                                1.dp,
                                if (isCopied) NothingSuccess else NothingPrimaryAccent,
                                RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                if (!isCopied) {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clip = ClipData.newPlainText("OTP Code", event.extractedOtpCode)
                                    clipboard?.setPrimaryClip(clip)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    isCopied = true
                                    coroutineScope.launch {
                                        delay(700)
                                        onSwipeDismiss?.invoke()
                                    }
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isCopied) "Copied ✓" else "Copy Code (${event.extractedOtpCode})",
                            color = if (isCopied) NothingSuccess else Color.White,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else {
                    Text(
                        text = rightWingText,
                        color = pillStyle.textPrimary,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontFamily = theme.bodyFont,
                        fontWeight = theme.bodyFontWeight,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
