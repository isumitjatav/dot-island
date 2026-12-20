package com.nothing.island.ai.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nothing.island.ai.IslandAccessibilityService
import com.nothing.island.ai.IslandOverlayService
import com.nothing.island.ai.data.IslandPreferencesRepository
import com.nothing.island.ai.notifications.SystemHeadsUpController
import com.nothing.island.ai.ui.theme.LocalAppTheme
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
private const val SHIZUKU_PLAY_STORE_WEB = "https://play.google.com/store/apps/details?id=$SHIZUKU_PACKAGE"
private const val SHIZUKU_VIDEO_GUIDE_URL = "https://www.youtube.com/results?search_query=how+to+setup+shizuku+wireless+debugging"

/**
 * Checks if the Shizuku manager package is installed on the device.
 */
fun isShizukuInstalled(context: Context): Boolean {
    return try {
        context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0) != null
    } catch (_: Exception) {
        false
    }
}

/**
 * Checks if the Shizuku server binder is responsive via content provider.
 */
fun isShizukuRunning(context: Context): Boolean {
    return try {
        val uri = Uri.parse("content://$SHIZUKU_PACKAGE.provider")
        val bundle = context.contentResolver.call(uri, "sendBinder", null, null)
        bundle != null
    } catch (_: Exception) {
        false
    }
}

/**
 * Attempts to invoke Shizuku's IPC binder or opens Shizuku to grant WRITE_SECURE_SETTINGS.
 */
fun requestShizukuGrant(context: Context) {
    try {
        val uri = Uri.parse("content://$SHIZUKU_PACKAGE.provider")
        val bundle = context.contentResolver.call(uri, "sendBinder", null, null)
        val binder: IBinder? = bundle?.getBinder("moe.shizuku.privileged.api.intent.extra.BINDER")

        if (binder != null && binder.isBinderAlive) {
            // Shizuku binder is alive: execute pm grant via parcel transaction if possible
            val data = android.os.Parcel.obtain()
            val reply = android.os.Parcel.obtain()
            try {
                data.writeInterfaceToken("moe.shizuku.server.IShizukuService")
                data.writeArray(arrayOf("pm", "grant", context.packageName, android.Manifest.permission.WRITE_SECURE_SETTINGS))
                // Transact fallback: if direct binder call isn't granted, launch Shizuku app
                binder.transact(IBinder.FIRST_CALL_TRANSACTION, data, reply, 0)
            } catch (_: Exception) {
                // Fallback to opening Shizuku
            } finally {
                data.recycle()
                reply.recycle()
            }
        }
    } catch (_: Exception) {
        // Fallback
    }

    // Always ensure user is taken to Shizuku to start or authorize if permission isn't held yet
    val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launchIntent)
    } else {
        openShizukuStorePage(context)
    }
}

/**
 * Opens Shizuku on the Google Play Store (falling back to browser).
 */
fun openShizukuStorePage(context: Context) {
    try {
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PACKAGE")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(marketIntent)
    } catch (_: Exception) {
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_PLAY_STORE_WEB)).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(webIntent)
    }
}

/**
 * Opens the external video guide in YouTube or Browser.
 * Zero INTERNET permission required because an external app handles the intent.
 */
fun openShizukuVideoGuide(context: Context) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_VIDEO_GUIDE_URL)).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK
    }
    context.startActivity(intent)
}

/**
 * Collapsible Nothing-styled card offering simple, plain-English instructions
 * for auto-silencing duplicate system heads-up banners using Shizuku.
 */
