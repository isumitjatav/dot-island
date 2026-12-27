package com.nothing.island.ai.ui.components

import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.CallMissed
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.engine.IslandEvent
import com.nothing.island.ai.ui.theme.NothingSecondaryText

/** Formats an elapsed call duration as mm:ss. Pure and unit-testable. */
fun formatCallDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    return "%02d:%02d".format(safe / 60, safe % 60)
}

/** Formats a missed-call epoch timestamp as local short time (e.g. "06:15 PM"). */
fun formatMissedCallTimestamp(timestampMs: Long): String {
    if (timestampMs <= 0L) return "JUST NOW"
    val formatter = java.text.SimpleDateFormat("hh:mm a", java.util.Locale.getDefault())
    return formatter.format(java.util.Date(timestampMs))
}

/** Pure UI state for expandable in-call controls & DTMF keypad. */
data class CallControlsUiState(
    val controlsExpanded: Boolean = true,
    val numpadExpanded: Boolean = false,
    val dtmfDigits: String = "",
) {
    fun toggleControls(): CallControlsUiState {
        val next = !controlsExpanded
        return copy(
            controlsExpanded = next,
            numpadExpanded = if (!next) false else numpadExpanded,
        )
    }

    fun toggleNumpad(): CallControlsUiState =
        copy(
            controlsExpanded = if (!numpadExpanded) true else controlsExpanded,
            numpadExpanded = !numpadExpanded,
        )

    fun appendDtmfDigit(digit: Char): CallControlsUiState {
        if (digit !in DTMF_VALID_CHARS || dtmfDigits.length >= MAX_DTMF_BUFFER) return this
        return copy(dtmfDigits = dtmfDigits + digit)
    }

    fun backspaceDtmf(): CallControlsUiState =
        if (dtmfDigits.isEmpty()) this else copy(dtmfDigits = dtmfDigits.dropLast(1))

    fun clearDtmf(): CallControlsUiState =
        if (dtmfDigits.isEmpty()) this else copy(dtmfDigits = "")

    companion object {
        const val DTMF_VALID_CHARS = "0123456789*#"
        const val MAX_DTMF_BUFFER = 24
    }
}

/** Maps a keypad character ('0'..'9', '*', '#') to an Android ToneGenerator DTMF constant. */
fun dtmfToneForChar(digit: Char): Int = when (digit) {
    '0' -> ToneGenerator.TONE_DTMF_0
    '1' -> ToneGenerator.TONE_DTMF_1
    '2' -> ToneGenerator.TONE_DTMF_2
    '3' -> ToneGenerator.TONE_DTMF_3
    '4' -> ToneGenerator.TONE_DTMF_4
    '5' -> ToneGenerator.TONE_DTMF_5
    '6' -> ToneGenerator.TONE_DTMF_6
    '7' -> ToneGenerator.TONE_DTMF_7
    '8' -> ToneGenerator.TONE_DTMF_8
    '9' -> ToneGenerator.TONE_DTMF_9
    '*' -> ToneGenerator.TONE_DTMF_S
    '#' -> ToneGenerator.TONE_DTMF_P
    else -> ToneGenerator.TONE_DTMF_0
}

/**
 * State 1: Compact Ongoing / Incoming Call Pill.
 * Clean single capsule (~200.dp wide, centered on 36.dp camera cutout dead-zone).
 * Left of cutout: crisp green phone vector icon (Icons.Rounded.Call, #00C853) + live green tnum timer (00:05).
 * Right of cutout: animated green voice waveform equalizer bars (#00C853).
 * Symmetrical, zero external red button clutter, perfectly matching Nothing OS design.
 */
