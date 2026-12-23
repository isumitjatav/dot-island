package com.nothing.island.ai.ui.components

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.NothingBlack
import com.nothing.island.ai.NothingBorder
import com.nothing.island.ai.NothingMutedText
import com.nothing.island.ai.NothingWhite
import com.nothing.island.ai.media.MediaTrackState
import com.nothing.island.ai.media.MusicPreferences
import com.nothing.island.ai.switcher.SwipeDirection
import com.nothing.island.ai.ui.visualizers.MusicVisualizerHost

/**
 * Compact presentation for active media playback on Nothing Island.
 * Symmetrical 200dp capsule wrapping the centered front-facing camera:
 * [ Left: 73dp Artwork ] [ Center: 54dp Hole Clearance ] [ Right: 73dp Visualizer + Title ] = 200dp.
 */
@Composable
fun MusicCompactView(
    trackState: MediaTrackState,
    preferences: MusicPreferences = MusicPreferences.DEFAULTS,
    onTap: () -> Unit,
    onSwipe: (SwipeDirection) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val theme = com.nothing.island.ai.ui.theme.LocalIslandTheme.current
    val cutoutType = com.nothing.island.ai.ui.components.LocalIslandCutoutType.current
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val pillHeight = if (isWaterdrop) 40.dp else 36.dp
    val pillStyle = com.nothing.island.ai.ui.theme.LocalResolvedPillStyle.current
    val pillShape = com.nothing.island.ai.ui.components.resolvedCompactCapsuleShape(
        bottomCornerRadiusDp = if (isWaterdrop) 20f else 18f,
        cutoutType = cutoutType,
    )
    val accentColor = pillStyle.accentColor

    var totalDrag by remember { mutableFloatStateOf(0f) }
    val swipeThresholdPx = 35f

    var liveProgress by remember(
        trackState.packageName,
        trackState.trackTitle,
        trackState.durationMs,
        trackState.isPlaying,
        trackState.currentPositionMs,
        trackState.lastPositionUpdateTime,
        trackState.playbackSpeed,
    ) {
        mutableFloatStateOf(trackState.progressFraction())
    }

    LaunchedEffect(
        trackState.packageName,
        trackState.trackTitle,
        trackState.isPlaying,
        trackState.durationMs,
        trackState.currentPositionMs,
        trackState.lastPositionUpdateTime,
        trackState.playbackSpeed,
    ) {
        if (trackState.isPlaying && trackState.durationMs > 0L) {
            val basePositionMs = trackState.computeCurrentPosition()
            val durationMs = trackState.durationMs
            val playbackSpeed = if (trackState.playbackSpeed > 0f) trackState.playbackSpeed else 1.0f
            val startRealtime = SystemClock.elapsedRealtime()
            liveProgress = (basePositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

            while (true) {
                withFrameNanos { _ ->
                    val elapsedMs = ((SystemClock.elapsedRealtime() - startRealtime) * playbackSpeed).toLong()
                    val livePositionMs = (basePositionMs + elapsedMs).coerceIn(0L, durationMs)
                    liveProgress = (livePositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                }
            }
        } else {
            liveProgress = trackState.progressFraction()
        }
    }

    Box(
        modifier = com.nothing.island.ai.ui.theme.PillThemeResolver.applySurface(
            modifier = modifier
                .widthIn(min = 196.dp, max = 236.dp)
                .width(if (isWaterdrop) 232.dp else 224.dp)
                .height(pillHeight),
            style = pillStyle,
            shape = pillShape,
            showActiveGlyphDot = trackState.isPlaying,
        )
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { totalDrag = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalDrag += dragAmount
                    },
                    onDragEnd = {
                        if (totalDrag > swipeThresholdPx) {
                            onSwipe(SwipeDirection.RIGHT)
                        } else if (totalDrag < -swipeThresholdPx) {
                            onSwipe(SwipeDirection.LEFT)
                        }
                        totalDrag = 0f
                    },
                    onDragCancel = { totalDrag = 0f }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                onTap()
            },
        contentAlignment = Alignment.Center
    ) {
        // Live track progress border clockwise around compact pill when music is playing
        if (trackState.isPlaying) {
            com.nothing.island.ai.ui.theme.CompactMusicProgressBorder(
                progressFraction = liveProgress,
                accentColor = theme.compactProgressColor,
                cornerRadiusDp = if (isWaterdrop) 20.dp else 18.dp,
                topCornerRadiusDp = if (isWaterdrop) 4.dp else 18.dp,
                modifier = Modifier.matchParentSize()
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Left Wing: Album Artwork + playing pulse dot
            Box(
                modifier = Modifier
                    .width(42.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MusicArtworkView(
                        bitmap = trackState.artworkBitmap,
                        fallbackChar = trackState.trackTitle.firstOrNull() ?: 'M',
                        shape = preferences.artworkShape,
                        isPlaying = trackState.isPlaying,
                        rotationEnabled = preferences.albumRotationEnabled,
                        sizeDp = 24.dp,
                        accentColor = accentColor,
                        glowIntensity = preferences.glowIntensity
                    )

                    Spacer(modifier = Modifier.width(5.dp))

                    if (trackState.isPlaying) {
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(accentColor)
                        )
                    }
                }
            }

            // 2. Center Zone: Camera cutout dead-zone clearance (wider in Waterdrop mode for sloped shoulders)
            Spacer(modifier = Modifier.width(if (isWaterdrop) 54.dp else 48.dp))

            // 3. Right Wing: Equalizer + legible track title
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    // Mini live visualizer
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(14.dp)
                    ) {
                        MusicVisualizerHost(
                            style = preferences.visualizerStyle,
                            isPlaying = trackState.isPlaying,
                            accentColor = accentColor,
                            preferences = preferences
                        )
                    }

                    Spacer(modifier = Modifier.width(5.dp))

                    // Concise track label
                    Text(
                        text = if (trackState.isPlaying) {
                            if (theme.id == "tape_deck") trackState.trackTitle.uppercase() else trackState.trackTitle
                        } else {
                            "PAUSED"
                        },
                        color = if (trackState.isPlaying) pillStyle.textPrimary else pillStyle.textSecondary,
                        fontSize = 10.5.sp,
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
