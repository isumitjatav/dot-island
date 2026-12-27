package com.nothing.island.ai.telephony

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * R9 call controls. Prefers TelecomManager (the reliable, documented API) and
 * falls back to the dialer notification's own actions when the optional
 * ANSWER_PHONE_CALLS permission has not been granted.
 */
object CallController {
    private const val TAG = "CallController"

    private val _isSpeakerOn = MutableStateFlow(false)
    val isSpeakerOn: StateFlow<Boolean> = _isSpeakerOn.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isOnHold = MutableStateFlow(false)
    val isOnHold: StateFlow<Boolean> = _isOnHold.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _telecomState = MutableStateFlow(InCallTelecomState.IDLE)
    val telecomState: StateFlow<InCallTelecomState> = _telecomState.asStateFlow()

    @Volatile
    private var audioDeviceListenerRegistered = false

    fun ensureAudioDeviceListener(context: Context) {
        if (audioDeviceListenerRegistered || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val appContext = context.applicationContext ?: context
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            am.addOnCommunicationDeviceChangedListener(appContext.mainExecutor) { device ->
                val speakerActive = device?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                _isSpeakerOn.value = speakerActive
                Log.d(TAG, "Communication device changed: type=${device?.type}, speakerActive=$speakerActive")
            }
            audioDeviceListenerRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to register OnCommunicationDeviceChangedListener", e)
        }
    }

    fun syncFromNotification(
        context: Context,
        speakerStateHint: Boolean?,
        muteStateHint: Boolean?,
        holdStateHint: Boolean?,
        recordingStateHint: Boolean?,
    ) {
        ensureAudioDeviceListener(context)
        if (speakerStateHint != null) {
            _isSpeakerOn.value = speakerStateHint
        } else {
            isSpeakerOn(context)
        }
        if (muteStateHint != null) {
            _isMuted.value = muteStateHint
        }
        if (holdStateHint != null) {
            _isOnHold.value = holdStateHint
        }
        if (recordingStateHint != null) {
            _isRecording.value = recordingStateHint
        }
    }

    fun syncFromInCallService(speaker: Boolean, muted: Boolean) {
        _isSpeakerOn.value = speaker
        _isMuted.value = muted
    }

    fun syncTelecomState(state: InCallTelecomState) {
        _telecomState.value = state
        _isMuted.value = state.isMuted
        _isSpeakerOn.value = state.isSpeakerOn
        _isOnHold.value = state.isOnHold
    }

    fun resetCallStates() {
        _isSpeakerOn.value = false
        _isMuted.value = false
        _isOnHold.value = false
        _isRecording.value = false
        _telecomState.value = InCallTelecomState.IDLE
    }

    fun syncRecordingState(recording: Boolean) {
        _isRecording.value = recording
    }

    fun canControlCalls(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ANSWER_PHONE_CALLS,
        ) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun answer(context: Context): Boolean {
        // 1. Prefer native InCallService when holding ROLE_DIALER
        IslandInCallService.instance?.let { inCall ->
            if (inCall.hasActiveCalls()) {
                if (inCall.answerActiveCall()) {
                    Log.d(TAG, "Answered through IslandInCallService")
                    return true
                }
            }
        }
        if (CallActionRegistry.answer(context)) {
            Log.d(TAG, "Answered through CallActionRegistry PendingIntent")
            return true
        }
        if (canControlCalls(context)) {
            val telecom = context.getSystemService(TelecomManager::class.java)
            try {
                telecom?.acceptRingingCall()
                Log.d(TAG, "Answered through TelecomManager fallback")
                return true
            } catch (se: SecurityException) {
                Log.w(TAG, "ANSWER_PHONE_CALLS rejected during answer", se)
            } catch (e: Exception) {
                Log.w(TAG, "TelecomManager answer failed", e)
            }
        }
        return false
    }

