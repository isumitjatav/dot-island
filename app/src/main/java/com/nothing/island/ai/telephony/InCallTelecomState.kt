package com.nothing.island.ai.telephony

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.VideoProfile

/**
 * Immutable state snapshot representing live telephony call state, audio routing,
 * multi-call status, and hardware capabilities.
 */
data class InCallTelecomState(
    val callState: Int = Call.STATE_DISCONNECTED,
    val isMuted: Boolean = false,
    val audioRoute: Int = CallAudioState.ROUTE_EARPIECE,
    val supportedRoutes: Int = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER,
    val isOnHold: Boolean = false,
    val canHold: Boolean = true,
    val canVideoCall: Boolean = false,
    val videoState: Int = VideoProfile.STATE_AUDIO_ONLY,
    val pendingVideoRequestState: Int? = null,
    val videoSessionEvent: Int? = null,
    val peerVideoWidth: Int = 0,
    val peerVideoHeight: Int = 0,
    val hasCameraCapabilities: Boolean = false,
    val cameraSupportsVideo: Boolean = false,
    val hasSecondCall: Boolean = false,
    val canSwap: Boolean = false,
    val canMerge: Boolean = false,
    val isConference: Boolean = false,
    val callerName: String = "",
    val callerNumber: String = "",
    val isIncoming: Boolean = false,
    val isDialing: Boolean = false,
    val durationSeconds: Long = 0L,
    val connectedAtMs: Long = 0L,
    val callCount: Int = 0,
    val hasIncomingWaitingCall: Boolean = false,
    val incomingWaitingCallerName: String = "",
) {
    val isVideoCall: Boolean get() = isVideoProfileState(videoState)
    val hasVideoUpgradeRequest: Boolean get() = pendingVideoRequestState?.let { isVideoProfileState(it) } == true
    val isSpeakerOn: Boolean get() = audioRoute == CallAudioState.ROUTE_SPEAKER
    val isBluetoothOn: Boolean get() = audioRoute == CallAudioState.ROUTE_BLUETOOTH
    val hasBluetoothRoute: Boolean get() = (supportedRoutes and CallAudioState.ROUTE_BLUETOOTH) != 0

    val audioRouteLabel: String get() = when (audioRoute) {
        CallAudioState.ROUTE_SPEAKER -> "SPEAKER"
        CallAudioState.ROUTE_BLUETOOTH -> "BLUETOOTH"
        CallAudioState.ROUTE_WIRED_HEADSET -> "HEADSET"
        else -> "EARPIECE"
    }

    internal data class MultiCallCapabilities(
        val hasSecondCall: Boolean,
        val canSwap: Boolean,
        val canMerge: Boolean,
    )

    companion object {
        val IDLE = InCallTelecomState()

        fun isVideoProfileState(videoState: Int): Boolean =
            (videoState and VideoProfile.STATE_BIDIRECTIONAL) != 0

        internal fun supportsBidirectionalVideo(
            callCapabilities: Int,
            hasVideoCallInterface: Boolean = true,
        ): Boolean {
            if (!hasVideoCallInterface) return false
            val hasLocalTx = (callCapabilities and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_TX) != 0
            val hasRemoteRx = (callCapabilities and Call.Details.CAPABILITY_SUPPORTS_VT_REMOTE_RX) != 0
            val hasLocalBidi = (callCapabilities and Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL) != 0
            return (hasLocalTx && hasRemoteRx) || hasLocalBidi
        }

        internal fun computeMultiCallCapabilities(
            topLevelCallStates: List<Int>,
            primaryCapabilities: Int,
            conferenceableCallCount: Int,
            isConferenceParent: Boolean,
        ): MultiCallCapabilities {
            val activeOrHoldingStates = topLevelCallStates.filter { it != Call.STATE_DISCONNECTED }
            val hasSecondCall = activeOrHoldingStates.size >= 2
            val hasActiveAndHeld = activeOrHoldingStates.contains(Call.STATE_ACTIVE) &&
                activeOrHoldingStates.contains(Call.STATE_HOLDING)
            val capMerge = (primaryCapabilities and Call.Details.CAPABILITY_MERGE_CONFERENCE) != 0
            val capSwap = (primaryCapabilities and Call.Details.CAPABILITY_SWAP_CONFERENCE) != 0

            val canSwap = capSwap || hasActiveAndHeld || hasSecondCall
            val canMerge = capMerge ||
                conferenceableCallCount > 0 ||
                hasActiveAndHeld ||
                (isConferenceParent && capMerge) ||
                hasSecondCall
            return MultiCallCapabilities(
                hasSecondCall = hasSecondCall,
                canSwap = canSwap,
                canMerge = canMerge,
            )
        }
    }
}