@Composable
fun ShizukuAutoSilenceCard(
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val headsUpController = remember { SystemHeadsUpController(context) }
    val preferencesRepository = remember { IslandPreferencesRepository.getInstance(context) }
    var hasSecurePerm by remember { mutableStateOf(headsUpController.hasSecureSettingsPermission()) }
    var isMutedLive by remember { mutableStateOf(hasSecurePerm && headsUpController.isSystemHeadsUpMuted()) }
    var isInstalled by remember { mutableStateOf(isShizukuInstalled(context)) }
    var isRunning by remember { mutableStateOf(isShizukuRunning(context)) }

    var isExpanded by remember { mutableStateOf(initiallyExpanded || !hasSecurePerm) }

    LaunchedEffect(Unit) {
        if (hasSecurePerm) {
            val desired = preferencesRepository.resolveDesiredAutoSilenceSystemPopups(
                hasSecurePermission = true,
                isSystemCurrentlyMuted = headsUpController.isSystemHeadsUpMuted()
            )
            if (desired && (IslandAccessibilityService.isRunning || IslandOverlayService.isRunning)) {
                withContext(Dispatchers.IO) {
                    headsUpController.syncDesiredMuteState(true)
                }
            }
            isMutedLive = headsUpController.isSystemHeadsUpMuted()
        }
    }

    // Live update on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasSecurePerm = headsUpController.hasSecureSettingsPermission()
                isMutedLive = hasSecurePerm && headsUpController.isSystemHeadsUpMuted()
                isInstalled = isShizukuInstalled(context)
                isRunning = isShizukuRunning(context)
                if (hasSecurePerm) {
                    coroutineScope.launch {
                        val desired = preferencesRepository.resolveDesiredAutoSilenceSystemPopups(
                            hasSecurePermission = true,
                            isSystemCurrentlyMuted = headsUpController.isSystemHeadsUpMuted()
                        )
                        if (desired && (IslandAccessibilityService.isRunning || IslandOverlayService.isRunning)) {
                            withContext(Dispatchers.IO) {
                                headsUpController.syncDesiredMuteState(true)
                            }
                            isMutedLive = headsUpController.isSystemHeadsUpMuted()
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = tween(180),
        label = "shizukuChevron"
    )

    val appTheme = LocalAppTheme.current
    val cardBorderColor by animateColorAsState(
        targetValue = if (hasSecurePerm) NothingSuccess.copy(alpha = 0.35f) else appTheme.divider,
        animationSpec = tween(180),
        label = "shizukuBorder"
    )

    IslandCard(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Header Row (Clickable to expand/collapse)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isExpanded = !isExpanded
                    }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (hasSecurePerm) NothingSuccess else appTheme.accent)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Auto-Silence System Pop-ups",
                            color = appTheme.textPrimary,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (hasSecurePerm) {
                            "Enabled · System duplicate popups automatically silenced"
                        } else {
                            "Optional · Stop duplicate banners using Shizuku (no root or PC required)"
                        },
                        color = appTheme.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "▼",
                        color = appTheme.textPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.rotate(chevronRotation)
                    )
                }
            }

            // Collapsible Content
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    if (hasSecurePerm) {
                        // 1. LIVE HEADS-UP TOGGLE
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(appTheme.background)
                                .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mute System Heads-Up Banners",
                                    color = appTheme.textPrimary,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (isMutedLive) {
                                        "Only Dot Island shows popup alerts. System banners are silenced."
                                    } else {
                                        "System popups are visible alongside Dot Island."
                                    },
                                    color = appTheme.textSecondary,
                                    fontSize = 11.5.sp,
                                    lineHeight = 15.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            NothingSwitch(
                                checked = isMutedLive,
                                onCheckedChange = { isChecked ->
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    coroutineScope.launch {
                                        val success = withContext(Dispatchers.IO) {
                                            headsUpController.setSystemHeadsUpMuted(isChecked)
                                        }
                                        if (success) {
                                            preferencesRepository.updateAutoSilenceSystemPopups(isChecked)
                                            isMutedLive = headsUpController.isSystemHeadsUpMuted()
                                        }
                                    }
                                }
                            )
                        }
                    } else {
                        // 2. STATUS & GRANT ACTION (WHEN PERMISSION NOT GRANTED YET)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(appTheme.background)
                                .border(1.dp, cardBorderColor, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Shizuku Status",
                                    color = appTheme.textMuted,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 1.sp
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = when {
                                        isInstalled && isRunning -> "Shizuku Running & Ready"
                                        isInstalled -> "Shizuku Installed (Tap to Start)"
                                        else -> "Shizuku Not Installed"
                                    },
                                    color = if (isInstalled && isRunning) NothingSuccess else appTheme.textPrimary,
                                    fontSize = 13.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Spacer(modifier = Modifier.width(8.dp))

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isInstalled && isRunning) appTheme.accent else appTheme.elevatedSurface)
                                    .border(1.dp, appTheme.divider, RoundedCornerShape(8.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        requestShizukuGrant(context)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isInstalled && isRunning) "GRANT" else "OPEN SHIZUKU",
                                    color = if (isInstalled && isRunning) appTheme.onAccent else appTheme.textPrimary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // 3. 4-STEP PLAIN-ENGLISH WALKTHROUGH
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(appTheme.elevatedSurface)
                                .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "HOW TO SETUP (4 EASY STEPS)",
                                color = appTheme.textMuted,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )

                            WalkthroughStepRow(
                                stepNumber = "1",
                                title = "Install Shizuku",
                                description = "Download Shizuku from the Google Play Store (free, open source)."
                            )
                            WalkthroughStepRow(
                                stepNumber = "2",
                                title = "Enable Wireless Debugging",
                                description = "Open phone Developer Options, enable Wireless Debugging, and pair with Shizuku."
                            )
                            WalkthroughStepRow(
                                stepNumber = "3",
                                title = "Tap Start in Shizuku",
                                description = "In the Shizuku app, tap 'Start' under Wireless Debugging until it says 'Shizuku is running'."
                            )
                            WalkthroughStepRow(
                                stepNumber = "4",
                                title = "Tap Grant in Dot Island",
                                description = "Return here and tap 'Grant' above to automatically silence duplicate banners."
                            )
                        }

                        // 4. ACTION BUTTONS: OPEN SHIZUKU & WATCH VIDEO GUIDE
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Open Shizuku Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(appTheme.elevatedSurface)
                                    .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        if (isInstalled) {
                                            val launchIntent = context.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
                                            if (launchIntent != null) {
                                                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                context.startActivity(launchIntent)
                                            } else {
                                                openShizukuStorePage(context)
                                            }
                                        } else {
                                            openShizukuStorePage(context)
                                        }
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isInstalled) "Open Shizuku" else "Get Shizuku",
                                    color = appTheme.textPrimary,
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            // Watch Video Guide Button
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(appTheme.elevatedSurface)
                                    .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        openShizukuVideoGuide(context)
                                    }
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "▶  ",
                                        color = appTheme.accent,
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        text = "Watch Video Guide",
                                        color = appTheme.textPrimary,
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // 5. OPTIONAL ONE-TAP ADB COMMAND FOR PC SETUP WITHOUT SHIZUKU
                        var copiedAdb by remember { mutableStateOf(false) }
                        val adbCmd = "adb shell pm grant com.nothing.island.ai android.permission.WRITE_SECURE_SETTINGS"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(appTheme.background)
                                .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "OR GRANT VIA PC ADB (NO SHIZUKU APP)",
                                    color = appTheme.textMuted,
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = adbCmd,
                                    color = appTheme.textSecondary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 14.sp
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (copiedAdb) NothingSuccess.copy(alpha = 0.2f) else appTheme.elevatedSurface)
                                    .border(
                                        1.dp,
                                        if (copiedAdb) NothingSuccess else appTheme.divider,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Dot Island ADB Grant", adbCmd))
                                        copiedAdb = true
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (copiedAdb) "COPIED" else "COPY",
                                    color = if (copiedAdb) NothingSuccess else appTheme.textPrimary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalkthroughStepRow(
    stepNumber: String,
    title: String,
    description: String
) {
    val appTheme = LocalAppTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(appTheme.background)
                .border(1.dp, appTheme.divider, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stepNumber,
                color = appTheme.textPrimary,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column {
            Text(
                text = title,
                color = appTheme.textPrimary,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                color = appTheme.textSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
