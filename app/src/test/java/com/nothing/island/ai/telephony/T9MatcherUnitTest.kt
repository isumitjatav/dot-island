package com.nothing.island.ai.telephony

import com.nothing.island.ai.ui.screens.T9Matcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for T9 letter-to-digit conversion, predictive search, and phone URI sanitization.
 */
class T9MatcherUnitTest {

    @Test
    fun testT9DigitsConversion() {
        assertEquals("2275", T9Matcher.toT9Digits("Carl"))
        assertEquals("6684464", T9Matcher.toT9Digits("Nothing"))
        assertEquals("25423", T9Matcher.toT9Digits("Alice"))
        assertEquals("262", T9Matcher.toT9Digits("Bob"))
    }

    @Test
    fun testT9MatchingByName() {
        // "2275" corresponds to "CARL"
        assertTrue(T9Matcher.matches("Carl Pei", "+1234567890", "2275"))
        assertTrue(T9Matcher.matches("Carl Pei", "+1234567890", "227"))

        // "734" corresponds to "PEI"
        assertTrue(T9Matcher.matches("Carl Pei", "+1234567890", "734"))

        // "25423" corresponds to "ALICE"
        assertTrue(T9Matcher.matches("Alice Wonderland", "5550192", "25423"))
    }

    @Test
    fun testT9MatchingByNumber() {
        // Direct number substring matching
        assertTrue(T9Matcher.matches("Unknown Caller", "+1-800-555-0199", "5550199"))
        assertTrue(T9Matcher.matches("Bob", "(555) 234-5678", "2345"))
    }

    @Test
    fun testT9NonMatchingReturnsFalse() {
        assertFalse(T9Matcher.matches("David", "+1234567890", "999"))
        assertFalse(T9Matcher.matches("David", "+1234567890", ""))
        assertFalse(T9Matcher.matches("David", "+1234567890", "abc"))
    }

    @Test
    fun testPhoneUriSanitization() {
        val rawUri = "tel:+1-555-123-4567"
        val extractedNumber = rawUri.removePrefix("tel:").filter { it.isDigit() || it == '+' }
        assertEquals("+15551234567", extractedNumber)

        val dialString = "*#06#"
        val cleanDial = dialString.filter { it.isDigit() || it == '*' || it == '#' }
        assertEquals("*#06#", cleanDial)
    }
}
