package com.nothing.island.ai.telephony

import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.nothing.island.ai.applySecureScreenFlag
import com.nothing.island.ai.ui.components.dtmfToneForChar
import com.nothing.island.ai.ui.theme.NothingDivider
import com.nothing.island.ai.ui.theme.NothingElevatedSurface
import com.nothing.island.ai.ui.theme.NothingMutedText
import com.nothing.island.ai.ui.theme.NothingPrimaryAccent
import com.nothing.island.ai.ui.theme.NothingPrimaryBackground
import com.nothing.island.ai.ui.theme.NothingPrimaryText
import com.nothing.island.ai.ui.theme.NothingSecondaryText
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.delay

/**
 * Full-Screen Liquid Glass In-Call Activity.
 *
 * Provides a complete, dedicated in-call user interface when Dot Island functions
 * as the Default Phone App (ROLE_DIALER). Supports showWhenLocked, turnScreenOn,
 * live multi-call swap/merge, audio routing, DTMF keypad, and ViLTE carrier video surfaces.
 */
class ActiveCallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Lockscreen and wake-up attributes
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )

        setContent {
            val activity = this
            val context = LocalContext.current
            val prefs by remember {
                com.nothing.island.ai.data.IslandPreferencesRepository.getInstance(context).livePreferences
            }.collectAsState()
            LaunchedEffect(prefs.secureScreenEnabled) {
                activity.window.applySecureScreenFlag(prefs.secureScreenEnabled)
            }
            ActiveCallContent(onDismiss = { finish() })
        }
    }
}

