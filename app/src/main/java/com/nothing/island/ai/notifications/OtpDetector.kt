package com.nothing.island.ai.notifications

/**
 * Pure offline regex-based verification / OTP code detector.
 * Scans incoming message notification titles and bodies for 4-8 digit codes paired
 * with security verification keywords like OTP, verification, code, or PIN.
 */
object OtpDetector {

    private val KEYWORD_REGEX = Regex("(?i)\\b(otp|verification|verify|code|pin|passcode|one-time|tan|security code)\\b")

    private val EXPLICIT_CODE_PATTERNS = listOf(
        // e.g. "code is 123456", "verification code: 948201", "OTP: 1234", "PIN - 5829", "OTP is: 123456"
        Regex("(?i)(?:code|otp|pin|passcode|verification|verify|tan)\\s*(?:is|:|-|=)*[:\\s=-]+\\s*([0-9]{4,8})\\b"),
        // e.g. "123456 is your verification code", "849201 is your OTP code"
        Regex("(?i)\\b([0-9]{4,8})\\s+(?:is\\s+your\\s+)?(?:verification|otp|code|pin|passcode|one-time)\\b"),
        // e.g. "your code is 123456", "use code 4829 to verify"
        Regex("(?i)(?:your|use)\\s+(?:verification|otp|pin)?\\s*(?:code|pin|otp)\\s+(?:is\\s+)?([0-9]{4,8})\\b"),
        // e.g. "G-123456", "OTP is: 482 910", or hyphenated OTP "123-456"
        Regex("(?i)(?:code|otp|pin|verification)\\s*(?:is|:|-|=)*[:\\s=-]+\\s*[A-Z]?[-]?([0-9]{3,4}[-\\s][0-9]{3,4})\\b")
    )

    private val STANDALONE_DIGIT_REGEX = Regex("\\b([0-9]{4,8})\\b")

    /**
     * Extracts a 4-8 digit OTP or verification code from the notification text and title.
     * Returns the cleaned digits if matched, or null if no code is present.
     */
    fun extractOtp(text: String?, title: String? = null): String? {
        val combined = listOfNotNull(title, text).joinToString(" ")
        if (combined.isBlank()) return null

        // Must pair with a security/verification keyword
        if (!KEYWORD_REGEX.containsMatchIn(combined)) return null

        // High-confidence patterns
        for (pattern in EXPLICIT_CODE_PATTERNS) {
            val match = pattern.find(combined)
            if (match != null) {
                val raw = match.groupValues[1].replace("-", "").replace(" ", "")
                if (raw.length in 4..8 && raw.all { it.isDigit() }) {
                    return raw
                }
            }
        }

        // Contextual fallback: extract 4-8 digit sequences that do not look like years (19xx, 20xx)
        val candidates = STANDALONE_DIGIT_REGEX.findAll(combined).map { it.groupValues[1] }.toList()
        return candidates.firstOrNull { code ->
            code.length in 4..8 && !code.startsWith("19") && !code.startsWith("20")
        }
    }
}
