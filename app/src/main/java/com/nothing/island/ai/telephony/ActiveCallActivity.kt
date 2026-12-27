package com.nothing.island.ai.telephony

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.telecom.VideoProfile
import android.view.Surface
import android.view.TextureView
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import com.nothing.island.ai.ui.theme.NothingPrimaryAccent
import com.nothing.island.ai.ui.theme.NothingPrimaryBackground
import com.nothing.island.ai.ui.theme.NothingPrimaryText
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.delay

/** High night-OLED contrast muted text (>= 0.725 normalized brightness on #000000 / #111111 / #181818). */
private val CallNightMutedText = Color(0xFFC2C2C2)

internal fun shouldBindVideoPreviewSurface(hasCameraPermission: Boolean, videoState: Int): Boolean =
    hasCameraPermission && (videoState and VideoProfile.STATE_TX_ENABLED) != 0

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

        // Lockscreen and wake-up attributes (minSdk is 29 >= API 27)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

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

    val hasActiveCalls by IslandInCallService.hasActiveCallsFlow.collectAsState()

    // Auto-finish if no active or holding calls exist
    LaunchedEffect(hasActiveCalls, telecomState.callState) {
        if (!hasActiveCalls && telecomState.callState == android.telecom.Call.STATE_DISCONNECTED) {
            delay(400)
            if (!IslandInCallService.hasActiveCallsFlow.value) {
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
    val activeVideoCall = primaryCall?.videoCall
    val hasVideoActive = activeVideoCall != null && telecomState.isVideoCall
    val hasCameraPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA,
    ) == PackageManager.PERMISSION_GRANTED
    var cameraGranted by remember(hasCameraPermission) { mutableStateOf(hasCameraPermission) }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted
        if (granted) {
            CallController.toggleVideoCall(context)
        } else {
            android.widget.Toast.makeText(
                context,
                "Camera permission required for video calls",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
    }
    val showLocalPreview = hasVideoActive && shouldBindVideoPreviewSurface(cameraGranted, telecomState.videoState)

    LaunchedEffect(hasVideoActive, cameraGranted, activeVideoCall) {
        if (!hasVideoActive && activeVideoCall != null) {
            // Ensure video -> voice downgrade releases display & preview surfaces cleanly
            runCatching {
                activeVideoCall.setDisplaySurface(null)
                activeVideoCall.setPreviewSurface(null)
            }
        } else if (hasVideoActive && !cameraGranted) {
            runCatching { activeVideoCall?.setPreviewSurface(null) }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NothingPrimaryBackground)
            .statusBarsPadding()
    ) {
        // Video Calling Surfaces (Carrier ViLTE) keyed on videoState so mid-call upgrades attach immediately
        if (hasVideoActive) {
            ViLteVideoTextureView(
                videoCall = activeVideoCall,
                videoState = telecomState.videoState,
                bindSurface = { surface -> activeVideoCall?.setDisplaySurface(surface) },
                modifier = Modifier.fillMaxSize(),
            )
            if (showLocalPreview) {
                ViLteVideoTextureView(
                    videoCall = activeVideoCall,
                    videoState = telecomState.videoState,
                    bindSurface = { surface -> activeVideoCall?.setPreviewSurface(surface) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 64.dp, end = 16.dp)
                        .size(width = 96.dp, height = 136.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .border(1.dp, NothingDivider, RoundedCornerShape(14.dp)),
                )
            }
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
                        .size(48.dp)
                        .minimumInteractiveComponentSize()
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
                    color = CallNightMutedText,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 1.sp
                )

                Spacer(modifier = Modifier.size(48.dp))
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
                        color = CallNightMutedText,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.SansSerif
                    )
                }

                val statusText = when {
                    telecomState.isOnHold -> "ON HOLD"
                    telecomState.isDialing -> "CALLING..."
                    telecomState.isIncoming -> if (telecomState.isVideoCall) "INCOMING VIDEO" else "INCOMING CALL"
                    telecomState.hasVideoUpgradeRequest -> "VIDEO REQUEST • ${String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)}"
                    telecomState.isVideoCall -> "VIDEO • ${String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)}"
                    else -> String.format("%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)
                }

                Text(
                    text = statusText,
                    color = when {
                        telecomState.isOnHold -> NothingPrimaryAccent
                        telecomState.hasVideoUpgradeRequest -> Color(0xFFFFC107)
                        else -> NothingSuccess
                    },
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp
                )

                // Mid-call Video Upgrade Request Banner
                if (telecomState.hasVideoUpgradeRequest) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NothingElevatedSurface)
                            .border(1.dp, NothingSuccess, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "INCOMING VIDEO REQUEST",
                            color = NothingPrimaryText,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        SmallBannerActionChip(
                            text = "DECLINE",
                            textColor = Color.White,
                            backgroundColor = NothingPrimaryAccent,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CallController.respondToVideoUpgradeRequest(false)
                            },
                        )
                        SmallBannerActionChip(
                            text = "ACCEPT",
                            textColor = Color.Black,
                            backgroundColor = NothingSuccess,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                CallController.respondToVideoUpgradeRequest(true)
                            },
                        )
                    }
                }

                // Secondary Call Banner (when multi-call / conference swap or merge is available)
                if (telecomState.hasSecondCall || telecomState.canSwap || telecomState.canMerge) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(NothingElevatedSurface)
                            .border(1.dp, NothingDivider, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = when {
                                telecomState.hasIncomingWaitingCall -> "CALL WAITING • ${telecomState.incomingWaitingCallerName}"
                                telecomState.isConference -> telecomState.callerName.ifBlank { "Conference Call" }
                                else -> "2nd Call Active"
                            },
                            color = NothingPrimaryText,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (telecomState.canSwap || telecomState.hasSecondCall) {
                            SmallBannerActionChip(
                                text = "SWAP",
                                textColor = NothingPrimaryText,
                                backgroundColor = NothingPrimaryBackground,
                                borderColor = NothingDivider,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    CallController.swapCalls()
                                },
                            )
                        }
                        if (telecomState.canMerge) {
                            SmallBannerActionChip(
                                text = "MERGE",
                                textColor = Color.White,
                                backgroundColor = NothingPrimaryAccent,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    CallController.mergeCalls()
                                },
                            )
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
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.Black)
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dtmfDigits.ifEmpty { "ENTER DTMF TONES..." },
                                color = if (dtmfDigits.isEmpty()) CallNightMutedText else Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.SansSerif,
                                modifier = Modifier.weight(1f)
                            )
                            if (dtmfDigits.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(CircleShape)
                                        .clickable {
                                            dtmfDigits = dtmfDigits.dropLast(1)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = "Backspace",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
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
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowKeys.forEach { digit ->
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .minimumInteractiveComponentSize()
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
                        val showSwapControl = telecomState.hasSecondCall || telecomState.canSwap
                        val addCallLabel = if (showSwapControl) "SWAP" else "ADD CALL"
                        val addCallIcon = if (showSwapControl) Icons.Rounded.SwapCalls else Icons.Rounded.PersonAdd
                        FullScreenControlPill(
                            label = addCallLabel,
                            icon = addCallIcon,
                            isActive = showSwapControl,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (showSwapControl) CallController.swapCalls()
                                else CallController.addCall(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        val showMergeControl = telecomState.canMerge && (telecomState.hasSecondCall || telecomState.isConference)
                        val holdLabel = if (showMergeControl) "MERGE" else if (telecomState.isOnHold) "RESUME" else "HOLD"
                        val holdIcon = if (showMergeControl) Icons.Rounded.CallMerge else if (telecomState.isOnHold) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
                        FullScreenControlPill(
                            label = holdLabel,
                            icon = holdIcon,
                            isActive = telecomState.isOnHold,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (showMergeControl) CallController.mergeCalls()
                                else CallController.toggleHold(context)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        FullScreenControlPill(
                            label = if (telecomState.isVideoCall) "VOICE" else "VIDEO",
                            icon = Icons.Rounded.Videocam,
                            isActive = telecomState.isVideoCall || telecomState.hasVideoUpgradeRequest,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                if (!telecomState.isVideoCall && !cameraGranted) {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                } else {
                                    CallController.toggleVideoCall(context)
                                }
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
                    if (!recordingState.lastError.isNullOrBlank()) {
                        Text(
                            text = recordingState.lastError.orEmpty(),
                            color = Color(0xFFFF8A80),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.SansSerif,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp),
                        )
                    }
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
                                fontFamily = FontFamily.SansSerif,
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
                                color = Color.Black,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.SansSerif,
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
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = "END CALL",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.SansSerif,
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
private fun ViLteVideoTextureView(
    videoCall: android.telecom.InCallService.VideoCall?,
    videoState: Int,
    bindSurface: (Surface?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var retainedSurface by remember(videoCall, videoState) { mutableStateOf<Surface?>(null) }
    DisposableEffect(videoCall, videoState) {
        onDispose {
            runCatching { bindSurface(null) }
            retainedSurface?.release()
            retainedSurface = null
        }
    }
    androidx.compose.runtime.key(videoState, videoCall) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
                            retainedSurface?.release()
                            val created = Surface(surfaceTexture)
                            retainedSurface = created
                            runCatching { bindSurface(created) }
                        }

                        override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {}

                        override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
                            runCatching { bindSurface(null) }
                            retainedSurface?.release()
                            retainedSurface = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) {}
                    }
                }
            },
            modifier = modifier,
        )
    }
}

@Composable
private fun SmallBannerActionChip(
    text: String,
    textColor: Color,
    backgroundColor: Color,
    borderColor: Color? = null,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(backgroundColor)
                .then(
                    if (borderColor != null) Modifier.border(1.dp, borderColor, RoundedCornerShape(8.dp))
                    else Modifier,
                )
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                color = textColor,
                fontSize = 12.sp,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Bold,
            )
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
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isActive) NothingPrimaryAccent else NothingElevatedSurface)
            .border(
                width = 1.dp,
                color = if (isActive) Color(0x66FFFFFF) else NothingDivider,
                shape = RoundedCornerShape(16.dp)
            )
            .semantics {
                role = Role.Switch
                stateDescription = if (isActive) "On" else "Off"
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