@Composable
fun ActiveCallContent(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val telecomState by CallController.telecomState.collectAsState()
    val recordingState by CallRecordingManager.state.collectAsState()
    val callPrefs by remember {
        com.nothing.island.ai.data.IslandPreferencesRepository.getInstance(context).callPreferencesFlow()
    }.collectAsState(initial = CallPreferences.DEFAULTS)

    var callerBitmap by remember(telecomState.callerNumber, telecomState.callerName) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    LaunchedEffect(telecomState.callerNumber, telecomState.callerName) {
        callerBitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ContactResolver.resolveCaller(
                context = context,
                phoneNumber = telecomState.callerNumber,
                fallbackName = telecomState.callerName,
            ).photoBitmap
        }
    }

    // Auto-finish if no active or holding calls exist
    LaunchedEffect(telecomState.callCount, telecomState.callState) {
        if (IslandInCallService.instance?.hasActiveCalls() != true &&
            telecomState.callState == android.telecom.Call.STATE_DISCONNECTED
        ) {
            delay(400)
            if (IslandInCallService.instance?.hasActiveCalls() != true) {
                onDismiss()
            }
        }
    }

    var elapsedSeconds by remember(telecomState.connectedAtMs) {
        mutableLongStateOf(
            if (telecomState.connectedAtMs > 0L && !telecomState.isDialing && !telecomState.isIncoming) {
                ((System.currentTimeMillis() - telecomState.connectedAtMs) / 1000L).coerceAtLeast(0L)
            } else {
                0L
            }
        )
    }
    LaunchedEffect(telecomState.connectedAtMs, telecomState.isDialing, telecomState.isIncoming) {
        while (true) {
            elapsedSeconds = if (telecomState.connectedAtMs > 0L && !telecomState.isDialing && !telecomState.isIncoming) {
                ((System.currentTimeMillis() - telecomState.connectedAtMs) / 1000L).coerceAtLeast(0L)
            } else {
                0L
            }
            delay(1000)
        }
    }

    var isNumpadOpen by remember { mutableStateOf(false) }
    var dtmfDigits by remember { mutableStateOf("") }

    val toneGenerator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_DTMF, 80) }.getOrNull()
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { toneGenerator?.release() }
        }
    }

    val inCall = IslandInCallService.instance
    val primaryCall = inCall?.primaryCall
    val hasVideoActive = primaryCall?.videoCall != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NothingPrimaryBackground)
            .statusBarsPadding()
    ) {
        // Video Calling Surfaces (Carrier ViLTE)
        if (hasVideoActive) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                primaryCall?.videoCall?.setDisplaySurface(Surface(surface))
                            }
                            override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {}
                            override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                primaryCall?.videoCall?.setDisplaySurface(null)
                                return true
                            }
                            override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {}
                        }
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Full Screen Glass UI Layout
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top Bar: Minimize to Island pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(NothingElevatedSurface)
                        .border(1.dp, NothingDivider, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Minimize to Island",
                        tint = NothingPrimaryText,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Text(
                    text = "DOT ISLAND PHONE",
                    color = NothingMutedText,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp
                )

                Spacer(modifier = Modifier.size(40.dp))
            }

            // Caller Identity & Duration
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Large Avatar
                Box(
                    modifier = Modifier
                        .size(92.dp)
                        .clip(CircleShape)
                        .background(NothingElevatedSurface)
                        .border(2.dp, NothingDivider, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    val photo = callerBitmap
                    if (photo != null && !photo.isRecycled) {
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = telecomState.callerName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Text(
                            text = telecomState.callerName.firstOrNull()?.uppercase() ?: "C",
                            color = Color.White,
                            fontSize = 36.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = telecomState.callerName.ifBlank { "Unknown Caller" },
                    color = NothingPrimaryText,
                    fontSize = 26.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (telecomState.callerNumber.isNotBlank() && telecomState.callerNumber != telecomState.callerName) {
                    Text(
                        text = telecomState.callerNumber,
                        color = NothingMutedText,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                val statusText = when {
                    telecomState.isOnHold -> "ON HOLD"
                    telecomState.isDialing -> "CALLING..."
                    telecomState.isIncoming -> "INCOMING CALL"
                    else -> String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)
                }

                Text(
                    text = statusText,
                    color = if (telecomState.isOnHold) NothingPrimaryAccent else NothingSuccess,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )

                // Secondary Call Banner (when multi-call is active)
                if (telecomState.hasSecondCall) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(NothingElevatedSurface)
                            .border(1.dp, NothingDivider, RoundedCornerShape(12.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = if (telecomState.hasIncomingWaitingCall) {
                                "CALL WAITING • ${telecomState.incomingWaitingCallerName}"
                            } else {
                                "2nd Call Active"
                            },
                            color = NothingPrimaryText,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(NothingPrimaryBackground)
                                .border(1.dp, NothingDivider, RoundedCornerShape(8.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    CallController.swapCalls()
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("SWAP", color = NothingPrimaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                        if (telecomState.canMerge) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(NothingPrimaryAccent)
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        CallController.mergeCalls()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text("MERGE", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Controls & Numpad Overlay
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // DTMF Numpad view when toggled
                AnimatedVisibility(
                    visible = isNumpadOpen,
                    enter = expandVertically(spring(dampingRatio = 0.72f, stiffness = 380f)) + fadeIn(),
                    exit = shrinkVertically(spring(dampingRatio = 0.72f, stiffness = 380f)) + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(NothingElevatedSurface)
                            .border(1.dp, NothingDivider, RoundedCornerShape(20.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dtmfDigits.ifEmpty { "ENTER DTMF TONES..." },
                                color = if (dtmfDigits.isEmpty()) NothingMutedText else Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.weight(1f)
                            )
                            if (dtmfDigits.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                    contentDescription = "Backspace",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable {
                                            dtmfDigits = dtmfDigits.dropLast(1)
                                        }
                                )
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowKeys.forEach { digit ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(NothingPrimaryBackground)
                                            .border(1.dp, NothingDivider, RoundedCornerShape(12.dp))
                                            .clickable {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                dtmfDigits += digit
                                                CallController.playDtmfTone(digit)
                                                runCatching {
                                                    toneGenerator?.startTone(dtmfToneForChar(digit), 140)
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = digit.toString(),
                                            color = Color.White,
                                            fontSize = 18.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2x3 Liquid Glass Control Grid
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Row 1: Mute, Keypad, Speaker/Audio
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FullScreenControlPill(
                            label = if (telecomState.isMuted) "UNMUTE" else "MUTE",
                            icon = if (telecomState.isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            isActive = telecomState.isMuted,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CallController.toggleMute(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        FullScreenControlPill(
                            label = "KEYPAD",
                            icon = Icons.Rounded.Dialpad,
                            isActive = isNumpadOpen,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                isNumpadOpen = !isNumpadOpen
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val audioIcon = when (telecomState.audioRouteLabel) {
                            "BLUETOOTH" -> Icons.Rounded.BluetoothAudio
                            "SPEAKER" -> Icons.AutoMirrored.Rounded.VolumeUp
                            else -> Icons.Rounded.PhoneInTalk
                        }
                        FullScreenControlPill(
                            label = telecomState.audioRouteLabel,
                            icon = audioIcon,
                            isActive = telecomState.isSpeakerOn || telecomState.audioRouteLabel == "BLUETOOTH",
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CallController.toggleSpeaker(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 2: Add Call / Swap, Hold / Merge, Video
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val addCallLabel = if (telecomState.hasSecondCall) "SWAP" else "ADD CALL"
                        val addCallIcon = if (telecomState.hasSecondCall) Icons.Rounded.SwapCalls else Icons.Rounded.PersonAdd
                        FullScreenControlPill(
                            label = addCallLabel,
                            icon = addCallIcon,
                            isActive = telecomState.hasSecondCall,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (telecomState.hasSecondCall) CallController.swapCalls()
                                else CallController.addCall(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val holdLabel = if (telecomState.canMerge && telecomState.hasSecondCall) "MERGE" else if (telecomState.isOnHold) "RESUME" else "HOLD"
                        val holdIcon = if (telecomState.canMerge && telecomState.hasSecondCall) Icons.Rounded.CallMerge else if (telecomState.isOnHold) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
                        FullScreenControlPill(
                            label = holdLabel,
                            icon = holdIcon,
                            isActive = telecomState.isOnHold,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (telecomState.canMerge && telecomState.hasSecondCall) CallController.mergeCalls()
                                else CallController.toggleHold(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        FullScreenControlPill(
                            label = "VIDEO",
                            icon = Icons.Rounded.Videocam,
                            isActive = false,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CallController.requestVideoUpgrade(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (callPrefs.callRecordingOptIn && !telecomState.isIncoming) {
                    FullScreenControlPill(
                        label = if (recordingState.isRecording) "STOP REC • ${CallRecordingManager.formatDurationMs(recordingState.elapsedSeconds * 1000L)}" else "SILENT RECORD",
                        icon = Icons.Rounded.FiberManualRecord,
                        isActive = recordingState.isRecording,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            CallController.toggleRecord(
                                context = context,
                                callerName = telecomState.callerName,
                                phoneNumber = telecomState.callerNumber,
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Action Pill: End Call (or Answer/Decline for incoming calls)
                if (telecomState.isIncoming) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(NothingPrimaryAccent)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    CallController.decline(context)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "DECLINE",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(56.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(NothingSuccess)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    CallController.answer(context)
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "ANSWER",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(NothingPrimaryAccent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                CallController.decline(context)
                                onDismiss()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CallEnd,
                                contentDescription = "End Call",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "END CALL",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FullScreenControlPill(
    label: String,
    icon: ImageVector,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (isActive) NothingPrimaryAccent else NothingElevatedSurface)
            .border(
                width = 1.dp,
                color = if (isActive) Color(0x66FFFFFF) else NothingDivider,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