@Composable
fun CallCompactView(
    event: IslandEvent,
    onTap: () -> Unit,
    onEndCall: (() -> Unit)? = null,
    showEndButton: Boolean = true,
    isSpeakerOn: Boolean = false,
    onToggleSpeaker: (() -> Unit)? = null,
    isVideoCallOverride: Boolean = false,
    hasVideoUpgradeRequestOverride: Boolean = false,
    isRecording: Boolean = false,
    recordingElapsedSeconds: Long = 0L,
    modifier: Modifier = Modifier,
) {
    val isRinging = event is IslandEvent.IncomingCallRinging
    val isMissed = event is IslandEvent.MissedCall
    val missedEvent = event as? IslandEvent.MissedCall
    val connectedEvent = event as? IslandEvent.CallConnected
    val isDialing = connectedEvent?.isDialing == true
    val durationSeconds = connectedEvent?.durationSeconds ?: 0L
    val isVideoCall = isVideoCallOverride || when (event) {
        is IslandEvent.IncomingCallRinging -> event.isVideoCall
        is IslandEvent.CallConnected -> event.isVideoCall || com.nothing.island.ai.telephony.InCallTelecomState.isVideoProfileState(event.videoState)
        else -> false
    }
    val hasVideoRequest = hasVideoUpgradeRequestOverride ||
        (connectedEvent?.pendingVideoRequestState?.let {
            com.nothing.island.ai.telephony.InCallTelecomState.isVideoProfileState(it)
        } == true)
    val contactPhoto: android.graphics.Bitmap? = when (event) {
        is IslandEvent.IncomingCallRinging -> event.contactPhoto
        is IslandEvent.CallConnected -> event.contactPhoto
        is IslandEvent.MissedCall -> event.contactPhoto
        else -> null
    }

    val pulse = rememberInfiniteTransition(label = "compactCallWaveform")
    val waveHeights = listOf(
        pulse.animateFloat(
            initialValue = 4f, targetValue = 13f,
            animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "wave1"
        ),
        pulse.animateFloat(
            initialValue = 11f, targetValue = 5f,
            animationSpec = infiniteRepeatable(tween(360, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "wave2"
        ),
        pulse.animateFloat(
            initialValue = 6f, targetValue = 15f,
            animationSpec = infiniteRepeatable(tween(480, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "wave3"
        ),
        pulse.animateFloat(
            initialValue = 12f, targetValue = 6f,
            animationSpec = infiniteRepeatable(tween(390, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "wave4"
        ),
        pulse.animateFloat(
            initialValue = 5f, targetValue = 11f,
            animationSpec = infiniteRepeatable(tween(440, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "wave5"
        )
    )

    val dialPulseAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "dialPulse"
    )

    val theme = com.nothing.island.ai.ui.theme.LocalIslandTheme.current
    val pillStyle = com.nothing.island.ai.ui.theme.LocalResolvedPillStyle.current
    val cutoutType = com.nothing.island.ai.ui.components.LocalIslandCutoutType.current
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val compactShape = com.nothing.island.ai.ui.components.resolvedCompactCapsuleShape(
        bottomCornerRadiusDp = if (isWaterdrop) 20f else 18f,
        cutoutType = cutoutType,
    )
    val greenCallColor = Color(0xFF00C853)

    Box(
        modifier = com.nothing.island.ai.ui.theme.PillThemeResolver.applySurface(
            modifier = modifier
                .width(if (isWaterdrop) 216.dp else 200.dp)
                .height(if (isWaterdrop) 40.dp else 36.dp),
            style = pillStyle,
            shape = compactShape,
            showActiveGlyphDot = true,
        )
            .clickable(onClick = onTap)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left of camera cutout: Circular caller photo (24dp) when saved, else green phone icon + timer
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (contactPhoto != null) {
                    Image(
                        bitmap = contactPhoto.asImageBitmap(),
                        contentDescription = "Caller",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .requiredSize(24.dp)
                            .clip(CircleShape)
                            .border(1.dp, if (isVideoCall || hasVideoRequest) greenCallColor else Color(0x40FFFFFF), CircleShape)
                    )
                } else {
                    Icon(
                        imageVector = when {
                            isMissed -> Icons.AutoMirrored.Rounded.CallMissed
                            isVideoCall || hasVideoRequest -> Icons.Rounded.Videocam
                            else -> Icons.Rounded.Call
                        },
                        contentDescription = when {
                            isMissed -> "Missed Call"
                            hasVideoRequest -> "Video Request"
                            isVideoCall -> "Video Call"
                            else -> "Call"
                        },
                        tint = when {
                            isMissed -> Color(0xFFD71921)
                            hasVideoRequest -> Color(0xFFFFC107)
                            else -> greenCallColor
                        },
                        modifier = Modifier.requiredSize(15.dp)
                    )
                }
                Text(
                    text = when {
                        isMissed -> "MISSED"
                        isRinging -> if (isVideoCall) "VIDEO" else "CALL"
                        hasVideoRequest -> "VID REQ"
                        isDialing -> "CALLING..."
                        isVideoCall -> "${formatCallDuration(durationSeconds)} •V"
                        else -> formatCallDuration(durationSeconds)
                    },
                    color = when {
                        isMissed -> Color(0xFFD71921)
                        hasVideoRequest -> Color(0xFFFFC107)
                        isDialing -> greenCallColor.copy(alpha = dialPulseAlpha)
                        else -> greenCallColor
                    },
                    fontSize = if (isDialing || isMissed || hasVideoRequest || isVideoCall) 10.sp else 12.sp,
                    lineHeight = 16.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Center camera clearance dead-zone
            Spacer(modifier = Modifier.width(if (isWaterdrop) 52.dp else 40.dp))

            // Right of camera cutout: Caller name for missed call, recording indicator when recording, else waveform bars
            if (missedEvent != null) {
                Text(
                    text = missedEvent.callerDisplayName,
                    color = theme.textColorPrimary,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            } else if (isRecording) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF1744).copy(alpha = dialPulseAlpha))
                    )
                    Text(
                        text = formatCallDuration(recordingElapsedSeconds),
                        color = Color(0xFFFF5252),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End)
                ) {
                    waveHeights.forEach { animatedHeight ->
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(if (isDialing) (animatedHeight.value * 0.6f).dp else animatedHeight.value.dp)
                                .clip(RoundedCornerShape(1.25.dp))
                                .background(if (isDialing) greenCallColor.copy(alpha = dialPulseAlpha) else greenCallColor)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun StandaloneRecordingCompactPill(
    elapsedSeconds: Long,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pulse = rememberInfiniteTransition(label = "standaloneRecPulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 0.4f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "standaloneRecDotAlpha"
    )
    val theme = com.nothing.island.ai.ui.theme.LocalIslandTheme.current
    val pillStyle = com.nothing.island.ai.ui.theme.LocalResolvedPillStyle.current
    val cutoutType = com.nothing.island.ai.ui.components.LocalIslandCutoutType.current
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val compactShape = com.nothing.island.ai.ui.components.resolvedCompactCapsuleShape(
        bottomCornerRadiusDp = if (isWaterdrop) 20f else 18f,
        cutoutType = cutoutType,
    )

    Box(
        modifier = com.nothing.island.ai.ui.theme.PillThemeResolver.applySurface(
            modifier = modifier
                .width(if (isWaterdrop) 216.dp else 200.dp)
                .height(if (isWaterdrop) 40.dp else 36.dp),
            style = pillStyle,
            shape = compactShape,
            showActiveGlyphDot = false,
        )
            .clickable(onClick = onTap)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF1744).copy(alpha = dotAlpha))
                )
                Text(
                    text = "REC",
                    color = Color(0xFFFF5252),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(modifier = Modifier.width(if (isWaterdrop) 52.dp else 40.dp))
            Text(
                text = formatCallDuration(elapsedSeconds),
                color = theme.textColorPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * State 2 & 3: Expanded Call Capsule (344.dp x 78.dp, CircleShape / stadium capsule).
 * Layout:
 * - Left: 48.dp circular caller photo or gradient initials avatar.
 * - Center: "Incoming Call" / live duration timer ("00:01") + bold caller name.
 * - Right (44.dp circles, 10.dp gap):
 *     - Ringing: Red Decline (#FF3B30) + Green Answer (#34C759).
 *     - Connected / Dialing: Speaker toggle (#3A3A3C / #FFFFFF active) + Red Hang-up (#FF3B30).
 */
@Composable
fun CallExpandedView(
    event: IslandEvent,
    elapsedSeconds: Long,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onToggleSpeaker: (() -> Unit)? = null,
    isSpeakerOn: Boolean = false,
    audioRouteLabel: String = if (isSpeakerOn) "SPEAKER" else "EARPIECE",
    modifier: Modifier = Modifier,
    isCameraCutoutEnabled: Boolean = false,
    isMuted: Boolean = false,
    onToggleMute: (() -> Unit)? = null,
    isOnHold: Boolean = false,
    onToggleHold: (() -> Unit)? = null,
    isRecording: Boolean = false,
    onToggleRecord: (() -> Unit)? = null,
    onOpenDialerScreen: (() -> Unit)? = null,
    onAddCall: (() -> Unit)? = null,
    onSwapCalls: (() -> Unit)? = null,
    onMergeCalls: (() -> Unit)? = null,
    onRequestVideo: (() -> Unit)? = null,
    onExpandFullScreen: (() -> Unit)? = null,
    hasSecondCall: Boolean = false,
    canSwap: Boolean = false,
    canMerge: Boolean = false,
    isConference: Boolean = false,
    canVideoCall: Boolean = false,
    controlsExpanded: Boolean? = null,
    onToggleControlsExpanded: (() -> Unit)? = null,
    numpadExpanded: Boolean? = null,
    onToggleNumpadExpanded: (() -> Unit)? = null,
    showMascot: Boolean = false,
    mascotSpriteName: String = "DOTCAT",
    reducedMotionEnabled: Boolean = false,
    onCallBack: ((String?, String?) -> Unit)? = null,
    onDismissMissed: (() -> Unit)? = null,
    hasWaitingCall: Boolean = false,
    waitingCallerName: String = "",
    onAnswerWaitingCall: (() -> Unit)? = null,
    onDeclineWaitingCall: (() -> Unit)? = null,
    showRecordControl: Boolean = false,
    recordingElapsedSeconds: Long = 0L,
    recordingErrorMessage: String? = null,
    hasBluetoothRoute: Boolean = false,
    audioRoute: Int = android.telecom.CallAudioState.ROUTE_EARPIECE,
    onSelectAudioRoute: ((Int) -> Unit)? = null,
    isVideoCallOverride: Boolean = false,
    hasVideoUpgradeRequestOverride: Boolean = false,
    onRespondVideoUpgrade: ((Boolean) -> Unit)? = null,
) {
    val isRinging = event is IslandEvent.IncomingCallRinging
    val isEnded = event is IslandEvent.CallEnded
    val isMissed = event is IslandEvent.MissedCall
    val missedEvent = event as? IslandEvent.MissedCall
    val connectedEvent = event as? IslandEvent.CallConnected
    val isDialing = connectedEvent?.isDialing == true
    val effectiveIsVideoCall = isVideoCallOverride || when (event) {
        is IslandEvent.IncomingCallRinging -> event.isVideoCall
        is IslandEvent.CallConnected -> event.isVideoCall || com.nothing.island.ai.telephony.InCallTelecomState.isVideoProfileState(event.videoState)
        else -> false
    }
    val effectiveHasVideoRequest = !isEnded && !isMissed && (hasVideoUpgradeRequestOverride ||
        (connectedEvent?.pendingVideoRequestState?.let {
            com.nothing.island.ai.telephony.InCallTelecomState.isVideoProfileState(it)
        } == true))
    val caller = when (event) {
        is IslandEvent.IncomingCallRinging -> event.callerDisplayName
        is IslandEvent.CallConnected -> event.callerDisplayName
        is IslandEvent.CallEnded -> "Call Ended"
        is IslandEvent.MissedCall -> event.callerDisplayName
        else -> "Call"
    }

    val contactBitmap: android.graphics.Bitmap? = when (event) {
        is IslandEvent.IncomingCallRinging -> event.contactPhoto
        is IslandEvent.CallConnected -> event.contactPhoto
        is IslandEvent.MissedCall -> event.contactPhoto
        else -> null
    }

    val theme = com.nothing.island.ai.ui.theme.LocalIslandTheme.current
    val pillStyle = com.nothing.island.ai.ui.theme.LocalResolvedPillStyle.current
    val haptics = LocalHapticFeedback.current
    val greenCallColor = Color(0xFF22C55E)
    val answerGreen = Color(0xFF22C55E)
    val declineRed = Color(0xFFD71921)
    val controlSurface = pillStyle.surfaceColor
    val controlBorder = if (pillStyle.isLightSurface) Color(0x26000000) else Color(0x28FFFFFF)

    var localUiState by remember(event.id) {
        mutableStateOf(
            CallControlsUiState(
                controlsExpanded = !isRinging && !isEnded && !isMissed,
                numpadExpanded = false,
                dtmfDigits = "",
            )
        )
    }
    val effectiveControlsExpanded = !isEnded && !isMissed && (controlsExpanded ?: localUiState.controlsExpanded)
    val effectiveNumpadExpanded = !isEnded && !isMissed && effectiveControlsExpanded && (numpadExpanded ?: localUiState.numpadExpanded)
    var audioRoutePickerOpen by remember(event.id) { mutableStateOf(false) }

    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 80) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { toneGenerator?.release() }
        }
    }

    val cutoutType = LocalIslandCutoutType.current
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val topClearance = if (isCameraCutoutEnabled || isWaterdrop) 42.dp else 12.dp
    val cornerRadius = if (isWaterdrop) {
        com.nothing.island.ai.CutoutDetector.WATERDROP_EXPANDED_BOTTOM_CORNER_RADIUS_DP.dp
    } else if (effectiveControlsExpanded || effectiveNumpadExpanded) {
        30.dp
    } else if (isCameraCutoutEnabled) {
        36.dp
    } else {
        39.dp
    }
    val expandedPillShape = LocalExpandedPillShape.current
    val isCurvedDrop = expandedPillShape == ExpandedPillShape.CURVED_DROP
    val cardShape = if (isCurvedDrop) {
        resolvedExpandedCardShape(
            isCameraCutoutEnabled = false,
            punchHoleCornerRadiusDp = cornerRadius.value,
            cutoutType = cutoutType,
        )
    } else {
        com.nothing.island.ai.CutoutDetector.capsuleShape(
            cutoutType = cutoutType,
            bottomCornerRadiusDp = cornerRadius.value,
            isExpanded = true,
        )
    }

    Column(
        modifier = com.nothing.island.ai.ui.theme.PillThemeResolver.applySurface(
            modifier = modifier.width(344.dp),
            style = pillStyle,
            shape = cardShape,
            overrideBorderColor = resolvedCurvedDropBorderColor(pillStyle, expandedPillShape),
            showActiveGlyphDot = !isEnded && !isMissed,
        )
            .animateContentSize(
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            )
            .padding(
                top = topClearance,
                start = if (isCurvedDrop) 24.dp else 14.dp,
                end = if (isCurvedDrop) 24.dp else 14.dp,
                bottom = if (isCurvedDrop) 36.dp else if (isEnded || !effectiveControlsExpanded) 12.dp else 14.dp
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isMissed) 64.dp else 54.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: 44.dp circular caller photo with 1.dp border / monochrome dot-matrix initials avatar
            Box(
                modifier = Modifier
                    .requiredSize(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1A1A1D))
                    .border(1.dp, Color(0x38FFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (contactBitmap != null) {
                    Image(
                        bitmap = contactBitmap.asImageBitmap(),
                        contentDescription = caller,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    val initials = TextBreakUtils.extractAvatarInitials(caller, maxInitials = 2, fallback = "C")
                    Text(
                        text = initials,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            // Center: Status / Timer (+ ON HOLD badge) + Caller Name
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    when {
                        isRinging -> {
                            Text(
                                text = if (effectiveIsVideoCall) "Incoming Video" else "Incoming Call",
                                color = theme.textColorSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFamily = theme.bodyFont,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        isDialing -> {
                            val dialTransition = rememberInfiniteTransition(label = "expandedDialPulse")
                            val dialAlpha by dialTransition.animateFloat(
                                initialValue = 0.35f,
                                targetValue = 1f,
                                animationSpec = infiniteRepeatable(tween(750, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                                label = "expandedDialDot"
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(greenCallColor.copy(alpha = dialAlpha))
                                )
                                Text(
                                    text = "CALLING...",
                                    color = greenCallColor.copy(alpha = dialAlpha),
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        isMissed -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.CallMissed,
                                    contentDescription = "Missed Call",
                                    tint = declineRed,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "MISSED • ${formatMissedCallTimestamp(missedEvent?.missedAtMs ?: 0L)}",
                                    color = declineRed,
                                    fontSize = 10.5.sp,
                                    lineHeight = 14.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        isEnded -> {
                            Text(
                                text = "DISCONNECTED",
                                color = declineRed,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        else -> {
                            Text(
                                text = formatCallDuration(elapsedSeconds),
                                color = if (isOnHold) theme.textColorSecondary else greenCallColor,
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (isOnHold && !isEnded) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(declineRed)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "ON HOLD",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (effectiveIsVideoCall && !isEnded && !isMissed && !isRinging) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x2822C55E))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = "Video Call",
                                tint = greenCallColor,
                                modifier = Modifier.size(10.dp),
                            )
                            Text(
                                text = "VIDEO",
                                color = greenCallColor,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    if (isRecording && !isEnded && !isMissed && !isRinging) {
                        val recPulse = rememberInfiniteTransition(label = "callRecBadge")
                        val recAlpha by recPulse.animateFloat(
                            initialValue = 0.35f,
                            targetValue = 1f,
                            animationSpec = infiniteRepeatable(tween(650, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                            label = "recDotAlpha",
                        )
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0x33D71921))
                                .padding(horizontal = 5.dp, vertical = 1.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(declineRed.copy(alpha = recAlpha))
                            )
                            Text(
                                text = "REC ${formatCallDuration(recordingElapsedSeconds)}",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))

                Text(
                    text = caller,
                    color = pillStyle.textPrimary,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontFamily = theme.displayFont,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                val secondaryNumber = missedEvent?.phoneNumber?.takeIf {
                    it.isNotBlank() && !it.equals(caller, ignoreCase = true)
                }
                if (secondaryNumber != null) {
                    Text(
                        text = secondaryNumber,
                        color = pillStyle.textSecondary,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            // Right: Smiling Chibi (when mascot enabled) above Controls toggle + Decline/Answer or Hang-up
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                if (showMascot && !isEnded && !isMissed) {
                    ChibiExpandedCallHeaderBadge(
                        spriteName = mascotSpriteName,
                        reducedMotionEnabled = reducedMotionEnabled,
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isEnded && !isMissed) {
                        // Expand Full Screen Button
                        if (onExpandFullScreen != null) {
                            Box(
                                modifier = Modifier
                                    .requiredSize(34.dp)
                                    .clip(CircleShape)
                                    .background(controlSurface)
                                    .border(1.dp, controlBorder, CircleShape)
                                    .tactileClickable(pressedScale = 0.88f, hapticFeedback = true) {
                                        onExpandFullScreen()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.OpenInFull,
                                    contentDescription = "Expand Full Screen",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .requiredSize(34.dp)
                                .clip(CircleShape)
                                .background(controlSurface)
                                .border(1.dp, controlBorder, CircleShape)
                                .tactileClickable(pressedScale = 0.88f, hapticFeedback = true) {
                                    if (onToggleControlsExpanded != null) {
                                        onToggleControlsExpanded()
                                    } else {
                                        localUiState = localUiState.toggleControls()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (effectiveControlsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (effectiveControlsExpanded) "Hide Call Controls" else "Show Call Controls",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    if (isMissed) {
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(answerGreen)
                                .tactileClickable(pressedScale = 0.92f, hapticFeedback = true) {
                                    onCallBack?.invoke(missedEvent?.phoneNumber, missedEvent?.callerDisplayName)
                                }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "Call Back",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Call Back",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        if (onDismissMissed != null) {
                            Box(
                                modifier = Modifier
                                    .requiredSize(32.dp)
                                    .clip(CircleShape)
                                    .background(controlSurface)
                                    .border(1.dp, controlBorder, CircleShape)
                                    .tactileClickable(pressedScale = 0.88f, hapticFeedback = true) {
                                        onDismissMissed()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss Missed Call",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else if (isRinging) {
                        Box(
                            modifier = Modifier
                                .requiredSize(42.dp)
                                .clip(CircleShape)
                                .background(declineRed)
                                .tactileClickable(pressedScale = 0.88f, hapticFeedback = true, onClick = onDecline),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = "Decline Call",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .requiredSize(42.dp)
                                .clip(CircleShape)
                                .background(answerGreen)
                                .tactileClickable(pressedScale = 0.88f, hapticFeedback = true, onClick = onAnswer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Answer Call",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    } else if (!isEnded && !effectiveControlsExpanded) {
                        Box(
                            modifier = Modifier
                                .requiredSize(42.dp)
                                .clip(CircleShape)
                                .background(declineRed)
                                .tactileClickable(pressedScale = 0.88f, hapticFeedback = true, onClick = onDecline),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = "Hang up Call",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        // Incoming mid-call Video Upgrade Request Banner
        AnimatedVisibility(
            visible = effectiveHasVideoRequest,
            enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) + fadeIn(tween(150)),
            exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 480f)) + fadeOut(tween(110))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1A1A1E))
                    .border(1.dp, Color(0x5522C55E), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = "Video Request",
                        tint = answerGreen,
                        modifier = Modifier.size(15.dp)
                    )
                    Column {
                        Text(
                            text = "VIDEO CALL REQUEST",
                            color = answerGreen,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Remote party requested video",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(30.dp)
                            .clip(CircleShape)
                            .background(declineRed)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRespondVideoUpgrade?.invoke(false)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Decline Video Request",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .requiredSize(30.dp)
                            .clip(CircleShape)
                            .background(answerGreen)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRespondVideoUpgrade?.invoke(true)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = "Accept Video Request",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Inline Call-Waiting Strip when a 2nd incoming call arrives during an active call
        AnimatedVisibility(
            visible = hasWaitingCall && !isEnded && !isMissed,
            enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) + fadeIn(tween(150)),
            exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 480f)) + fadeOut(tween(110))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1A1A1E))
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "CALL WAITING",
                        color = answerGreen,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = waitingCallerName.ifBlank { "Incoming Call" },
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .requiredSize(30.dp)
                            .clip(CircleShape)
                            .background(declineRed)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onDeclineWaitingCall?.invoke()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = "Decline Waiting Call",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .requiredSize(30.dp)
                            .clip(CircleShape)
                            .background(answerGreen)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onAnswerWaitingCall?.invoke()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Answer & Hold Active",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
        }

        // Expandable 2x3 Primary Action Grid + DTMF Numpad + Wide Red End Call Button
        AnimatedVisibility(
            visible = effectiveControlsExpanded,
            enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) + fadeIn(tween(150)),
            exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 480f)) + fadeOut(tween(110))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
            ) {
                // 2x3 Nothing Dot-Matrix Control Grid
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: Mute, Keypad, Speaker/Audio
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InCallDotMatrixPill(
                            label = if (isMuted) "UNMUTE" else "MUTE",
                            icon = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            isActive = isMuted,
                            accentColor = declineRed,
                            surfaceColor = controlSurface,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleMute?.invoke()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        InCallDotMatrixPill(
                            label = "KEYPAD",
                            icon = Icons.Rounded.Dialpad,
                            isActive = effectiveNumpadExpanded,
                            accentColor = declineRed,
                            surfaceColor = controlSurface,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (onToggleNumpadExpanded != null) {
                                    onToggleNumpadExpanded()
                                } else {
                                    localUiState = localUiState.toggleNumpad()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val audioIcon = when (audioRouteLabel) {
                            "BLUETOOTH" -> Icons.Rounded.BluetoothAudio
                            "SPEAKER" -> Icons.AutoMirrored.Rounded.VolumeUp
                            else -> Icons.Rounded.PhoneInTalk
                        }
                        InCallDotMatrixPill(
                            label = audioRouteLabel,
                            icon = audioIcon,
                            isActive = isSpeakerOn || audioRouteLabel == "BLUETOOTH" || audioRoutePickerOpen,
                            accentColor = declineRed,
                            surfaceColor = controlSurface,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (hasBluetoothRoute && onSelectAudioRoute != null) {
                                    audioRoutePickerOpen = !audioRoutePickerOpen
                                } else {
                                    onToggleSpeaker?.invoke()
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Inline Earpiece / Speaker / Bluetooth Route Selector when Bluetooth is available
                    AnimatedVisibility(visible = audioRoutePickerOpen && hasBluetoothRoute && onSelectAudioRoute != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                Triple(android.telecom.CallAudioState.ROUTE_WIRED_OR_EARPIECE, "EARPIECE", Icons.Rounded.PhoneInTalk),
                                Triple(android.telecom.CallAudioState.ROUTE_SPEAKER, "SPEAKER", Icons.AutoMirrored.Rounded.VolumeUp),
                                Triple(android.telecom.CallAudioState.ROUTE_BLUETOOTH, "BLUETOOTH", Icons.Rounded.BluetoothAudio),
                            ).forEach { (routeValue, routeText, routeIcon) ->
                                val selected = when (routeValue) {
                                    android.telecom.CallAudioState.ROUTE_SPEAKER -> audioRoute == android.telecom.CallAudioState.ROUTE_SPEAKER
                                    android.telecom.CallAudioState.ROUTE_BLUETOOTH -> audioRoute == android.telecom.CallAudioState.ROUTE_BLUETOOTH
                                    else -> audioRoute != android.telecom.CallAudioState.ROUTE_SPEAKER && audioRoute != android.telecom.CallAudioState.ROUTE_BLUETOOTH
                                }
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) declineRed else Color(0xFF1F1F23))
                                        .border(1.dp, if (selected) declineRed else controlBorder, RoundedCornerShape(10.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectAudioRoute?.invoke(routeValue)
                                            audioRoutePickerOpen = false
                                        }
                                        .padding(vertical = 7.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = routeIcon,
                                        contentDescription = routeText,
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = routeText,
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }

                    // Row 2: Add Call / Swap, Hold / Merge, Record (opt-in) / Video
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val showSwapControl = hasSecondCall || canSwap
                        val addCallLabel = if (showSwapControl) "SWAP" else "ADD CALL"
                        val addCallIcon = if (showSwapControl) Icons.Rounded.SwapCalls else Icons.Rounded.PersonAdd
                        InCallDotMatrixPill(
                            label = addCallLabel,
                            icon = addCallIcon,
                            isActive = showSwapControl,
                            accentColor = declineRed,
                            surfaceColor = controlSurface,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (showSwapControl) onSwapCalls?.invoke() else onAddCall?.invoke()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val showMergeControl = canMerge && (hasSecondCall || isConference)
                        val holdLabel = if (showMergeControl) "MERGE" else if (isOnHold) "RESUME" else "HOLD"
                        val holdIcon = if (showMergeControl) Icons.Rounded.CallMerge else if (isOnHold) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
                        InCallDotMatrixPill(
                            label = holdLabel,
                            icon = holdIcon,
                            isActive = isOnHold,
                            accentColor = declineRed,
                            surfaceColor = controlSurface,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (showMergeControl) onMergeCalls?.invoke() else onToggleHold?.invoke()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val showVideoOption = canVideoCall || effectiveIsVideoCall || effectiveHasVideoRequest
                        if (showRecordControl && !showVideoOption) {
                            InCallDotMatrixPill(
                                label = if (isRecording) "REC ${formatCallDuration(recordingElapsedSeconds)}" else "RECORD",
                                icon = Icons.Rounded.FiberManualRecord,
                                isActive = isRecording,
                                accentColor = declineRed,
                                surfaceColor = controlSurface,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleRecord?.invoke()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            InCallDotMatrixPill(
                                label = if (effectiveIsVideoCall) "VOICE" else "VIDEO",
                                icon = Icons.Rounded.Videocam,
                                isActive = effectiveIsVideoCall || effectiveHasVideoRequest,
                                accentColor = if (effectiveIsVideoCall) greenCallColor else declineRed,
                                surfaceColor = controlSurface,
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onRequestVideo?.invoke()
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Dedicated Silent Record Pill when Video is also shown alongside opted-in recording
                    if (showRecordControl && canVideoCall) {
                        InCallDotMatrixPill(
                            label = if (isRecording) "STOP REC • ${formatCallDuration(recordingElapsedSeconds)}" else "RECORD CALL (SILENT)",
                            icon = Icons.Rounded.FiberManualRecord,
                            isActive = isRecording,
                            accentColor = declineRed,
                            surfaceColor = controlSurface,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleRecord?.invoke()
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (showRecordControl && !recordingErrorMessage.isNullOrBlank()) {
                        Text(
                            text = recordingErrorMessage,
                            color = declineRed,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }

                // Inline 3x4 DTMF Numpad (1-9, *, 0, #) + Monospace Readout & Backspace
                AnimatedVisibility(
                    visible = effectiveNumpadExpanded,
                    enter = expandVertically(spring(dampingRatio = 0.8f, stiffness = 400f)) + fadeIn(tween(150)),
                    exit = shrinkVertically(spring(dampingRatio = 0.85f, stiffness = 480f)) + fadeOut(tween(100))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(controlSurface)
                            .border(1.dp, controlBorder, RoundedCornerShape(18.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black)
                                .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = localUiState.dtmfDigits.ifEmpty { "ENTER DTMF TONES..." },
                                color = if (localUiState.dtmfDigits.isEmpty()) Color(0x66FFFFFF) else Color.White,
                                fontSize = if (localUiState.dtmfDigits.isEmpty()) 11.sp else 15.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (localUiState.dtmfDigits.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .requiredSize(28.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            localUiState = localUiState.backspaceDtmf()
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = "Backspace digit",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            if (onOpenDialerScreen != null) {
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .requiredSize(28.dp)
                                        .clip(CircleShape)
                                        .clickable { onOpenDialerScreen() },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.OpenInNew,
                                        contentDescription = "Open Phone Screen",
                                        tint = declineRed,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        val keyRows = listOf(
                            listOf('1', '2', '3'),
                            listOf('4', '5', '6'),
                            listOf('7', '8', '9'),
                            listOf('*', '0', '#')
                        )
                        keyRows.forEach { rowKeys ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowKeys.forEach { digit ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFF1F1F21))
                                            .border(1.dp, Color(0x1EFFFFFF), RoundedCornerShape(12.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                localUiState = localUiState.appendDtmfDigit(digit)
                                                com.nothing.island.ai.telephony.CallController.playDtmfTone(digit)
                                                runCatching {
                                                    toneGenerator?.startTone(dtmfToneForChar(digit), 140)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = digit.toString(),
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Wide Red End Call Pill
                if (!isEnded) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = if (isCurvedDrop) 16.dp else 0.dp)
                            .height(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(declineRed)
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onDecline()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = "End Call",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "END CALL",
                                color = Color.White,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InCallDotMatrixPill(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    accentColor: Color,
    surfaceColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (isActive) accentColor else surfaceColor)
            .border(
                width = 1.dp,
                color = if (isActive) Color(0x66FFFFFF) else Color(0x22FFFFFF),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 8.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}
