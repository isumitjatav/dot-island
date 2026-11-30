package com.nothing.island.ai.telephony

import android.content.Context
import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.util.Log
import com.nothing.island.ai.IslandOverlayController
import com.nothing.island.ai.engine.IslandEvent
import com.nothing.island.ai.engine.IslandEventEngine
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
    private var eventEngine: IslandEventEngine? = null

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
        try {
            val controller = IslandOverlayController.getInstance(applicationContext)
            controller.clearInCallService()
        } catch (_: Exception) {}
        callMap.clear()
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val callId = System.identityHashCode(call).toString()
        callMap[callId] = call
        Log.i(TAG, "Call added: $callId, state=${call.state}")
        updateTelecomState()

        val details = call.details
        val rawHandle = details?.handle?.schemeSpecificPart
        val callerName = details?.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: CallerPhotoResolver.normalizePhoneLookupInput(rawHandle)?.let { phone ->
                lookupContactName(applicationContext, phone)
            }
            ?: rawHandle
            ?: "Call"

        val isVideoCall = details?.videoState == VideoProfile.STATE_BIDIRECTIONAL

        val isRinging = call.state == Call.STATE_RINGING
        val isDialing = call.state == Call.STATE_DIALING ||
                call.state == Call.STATE_CONNECTING ||
                call.state == Call.STATE_PULLING_CALL
        val isActive = call.state == Call.STATE_ACTIVE

        if (isRinging) {
            val event = IslandEvent.IncomingCallRinging(
                id = "call_$callId",
                callId = callId,
                callerDisplayName = callerName,
                isVideoCall = isVideoCall
            )
            eventEngine?.emit(event)
            Log.i(TAG, "Emitted IncomingCallRinging for $callId: $callerName")
        } else if (isDialing || isActive) {
            val event = IslandEvent.CallConnected(
                id = "call_connected_$callId",
                callId = callId,
                callerDisplayName = callerName,
                durationSeconds = 0L,
                isDialing = isDialing,
                connectedAtMs = details?.connectTimeMillis ?: System.currentTimeMillis()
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
                        contactPhoto = null,
                        isDialing = true,
                        connectedAtMs = System.currentTimeMillis(),
                    )
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to auto-expand call pill for dialing call", e)
                }
            }
        }

        // Register callback for call state transitions
        call.registerCallback(object : Call.Callback() {
            override fun onStateChanged(c: Call, state: Int) {
                super.onStateChanged(c, state)
                Log.d(TAG, "Call $callId state changed to $state")
                updateTelecomState()
                val isStillDialing = state == Call.STATE_DIALING || state == Call.STATE_CONNECTING
                when (state) {
                    Call.STATE_ACTIVE, Call.STATE_DIALING, Call.STATE_CONNECTING -> {
                        val event = IslandEvent.CallConnected(
                            id = "call_connected_$callId",
                            callId = callId,
                            callerDisplayName = callerName,
                            durationSeconds = 0L,
                            isDialing = isStillDialing,
                            connectedAtMs = c.details?.connectTimeMillis ?: System.currentTimeMillis()
                        )
                        eventEngine?.emit(event)
                    }
                    Call.STATE_DISCONNECTED -> {
                        callMap.remove(callId)
                        updateTelecomState()
                        val event = IslandEvent.CallEnded(
                            id = "call_ended_$callId",
                            callId = callId
                        )
                        eventEngine?.emit(event)
                    }
                }
            }

            override fun onDetailsChanged(c: Call, details: Call.Details) {
                super.onDetailsChanged(c, details)
                updateTelecomState()
            }
        })
    }

    private fun lookupContactName(context: Context, phoneNumber: String): String? {
        if (phoneNumber.isBlank()) return null
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_CONTACTS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        return try {
            val uri = android.net.Uri.withAppendedPath(
                android.provider.ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                android.net.Uri.encode(phoneNumber)
            )
            val cursor = context.contentResolver.query(
                uri,
                arrayOf(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )
            cursor?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(android.provider.ContactsContract.PhoneLookup.DISPLAY_NAME)
                    if (idx >= 0) c.getString(idx) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        val callId = System.identityHashCode(call).toString()
        callMap.remove(callId)
        Log.i(TAG, "Call removed: $callId")
        updateTelecomState()

        val event = IslandEvent.CallEnded(
            id = "call_ended_$callId",
            callId = callId
        )
        eventEngine?.emit(event)
        Log.i(TAG, "Emitted CallEnded for $callId")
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

        val activeCall = callMap.values.firstOrNull { it.state == Call.STATE_ACTIVE }
        if (activeCall != null) {
            val callId = System.identityHashCode(activeCall).toString()
            val details = activeCall.details
            val callerName = details?.callerDisplayName?.takeIf { it.isNotBlank() }
                ?: details?.handle?.schemeSpecificPart
                ?: "Unknown"
            val event = IslandEvent.CallConnected(
                id = "call_connected_$callId",
                callId = callId,
                callerDisplayName = callerName,
                durationSeconds = 0L,
                isDialing = false,
                connectedAtMs = details?.connectTimeMillis ?: System.currentTimeMillis(),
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
        val name = details?.callerDisplayName?.takeIf { it.isNotBlank() }
            ?: number.takeIf { it.isNotBlank() }
            ?: "Call"

        val isRinging = p?.state == Call.STATE_RINGING
        val isDialing = p?.state == Call.STATE_DIALING || p?.state == Call.STATE_CONNECTING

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
            callCount = callMap.size
        )
        _telecomState.value = state
        CallController.syncTelecomState(state)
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