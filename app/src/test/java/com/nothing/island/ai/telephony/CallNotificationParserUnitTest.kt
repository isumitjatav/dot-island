package com.nothing.island.ai.telephony

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallNotificationParserUnitTest {

    @Test
    fun nonCallCategory_isIgnored() {
        assertNull(
            CallNotificationParser.parse(
                CallSignal("msg", "Alex", "Hello", listOf("Reply"))
            )
        )
    }

    @Test
    fun incomingCall_withAnswerAction_isDetected() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Mom",
                text = "Incoming voice call",
                actionTitles = listOf("Answer", "Decline"),
            )
        )
        assertEquals("Mom", info?.callerDisplayName)
        assertEquals(CallPhase.INCOMING, info?.phase)
        assertFalse(info!!.isVideoCall)
    }

    @Test
    fun videoCallAction_isDetected() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Alex",
                text = null,
                actionTitles = listOf("Answer video", "Reject"),
            )
        )
        assertTrue(info!!.isVideoCall)
        assertEquals(CallPhase.INCOMING, info.phase)
    }

    @Test
    fun ongoingCall_withoutAnswerAction_isDetected() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Mom",
                text = "00:42",
                actionTitles = listOf("Speaker", "Mute"),
            )
        )
        assertEquals(CallPhase.ONGOING, info?.phase)
        assertEquals("Mom", info?.callerDisplayName)
    }

    @Test
    fun dialingCall_withCallingText_isDetectedAsDialing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = "Calling…",
                actionTitles = listOf("Hang up"),
                showChronometer = false,
            )
        )
        assertEquals(CallPhase.DIALING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun dialingCall_withConnectingText_isDetectedAsDialing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = "Connecting…",
                actionTitles = listOf("End call"),
                showChronometer = false,
            )
        )
        assertEquals(CallPhase.DIALING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun dialingCall_withOutgoingSubText_isDetectedAsDialing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = "",
                subText = "Outgoing call",
                actionTitles = listOf("End call"),
                showChronometer = false,
            )
        )
        assertEquals(CallPhase.DIALING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun connectedCall_withChronometer_isDetectedAsOngoing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = "Calling…",
                actionTitles = listOf("End call"),
                showChronometer = true,
            )
        )
        assertEquals(CallPhase.ONGOING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun dialingCall_withSimTextAndNoChronometer_isDetectedAsDialing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = "SIM 1",
                actionTitles = listOf("Hang up"),
                showChronometer = false,
            )
        )
        assertEquals(CallPhase.DIALING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun dialingCall_withCarrierTextAndNoChronometer_isDetectedAsDialing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = "Calling via Jio",
                actionTitles = listOf("End call"),
                showChronometer = false,
            )
        )
        assertEquals(CallPhase.DIALING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun dialingCall_withEmptyTextAndNoChronometer_isDetectedAsDialing() {
        val info = CallNotificationParser.parse(
            CallSignal(
                category = CallNotificationParser.CATEGORY_CALL,
                title = "Papa",
                text = null,
                actionTitles = listOf("Hang up"),
                showChronometer = false,
            )
        )
        assertEquals(CallPhase.DIALING, info?.phase)
        assertEquals("Papa", info?.callerDisplayName)
    }

    @Test
    fun blankCaller_isIgnored() {
        assertNull(
            CallNotificationParser.parse(
                CallSignal(CallNotificationParser.CATEGORY_CALL, "", "  ", listOf("Answer"))
            )
        )
    }

    @Test
    fun actionMatching_isCaseInsensitive() {
        val info = CallNotificationParser.parse(
            CallSignal(CallNotificationParser.CATEGORY_CALL, "Mom", null, listOf("ANSWER"))
        )
        assertEquals(CallPhase.INCOMING, info?.phase)
    }

    @Test
    fun parseMissedCall_extractsCallerNameAndPhoneNumber() {
        val missed = CallNotificationParser.parseMissedCall(
            category = "missed_call",
            packageName = "com.google.android.dialer",
            title = "Missed call",
            text = "Alex Rivera (+1 555 234 5678)",
            subText = null,
            personUri = "tel:+15552345678",
            incomingAddress = null,
            postTimeMs = 1_700_000_000_000L,
        )
        assertEquals("Alex Rivera (+1 555 234 5678)", missed?.callerDisplayName)
        assertEquals("+15552345678", missed?.phoneNumber)
        assertEquals(1_700_000_000_000L, missed?.missedAtMs)
    }

    @Test
    fun parseMissedCall_ignoresRegularMessagingNotification() {
        val nonCall = CallNotificationParser.parseMissedCall(
            category = "msg",
            packageName = "com.whatsapp",
            title = "Alex",
            text = "I missed the train",
            subText = null,
            personUri = null,
            incomingAddress = null,
            postTimeMs = 1_700_000_000_000L,
        )
        assertNull(nonCall)
    }

    @Test
    fun contactResolver_normalizesIndianAndCountryCodePhoneVariants() {
        val fromPlus91 = ContactResolver.normalizePhoneCandidates("+91 98765-43210")
        assertTrue(fromPlus91.contains("+919876543210"))
        assertTrue(fromPlus91.contains("9876543210"))
        assertTrue(fromPlus91.contains("09876543210"))

        val fromLocal10 = ContactResolver.normalizePhoneCandidates("9876543210")
        assertTrue(fromLocal10.contains("9876543210"))
        assertTrue(fromLocal10.contains("+919876543210"))
        assertTrue(fromLocal10.contains("09876543210"))

        val fromTelUri = ContactResolver.normalizePhoneCandidates("tel:%2B919876543210")
        assertTrue(fromTelUri.contains("+919876543210"))
        assertTrue(fromTelUri.contains("9876543210"))
    }
}
