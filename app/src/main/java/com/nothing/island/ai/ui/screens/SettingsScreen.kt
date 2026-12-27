package com.nothing.island.ai.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import com.nothing.island.ai.ui.components.NothingStepperSlider
import com.nothing.island.ai.ui.components.tactileClickable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nothing.island.ai.CutoutGeometry
import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.OverlayPermissionManager
import com.nothing.island.ai.data.IslandPreferencesRepository
import com.nothing.island.ai.notifications.IslandNotificationListenerService
import com.nothing.island.ai.telephony.CallRecordingManager
import com.nothing.island.ai.ui.components.CallRecordingsSheet
import com.nothing.island.ai.ui.components.CutoutTypeSegmentedSelector
import com.nothing.island.ai.ui.components.DefaultDialerRoleRow
import com.nothing.island.ai.ui.components.IslandCard
import com.nothing.island.ai.ui.components.ShizukuAutoSilenceCard
import com.nothing.island.ai.ui.components.NothingSwitch
import com.nothing.island.ai.ui.components.ProminentDisclosureDialog
import com.nothing.island.ai.ui.components.ProminentDisclosureType
import com.nothing.island.ai.ui.components.SectionHeader
import com.nothing.island.ai.ui.components.WaterdropDetectedBanner
import com.nothing.island.ai.ui.theme.LocalAppTheme
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.launch

data class InstalledAppItem(
    val categoryName: String,
    val packageName: String,
    val appLabel: String
)

/**
 * Clean Settings Screen
 *
 * Implements:
 * 1. App Permissions (Display Over Other Apps, Notification Access, Battery Optimization)
 * 2. Display & Touch Behaviour (Auto-Hide in Games, Haptic Feedback, Reduced Motion)
 * 3. Battery & Charging Alerts (Battery Intelligence, Auto-Expand on Plugged, Temp Warning)
 * 4. Replay Welcome Guide
 * 5. Version
 */
