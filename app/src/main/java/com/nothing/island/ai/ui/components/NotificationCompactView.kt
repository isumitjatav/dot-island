package com.nothing.island.ai.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.nothing.island.ai.notifications.LiveActivityKind
import com.nothing.island.ai.notifications.LiveActivityParser
import com.nothing.island.ai.notifications.NavDirection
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
    var liveChronoText by remember(event.id, event.liveChronometerBaseMs, event.liveCompactLabel) {
        mutableStateOf(event.liveCompactLabel.orEmpty())
    }
    LaunchedEffect(event.id, event.liveUsesChronometer, event.liveChronometerBaseMs, event.liveIsCountDown) {
        if (event.liveUsesChronometer && event.liveChronometerBaseMs > 0L) {
            while (true) {
                liveChronoText = LiveActivityParser.formatChronometerDelta(
                    whenMs = event.liveChronometerBaseMs,
                    isCountDown = event.liveIsCountDown,
                )
                delay(1000L)
            }
        } else {
            liveChronoText = event.liveCompactLabel.orEmpty()
        }
    }

    val isLiveActivity = event.liveActivityKind != LiveActivityKind.NONE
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
    } else if (isLiveActivity) {
        liveChronoText.ifBlank { event.title.ifBlank { "LIVE" } }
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
            // 1. Left Wing: 73dp (App Icon / Live Activity Vector Glyph)
            Box(
                modifier = Modifier
                    .width(73.dp)
                    .fillMaxHeight()
                    .padding(start = 12.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                when (event.liveActivityKind) {
                    LiveActivityKind.NAVIGATION -> {
                        LiveNavDirectionGlyph(direction = event.liveNavDirection, color = Color(0xFF38BDF8))
                    }
                    LiveActivityKind.TIMER, LiveActivityKind.STOPWATCH -> {
                        LiveClockGlyph(
                            isStopwatch = event.liveActivityKind == LiveActivityKind.STOPWATCH,
                            color = if (event.liveActivityKind == LiveActivityKind.STOPWATCH) NothingSuccess else Color(0xFFFFB300),
                        )
                    }
                    else -> {
                        AppNotificationIcon(
                            packageName = event.packageName,
                            fallbackChar = TextBreakUtils.extractSafeFallbackChar(event.title, 'N'),
                            size = 18.dp
                        )
                    }
                }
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
                    val liveAccentTextColor = when (event.liveActivityKind) {
                        LiveActivityKind.TIMER -> Color(0xFFFFB300)
                        LiveActivityKind.STOPWATCH -> NothingSuccess
                        LiveActivityKind.NAVIGATION -> Color(0xFF38BDF8)
                        else -> pillStyle.textPrimary
                    }
                    Text(
                        text = rightWingText,
                        color = liveAccentTextColor,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        fontFamily = if (isLiveActivity) FontFamily.Monospace else theme.bodyFont,
                        fontWeight = if (isLiveActivity) FontWeight.Bold else theme.bodyFontWeight,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveNavDirectionGlyph(direction: NavDirection, color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path()
        when (direction) {
            NavDirection.LEFT -> {
                path.moveTo(w * 0.72f, h * 0.85f)
                path.lineTo(w * 0.72f, h * 0.36f)
                path.lineTo(w * 0.25f, h * 0.36f)
                drawPath(path, color, style = stroke)
                drawLine(color, Offset(w * 0.44f, h * 0.18f), Offset(w * 0.25f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.44f, h * 0.54f), Offset(w * 0.25f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            NavDirection.RIGHT -> {
                path.moveTo(w * 0.28f, h * 0.85f)
                path.lineTo(w * 0.28f, h * 0.36f)
                path.lineTo(w * 0.75f, h * 0.36f)
                drawPath(path, color, style = stroke)
                drawLine(color, Offset(w * 0.56f, h * 0.18f), Offset(w * 0.75f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.56f, h * 0.54f), Offset(w * 0.75f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            NavDirection.UTURN -> {
                path.moveTo(w * 0.72f, h * 0.85f)
                path.lineTo(w * 0.72f, h * 0.34f)
                path.lineTo(w * 0.32f, h * 0.34f)
                path.lineTo(w * 0.32f, h * 0.72f)
                drawPath(path, color, style = stroke)
                drawLine(color, Offset(w * 0.18f, h * 0.55f), Offset(w * 0.32f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.46f, h * 0.55f), Offset(w * 0.32f, h * 0.72f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            NavDirection.ARRIVE -> {
                drawCircle(color = color, radius = w * 0.28f, center = Offset(w * 0.5f, h * 0.45f), style = stroke)
                drawCircle(color = color, radius = w * 0.11f, center = Offset(w * 0.5f, h * 0.45f))
            }
            else -> {
                drawLine(color, Offset(w * 0.5f, h * 0.85f), Offset(w * 0.5f, h * 0.2f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.28f, h * 0.42f), Offset(w * 0.5f, h * 0.2f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.72f, h * 0.42f), Offset(w * 0.5f, h * 0.2f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun LiveClockGlyph(isStopwatch: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(16.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = color, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.55f), style = stroke)
        drawLine(color, Offset(w * 0.38f, h * 0.12f), Offset(w * 0.62f, h * 0.12f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.5f, h * 0.36f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        if (!isStopwatch) {
            drawLine(color, Offset(w * 0.5f, h * 0.55f), Offset(w * 0.64f, h * 0.55f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        } else {
            drawLine(color, Offset(w * 0.72f, h * 0.28f), Offset(w * 0.84f, h * 0.18f), strokeWidth = stroke.width, cap = StrokeCap.Round)
        }
    }
}
