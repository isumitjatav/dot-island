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
            val telNumber = incomingIntent.data?.schemeSpecificPart
                ?: incomingIntent.dataString?.removePrefix("tel:")?.takeIf { it.isNotBlank() }

            val mainIntent = Intent(this, MainActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                putExtra(MainActivity.EXTRA_DESTINATION, IslandDestination.Dialer.route)
                if (!telNumber.isNullOrBlank()) {
                    putExtra(MainActivity.EXTRA_DIAL_NUMBER, telNumber)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(mainIntent)
            Log.d(TAG, "Launched PhoneDialerScreen in MainActivity with number: $telNumber")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch PhoneDialerScreen", e)
        }
    }
}
