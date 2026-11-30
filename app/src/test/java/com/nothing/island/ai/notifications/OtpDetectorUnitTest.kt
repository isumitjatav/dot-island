package com.nothing.island.ai.notifications

import com.nothing.island.ai.telephony.CallController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Unit tests for offline regex-based OTP / verification code extraction
 * and telephony audio routing logic.
 */
class OtpDetectorUnitTest {

    @Test
    fun testExplicitCodeFormats() {
        assertEquals("482910", OtpDetector.extractOtp("Your verification code is 482910"))
        assertEquals("938214", OtpDetector.extractOtp("Google verification code: 938214"))
        assertEquals("1234", OtpDetector.extractOtp("Your OTP is: 1234"))
        assertEquals("5928", OtpDetector.extractOtp("Use PIN: 5928 to log in"))
        assertEquals("123456", OtpDetector.extractOtp("123456 is your WhatsApp code"))
        assertEquals("849201", OtpDetector.extractOtp("Your TAN is 849201"))
    }

    @Test
    fun testCodeInTitleOrBody() {
        assertEquals("654321", OtpDetector.extractOtp(text = "654321", title = "Verification Code"))
        assertEquals("778899", OtpDetector.extractOtp(text = "Your security code is 778899", title = "Bank Alert"))
    }

    @Test
    fun testHyphenatedAndSpacedCodes() {
        assertEquals("123456", OtpDetector.extractOtp("Your verification code is 123-456"))
        assertEquals("482910", OtpDetector.extractOtp("Your OTP is: 482 910"))
    }

    @Test
    fun testNonOtpMessagesReturnNull() {
        assertNull(OtpDetector.extractOtp("Hey, how are you doing today?"))
        assertNull(OtpDetector.extractOtp("Use code DISCOUNT20 for 20% off your purchase"))
        assertNull(OtpDetector.extractOtp("Call me back at 9876543210"))
        assertNull(OtpDetector.extractOtp("Meeting scheduled for 2026-11-29"))
        assertNull(OtpDetector.extractOtp(null, null))
        assertNull(OtpDetector.extractOtp("", ""))
    }

    @Test
    fun testKeywordsWithoutDigitsReturnNull() {
        assertNull(OtpDetector.extractOtp("Please verify your account on our website"))
        assertNull(OtpDetector.extractOtp("Your security PIN has expired, please contact support"))
    }

    @Test
    fun testCallAudioRoutingLogic() {
        assertEquals(true, CallController.computeNextSpeakerState(currentlyOn = false))
        assertEquals(false, CallController.computeNextSpeakerState(currentlyOn = true))

        // Verify InCallService state synchronization
        CallController.syncFromInCallService(speaker = true, muted = true)
        assertEquals(true, CallController.isSpeakerOn.value)
        assertEquals(true, CallController.isMuted.value)

        CallController.syncFromInCallService(speaker = false, muted = false)
        assertEquals(false, CallController.isSpeakerOn.value)
        assertEquals(false, CallController.isMuted.value)
    }
}
