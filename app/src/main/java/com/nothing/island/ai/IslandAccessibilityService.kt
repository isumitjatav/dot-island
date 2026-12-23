package com.nothing.island.ai

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * IslandAccessibilityService
 *
 * Hosts Nothing Island floating overlay with WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY (2032).
 * Sits at AOSP Base Layer 24000 (above SystemUI StatusBar at Layer 22000), allowing 100% direct
 * touch reception across the centered camera cutout on Nothing Phone (4a).
 *
 * Strictly operates under a Zero-Data Privacy Contract:
 * - Zero screen content retrieval (canRetrieveWindowContent = false)
 * - Zero gesture injection (canPerformGestures = false)
 * - Zero key event monitoring (canRequestFilterKeyEvents = false)
 * - Zero event processing / data harvesting.
 */
class IslandAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "IslandAccessibilityService"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var instance: IslandAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "IslandAccessibilityService connected. Initializing accessibility overlay host.")
        isRunning = true
        instance = this

        try {
            com.nothing.island.ai.notifications.IslandNotificationListenerService.requestRebindIfNecessary(this)
            val controller = IslandOverlayController.getInstance(this)
            controller.setUserPaused(false)
            controller.attachAccessibilityOverlay(this)
            com.nothing.island.ai.notifications.SystemHeadsUpController.syncPersistedMutePreferenceAsync(this)
            Log.i(TAG, "Accessibility overlay attached successfully at Layer 24000.")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to attach accessibility overlay", e)
        }
    }

    @Volatile
    private var lastShadeClosedAtElapsedMs: Long = 0L

    @Volatile
    private var lastShadeWindowId: Int = -1

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            val pkg = event.packageName?.toString()
            val cls = event.className?.toString()
            val textSummary = buildString {
                event.contentDescription?.let { append(it).append(' ') }
                event.text?.forEach { append(it).append(' ') }
            }.trim().ifEmpty { null }
            val controller = IslandOverlayController.getInstance(this)
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val shadeTransition = com.nothing.island.ai.gamemode.SystemUiShadeDetector.detectShadeTransition(
                eventType = type,
                eventPackage = pkg,
                eventClassName = cls,
                eventText = textSummary,
                ownPackageName = packageName,
                isShadeCurrentlyOpen = controller.isHiddenBySystemShade,
                nowMs = nowMs,
                lastShadeClosedAtMs = lastShadeClosedAtElapsedMs,
                windowChanges = event.windowChanges,
                eventWindowId = event.windowId,
                lastShadeWindowId = lastShadeWindowId,
            )
            when (shadeTransition) {
                com.nothing.island.ai.gamemode.SystemShadeTransition.SHADE_OPENED -> {
                    lastShadeWindowId = event.windowId
                    controller.setSystemShadeHidden(true)
                }
                com.nothing.island.ai.gamemode.SystemShadeTransition.SHADE_CLOSED -> {
                    lastShadeClosedAtElapsedMs = nowMs
                    lastShadeWindowId = -1
                    controller.setSystemShadeHidden(false)
                }
                com.nothing.island.ai.gamemode.SystemShadeTransition.IGNORE -> Unit
            }

            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                controller.syncKeyguardLockState()
            }

            if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                pkg != null &&
                !com.nothing.island.ai.gamemode.GameModeDetector.isTransientSystemWindow(pkg)
            ) {
                controller.onForegroundPackageChanged(pkg)
            }
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        try {
            val controller = IslandOverlayController.getInstance(this)
            controller.onConfigurationChanged(newConfig)
        } catch (_: Exception) {}
    }

    override fun onInterrupt() {
        Log.w(TAG, "IslandAccessibilityService interrupted by system.")
    }

    /**
     * Performs the Android global screenshot action (`minSdk = 29` >= API 28).
     * Returns true when handed off to the system screenshot handler, false otherwise.
     */
    fun performGlobalScreenshotAction(): Boolean {
        return try {
            performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to perform global screenshot action", e)
            false
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        Log.i(TAG, "IslandAccessibilityService unbinding. Cleaning up overlay window.")
        isRunning = false
        instance = null
        try {
            val controller = IslandOverlayController.getInstance(this)
            controller.detachAccessibilityOverlay(handOverToApplicationOverlay = true)
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching overlay during onUnbind", e)
        }

        // Restore system heads-up notifications only when no Dot Island overlay host remains active
        try {
            com.nothing.island.ai.notifications.SystemHeadsUpController(this)
                .restoreSystemHeadsUpIfNoHostActive(
                    isAccessibilityActive = false,
                    isOverlayServiceActive = IslandOverlayService.isRunning
                )
        } catch (e: Exception) {
            Log.w(TAG, "Failed to restore system heads-up on unbind", e)
        }

        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        Log.i(TAG, "IslandAccessibilityService destroying.")
        isRunning = false
        instance = null
        try {
            val controller = IslandOverlayController.getInstance(this)
            controller.detachAccessibilityOverlay(handOverToApplicationOverlay = true)
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching overlay during onDestroy", e)
        }
        super.onDestroy()
    }
}
