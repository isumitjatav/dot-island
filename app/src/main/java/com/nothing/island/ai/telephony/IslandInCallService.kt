package com.nothing.island.ai.telephony

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
import androidx.core.content.ContextCompat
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

    internal enum class MergeAction {
        MERGE_CONFERENCE,
        CONFERENCE_CALLS,
        NONE,
    }

    companion object {
        private const val TAG = "IslandInCallService"

        @Volatile
        var instance: IslandInCallService? = null
            private set

        private val _hasActiveCallsFlow = MutableStateFlow(false)
        val hasActiveCallsFlow: StateFlow<Boolean> = _hasActiveCallsFlow.asStateFlow()

        internal fun hasAnyNonDisconnectedCall(callStates: Collection<Int>): Boolean =
            callStates.any { it != Call.STATE_DISCONNECTED }

        internal fun decideMergeAction(
            isConferenceParent: Boolean,
            hasMergeCapability: Boolean,
            hasSeparateSecondCall: Boolean,
            hasConferenceablePeer: Boolean,
        ): MergeAction = when {
            isConferenceParent && hasMergeCapability -> MergeAction.MERGE_CONFERENCE
            hasSeparateSecondCall || hasConferenceablePeer -> MergeAction.CONFERENCE_CALLS
            else -> MergeAction.NONE
        }

        internal fun resolveSessionModifyResponseVideoState(
            status: Int,
            currentVideoState: Int,
            requestedVideoState: Int?,
            responseVideoState: Int?,
        ): Int = if (status == VideoProvider.SESSION_MODIFY_REQUEST_SUCCESS) {
            responseVideoState ?: requestedVideoState ?: currentVideoState
        } else {
            currentVideoState
        }

        private object VideoProvider {
            const val SESSION_MODIFY_REQUEST_SUCCESS = 1
        }
    }

    private val callMap = ConcurrentHashMap<String, Call>()
    private val ringingCallIds = ConcurrentHashMap.newKeySet<String>()
    private val handledDisconnectCallIds = ConcurrentHashMap.newKeySet<String>()
    private val callCallerNames = ConcurrentHashMap<String, String>()
    private val callPhoneNumbers = ConcurrentHashMap<String, String>()
    private val lastVideoStateByCallId = ConcurrentHashMap<String, Int>()
    private val pendingVideoRequests = ConcurrentHashMap<String, Int>()
    private val videoSessionEventsByCallId = ConcurrentHashMap<String, Int>()
    private val peerVideoDimensionsByCallId = ConcurrentHashMap<String, Pair<Int, Int>>()
    private val cameraCapabilitiesByCallId = ConcurrentHashMap<String, VideoProfile.CameraCapabilities?>()
    private val registeredVideoCallbacks = ConcurrentHashMap<String, Pair<InCallService.VideoCall, InCallService.VideoCall.Callback>>()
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
                        val am = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        val maxVol = am?.getStreamMaxVolume(AudioManager.STREAM_RING)?.coerceAtLeast(1) ?: 15
                        val newVol = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1)
                        val prevVol = intent.getIntExtra("android.media.EXTRA_VOLUME_PREV_VOLUME_STREAM_VALUE", lastRingVolume)
                        if (newVol !in 0..maxVol) return
                        // Cross-check against live AudioManager stream volume to ignore spoofed volume extras.
                        val liveVol = runCatching { am?.getStreamVolume(AudioManager.STREAM_RING) }.getOrNull()
                        if (liveVol != null && liveVol != newVol) return
                        if (prevVol >= 0 && (newVol < prevVol || newVol == 0)) {
                            Log.d(TAG, "Volume down pressed during incoming call ($prevVol -> $newVol); silencing ringer.")
                            ringerSilencedByUser = true
                            stopIncomingRingtoneAndVibration()
                        }
                        lastRingVolume = newVol
                    }
                }
                AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                    val am = applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    val mode = am?.ringerMode ?: AudioManager.RINGER_MODE_SILENT
                    if (mode != AudioManager.RINGER_MODE_NORMAL) {
                        Log.d(TAG, "Ringer mode changed to $mode during incoming call; stopping ringtone.")
                        if (mode == AudioManager.RINGER_MODE_SILENT) {
                            ringerSilencedByUser = true
                            stopIncomingRingtoneAndVibration()
                        } else {
                            stopActiveRingtoneOnly()
                        }
                    }
                }
                else -> return
            }
        }
    }

    private fun topLevelCalls(): List<Call> {
        val managed = callMap.values.toList()
        return managed.filter { call ->
            val parent = runCatching { call.parent }.getOrNull()
            parent == null || parent !in managed
        }
    }

    @get:JvmName("getManagedCalls")
    val calls: List<Call> get() = callMap.values.toList()
    val primaryCall: Call?
        get() {
            val candidates = topLevelCalls().ifEmpty { callMap.values.toList() }
            return candidates.firstOrNull { it.state == Call.STATE_ACTIVE }
                ?: candidates.firstOrNull { it.state == Call.STATE_RINGING }
                ?: candidates.firstOrNull { it.state == Call.STATE_DIALING }
                ?: candidates.firstOrNull { it.state == Call.STATE_CONNECTING }
                ?: candidates.firstOrNull { it.state == Call.STATE_PULLING_CALL }
                ?: candidates.firstOrNull { it.state == Call.STATE_HOLDING }
                ?: candidates.firstOrNull()
        }
    val secondaryCall: Call?
        get() {
            val p = primaryCall ?: return null
            val candidates = topLevelCalls().ifEmpty { callMap.values.toList() }
            return candidates.firstOrNull { it != p && it.state != Call.STATE_DISCONNECTED }
                ?: candidates.firstOrNull { it != p }
        }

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
        runCatching { CallRecordingManager.release(applicationContext) }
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
        lastVideoStateByCallId.clear()
        pendingVideoRequests.clear()
        videoSessionEventsByCallId.clear()
        peerVideoDimensionsByCallId.clear()
        cameraCapabilitiesByCallId.clear()
        registeredVideoCallbacks.values.forEach { (videoCall, cb) ->
            runCatching { videoCall.unregisterCallback(cb) }
        }
        registeredVideoCallbacks.clear()
        _hasActiveCallsFlow.value = false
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
        val isConference = (details?.callProperties ?: 0) and Call.Details.PROPERTY_CONFERENCE != 0
        val defaultName = if (isConference) "Conference Call" else details?.callerDisplayName
        val resolvedCaller = ContactResolver.resolveCaller(
            context = applicationContext,
            phoneNumber = if (isConference) null else rawHandle,
            fallbackName = defaultName,
        )
        val normalizedNumber = resolvedCaller.normalizedPhone ?: rawHandle.orEmpty()
        val callerName = resolvedCaller.displayName
        callCallerNames[callId] = callerName
        callPhoneNumbers[callId] = normalizedNumber

        val callPhoto = resolvedCaller.photoBitmap

        val initialVideoState = details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY
        lastVideoStateByCallId[callId] = initialVideoState
        val isVideoCall = InCallTelecomState.isVideoProfileState(initialVideoState)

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
                Log.d(TAG, "Emitted IncomingCallRinging for $callId")
            } else {
                updateTelecomState()
                try {
                    IslandOverlayController.getInstance(applicationContext).expandCall()
                } catch (_: Exception) {}
                Log.d(TAG, "Incoming waiting call $callId surfaced on active call card")
            }
        } else if (isDialing || isActive) {
            val pendingReq = pendingVideoRequests[callId]
            val event = IslandEvent.CallConnected(
                id = "call_connected_$callId",
                callId = callId,
                callerDisplayName = callerName,
                durationSeconds = 0L,
                isDialing = isDialing,
                connectedAtMs = details?.connectTimeMillis ?: System.currentTimeMillis(),
                contactPhoto = callPhoto,
                videoState = initialVideoState,
                isVideoCall = isVideoCall,
                pendingVideoRequestState = pendingReq,
            )
            eventEngine?.emit(event)
            Log.d(TAG, "Emitted CallConnected for $callId (isDialing=$isDialing)")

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
        registerVideoCallbackForCall(callId, call, call.videoCall)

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
                        val currentVideoState = c.details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY
                        lastVideoStateByCallId[callId] = currentVideoState
                        val currentIsVideo = InCallTelecomState.isVideoProfileState(currentVideoState)
                        if (currentIsVideo) {
                            pendingVideoRequests.remove(callId)
                        }
                        val event = IslandEvent.CallConnected(
                            id = "call_connected_$callId",
                            callId = callId,
                            callerDisplayName = resolvedCaller,
                            durationSeconds = 0L,
                            isDialing = isStillDialing,
                            connectedAtMs = connectedAt,
                            contactPhoto = resolvedPhoto,
                            videoState = currentVideoState,
                            isVideoCall = currentIsVideo,
                            pendingVideoRequestState = pendingVideoRequests[callId],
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
                val previousVideoState = lastVideoStateByCallId[callId] ?: VideoProfile.STATE_AUDIO_ONLY
                val currentVideoState = details.videoState
                val videoChanged = currentVideoState != previousVideoState
                lastVideoStateByCallId[callId] = currentVideoState
                if (InCallTelecomState.isVideoProfileState(currentVideoState)) {
                    pendingVideoRequests.remove(callId)
                }

                val handleNumber = details.handle?.schemeSpecificPart ?: callPhoneNumbers[callId]
                val resolved = ContactResolver.resolveCaller(
                    context = applicationContext,
                    phoneNumber = handleNumber,
                    fallbackName = details.callerDisplayName ?: previousName,
                )
                callCallerNames[callId] = resolved.displayName
                resolved.normalizedPhone?.let { callPhoneNumbers[callId] = it }
                updateTelecomState()

                if (videoChanged || resolved.displayName != previousName || (resolved.matchedSavedContact && resolved.photoBitmap != null)) {
                    emitUpdatedCallState(c, callId, resolved.displayName, resolved.photoBitmap)
                }
            }

            override fun onVideoCallChanged(call: Call, videoCall: InCallService.VideoCall?) {
                super.onVideoCallChanged(call, videoCall)
                registerVideoCallbackForCall(callId, call, videoCall)
                updateTelecomState()
            }

            override fun onConferenceableCallsChanged(call: Call, conferenceableCalls: List<Call>) {
                super.onConferenceableCallsChanged(call, conferenceableCalls)
                updateTelecomState()
            }

            override fun onChildrenChanged(call: Call, children: List<Call>) {
                super.onChildrenChanged(call, children)
                updateTelecomState()
                if (call == primaryCall) {
                    emitUpdatedCallState(call, callId)
                }
            }

            override fun onParentChanged(call: Call, parent: Call?) {
                super.onParentChanged(call, parent)
                updateTelecomState()
            }
        })
    }

    private fun registerVideoCallbackForCall(
        callId: String,
        call: Call,
        videoCall: InCallService.VideoCall?,
    ) {
        val existing = registeredVideoCallbacks[callId]
        if (existing?.first === videoCall) return
        if (existing != null) {
            runCatching { existing.first.unregisterCallback(existing.second) }
            registeredVideoCallbacks.remove(callId)
        }
        if (videoCall == null) {
            videoSessionEventsByCallId.remove(callId)
            peerVideoDimensionsByCallId.remove(callId)
            cameraCapabilitiesByCallId.remove(callId)
            return
        }

        val callback = object : InCallService.VideoCall.Callback() {
            override fun onSessionModifyRequestReceived(videoProfile: VideoProfile?) {
                val requestedState = videoProfile?.videoState ?: return
                Log.i(TAG, "onSessionModifyRequestReceived for $callId: videoState=$requestedState")
                if (InCallTelecomState.isVideoProfileState(requestedState)) {
                    pendingVideoRequests[callId] = requestedState
                } else {
                    pendingVideoRequests.remove(callId)
                    // Acknowledge remote voice downgrade so carrier session transitions smoothly
                    lastVideoStateByCallId[callId] = VideoProfile.STATE_AUDIO_ONLY
                    runCatching {
                        call.videoCall?.sendSessionModifyResponse(VideoProfile(VideoProfile.STATE_AUDIO_ONLY))
                    }
                }
                updateTelecomState()
                emitUpdatedCallState(call, callId)
                if (InCallTelecomState.isVideoProfileState(requestedState)) {
                    runCatching {
                        IslandOverlayController.getInstance(applicationContext).expandCall()
                    }
                }
            }

            override fun onSessionModifyResponseReceived(
                status: Int,
                requestedProfile: VideoProfile?,
                responseProfile: VideoProfile?,
            ) {
                Log.i(
                    TAG,
                    "onSessionModifyResponseReceived for $callId: status=$status, requested=${requestedProfile?.videoState}, response=${responseProfile?.videoState}",
                )
                pendingVideoRequests.remove(callId)
                val currentKnownState = lastVideoStateByCallId[callId]
                    ?: call.details?.videoState
                    ?: VideoProfile.STATE_AUDIO_ONLY
                val nextVideoState = resolveSessionModifyResponseVideoState(
                    status = status,
                    currentVideoState = currentKnownState,
                    requestedVideoState = requestedProfile?.videoState,
                    responseVideoState = responseProfile?.videoState,
                )
                lastVideoStateByCallId[callId] = nextVideoState
                updateTelecomState()
                emitUpdatedCallState(call, callId)
            }

            override fun onCallSessionEvent(event: Int) {
                videoSessionEventsByCallId[callId] = event
                updateTelecomState()
            }

            override fun onPeerDimensionsChanged(width: Int, height: Int) {
                peerVideoDimensionsByCallId[callId] = width.coerceAtLeast(0) to height.coerceAtLeast(0)
                updateTelecomState()
            }

            override fun onVideoQualityChanged(videoQuality: Int) {}
            override fun onCallDataUsageChanged(dataUsage: Long) {}

            override fun onCameraCapabilitiesChanged(cameraCapabilities: VideoProfile.CameraCapabilities?) {
                cameraCapabilitiesByCallId[callId] = cameraCapabilities
                updateTelecomState()
            }
        }

        runCatching {
            videoCall.registerCallback(callback, mainHandler)
            registeredVideoCallbacks[callId] = videoCall to callback
        }
    }

    private fun unregisterVideoCallbackForCall(callId: String) {
        pendingVideoRequests.remove(callId)
        lastVideoStateByCallId.remove(callId)
        videoSessionEventsByCallId.remove(callId)
        peerVideoDimensionsByCallId.remove(callId)
        cameraCapabilitiesByCallId.remove(callId)
        registeredVideoCallbacks.remove(callId)?.let { (videoCall, cb) ->
            runCatching { videoCall.unregisterCallback(cb) }
        }
    }

    private fun emitUpdatedCallState(
        c: Call,
        callId: String,
        resolvedNameOverride: String? = null,
        resolvedPhotoOverride: android.graphics.Bitmap? = null,
    ) {
        val details = c.details
        val handleNumber = details?.handle?.schemeSpecificPart ?: callPhoneNumbers[callId]
        val resolved = if (resolvedNameOverride != null) {
            null
        } else {
            ContactResolver.resolveCaller(
                context = applicationContext,
                phoneNumber = handleNumber,
                fallbackName = details?.callerDisplayName ?: callCallerNames[callId],
            )
        }
        val displayName = resolvedNameOverride ?: resolved?.displayName ?: callCallerNames[callId] ?: "Call"
        val photo = resolvedPhotoOverride ?: resolved?.photoBitmap
        val currentVideoState = details?.videoState ?: lastVideoStateByCallId[callId] ?: VideoProfile.STATE_AUDIO_ONLY
        val isVideo = InCallTelecomState.isVideoProfileState(currentVideoState)
        val pendingReq = pendingVideoRequests[callId]
        when (c.state) {
            Call.STATE_RINGING -> {
                eventEngine?.emit(
                    IslandEvent.IncomingCallRinging(
                        id = "call_$callId",
                        callId = callId,
                        callerDisplayName = displayName,
                        isVideoCall = isVideo,
                        contactPhoto = photo,
                    )
                )
            }
            Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                val dialingNow = c.state == Call.STATE_DIALING || c.state == Call.STATE_CONNECTING
                val connectedAt = if (dialingNow) 0L else (details?.connectTimeMillis ?: System.currentTimeMillis())
                val elapsed = if (dialingNow || connectedAt <= 0L) 0L else ((System.currentTimeMillis() - connectedAt) / 1000L).coerceAtLeast(0L)
                eventEngine?.emit(
                    IslandEvent.CallConnected(
                        id = "call_connected_$callId",
                        callId = callId,
                        callerDisplayName = displayName,
                        durationSeconds = elapsed,
                        isDialing = dialingNow,
                        connectedAtMs = connectedAt,
                        contactPhoto = photo,
                        isSpeakerOn = callAudioState?.route == CallAudioState.ROUTE_SPEAKER,
                        isMuted = callAudioState?.isMuted ?: false,
                        videoState = currentVideoState,
                        isVideoCall = isVideo,
                        pendingVideoRequestState = pendingReq,
                    )
                )
            }
        }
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
        if (callMap.isEmpty()) {
            runCatching { CallRecordingManager.stopRecording(applicationContext) }
            CallController.syncRecordingState(false)
        }
    }

    private fun handleCallDisconnectedOrRemoved(
        call: Call,
        callId: String,
        contactPhoto: android.graphics.Bitmap?
    ) {
        val parentCall = runCatching { call.parent }.getOrNull()
        val hasLiveParentConference = parentCall != null &&
            callMap.values.any { it === parentCall && it.state != Call.STATE_DISCONNECTED }

        callMap.remove(callId)
        unregisterVideoCallbackForCall(callId)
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

        // If call was re-parented or part of an active conference with surviving calls, keep active UI/recording alive
        if (hasLiveParentConference) {
            Log.i(TAG, "Call $callId detached/re-parented into conference; keeping conference active.")
            return
        }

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
                Log.d(TAG, "Emitted MissedCall for $callId")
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
            androidx.core.content.ContextCompat.registerReceiver(
                applicationContext,
                ringerControlReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED,
            )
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
        val primaryCallId = p?.let { System.identityHashCode(it).toString() }
        val details = p?.details
        val caps = details?.callCapabilities ?: 0
        val props = details?.callProperties ?: 0
        val isConference = (props and Call.Details.PROPERTY_CONFERENCE) != 0
        val canVideo = InCallTelecomState.supportsBidirectionalVideo(
            callCapabilities = caps,
            hasVideoCallInterface = p?.videoCall != null,
        )
        val currentVideoState = primaryCallId?.let { lastVideoStateByCallId[it] }
            ?: details?.videoState
            ?: VideoProfile.STATE_AUDIO_ONLY
        val pendingVideoReq = primaryCallId?.let { pendingVideoRequests[it] }
        val videoSessionEvent = primaryCallId?.let { videoSessionEventsByCallId[it] }
        val peerDims = primaryCallId?.let { peerVideoDimensionsByCallId[it] }
        val camCaps = primaryCallId?.let { cameraCapabilitiesByCallId[it] }

        val topLevel = topLevelCalls()
        val conferenceableCount = runCatching { p?.conferenceableCalls?.size ?: 0 }.getOrDefault(0)
        val multiCallCaps = InCallTelecomState.computeMultiCallCapabilities(
            topLevelCallStates = topLevel.map { it.state },
            primaryCapabilities = caps,
            conferenceableCallCount = conferenceableCount,
            isConferenceParent = isConference,
        )

        val number = if (isConference) "" else details?.handle?.schemeSpecificPart.orEmpty()
        val name = if (isConference) {
            val childCount = runCatching { p?.children?.size ?: 0 }.getOrDefault(0)
            if (childCount > 0) "Conference ($childCount)" else "Conference Call"
        } else {
            ContactResolver.resolveCaller(
                context = applicationContext,
                phoneNumber = number,
                fallbackName = details?.callerDisplayName,
            ).displayName
        }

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
            videoState = currentVideoState,
            pendingVideoRequestState = pendingVideoReq,
            videoSessionEvent = videoSessionEvent,
            peerVideoWidth = peerDims?.first ?: 0,
            peerVideoHeight = peerDims?.second ?: 0,
            hasCameraCapabilities = camCaps != null,
            cameraSupportsVideo = camCaps != null && camCaps.width > 0 && camCaps.height > 0,
            hasSecondCall = multiCallCaps.hasSecondCall,
            canSwap = multiCallCaps.canSwap,
            canMerge = multiCallCaps.canMerge,
            isConference = isConference,
            callerName = name,
            callerNumber = number,
            isIncoming = isRinging,
            isDialing = isDialing,
            connectedAtMs = connectedAt,
            callCount = topLevel.size,
            hasIncomingWaitingCall = waitingCall != null,
            incomingWaitingCallerName = waitingName,
        )
        _hasActiveCallsFlow.value = hasAnyNonDisconnectedCall(callMap.values.map { it.state })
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

        val currentVideoState = details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY
        val isVideo = InCallTelecomState.isVideoProfileState(currentVideoState)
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
                        videoState = currentVideoState,
                        isVideoCall = isVideo,
                        pendingVideoRequestState = pendingVideoRequests[callId],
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
            Log.d(TAG, "Unhold call ${System.identityHashCode(call)}")
        } else if (call.state == Call.STATE_ACTIVE) {
            call.hold()
            Log.d(TAG, "Hold call ${System.identityHashCode(call)}")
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
     * Swaps between active and held calls (or invokes Telecom swapConference when applicable).
     */
    fun swapCalls(): Boolean {
        val p = primaryCall
        val caps = p?.details?.callCapabilities ?: 0
        if (p != null && (caps and Call.Details.CAPABILITY_SWAP_CONFERENCE) != 0) {
            p.swapConference()
            updateTelecomState()
            Log.i(TAG, "Invoked Telecom swapConference")
            return true
        }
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
     * Conferences/merges primary and secondary calls (or invokes mergeConference on a conference parent).
     */
    fun mergeCalls(): Boolean {
        val p = primaryCall ?: return false
        val details = p.details
        val caps = details?.callCapabilities ?: 0
        val props = details?.callProperties ?: 0
        val isConferenceParent = (props and Call.Details.PROPERTY_CONFERENCE) != 0
        val hasMergeCap = (caps and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0
        val conferenceablePeer = runCatching {
            p.conferenceableCalls.firstOrNull { it != p && it.state != Call.STATE_DISCONNECTED }
        }.getOrNull()
        val peer = conferenceablePeer ?: secondaryCall?.takeIf { it != p && it.state != Call.STATE_DISCONNECTED }

        return when (
            decideMergeAction(
                isConferenceParent = isConferenceParent,
                hasMergeCapability = hasMergeCap,
                hasSeparateSecondCall = peer != null,
                hasConferenceablePeer = conferenceablePeer != null,
            )
        ) {
            MergeAction.MERGE_CONFERENCE -> {
                p.mergeConference()
                updateTelecomState()
                Log.i(TAG, "Merged conference children via mergeConference()")
                true
            }
            MergeAction.CONFERENCE_CALLS -> {
                if (peer != null) {
                    p.conference(peer)
                    updateTelecomState()
                    Log.i(TAG, "Conferenced primary call with peer ${System.identityHashCode(peer)}")
                    true
                } else {
                    false
                }
            }
            MergeAction.NONE -> false
        }
    }

    /**
     * Checks if carrier ViLTE video calling is supported on the given call.
     */
    fun canVideoCall(call: Call? = primaryCall): Boolean {
        val caps = call?.details?.callCapabilities ?: return false
        return InCallTelecomState.supportsBidirectionalVideo(
            callCapabilities = caps,
            hasVideoCallInterface = call.videoCall != null,
        )
    }

    /**
     * Requests carrier ViLTE video upgrade for the primary call.
     */
    fun requestVideoUpgrade(context: Context): Boolean {
        val call = primaryCall ?: return false
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            android.widget.Toast.makeText(context, "Camera permission required for video calls", android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        if (!canVideoCall(call)) {
            android.widget.Toast.makeText(context, "Video unavailable on current network/call", android.widget.Toast.LENGTH_SHORT).show()
            return false
        }
        val videoCall = call.videoCall ?: return false
        val callId = System.identityHashCode(call).toString()
        pendingVideoRequests.remove(callId)
        videoCall.sendSessionModifyRequest(VideoProfile(VideoProfile.STATE_BIDIRECTIONAL))
        android.widget.Toast.makeText(context, "Requesting video call upgrade...", android.widget.Toast.LENGTH_SHORT).show()
        return true
    }

    /**
     * Downgrades an active video call back to voice-only (STATE_AUDIO_ONLY).
     */
    fun downgradeToVoiceCall(context: Context): Boolean {
        val call = primaryCall ?: return false
        val videoCall = call.videoCall ?: return false
        val callId = System.identityHashCode(call).toString()
        pendingVideoRequests.remove(callId)
        runCatching {
            videoCall.setPreviewSurface(null)
            videoCall.setDisplaySurface(null)
        }
        videoCall.sendSessionModifyRequest(VideoProfile(VideoProfile.STATE_AUDIO_ONLY))
        android.widget.Toast.makeText(context, "Switching to voice call...", android.widget.Toast.LENGTH_SHORT).show()
        return true
    }

    /**
     * Toggles between voice and video during an active call.
     */
    fun toggleVideoCall(context: Context): Boolean {
        val call = primaryCall ?: return false
        val callId = System.identityHashCode(call).toString()
        val currentVideoState = lastVideoStateByCallId[callId]
            ?: call.details?.videoState
            ?: VideoProfile.STATE_AUDIO_ONLY
        return if (InCallTelecomState.isVideoProfileState(currentVideoState)) {
            downgradeToVoiceCall(context)
        } else {
            requestVideoUpgrade(context)
        }
    }

    /**
     * Accepts or declines an incoming mid-call video upgrade request from the remote party.
     */
    fun respondToVideoUpgradeRequest(accept: Boolean): Boolean {
        val call = primaryCall ?: return false
        val callId = System.identityHashCode(call).toString()
        val currentVideoState = call.details?.videoState ?: VideoProfile.STATE_AUDIO_ONLY
        val requestedState = pendingVideoRequests.remove(callId)
            ?: if (accept) VideoProfile.STATE_BIDIRECTIONAL else currentVideoState
        val responseState = if (accept) requestedState else currentVideoState
        val videoCall = call.videoCall
        if (videoCall != null) {
            runCatching { videoCall.sendSessionModifyResponse(VideoProfile(responseState)) }
            if (accept) {
                lastVideoStateByCallId[callId] = responseState
            }
        }
        updateTelecomState()
        emitUpdatedCallState(call, callId)
        return videoCall != null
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