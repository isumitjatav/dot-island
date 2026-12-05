package com.nothing.island.ai.telephony

import android.telecom.Call
import android.telecom.CallAudioState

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
    val hasSecondCall: Boolean = false,
    val canMerge: Boolean = false,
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
    val isSpeakerOn: Boolean get() = audioRoute == CallAudioState.ROUTE_SPEAKER
    val isBluetoothOn: Boolean get() = audioRoute == CallAudioState.ROUTE_BLUETOOTH
    val hasBluetoothRoute: Boolean get() = (supportedRoutes and CallAudioState.ROUTE_BLUETOOTH) != 0

    val audioRouteLabel: String get() = when (audioRoute) {
        CallAudioState.ROUTE_SPEAKER -> "SPEAKER"
        CallAudioState.ROUTE_BLUETOOTH -> "BLUETOOTH"
        CallAudioState.ROUTE_WIRED_HEADSET -> "HEADSET"
        else -> "EARPIECE"
    }

    companion object {
        val IDLE = InCallTelecomState()
    }
}
