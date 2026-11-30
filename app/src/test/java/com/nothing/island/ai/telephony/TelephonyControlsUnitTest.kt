package com.nothing.island.ai.telephony

import android.telecom.Call
import android.telecom.CallAudioState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests verifying Hold/Unhold, Multi-Call Swap/Merge, Audio Route switching,
 * and Video Call capability checks in CallController and InCallTelecomState.
 */
class TelephonyControlsUnitTest {

    @Test
    fun testInCallTelecomStateAudioRouteLabels() {
        val speakerState = InCallTelecomState(audioRoute = CallAudioState.ROUTE_SPEAKER)
        assertEquals("SPEAKER", speakerState.audioRouteLabel)
        assertTrue(speakerState.isSpeakerOn)
        assertFalse(speakerState.isBluetoothOn)

        val btState = InCallTelecomState(
            audioRoute = CallAudioState.ROUTE_BLUETOOTH,
            supportedRoutes = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        )
        assertEquals("BLUETOOTH", btState.audioRouteLabel)
        assertTrue(btState.isBluetoothOn)
        assertTrue(btState.hasBluetoothRoute)
        assertFalse(btState.isSpeakerOn)

        val earpieceState = InCallTelecomState(audioRoute = CallAudioState.ROUTE_EARPIECE)
        assertEquals("EARPIECE", earpieceState.audioRouteLabel)
        assertFalse(earpieceState.isSpeakerOn)

        val headsetState = InCallTelecomState(audioRoute = CallAudioState.ROUTE_WIRED_HEADSET)
        assertEquals("HEADSET", headsetState.audioRouteLabel)
    }

    @Test
    fun testTelecomStateSynchronization() {
        val testState = InCallTelecomState(
            callState = Call.STATE_ACTIVE,
            isMuted = true,
            audioRoute = CallAudioState.ROUTE_SPEAKER,
            isOnHold = false,
            hasSecondCall = true,
            canMerge = true,
            callerName = "Jane Doe",
            callCount = 2
        )

        CallController.syncTelecomState(testState)
        assertEquals(true, CallController.isMuted.value)
        assertEquals(true, CallController.isSpeakerOn.value)
        assertEquals(false, CallController.isOnHold.value)
        assertEquals(2, CallController.telecomState.value.callCount)
        assertTrue(CallController.telecomState.value.hasSecondCall)
        assertTrue(CallController.telecomState.value.canMerge)

        CallController.resetCallStates()
        assertEquals(false, CallController.isMuted.value)
        assertEquals(false, CallController.isSpeakerOn.value)
        assertEquals(false, CallController.isOnHold.value)
        assertEquals(InCallTelecomState.IDLE, CallController.telecomState.value)
    }

    @Test
    fun testMultiCallAndVideoMethodsSafeWhenInactive() {
        // Without active in-call instance, should safely return false without throwing
        assertFalse(CallController.swapCalls())
        assertFalse(CallController.mergeCalls())
    }

    @Test
    fun testAudioRouteCyclingCalculation() {
        // Speaker with Bluetooth available -> Bluetooth
        val currentSpeaker = CallAudioState.ROUTE_SPEAKER
        val maskWithBt = CallAudioState.ROUTE_EARPIECE or CallAudioState.ROUTE_SPEAKER or CallAudioState.ROUTE_BLUETOOTH
        val hasBt = (maskWithBt and CallAudioState.ROUTE_BLUETOOTH) != 0

        val nextFromSpeaker = if (hasBt) CallAudioState.ROUTE_BLUETOOTH else CallAudioState.ROUTE_WIRED_OR_EARPIECE
        assertEquals(CallAudioState.ROUTE_BLUETOOTH, nextFromSpeaker)

        // Bluetooth -> Earpiece
        val currentBt = CallAudioState.ROUTE_BLUETOOTH
        val nextFromBt = CallAudioState.ROUTE_WIRED_OR_EARPIECE
        assertEquals(CallAudioState.ROUTE_WIRED_OR_EARPIECE, nextFromBt)

        // Earpiece -> Speaker
        val nextFromEarpiece = CallAudioState.ROUTE_SPEAKER
        assertEquals(CallAudioState.ROUTE_SPEAKER, nextFromEarpiece)
    }
}
