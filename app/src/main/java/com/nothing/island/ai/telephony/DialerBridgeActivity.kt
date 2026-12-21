package com.nothing.island.ai.telephony

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.Log
import com.nothing.island.ai.MainActivity
import com.nothing.island.ai.navigation.IslandDestination

/**
 * DialerBridgeActivity
 *
 * Exported bridge activity declaring intent filters for android.intent.action.DIAL
 * (with no scheme and with scheme="tel").
 *
 * This fulfills Android's RoleManager requirement for RoleManager.ROLE_DIALER
 * eligibility: an app must have an InCallService with IN_CALL_SERVICE_UI metadata
 * AND an Activity handling ACTION_DIAL.
 *
 * When invoked by the system or another app as the Phone/Dialer (or clicking a tel: URI),
 * this bridge activity extracts any pre-filled telephone number from the URI and opens
 * MainActivity directly into the Phone & Contacts dialer screen (IslandDestination.Dialer).
 */
class DialerBridgeActivity : Activity() {

    companion object {
        private const val TAG = "DialerBridgeActivity"
        private const val MAX_DIAL_NUMBER_LENGTH = 32
        private val SANITIZE_DIAL_REGEX = Regex("[^0-9+*#,\\s()-]")

        internal fun sanitizeDialNumber(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val beforeParams = raw.substringBefore(';')
            val trimmed = beforeParams.trim().take(MAX_DIAL_NUMBER_LENGTH)
            val cleaned = SANITIZE_DIAL_REGEX.replace(trimmed, "").trim()
            return cleaned.takeIf { it.isNotEmpty() && it.any(Char::isDigit) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openPhoneDialer(intent)
        finish()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        intent?.let { openPhoneDialer(it) }
        finish()
    }

    private fun openPhoneDialer(incomingIntent: Intent) {
        try {
            val rawNumber = incomingIntent.data
                ?.takeIf { it.scheme.equals("tel", ignoreCase = true) }
                ?.schemeSpecificPart
                ?: incomingIntent.dataString
                    ?.takeIf { it.startsWith("tel:", ignoreCase = true) }
                    ?.substring(4)
            val telNumber = sanitizeDialNumber(rawNumber)

            val mainIntent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(MainActivity.EXTRA_DESTINATION, IslandDestination.Dialer.route)
                if (telNumber != null) {
                    putExtra(MainActivity.EXTRA_DIAL_NUMBER, telNumber)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(mainIntent)
            Log.d(TAG, "Launched PhoneDialerScreen in MainActivity")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch PhoneDialerScreen", e)
        }
    }
}