    @SuppressLint("MissingPermission")
    fun decline(context: Context): Boolean {
        val appCtx = context.applicationContext ?: context
        // 1. Prefer native InCallService when holding ROLE_DIALER
        IslandInCallService.instance?.let { inCall ->
            if (inCall.hasActiveCalls()) {
                if (inCall.declineActiveCall()) {
                    Log.d(TAG, "Declined through IslandInCallService")
                    return true
                }
            }
        }
        if (CallActionRegistry.decline(appCtx) || CallActionRegistry.hangUp(appCtx)) {
            Log.d(TAG, "Declined/hung up through CallActionRegistry PendingIntent")
            return true
        }
        if (canControlCalls(appCtx)) {
            val telecom = appCtx.getSystemService(TelecomManager::class.java)
            try {
                telecom?.endCall()
                Log.d(TAG, "Declined through TelecomManager fallback")
                return true
            } catch (se: SecurityException) {
                Log.w(TAG, "ANSWER_PHONE_CALLS rejected during decline", se)
            } catch (e: Exception) {
                Log.w(TAG, "TelecomManager decline failed", e)
            }
        }
        return false
    }

    fun isSpeakerOn(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        @Suppress("DEPRECATION")
        val legacySpeaker = am.isSpeakerphoneOn
        val active = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.communicationDevice?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || legacySpeaker
        } else {
            legacySpeaker
        }
        _isSpeakerOn.value = active
        return active
    }

    internal fun computeNextSpeakerState(currentlyOn: Boolean): Boolean = !currentlyOn

    internal fun setSpeakerStateForTesting(on: Boolean) {
        _isSpeakerOn.value = on
    }

    fun toggleSpeaker(context: Context): Boolean {
        // 1. Prefer native InCallService when holding ROLE_DIALER
        IslandInCallService.instance?.let { inCall ->
            if (inCall.hasActiveCalls()) {
                val next = inCall.toggleSpeaker()
                _isSpeakerOn.value = next
                return next
            }
        }

        ensureAudioDeviceListener(context)
        val currentlyOn = isSpeakerOn(context)
        val turningOn = computeNextSpeakerState(currentlyOn)

        // 2. Prefer Dialer Notification.Action PendingIntent
        if (CallActionRegistry.toggleSpeaker(context)) {
            _isSpeakerOn.value = turningOn
            Log.d(TAG, "Speaker toggled via Dialer PendingIntent -> optimistic $turningOn")
            return turningOn
        }

        // 3. Fallback to AudioManager when no Dialer Speaker PendingIntent is exposed (e.g. VoIP apps).
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return currentlyOn
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (turningOn) {
                    val speaker = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    val commSuccess = speaker != null && am.setCommunicationDevice(speaker)
                    Log.d(TAG, "setCommunicationDevice(speaker) result: $commSuccess (mode=${am.mode})")
                    if (!commSuccess) {
                        if (am.mode == AudioManager.MODE_NORMAL) {
                            am.mode = AudioManager.MODE_IN_COMMUNICATION
                        }
                        @Suppress("DEPRECATION")
                        am.isSpeakerphoneOn = true
                    }
                } else {
                    am.clearCommunicationDevice()
                    @Suppress("DEPRECATION")
                    am.isSpeakerphoneOn = false
                }
            } else {
                if (am.mode == AudioManager.MODE_NORMAL) {
                    @Suppress("DEPRECATION")
                    am.mode = AudioManager.MODE_IN_COMMUNICATION
                }
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = turningOn
            }
            _isSpeakerOn.value = turningOn
            Log.d(TAG, "Speaker toggled via AudioManager fallback: now $turningOn (mode=${am.mode})")
            return turningOn
        } catch (e: Exception) {
            Log.w(TAG, "Failed to toggle speaker", e)
            _isSpeakerOn.value = currentlyOn
            return currentlyOn
        }
    }

    fun toggleMute(context: Context): Boolean {
        // 1. Prefer native InCallService when holding ROLE_DIALER
        IslandInCallService.instance?.let { inCall ->
            if (inCall.hasActiveCalls()) {
                val next = inCall.toggleMute()
                _isMuted.value = next
                return next
            }
        }

        val nextMuted = !_isMuted.value
        if (CallActionRegistry.toggleMute(context)) {
            _isMuted.value = nextMuted
            Log.d(TAG, "Mute toggled via Dialer PendingIntent -> optimistic $nextMuted")
            return nextMuted
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            try {
                am.isMicrophoneMute = nextMuted
                _isMuted.value = nextMuted
                Log.d(TAG, "Mute toggled via AudioManager fallback -> $nextMuted")
                return nextMuted
            } catch (e: Exception) {
                Log.w(TAG, "AudioManager.isMicrophoneMute fallback failed", e)
            }
        }
        return _isMuted.value
    }

    fun toggleHold(context: Context): Boolean {
        // 1. Prefer native InCallService when holding ROLE_DIALER
        IslandInCallService.instance?.let { inCall ->
            if (inCall.hasActiveCalls()) {
                val next = inCall.toggleHold()
                _isOnHold.value = next
                return next
            }
        }

        val nextHold = !_isOnHold.value
        if (CallActionRegistry.toggleHold(context)) {
            _isOnHold.value = nextHold
            Log.d(TAG, "Hold toggled via Dialer PendingIntent -> optimistic $nextHold")
            return nextHold
        }
        Log.w(TAG, "No Dialer Hold PendingIntent available; opening active call screen")
        openInCallScreen(context)
        return _isOnHold.value
    }

    fun playDtmfTone(digit: Char) {
        IslandInCallService.instance?.playDtmfTone(digit)
    }

    fun stopDtmfTone() {
        IslandInCallService.instance?.stopDtmfTone()
    }

    fun swapCalls(): Boolean {
        return IslandInCallService.instance?.swapCalls() == true
    }

    fun mergeCalls(): Boolean {
        return IslandInCallService.instance?.mergeCalls() == true
    }

    fun requestVideoUpgrade(context: Context): Boolean {
        return IslandInCallService.instance?.requestVideoUpgrade(context) == true
    }

    fun downgradeToVoiceCall(context: Context): Boolean {
        return IslandInCallService.instance?.downgradeToVoiceCall(context) == true
    }

    fun toggleVideoCall(context: Context): Boolean {
        return IslandInCallService.instance?.toggleVideoCall(context) == true
    }

    fun respondToVideoUpgradeRequest(accept: Boolean): Boolean {
        return IslandInCallService.instance?.respondToVideoUpgradeRequest(accept) == true
    }

    fun addCall(context: Context) {
        // Hold active call first (when not already holding) so user can place the second call cleanly
        IslandInCallService.instance?.primaryCall?.let {
            if (it.state == android.telecom.Call.STATE_ACTIVE) {
                it.hold()
            }
        }
        val mainIntent = Intent(context, com.nothing.island.ai.MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(com.nothing.island.ai.MainActivity.EXTRA_DESTINATION, com.nothing.island.ai.navigation.IslandDestination.Dialer.route)
            putExtra(com.nothing.island.ai.MainActivity.EXTRA_DIALER_TAB, 2)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val launchedMain = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val options = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    )
                    .toBundle()
                context.startActivity(mainIntent, options)
            } else {
                context.startActivity(mainIntent)
            }
        }.isSuccess
        if (!launchedMain) {
            runCatching {
                val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(dialIntent)
            }
        }
    }

    fun setAudioRoute(context: Context, route: Int) {
        val inCall = IslandInCallService.instance
        if (inCall != null && inCall.hasActiveCalls()) {
            inCall.setAudioRouteExplicit(route)
            _isSpeakerOn.value = (route == android.telecom.CallAudioState.ROUTE_SPEAKER)
            return
        }
        val wantSpeaker = route == android.telecom.CallAudioState.ROUTE_SPEAKER
        if (wantSpeaker != isSpeakerOn(context)) {
            toggleSpeaker(context)
        }
    }

    fun toggleRecord(
        context: Context,
        callerName: String? = null,
        phoneNumber: String? = null,
    ): Boolean {
        if (CallRecordingManager.state.value.isRecording) {
            CallRecordingManager.stopRecording(context)
            _isRecording.value = false
            return false
        }
        val state = _telecomState.value
        val started = CallRecordingManager.startRecording(
            context = context,
            callerName = callerName ?: state.callerName.takeIf { it.isNotBlank() },
            phoneNumber = phoneNumber ?: state.callerNumber.takeIf { it.isNotBlank() },
        )
        _isRecording.value = started
        if (!started) {
            Log.d(TAG, "Silent call recording did not start: ${CallRecordingManager.state.value.lastError}")
        }
        return started
    }

    @SuppressLint("MissingPermission")
    fun openInCallScreen(context: Context): Boolean {
        if (CallActionRegistry.openCallScreen(context)) {
            return true
        }
        return try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            telecom?.showInCallScreen(false)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to show in-call screen", e)
            false
        }
    }
}
