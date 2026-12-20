package com.nothing.island.ai.telephony

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.util.Log
import com.nothing.island.ai.IslandOverlayController
import com.nothing.island.ai.engine.IslandEvent
import com.nothing.island.ai.engine.IslandEventEngine
import com.nothing.island.ai.notifications.IslandNotificationListenerService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * IslandInCallService
 *
 * Native InCallService implementation for handling telephony calls directly
 * within Dot Island when granted the default dialer role (RoleManager.ROLE_DIALER).
 *
 * Tracks all active/held calls, handles audio routing, multi-call swapping/merging,
 * and carrier ViLTE video upgrades while broadcasting live state.
 */
class IslandInCallService : InCallService() {

    companion object {
        private const val TAG = "IslandInCallService"

        @Volatile
        var instance: IslandInCallService? = null
            private set
    }

    private val callMap = ConcurrentHashMap<String, Call>()
    private val ringingCallIds = ConcurrentHashMap.newKeySet<String>()
    private val handledDisconnectCallIds = ConcurrentHashMap.newKeySet<String>()
    private val callCallerNames = ConcurrentHashMap<String, String>()
    private val callPhoneNumbers = ConcurrentHashMap<String, String>()
    private var eventEngine: IslandEventEngine? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var ringtoneStartRunnable: Runnable? = null

    @Volatile
    private var activeRingtone: Ringtone? = null

    @Volatile
    private var isOurRingtonePlaying: Boolean = false

    @Volatile
    private var ringerSilencedByUser: Boolean = false
    private var activeVibrator: Vibrator? = null
    private var ringerReceiverRegistered: Boolean = false
    private var lastRingVolume: Int = -1