@Composable
fun SettingsScreen(
    geometry: CutoutGeometry? = null,
    onNavigateBack: () -> Unit = {},
    onReopenOnboarding: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val preferencesRepository = remember { IslandPreferencesRepository.getInstance(context) }
    val prefs by preferencesRepository.livePreferences.collectAsState()
    val batteryPrefs by preferencesRepository.liveBatteryPreferences.collectAsState()
    val callPrefs by preferencesRepository.liveCallPreferences.collectAsState()
    val recordingsList by CallRecordingManager.recordings.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val appTheme = LocalAppTheme.current

    var showRecordingsSheet by remember { mutableStateOf(false) }

    var activeDisclosure by remember { mutableStateOf<ProminentDisclosureType?>(null) }

    activeDisclosure?.let { type ->
        ProminentDisclosureDialog(
            type = type,
            onAcceptAndContinue = {
                activeDisclosure = null
                when (type) {
                    ProminentDisclosureType.NOTIFICATION_LISTENER -> {
                        context.startActivity(
                            com.nothing.island.ai.notifications.NotificationPermissionManager
                                .createNotificationAccessIntent(context)
                        )
                    }
                    ProminentDisclosureType.ACCESSIBILITY -> {
                        context.startActivity(OverlayPermissionManager.createAccessibilitySettingsIntent())
                    }
                }
            },
            onDecline = { activeDisclosure = null }
        )
    }

    // Live permission states
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasOverlay by remember { mutableStateOf(OverlayPermissionManager.hasOverlayPermission(context)) }
    var hasNotificationListener by remember { mutableStateOf(OverlayPermissionManager.hasNotificationListenerPermission(context)) }
    var hasContacts by remember { mutableStateOf(OverlayPermissionManager.hasContactsPermission(context)) }
    val isNotificationListenerConnected by IslandNotificationListenerService.connectionState.collectAsState()

    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    var isIgnoringBatteryOptimizations by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
            } else true
        )
    }

    var backupStatusMessage by remember { mutableStateOf<String?>(null) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = com.nothing.island.ai.data.SettingsBackupManager.exportToJson(prefs, batteryPrefs)
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(json.toByteArray(Charsets.UTF_8))
                }
                backupStatusMessage = "Settings exported locally."
            } catch (_: Exception) {
                backupStatusMessage = "Could not export settings."
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val maxBackupBytes = 256 * 1024
                val boundedBytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArray(maxBackupBytes + 1)
                    var totalRead = 0
                    while (totalRead < buffer.size) {
                        val n = stream.read(buffer, totalRead, buffer.size - totalRead)
                        if (n <= 0) break
                        totalRead += n
                    }
                    if (totalRead > maxBackupBytes) null else buffer.copyOf(totalRead)
                }
                if (boundedBytes == null) {
                    backupStatusMessage = "Backup file is too large or unreadable (max 256 KB)."
                } else {
                    val raw = String(boundedBytes, Charsets.UTF_8)
                    val parsed = com.nothing.island.ai.data.SettingsBackupManager.parseFromJson(raw)
                    if (parsed != null) {
                        coroutineScope.launch {
                            preferencesRepository.applyBackup(parsed)
                            backupStatusMessage = "Settings restored."
                        }
                    } else {
                        backupStatusMessage = "Invalid Dot Island backup file."
                    }
                }
            } catch (_: Exception) {
                backupStatusMessage = "Could not read selected file."
            }
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val resolved = granted || OverlayPermissionManager.hasContactsPermission(context)
        hasContacts = resolved
        if (!resolved) {
            runCatching {
                context.startActivity(OverlayPermissionManager.createAppDetailsSettingsIntent(context))
            }
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            coroutineScope.launch {
                preferencesRepository.updateCallPreferences(callPrefs.copy(callRecordingOptIn = true))
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlay = OverlayPermissionManager.hasOverlayPermission(context)
                hasNotificationListener = OverlayPermissionManager.hasNotificationListenerPermission(context)
                hasContacts = OverlayPermissionManager.hasContactsPermission(context)
                isIgnoringBatteryOptimizations = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
                } else true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(appTheme.background)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(appTheme.accent)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "SETTINGS",
                        color = appTheme.textPrimary,
                        fontSize = 18.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                }
                Text(
                    text = "PREFERENCES & PERMISSIONS",
                    color = appTheme.textMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(appTheme.elevatedSurface)
                    .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onNavigateBack()
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "DONE",
                    color = appTheme.textPrimary,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 1. APP PERMISSIONS
        SectionHeader(
            title = "APP PERMISSIONS",
            badgeText = "REQUIRED",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Overlay Permission
                PermissionRow(
                    title = "Display Over Other Apps",
                    subtitle = "Required to anchor the floating pill over applications",
                    isGranted = hasOverlay,
                    onGrant = {
                        val intent = OverlayPermissionManager.createOverlayPermissionIntent(context)
                        context.startActivity(intent)
                    }
                )

                // Notification & Music Access
                PermissionRow(
                    title = "Notification & Music Access",
                    subtitle = if (isNotificationListenerConnected) "Connected — alerts and media active" else "Allows reading incoming alerts and music metadata",
                    isGranted = hasNotificationListener,
                    onGrant = {
                        activeDisclosure = ProminentDisclosureType.NOTIFICATION_LISTENER
                    }
                )

                // Battery Optimization
                PermissionRow(
                    title = "Battery Optimization Exemption",
                    subtitle = "Prevents system background termination during sleep",
                    isGranted = isIgnoringBatteryOptimizations,
                    onGrant = {
                        OverlayPermissionManager.launchBatteryOptimizationSettings(context)
                    }
                )

                // Contacts Access
                PermissionRow(
                    title = "Contacts Access",
                    subtitle = if (hasContacts) "Granted — saved caller names & photos active" else "Shows saved contact names & photos on incoming, active, and missed calls",
                    isGranted = hasContacts,
                    onGrant = {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 2. PHONE CALLS & DIALER
        SectionHeader(
            title = "PHONE CALLS",
            badgeText = "DIALER",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                DefaultDialerRoleRow()
                SettingToggleRow(
                    title = "Silent Call Recording (Opt-In)",
                    subtitle = "Show Record button on Call Card. Records audio locally with no announcement beep.",
                    checked = callPrefs.callRecordingOptIn,
                    onCheckedChange = { enabled ->
                        if (enabled && !CallRecordingManager.hasRecordPermission(context)) {
                            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            coroutineScope.launch {
                                preferencesRepository.updateCallPreferences(
                                    callPrefs.copy(callRecordingOptIn = enabled)
                                )
                            }
                        }
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                        .clickable {
                            CallRecordingManager.refreshRecordings(context)
                            showRecordingsSheet = true
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Saved Call Recordings",
                            color = appTheme.textPrimary,
                            fontSize = 12.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Play, share, or delete clips (${recordingsList.size})",
                            color = appTheme.textSecondary,
                            fontSize = 10.5.sp
                        )
                    }
                    Text(
                        text = "OPEN",
                        color = appTheme.accent,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (showRecordingsSheet) {
            CallRecordingsSheet(onDismiss = { showRecordingsSheet = false })
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 3. AUTO-SILENCE SYSTEM POP-UPS (OPTIONAL)
        SectionHeader(
            title = "AUTO-SILENCE POP-UPS",
            badgeText = "OPTIONAL",
            badgeColor = NothingSuccess
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            ShizukuAutoSilenceCard(initiallyExpanded = true)
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 4. DISPLAY & TOUCH BEHAVIOUR
        SectionHeader(
            title = "DISPLAY & TOUCH",
            badgeText = "EXPERIENCE",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Display Cutout Geometry",
                    color = appTheme.textPrimary,
                    fontSize = 13.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                CutoutTypeSegmentedSelector(
                    selected = prefs.cutoutType,
                    onSelect = { selectedType ->
                        coroutineScope.launch {
                            preferencesRepository.applyCutoutPreset(selectedType)
                        }
                    },
                )
                WaterdropDetectedBanner(
                    visible = geometry?.detectedCutoutType == CutoutType.WATERDROP &&
                        prefs.cutoutType != CutoutType.WATERDROP &&
                        !prefs.waterdropPromptDismissed,
                    onApply = {
                        coroutineScope.launch {
                            preferencesRepository.applyCutoutPreset(CutoutType.WATERDROP)
                        }
                    },
                    onDismiss = {
                        coroutineScope.launch {
                            preferencesRepository.dismissWaterdropPrompt()
                        }
                    },
                )

                // Expanded Card U-Notch Cutout
                SettingToggleRow(
                    title = "Expanded Card U-Notch",
                    subtitle = "Carves a top bezel U-notch cutout on expanded cards so content clears your front camera.",
                    checked = prefs.isCameraCutoutEnabled,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateCameraCutoutEnabled(isChecked)
                        }
                    }
                )

                AnimatedVisibility(
                    visible = prefs.isCameraCutoutEnabled,
                    enter = expandVertically(animationSpec = spring(dampingRatio = 0.78f, stiffness = 380f)) + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    val formattedNotchX = if (prefs.expandedOffsetX > 0f) {
                        "+${prefs.expandedOffsetX.toInt()} DP"
                    } else {
                        "${prefs.expandedOffsetX.toInt()} DP"
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        NothingStepperSlider(
                            value = prefs.expandedOffsetX,
                            onValueChange = { nextOffset ->
                                preferencesRepository.updateLiveCalibration(expandedOffsetX = nextOffset)
                                coroutineScope.launch { preferencesRepository.persistCurrentCalibration() }
                            },
                            valueRange = -60f..60f,
                            stepSize = 1f,
                            label = "U-Notch Alignment (X)",
                            formattedValue = formattedNotchX,
                        )
                        NothingStepperSlider(
                            value = prefs.expandedNotchWidth,
                            onValueChange = { nextWidth ->
                                preferencesRepository.updateLiveCalibration(expandedNotchWidth = nextWidth)
                                coroutineScope.launch { preferencesRepository.persistCurrentCalibration() }
                            },
                            valueRange = 24f..64f,
                            stepSize = 1f,
                            label = "U-Notch Width",
                            formattedValue = "${prefs.expandedNotchWidth.toInt()} DP",
                        )
                        NothingStepperSlider(
                            value = prefs.expandedNotchDepth,
                            onValueChange = { nextDepth ->
                                preferencesRepository.updateLiveCalibration(expandedNotchDepth = nextDepth)
                                coroutineScope.launch { preferencesRepository.persistCurrentCalibration() }
                            },
                            valueRange = 16f..48f,
                            stepSize = 1f,
                            label = "U-Notch Depth",
                            formattedValue = "${prefs.expandedNotchDepth.toInt()} DP",
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(appTheme.background)
                                .border(1.dp, appTheme.divider, RoundedCornerShape(8.dp))
                                .tactileClickable(pressedScale = 0.96f, hapticFeedback = true) {
                                    coroutineScope.launch {
                                        preferencesRepository.resetExpandedCalibration()
                                    }
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "↺ CENTER & RESET U-NOTCH",
                                color = appTheme.textPrimary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Hide in Fullscreen Games + Priority Breakthrough Controls
                SettingToggleRow(
                    title = "Hide in Fullscreen Games",
                    subtitle = "Hides ambient music, battery, and idle pills during games or landscape fullscreen apps.",
                    checked = prefs.autoHideInGames,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateAutoHideInGames(isChecked)
                        }
                    }
                )

                AnimatedVisibility(
                    visible = prefs.autoHideInGames,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SettingToggleRow(
                            title = "Allow Calls in Games",
                            subtitle = "Incoming, active, and VoIP calls break through game auto-hide.",
                            checked = prefs.allowCallsInGames,
                            onCheckedChange = { isChecked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                coroutineScope.launch {
                                    preferencesRepository.updateAllowCallsInGames(isChecked)
                                }
                            }
                        )
                        SettingToggleRow(
                            title = "Allow Priority Messages in Games",
                            subtitle = "High-priority chats, starred contacts, alarms, and OTP alerts break through game mode.",
                            checked = prefs.allowPriorityMessagesInGames,
                            onCheckedChange = { isChecked ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                coroutineScope.launch {
                                    preferencesRepository.updateAllowPriorityMessagesInGames(isChecked)
                                }
                            }
                        )
                    }
                }

                // Haptic Feedback
                SettingToggleRow(
                    title = "Haptic Vibration Feedback",
                    subtitle = "Subtle tactile vibration feedback when interacting with island pills and controls.",
                    checked = prefs.hapticFeedbackEnabled,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateHapticFeedback(isChecked)
                        }
                    }
                )

                // Reduced Motion
                SettingToggleRow(
                    title = "Reduced Motion Animations",
                    subtitle = "Simplifies transition dynamics from spring physics to subtle fades to conserve battery.",
                    checked = prefs.reducedMotionEnabled,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateReducedMotion(isChecked)
                        }
                    }
                )

                // Screen Capture Protection (Opt-In FLAG_SECURE)
                SettingToggleRow(
                    title = "Screen Capture Protection",
                    subtitle = "Blocks screenshots, screen recording, and Recents thumbnails in app & active call screens.",
                    checked = prefs.secureScreenEnabled,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateSecureScreenEnabled(isChecked)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 3. BATTERY & CHARGING ALERTS
        SectionHeader(
            title = "BATTERY & CHARGING ALERTS",
            badgeText = "SMART",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingToggleRow(
                    title = "Battery & Charging Intelligence",
                    subtitle = "Dynamic battery status, charging animations, and low-power notifications.",
                    checked = batteryPrefs.enabled,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateBatteryEnabled(isChecked)
                        }
                    }
                )

                SettingToggleRow(
                    title = "Auto-Expand on Plugged In",
                    subtitle = "Open Dot Island charging intelligence card automatically when charger is connected.",
                    checked = batteryPrefs.autoExpandOnPlugged,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateBatteryAutoExpandOnPlugged(isChecked)
                        }
                    }
                )

                SettingToggleRow(
                    title = "Temperature Safety Warning",
                    subtitle = "Show urgent safety alert on the island if battery temperature exceeds 45°C.",
                    checked = batteryPrefs.temperatureWarningEnabled,
                    onCheckedChange = { isChecked ->
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        coroutineScope.launch {
                            preferencesRepository.updateBatteryTempWarningEnabled(isChecked)
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 4. REPLAY WELCOME GUIDE
        SectionHeader(
            title = "ONBOARDING & SETUP",
            badgeText = "GUIDE",
            badgeColor = appTheme.accent
        )
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Replay Welcome Guide",
                        color = appTheme.textPrimary,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Step through the 15-second setup guide and permission checker again.",
                        color = appTheme.textSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, RoundedCornerShape(8.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onReopenOnboarding()
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "REPLAY",
                        color = appTheme.textPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 4.5 BACKUP & RESTORE
        SectionHeader(title = "BACKUP & RESTORE")
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Export or restore your notch alignment, themes, companion, and toggles to a local JSON file.",
                    color = appTheme.textSecondary,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(8.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                exportBackupLauncher.launch("dot-island-backup.json")
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "EXPORT JSON",
                            color = appTheme.textPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(appTheme.accent)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "IMPORT JSON",
                            color = appTheme.onAccent,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                backupStatusMessage?.let { statusMsg ->
                    Text(
                        text = statusMsg,
                        color = appTheme.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // 5. VERSION & PRIVACY
        SectionHeader(title = "ABOUT DOT ISLAND")
        Spacer(modifier = Modifier.height(6.dp))

        IslandCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dot Island v1.4.2",
                        color = appTheme.textPrimary,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "OFFLINE ONLY",
                            color = NothingSuccess,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Text(
                    text = "Smart dynamic camera punch-hole island for Android. Designed with Apple-grade spring physics, Nothing industrial dot aesthetics, and zero internet permissions.",
                    color = appTheme.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "100% On-Device • Zero Analytics",
                        color = appTheme.textMuted,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val appTheme = LocalAppTheme.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .tactileClickable(pressedScale = 0.985f, hapticFeedback = true) {
                onCheckedChange(!checked)
            }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = appTheme.textPrimary,
                fontSize = 13.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = appTheme.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.sp
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        NothingSwitch(
            checked = checked,
            onCheckedChange = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onCheckedChange(it)
            }
        )
    }
}

@Composable
private fun PermissionRow(
    title: String,
    subtitle: String,
    isGranted: Boolean,
    onGrant: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val appTheme = LocalAppTheme.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = appTheme.textPrimary,
                    fontSize = 13.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
                if (isGranted) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "✓",
                        color = NothingSuccess,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = appTheme.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.sp
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isGranted) appTheme.elevatedSurface else appTheme.accent)
                .border(
                    1.dp,
                    if (isGranted) NothingSuccess.copy(alpha = 0.5f) else appTheme.accent,
                    RoundedCornerShape(8.dp)
                )
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (!isGranted) {
                        onGrant()
                    }
                }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isGranted) "ALLOWED" else "GRANT",
                color = if (isGranted) NothingSuccess else appTheme.onAccent,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
    }
}