    private val ringerControlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                "android.media.VOLUME_CHANGED_ACTION" -> {
                    val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (streamType == AudioManager.STREAM_RING) {
                        val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                        val prevVol = intent.getIntExtra("android.media.EXTRA_VOLUME_PREV_VOLUME_STREAM_VALUE", lastRingVolume)
                        if (newVol >= 0 && prevVol >= 0 && (newVol < prevVol || newVol == 0)) {
                            Log.i(TAG, "Volume down pressed during incoming call ($prevVol -> $newVol); silencing ringer.")
                            ringerSilencedByUser = true
                            stopIncomingRingtoneAndVibration()
                        }
                        if (newVol >= 0) {
                            lastRingVolume = newVol
                        }
                    }
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val am = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    val mode = am?.ringerMode ?: AudioManager.RINGER_MODE_SILENT
                    if (mode != AudioManager.RINGER_MODE_NORMAL) {
                        Log.i(TAG, "Ringer mode changed to $mode during incoming call; stopping ringtone.")
                        if (mode == AudioManager.RINGER_MODE_SILENT) {
                            ringerSilencedByUser = true
                            stopIncomingRingtoneAndVibration()
                        } else {
                            stopActiveRingtoneOnly()
                        }
                    }
                }
            }
        }
    }

    @get:JvmName("getManagedCalls")
    val calls: List<Call> get() = callMap.values.toList()
    val primaryCall: Call? get() = callMap.values.firstOrNull { it.state == Call.STATE_ACTIVE }
        ?: callMap.values.firstOrNull { it.state == Call.STATE_HOLDING }
        ?: callMap.values.firstOrNull { it.state == Call.STATE_RINGING }
        ?: callMap.values.firstOrNull { it.state == Call.STATE_DIALING }
        ?: callMap.values.firstOrNull()
    val secondaryCall: Call? get() = callMap.values.firstOrNull { it != primaryCall }

    private val _telecomState = MutableStateFlow(InCallTelecomState.IDLE)
    val telecomState: StateFlow<InCallTelecomState> = _telecomState.asStateFlow()

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.i(TAG, "IslandInCallService created")
        try {
            val controller = IslandOverlayController.getInstance(applicationContext)
            controller.setInCallService(this)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register with IslandOverlayController on create", e)
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "IslandInCallService destroyed")
        stopIncomingRingtoneAndVibration()
        runCatching { CallRecordingManager.stopRecording(applicationContext) }
        CallController.syncRecordingState(false)
        try {
            val controller = IslandOverlayController.getInstance(applicationContext)
            controller.updateCallProximityProtection(isCallInProgress = false)
            controller.clearInCallService()
        } catch (_: Exception) {}
        callMap.clear()
        ringingCallIds.clear()
        handledDisconnectCallIds.clear()
        callCallerNames.clear()
        callPhoneNumbers.clear()
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    override fun onSilenceRinger() {
        super.onSilenceRinger()
        Log.i(TAG, "onSilenceRinger invoked by Telecom; stopping ringtone and vibration.")
        ringerSilencedByUser = true
        stopIncomingRingtoneAndVibration()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val callId = System.identityHashCode(call).toString()
        callMap[callId] = call
        handledDisconnectCallIds.remove(callId)
        Log.i(TAG, "Call added: $callId, state=${call.state}")
        updateTelecomState()

        val details = call.details
        val rawHandle = details?.handle?.schemeSpecificPart
        val resolvedCaller = ContactResolver.resolveCaller(
            context = applicationContext,
            phoneNumber = rawHandle,
            fallbackName = details?.callerDisplayName,
        )
        val normalizedNumber = resolvedCaller.normalizedPhone ?: rawHandle.orEmpty()
        val callerName = resolvedCaller.displayName
        callCallerNames[callId] = callerName
        callPhoneNumbers[callId] = normalizedNumber

        val callPhoto = resolvedCaller.photoBitmap

        val isVideoCall = details?.videoState == VideoProfile.STATE_BIDIRECTIONAL

        val isRinging = call.state == Call.STATE_RINGING
        val isDialing = call.state == Call.STATE_DIALING ||
                call.state == Call.STATE_CONNECTING ||
                call.state == Call.STATE_PULLING_CALL
        val isActive = call.state == Call.STATE_ACTIVE

        if (isRinging) {
            ringingCallIds.add(callId)
            ringerSilencedByUser = false
            val hasOtherOngoingCall = callMap.values.any {
                it != call && (
                    it.state == Call.STATE_ACTIVE ||
                        it.state == Call.STATE_HOLDING ||
                        it.state == Call.STATE_DIALING ||
                        it.state == Call.STATE_CONNECTING
                    )
            }
            if (!hasOtherOngoingCall) {
                startIncomingRingtoneAndVibrationIfNeeded()
                val event = IslandEvent.IncomingCallRinging(
                    id = "call_$callId",
                    callId = callId,
                    callerDisplayName = callerName,
                    isVideoCall = isVideoCall,
                    contactPhoto = callPhoto
                )
                eventEngine?.emit(event)
                try {
                    IslandOverlayController.getInstance(applicationContext).expandCall()
                } catch (_: Exception) {}
                Log.i(TAG, "Emitted IncomingCallRinging for $callId: $callerName")
            } else {
                updateTelecomState()
                try {
                    IslandOverlayController.getInstance(applicationContext).expandCall()
                } catch (_: Exception) {}
                Log.i(TAG, "Incoming waiting call $callId ($callerName) surfaced on active call card")
            }
        } else if (isDialing || isActive) {
            val event = IslandEvent.CallConnected(
                id = "call_connected_$callId",
                callId = callId,
                callerDisplayName = callerName,
                durationSeconds = 0L,
                isDialing = isDialing,
                connectedAtMs = details?.connectTimeMillis ?: System.currentTimeMillis(),
                contactPhoto = callPhoto
            )
            eventEngine?.emit(event)
            Log.i(TAG, "Emitted CallConnected for $callId: $callerName (isDialing=$isDialing)")

            // Auto-expand Dot Island pill on outgoing calls immediately
            if (isDialing) {
                try {
                    val controller = IslandOverlayController.getInstance(applicationContext)
                    controller.expandCall()
                    controller.startCallTicker(
                        callId = callId,
                        caller = callerName,
                        contactPhoto = callPhoto,
                        isDialing = true,
                        connectedAtMs = System.currentTimeMillis(),
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to auto-expand call pill for dialing call", e)
                }
            }
        }
        syncProximityProtection()

        // Register callback for call state transitions
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                super.onStateChanged(c, state)
                Log.d(TAG, "Call $callId state changed to $state")
                updateTelecomState()
                if (state != Call.STATE_RINGING) {
                    stopIncomingRingtoneIfNoCallsRinging()
                }
                val isStillDialing = state == Call.STATE_DIALING || state == Call.STATE_CONNECTING
                when (state) {
                    Call.STATE_RINGING -> {
                        ringingCallIds.add(callId)
                        ringerSilencedByUser = false
                        startIncomingRingtoneAndVibrationIfNeeded()
                    }
                    Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                        val connectedAt = if (isStillDialing) 0L else (c.details?.connectTimeMillis ?: System.currentTimeMillis())
                        val resolvedOnTransition = ContactResolver.resolveCaller(
                            context = applicationContext,
                            phoneNumber = c.details?.handle?.schemeSpecificPart ?: callPhoneNumbers[callId],
                            fallbackName = c.details?.callerDisplayName ?: callCallerNames[callId] ?: callerName,
                        )
                        callCallerNames[callId] = resolvedOnTransition.displayName
                        resolvedOnTransition.normalizedPhone?.let { callPhoneNumbers[callId] = it }
                        val resolvedCaller = resolvedOnTransition.displayName
                        val resolvedPhoto = resolvedOnTransition.photoBitmap ?: callPhoto
                        val event = IslandEvent.CallConnected(
                            id = "call_connected_$callId",
                            callId = callId,
                            callerDisplayName = resolvedCaller,
                            durationSeconds = 0L,
                            isDialing = isStillDialing,
                            connectedAtMs = connectedAt,
                            contactPhoto = resolvedPhoto
                        )
                        eventEngine?.emit(event)
                        if (state == Call.STATE_ACTIVE) {
                            runCatching {
                                IslandOverlayController.getInstance(applicationContext).startCallTicker(
                                    callId = callId,
                                    caller = resolvedCaller,
                                    contactPhoto = resolvedPhoto,
                                    isDialing = false,
                                    connectedAtMs = connectedAt,
                                )
                            }
                        }
                    }
                    Call.STATE_DISCONNECTED -> {
                        val resolvedAtDisconnect = ContactResolver.resolveCaller(
                            context = applicationContext,
                            phoneNumber = c.details?.handle?.schemeSpecificPart ?: callPhoneNumbers[callId],
                            fallbackName = c.details?.callerDisplayName ?: callCallerNames[callId],
                        )
                        callCallerNames[callId] = resolvedAtDisconnect.displayName
                        resolvedAtDisconnect.normalizedPhone?.let { callPhoneNumbers[callId] = it }
                        handleCallDisconnectedOrRemoved(c, callId, resolvedAtDisconnect.photoBitmap ?: callPhoto)
                    }
                }
                syncProximityProtection()
            }

            override fun onDetailsChanged(c: Call, details: Call.Details) {
                super.onDetailsChanged(c, details)
                val previousName = callCallerNames[callId]
                val handleNumber = details.handle?.schemeSpecificPart ?: callPhoneNumbers[callId]
                val resolved = ContactResolver.resolveCaller(
                    context = applicationContext,
                    phoneNumber = handleNumber,
                    fallbackName = details.callerDisplayName ?: previousName,
                )
                callCallerNames[callId] = resolved.displayName
                resolved.normalizedPhone?.let { callPhoneNumbers[callId] = it }
                updateTelecomState()

                if (resolved.displayName != previousName || (resolved.matchedSavedContact && resolved.photoBitmap != null)) {
                    val isVideo = details.videoState == VideoProfile.STATE_BIDIRECTIONAL
                    when (c.state) {
                        Call.STATE_RINGING -> {
                            eventEngine?.emit(
                                IslandEvent.IncomingCallRinging(
                                    id = "call_$callId",
                                    callId = callId,
                                    callerDisplayName = resolved.displayName,
                                    isVideoCall = isVideo,
                                    contactPhoto = resolved.photoBitmap,
                                )
                            )
                        }
                        Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                            val dialingNow = c.state == Call.STATE_DIALING || c.state == Call.STATE_CONNECTING
                            val connectedAt = if (dialingNow) 0L else (details.connectTimeMillis ?: System.currentTimeMillis())
                            val elapsed = if (dialingNow || connectedAt <= 0L) 0L else ((System.currentTimeMillis() - connectedAt) / 1000L).coerceAtLeast(0L)
                            eventEngine?.emit(
                                IslandEvent.CallConnected(
                                    id = "call_connected_$callId",
                                    callId = callId,
                                    callerDisplayName = resolved.displayName,
                                    durationSeconds = elapsed,
                                    isDialing = dialingNow,
                                    connectedAtMs = connectedAt,
                                    contactPhoto = resolved.photoBitmap,
                                )
                            )
                        }
                    }
                }
            }
        })
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val callId = System.identityHashCode(call).toString()
        val rawHandle = callPhoneNumbers[callId] ?: call.details?.handle?.schemeSpecificPart
        val resolved = ContactResolver.resolveCaller(
            context = applicationContext,
            phoneNumber = rawHandle,
            fallbackName = callCallerNames[callId] ?: call.details?.callerDisplayName,
        )
        callCallerNames[callId] = resolved.displayName
        handleCallDisconnectedOrRemoved(call, callId, resolved.photoBitmap)
    }

    private fun handleCallDisconnectedOrRemoved(
        call: Call,
        callId: String,
        contactPhoto: android.graphics.Bitmap?
    ) {
        callMap.remove(callId)
        val wasRinging = ringingCallIds.remove(callId)
        stopIncomingRingtoneIfNoCallsRinging()
        updateTelecomState()
        syncProximityProtection()

        if (!handledDisconnectCallIds.add(callId)) {
            callCallerNames.remove(callId)
            callPhoneNumbers.remove(callId)
            return
        }

        val callerName = callCallerNames.remove(callId)
            ?: call.details?.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: call.details?.handle?.schemeSpecificPart
            ?: "Call"
        val phoneNumber = callPhoneNumbers.remove(callId)
            ?: call.details?.handle?.schemeSpecificPart
        val disconnectCode = call.details?.disconnectCause?.code

        val remainingCheck = primaryCall
        if (remainingCheck == null || remainingCheck.state == Call.STATE_DISCONNECTED) {
            runCatching { CallRecordingManager.stopRecording(applicationContext) }
            CallController.syncRecordingState(false)
        }
        runCatching {
            val controller = IslandOverlayController.getInstance(applicationContext)
            IslandNotificationListenerService.clearActiveCallKeyIfMatches(callId)

            val remainingCall = primaryCall
            if (disconnectCode == DisconnectCause.MISSED || (wasRinging && disconnectCode == DisconnectCause.MISSED)) {
                val nowMs = System.currentTimeMillis()
                controller.recordMissedCallEmitted(callerName, phoneNumber, nowMs)
                controller.eventEngine.emit(
                    IslandEvent.MissedCall(
                        id = "missed_call_${callId}_$nowMs",
                        callId = callId,
                        callerDisplayName = callerName,
                        phoneNumber = phoneNumber?.takeIf { it.isNotBlank() },
                        missedAtMs = nowMs,
                        contactPhoto = contactPhoto
                    )
                )
                if (remainingCall == null) {
                    controller.stopCallTicker()
                    controller.collapseIfExpandedCall()
                    controller.evaluateGameMode()
                }
                Log.i(TAG, "Emitted MissedCall for $callId: caller=$callerName, number=$phoneNumber")
            } else if (remainingCall != null && remainingCall.state != Call.STATE_DISCONNECTED) {
                // Multi-call transition: keep remaining call ticker & state alive instead of emitting CallEnded
                val remId = System.identityHashCode(remainingCall).toString()
                val remHandle = callPhoneNumbers[remId] ?: remainingCall.details?.handle?.schemeSpecificPart
                val remResolved = ContactResolver.resolveCaller(
                    context = applicationContext,
                    phoneNumber = remHandle,
                    fallbackName = callCallerNames[remId] ?: remainingCall.details?.callerDisplayName,
                )
                val remDialing = remainingCall.state == Call.STATE_DIALING || remainingCall.state == Call.STATE_CONNECTING
                val remConnectedAt = if (remDialing) 0L else (remainingCall.details?.connectTimeMillis ?: System.currentTimeMillis())
                val remElapsed = if (remDialing || remConnectedAt <= 0L) 0L else ((System.currentTimeMillis() - remConnectedAt) / 1000L).coerceAtLeast(0L)
                controller.eventEngine.emit(
                    IslandEvent.CallConnected(
                        id = "call_connected_$remId",
                        callId = remId,
                        callerDisplayName = remResolved.displayName,
                        durationSeconds = remElapsed,
                        isDialing = remDialing,
                        connectedAtMs = remConnectedAt,
                        contactPhoto = remResolved.photoBitmap,
                    )
                )
                controller.startCallTicker(
                    callId = remId,
                    caller = remResolved.displayName,
                    contactPhoto = remResolved.photoBitmap,
                    isDialing = remDialing,
                    connectedAtMs = remConnectedAt,
                )
                Log.i(TAG, "Call $callId disconnected while remaining call $remId stays active")
            } else {
                controller.stopCallTicker()
                val event = IslandEvent.CallEnded(
                    id = "call_ended_$callId",
                    callId = callId
                )
                controller.eventEngine.emit(event)
                controller.collapseIfExpandedCall()
                controller.evaluateGameMode()
                Log.i(TAG, "Emitted CallEnded for $callId (disconnectCode=$disconnectCode)")
            }
        }
    }

    private fun syncProximityProtection() {
        val isCallInProgress = callMap.values.any {
            it.state == Call.STATE_ACTIVE ||
                it.state == Call.STATE_DIALING ||
                it.state == Call.STATE_CONNECTING
        }
        val route = callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
        val isSpeaker = route == CallAudioState.ROUTE_SPEAKER
        val isBluetooth = route == CallAudioState.ROUTE_BLUETOOTH
        try {
            IslandOverlayController.getInstance(applicationContext).updateCallProximityProtection(
                isCallInProgress = isCallInProgress,
                isSpeakerOn = isSpeaker,
                isBluetoothActive = isBluetooth
            )
        } catch (_: Exception) {}
    }

    private fun startIncomingRingtoneAndVibrationIfNeeded() {
        ringtoneStartRunnable?.let { mainHandler.removeCallbacks(it) }
        registerRingerControlReceiver()

        // Slight delay allows Telecom's own AsyncRingtonePlayer (when active on some OEMs) to register
        // an active USAGE_NOTIFICATION_RINGTONE playback configuration so we never double-ring.
        val runnable = Runnable {
            ringtoneStartRunnable = null
            if (ringerSilencedByUser) return@Runnable
            val stillRinging = callMap.values.any { it.state == Call.STATE_RINGING }
            if (!stillRinging) return@Runnable

            val audioManager = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@Runnable
            lastRingVolume = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_RING) }.getOrDefault(-1)

            val externalRingtonePlaying = !isOurRingtonePlaying && hasExternalRingtonePlayback(audioManager)
            when (DialerHeadsUpPolicy.resolveIncomingRingerAction(audioManager.ringerMode, externalRingtonePlaying)) {
                RingerAction.PLAY_RINGTONE -> {
                    startDefaultRingtone(audioManager)
                    val vibrateWhenRinging = runCatching {
                        Settings.System.getInt(contentResolver, Settings.System.VIBRATE_WHEN_RINGING, 0) == 1
                    }.getOrDefault(false)
                    if (vibrateWhenRinging) {
                        startIncomingVibration()
                    }
                }
                RingerAction.VIBRATE_ONLY -> {
                    startIncomingVibration()
                }
                RingerAction.SILENT -> {
                    Log.d(TAG, "Incoming ringtone skipped (externalPlaying=$externalRingtonePlaying, ringerMode=${audioManager.ringerMode})")
                }
            }
        }
        ringtoneStartRunnable = runnable
        mainHandler.postDelayed(runnable, 150L)
    }

    private fun hasExternalRingtonePlayback(audioManager: AudioManager): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        return runCatching {
            audioManager.activePlaybackConfigurations.any { config ->
                config.audioAttributes?.usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE
            }
        }.getOrDefault(false)
    }

    private fun startDefaultRingtone(audioManager: AudioManager) {
        if (isOurRingtonePlaying && activeRingtone?.isPlaying == true) return
        stopActiveRingtoneOnly()
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE) ?: return
            val ringtone = RingtoneManager.getRingtone(applicationContext, uri) ?: return
            ringtone.audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                ringtone.isLooping = true
            }
            activeRingtone = ringtone
            isOurRingtonePlaying = true
            ringtone.play()
            Log.i(TAG, "Playing incoming ringtone via IslandInCallService (ringerMode=${audioManager.ringerMode})")
        } catch (e: Exception) {
            isOurRingtonePlaying = false
            activeRingtone = null
            Log.w(TAG, "Failed to start incoming ringtone", e)
        }
    }

    private fun startIncomingVibration() {
        stopIncomingVibrationOnly()
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (!vibrator.hasVibrator()) return
            activeVibrator = vibrator
            val effect = VibrationEffect.createWaveform(longArrayOf(0L, 1000L, 1000L), 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(
                    effect,
                    VibrationAttributes.Builder()
                        .setUsage(VibrationAttributes.USAGE_RINGTONE)
                        .build()
                )
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(
                    effect,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .build()
                )
            }
            Log.i(TAG, "Started incoming call vibration")
        } catch (e: Exception) {
            Log.w(TAG, "Failed to start incoming vibration", e)
        }
    }

    private fun stopIncomingRingtoneIfNoCallsRinging() {
        val anyRinging = callMap.values.any { it.state == Call.STATE_RINGING }
        if (!anyRinging) {
            stopIncomingRingtoneAndVibration()
        }
    }

    private fun stopActiveRingtoneOnly() {
        try {
            activeRingtone?.stop()
        } catch (_: Exception) {}
        activeRingtone = null
        isOurRingtonePlaying = false
    }

    private fun stopIncomingVibrationOnly() {
        try {
            activeVibrator?.cancel()
        } catch (_: Exception) {}
        activeVibrator = null
    }

    private fun stopIncomingRingtoneAndVibration() {
        ringtoneStartRunnable?.let { mainHandler.removeCallbacks(it) }
        ringtoneStartRunnable = null
        stopActiveRingtoneOnly()
        stopIncomingVibrationOnly()
        unregisterRingerControlReceiver()
    }

    private fun registerRingerControlReceiver() {
        if (ringerReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                applicationContext.registerReceiver(ringerControlReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                applicationContext.registerReceiver(ringerControlReceiver, filter)
            }
            ringerReceiverRegistered = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to register ringerControlReceiver", e)
        }
    }

    private fun unregisterRingerControlReceiver() {
        if (!ringerReceiverRegistered) return
        try {
            applicationContext.unregisterReceiver(ringerControlReceiver)
        } catch (_: Exception) {}
        ringerReceiverRegistered = false
    }

    /**
     * Sets the event engine for emitting call events.
     * Called by IslandOverlayController after service binding.
     */
    fun setEventEngine(engine: IslandEventEngine) {
        this.eventEngine = engine
        Log.d(TAG, "EventEngine attached to IslandInCallService")
    }

    /**
     * Checks if there are currently any managed active calls.
     */
    fun hasActiveCalls(): Boolean = callMap.isNotEmpty()

    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        val isSpeaker = audioState.route == CallAudioState.ROUTE_SPEAKER
        val isMuted = audioState.isMuted
        Log.d(TAG, "onCallAudioStateChanged: route=${audioState.route}, isSpeaker=$isSpeaker, isMuted=$isMuted")

        CallController.syncFromInCallService(isSpeaker, isMuted)
        updateTelecomState()
        syncProximityProtection()

        val activeCall = callMap.values.firstOrNull { it.state == Call.STATE_ACTIVE }
        if (activeCall != null) {
            val callId = System.identityHashCode(activeCall).toString()
            val details = activeCall.details
            val rawHandle = callPhoneNumbers[callId] ?: details?.handle?.schemeSpecificPart
            val resolved = ContactResolver.resolveCaller(
                context = applicationContext,
                phoneNumber = rawHandle,
                fallbackName = callCallerNames[callId] ?: details?.callerDisplayName,
            )
            val connectedAt = details?.connectTimeMillis ?: System.currentTimeMillis()
            val elapsed = if (connectedAt > 0L) ((System.currentTimeMillis() - connectedAt) / 1000L).coerceAtLeast(0L) else 0L
            val event = IslandEvent.CallConnected(
                id = "call_connected_$callId",
                callId = callId,
                callerDisplayName = resolved.displayName,
                durationSeconds = elapsed,
                isDialing = false,
                connectedAtMs = connectedAt,
                contactPhoto = resolved.photoBitmap,
                isSpeakerOn = isSpeaker,
                isMuted = isMuted
            )
            eventEngine?.emit(event)
        }
    }

    fun updateTelecomState() {
        val p = primaryCall
        val details = p?.details
        val caps = details?.callCapabilities ?: 0
        val hasLocalTx = (caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_TX) != 0
        val hasRemoteRx = (caps and Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_RX) != 0
        val canVideo = hasLocalTx || hasRemoteRx

        val number = details?.handle?.schemeSpecificPart.orEmpty()
        val name = ContactResolver.resolveCaller(
            context = applicationContext,
            phoneNumber = number,
            fallbackName = details?.callerDisplayName,
        ).displayName

        val isRinging = p?.state == Call.STATE_RINGING
        val isDialing = p?.state == Call.STATE_DIALING || p?.state == Call.STATE_CONNECTING
        val connectedAt = if (!isRinging && !isDialing) (details?.connectTimeMillis ?: 0L) else 0L

        val waitingCall = callMap.values.firstOrNull { it != p && it.state == Call.STATE_RINGING }
        val waitingName = if (waitingCall != null) {
            ContactResolver.resolveCaller(
                context = applicationContext,
                phoneNumber = waitingCall.details?.handle?.schemeSpecificPart,
                fallbackName = waitingCall.details?.callerDisplayName,
            ).displayName
        } else {
            ""
        }

        val state = InCallTelecomState(
            callState = p?.state ?: Call.STATE_DISCONNECTED,
            isMuted = callAudioState?.isMuted ?: false,
            audioRoute = callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE,
            supportedRoutes = callAudioState?.supportedRouteMask ?: (CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER),
            isOnHold = p?.state == Call.STATE_HOLDING,
            canHold = (caps and Call.Details.CAPABILITY_HOLD) != 0,
            canVideoCall = canVideo,
            hasSecondCall = callMap.size >= 2,
            canMerge = (caps and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0 || callMap.size >= 2,
            callerName = name,
            callerNumber = number,
            isIncoming = isRinging,
            isDialing = isDialing,
            connectedAtMs = connectedAt,
            callCount = callMap.size,
            hasIncomingWaitingCall = waitingCall != null,
            incomingWaitingCallerName = waitingName,
        )
        _telecomState.value = state
        CallController.syncTelecomState(state)
    }

    /**
     * Answers an incoming waiting call (placing any active call on hold first).
     */
    fun answerWaitingCall(): Boolean {
        stopIncomingRingtoneAndVibration()
        val waitingCall = callMap.values.firstOrNull { it.state == Call.STATE_RINGING } ?: return false
        callMap.values.firstOrNull { it != waitingCall && it.state == Call.STATE_ACTIVE }?.hold()
        waitingCall.answer(VideoProfile.STATE_AUDIO_ONLY)
        updateTelecomState()
        Log.i(TAG, "Answered waiting call: ${System.identityHashCode(waitingCall)}")
        return true
    }

    /**
     * Declines an incoming waiting call without interrupting the primary active call.
     */
    fun declineWaitingCall(): Boolean {
        stopIncomingRingtoneAndVibration()
        val waitingCall = callMap.values.firstOrNull { it.state == Call.STATE_RINGING } ?: return false
        waitingCall.reject(false, null)
        updateTelecomState()
        Log.i(TAG, "Declined waiting call: ${System.identityHashCode(waitingCall)}")
        return true
    }

    /**
     * Toggles the audio route between Built-in Speaker, Bluetooth (if available), and Wired/Earpiece.
     */
    fun cycleAudioRoute(): Int {
        val current = callAudioState?.route ?: CallAudioState.ROUTE_EARPIECE
        val supported = callAudioState?.supportedRouteMask ?: (CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER)
        val hasBluetooth = (supported and CallAudioState.ROUTE_BLUETOOTH) != 0

        val targetRoute = when (current) {
            CallAudioState.ROUTE_SPEAKER -> {
                if (hasBluetooth) CallAudioState.ROUTE_BLUETOOTH else CallAudioState.ROUTE_WIRED_OR_EARPIECE
            }
            CallAudioState.ROUTE_BLUETOOTH -> CallAudioState.ROUTE_WIRED_OR_EARPIECE
            else -> CallAudioState.ROUTE_SPEAKER
        }
        setAudioRoute(targetRoute)
        updateTelecomState()
        Log.d(TAG, "cycleAudioRoute from $current to $targetRoute")
        return targetRoute
    }

    fun setAudioRouteExplicit(route: Int) {
        setAudioRoute(route)
        updateTelecomState()
    }

    /** Re-resolves saved contact name/photo for live calls (e.g. after updating photo in ContactDetailsSheet). */
    fun refreshActiveCallCallerInfo() {
        val call = primaryCall ?: return
        val callId = System.identityHashCode(call).toString()
        val details = call.details
        val rawHandle = callPhoneNumbers[callId] ?: details?.handle?.schemeSpecificPart
        val resolved = ContactResolver.resolveCaller(
            context = applicationContext,
            phoneNumber = rawHandle,
            fallbackName = details?.callerDisplayName ?: callCallerNames[callId],
        )
        callCallerNames[callId] = resolved.displayName
        resolved.normalizedPhone?.let { callPhoneNumbers[callId] = it }
        updateTelecomState()

        val isVideo = details?.videoState == VideoProfile.STATE_BIDIRECTIONAL
        when (call.state) {
            Call.STATE_RINGING -> {
                eventEngine?.emit(
                    IslandEvent.IncomingCallRinging(
                        id = "call_$callId",
                        callId = callId,
                        callerDisplayName = resolved.displayName,
                        isVideoCall = isVideo,
                        contactPhoto = resolved.photoBitmap,
                    )
                )
            }
            Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                val dialingNow = call.state == Call.STATE_DIALING || call.state == Call.STATE_CONNECTING
                val connectedAt = if (dialingNow) 0L else (details?.connectTimeMillis ?: System.currentTimeMillis())
                val elapsed = if (dialingNow || connectedAt <= 0L) 0L else ((System.currentTimeMillis() - connectedAt) / 1000L).coerceAtLeast(0L)
                eventEngine?.emit(
                    IslandEvent.CallConnected(
                        id = "call_connected_$callId",
                        callId = callId,
                        callerDisplayName = resolved.displayName,
                        durationSeconds = elapsed,
                        isDialing = dialingNow,
                        connectedAtMs = connectedAt,
                        contactPhoto = resolved.photoBitmap,
                    )
                )
            }
        }
    }

    fun toggleSpeaker(): Boolean {
        val nextRoute = cycleAudioRoute()
        return nextRoute == CallAudioState.ROUTE_SPEAKER
    }

    /**
     * Toggles microphone mute state using native InCallService API.
     */
    fun toggleMute(): Boolean {
        val currentMuted = callAudioState?.isMuted ?: false
        val targetMuted = !currentMuted
        setMuted(targetMuted)
        updateTelecomState()
        Log.d(TAG, "toggleMute: setMuted($targetMuted)")
        return targetMuted
    }

    /**
     * Toggles Hold / Unhold on the primary active call.
     */
    fun toggleHold(): Boolean {
        val call = primaryCall ?: return false
        val currentlyOnHold = call.state == Call.STATE_HOLDING
        if (currentlyOnHold) {
            call.unhold()
            Log.i(TAG, "Unhold call ${call.details?.handle}")
        } else if (call.state == Call.STATE_ACTIVE) {
            call.hold()
            Log.i(TAG, "Hold call ${call.details?.handle}")
        }
        updateTelecomState()
        return !currentlyOnHold
    }

    /**
     * Plays a DTMF tone on the active call.
     */
    fun playDtmfTone(digit: Char) {
        if (digit in "0123456789*#") {
            primaryCall?.playDtmfTone(digit)
        }
    }

    /**
     * Stops playing the active DTMF tone.
     */
    fun stopDtmfTone() {
        primaryCall?.stopDtmfTone()
    }

    /**
     * Swaps between active and held calls.
     */
    fun swapCalls(): Boolean {
        val active = callMap.values.firstOrNull { it.state == Call.STATE_ACTIVE }
        val held = callMap.values.firstOrNull { it.state == Call.STATE_HOLDING }
        return if (active != null && held != null) {
            active.hold()
            held.unhold()
            updateTelecomState()
            Log.i(TAG, "Swapped active and held calls")
            true
        } else if (held != null) {
            held.unhold()
            updateTelecomState()
            Log.i(TAG, "Resumed held call")
            true
        } else {
            false
        }
    }

    /**
     * Conferences/merges primary and secondary calls into a conference.
     */
    fun mergeCalls(): Boolean {
        val p = primaryCall
        val s = secondaryCall
        return if (p != null && s != null) {
            p.conference(s)
            updateTelecomState()
            Log.i(TAG, "Conferenced primary and secondary calls")
            true
        } else {
            false
        }
    }

    /**
     * Checks if carrier ViLTE video calling is supported on the given call.
     */
    fun canVideoCall(call: Call? = primaryCall): Boolean {
        val caps = call?.details?.callCapabilities ?: return false
        return (caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_TX) != 0 &&
                (caps and Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_RX) != 0 ||
                (caps and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL) != 0
    }

    /**
     * Requests carrier ViLTE video upgrade for the primary call.
     */
    fun requestVideoUpgrade(context: Context): Boolean {
        val call = primaryCall ?: return false
        if (!canVideoCall(call)) {
            android.widget.Toast.makeText(context, "Video unavailable on current network/call", android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        val videoCall = call.videoCall
        return if (videoCall != null) {
            videoCall.sendSessionModifyRequest(VideoProfile(VideoProfile.STATE_BIDIRECTIONAL))
            android.widget.Toast.makeText(context, "Requesting video call upgrade...", android.widget.Toast.LENGTH_SHORT).show()
            true
        } else {
            android.widget.Toast.makeText(context, "Video unavailable on current network/call", android.widget.Toast.LENGTH_SHORT).show()
            false
        }
    }

    /**
     * Answers the active ringing call using audio-only video profile.
     */
    fun answerActiveCall(): Boolean {
        stopIncomingRingtoneAndVibration()
        val ringingCall = callMap.values.firstOrNull { it.state == Call.STATE_RINGING }
            ?: callMap.values.firstOrNull()
        return if (ringingCall != null) {
            ringingCall.answer(VideoProfile.STATE_AUDIO_ONLY)
            Log.i(TAG, "Answered active call via InCallService: ${System.identityHashCode(ringingCall)}")
            true
        } else {
            Log.w(TAG, "No ringing call to answer")
            false
        }
    }

    /**
     * Declines the active call (rejecting incoming ringing call without answering, or disconnecting active call).
     */
    fun declineActiveCall(): Boolean {
        stopIncomingRingtoneAndVibration()
        val ringingCall = callMap.values.firstOrNull { it.state == Call.STATE_RINGING }
        return if (ringingCall != null) {
            ringingCall.reject(false, null)
            Log.i(TAG, "Rejected active ringing call via InCallService: ${System.identityHashCode(ringingCall)}")
            true
        } else {
            val activeCall = callMap.values.firstOrNull()
            if (activeCall != null) {
                activeCall.disconnect()
                Log.i(TAG, "Disconnected active call via InCallService: ${System.identityHashCode(activeCall)}")
                true
            } else {
                Log.w(TAG, "No active call to decline")
                false
            }
        }
    }

    /**
     * Ends the active call directly via call.disconnect().
     */
    fun endActiveCall(): Boolean {
        stopIncomingRingtoneAndVibration()
        val call = callMap.values.firstOrNull()
        return if (call != null) {
            call.disconnect()
            Log.i(TAG, "Disconnected active call via InCallService: ${System.identityHashCode(call)}")
            true
        } else {
            false
        }
    }

    /**
     * Answers the specified call by ID.
     */
    fun answerCall(callId: String): Boolean {
        stopIncomingRingtoneAndVibration()
        val call = callMap[callId]
        return if (call != null) {
            call.answer(VideoProfile.STATE_AUDIO_ONLY)
            Log.i(TAG, "Answered call: $callId")
            true
        } else {
            false
        }
    }

    /**
     * Declines/disconnects the specified call by ID.
     */
    fun declineCall(callId: String): Boolean {
        stopIncomingRingtoneAndVibration()
        val call = callMap[callId]
        return if (call != null) {
            call.disconnect()
            Log.i(TAG, "Disconnected call: $callId")
            true
        } else {
            false
        }
    }
}