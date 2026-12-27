package com.nothing.island.ai.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.CallLog
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nothing.island.ai.telephony.CallLogFilter
import com.nothing.island.ai.telephony.DialerRepository
import com.nothing.island.ai.telephony.GroupedCallLogItem
import com.nothing.island.ai.ui.components.ContactAvatarView
import com.nothing.island.ai.ui.components.ContactDetailsSheet
import com.nothing.island.ai.ui.components.ContactEditorSheet
import com.nothing.island.ai.ui.components.IslandCard
import com.nothing.island.ai.ui.theme.LocalAppTheme
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * T9 Letter-to-Digit Matching Engine (pure & unit-testable across contacts + recents).
 */
object T9Matcher {
    private val T9_MAP = mapOf(
        'a' to '2', 'b' to '2', 'c' to '2',
        'd' to '3', 'e' to '3', 'f' to '3',
        'g' to '4', 'h' to '4', 'i' to '4',
        'j' to '5', 'k' to '5', 'l' to '5',
        'm' to '6', 'n' to '6', 'o' to '6',
        'p' to '7', 'q' to '7', 'r' to '7', 's' to '7',
        't' to '8', 'u' to '8', 'v' to '8',
        'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9',
    )

    fun toT9Digits(name: String): String = buildString {
        for (ch in name.lowercase()) {
            val digit = T9_MAP[ch]
            if (digit != null) append(digit)
        }
    }

    fun matches(contactName: String, contactNumber: String, digits: String): Boolean {
        val cleanDigits = digits.filter { it.isDigit() }
        if (cleanDigits.isEmpty()) return false

        val cleanNumber = contactNumber.filter { it.isDigit() }
        if (cleanNumber.contains(cleanDigits)) return true

        val nameT9 = toT9Digits(contactName)
        if (nameT9.contains(cleanDigits)) return true

        for (word in contactName.split(" ")) {
            val wordT9 = toT9Digits(word)
            if (wordT9.startsWith(cleanDigits)) return true
        }

        return false
    }

    /**
     * Matches digits against saved contacts first, then recent callers, deduplicated by normalized number.
     */
    fun matchDialCandidates(
        digits: String,
        contacts: List<ContactItem>,
        recents: List<CallLogItem>,
        limit: Int = 5,
    ): List<ContactItem> {
        val cleanDigits = digits.filter { it.isDigit() }
        if (cleanDigits.isEmpty()) return emptyList()

        val seenNumbers = HashSet<String>()
        val results = mutableListOf<ContactItem>()

        for (contact in contacts) {
            if (matches(contact.name, contact.number, cleanDigits)) {
                val key = DialerRepository.normalizeNumberForGrouping(contact.number)
                if (key.isEmpty() || seenNumbers.add(key)) {
                    results.add(contact)
                    if (results.size >= limit) return results
                }
            }
        }

        for (recent in recents) {
            val display = recent.name?.takeIf { it.isNotBlank() } ?: recent.number
            if (matches(display, recent.number, cleanDigits)) {
                val key = DialerRepository.normalizeNumberForGrouping(recent.number)
                if (key.isEmpty() || seenNumbers.add(key)) {
                    results.add(
                        ContactItem(
                            id = "recent_${recent.id}",
                            name = display,
                            number = recent.number,
                            typeLabel = "Recent",
                        ),
                    )
                    if (results.size >= limit) return results
                }
            }
        }

        return results
    }
}

data class LabeledPhone(
    val number: String,
    val label: String = "Mobile",
    val type: Int = 2,
)

data class CallLogItem(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val dateMs: Long,
    val durationSec: Long,
)

data class ContactItem(
    val id: String,
    val name: String,
    val number: String,
    val typeLabel: String = "Mobile",
    val extraNumbers: List<LabeledPhone> = emptyList(),
    val email: String? = null,
    val starred: Boolean = false,
    val photoUri: String? = null,
    val lookupKey: String? = null,
)

/**
 * Places an outgoing phone call directly via TelecomManager with fallback to ACTION_CALL.
 */
fun placeOutgoingCall(context: Context, number: String, onRequirePermission: () -> Unit) {
    val clean = number.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
    if (clean.isBlank()) return

    if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
        onRequirePermission()
        return
    }

    try {
        val telecom = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
        val uri = Uri.fromParts("tel", clean, null)
        telecom?.placeCall(uri, Bundle())
    } catch (_: Exception) {
        try {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$clean")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(dialIntent)
        }
    }
}

private data class ContactDetailsTarget(
    val contact: ContactItem?,
    val fallbackName: String?,
    val number: String,
)

/**
 * Unified iPhone-style Phone Screen with Recents (default), Contacts, and Keypad (with T9),
 * full caller photo management, contact editing, and LocalAppTheme support across all 5 App Themes.
 */
@Composable
fun PhoneDialerScreen(
    initialNumber: String? = null,
    initialTab: Int? = null,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasActiveCalls by com.nothing.island.ai.telephony.IslandInCallService.hasActiveCallsFlow.collectAsState()

    // 0: Recents (default unless launched with pre-filled number or tab), 1: Contacts, 2: Keypad
    var selectedTab by remember(initialNumber, initialTab) {
        mutableIntStateOf(initialTab ?: if (!initialNumber.isNullOrBlank()) 2 else 0)
    }
    var typedNumber by remember(initialNumber) { mutableStateOf(initialNumber.orEmpty()) }
    var recentsFilter by remember { mutableStateOf(CallLogFilter.ALL) }
    var refreshTrigger by remember { mutableIntStateOf(0) }

    var activeDetailsTarget by remember { mutableStateOf<ContactDetailsTarget?>(null) }
    var showCreateContactSheet by remember { mutableStateOf(false) }
    var createContactPrefillNumber by remember { mutableStateOf("") }

    var hasContactsPerm by remember {
        mutableStateOf(DialerRepository.hasReadContactsPermission(context))
    }
    var hasCallLogPerm by remember {
        mutableStateOf(DialerRepository.hasReadCallLogPermission(context))
    }

    val callPhoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && typedNumber.isNotBlank()) {
            placeOutgoingCall(context, typedNumber) {}
        }
    }
    val contactsPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasContactsPerm = granted
        refreshTrigger++
    }
    val callLogPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCallLogPerm = granted
        refreshTrigger++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasContactsPerm = DialerRepository.hasReadContactsPermission(context)
                hasCallLogPerm = DialerRepository.hasReadCallLogPermission(context)
                refreshTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var allContacts by remember { mutableStateOf<List<ContactItem>>(emptyList()) }
    LaunchedEffect(hasContactsPerm, refreshTrigger) {
        if (hasContactsPerm) {
            val loaded = withContext(Dispatchers.IO) { DialerRepository.loadContacts(context) }
            allContacts = loaded
        } else {
            allContacts = emptyList()
        }
    }

    var rawCallLogs by remember { mutableStateOf<List<CallLogItem>>(emptyList()) }
    LaunchedEffect(hasCallLogPerm, refreshTrigger) {
        if (hasCallLogPerm) {
            val loaded = withContext(Dispatchers.IO) { DialerRepository.loadCallLogs(context) }
            rawCallLogs = loaded
        } else {
            rawCallLogs = emptyList()
        }
    }

    val groupedCallLogs = remember(rawCallLogs, allContacts) {
        val grouped = DialerRepository.groupConsecutiveCallLogs(rawCallLogs)
        DialerRepository.enrichGroupedCallLogs(grouped, allContacts)
    }

    val favoriteContacts = remember(allContacts) {
        allContacts.filter { it.starred }.take(12)
    }

    val filteredCallLogs = remember(groupedCallLogs, recentsFilter) {
        DialerRepository.filterGroupedCallLogs(groupedCallLogs, recentsFilter)
    }

    val t9Matches = remember(typedNumber, allContacts, rawCallLogs) {
        T9Matcher.matchDialCandidates(typedNumber, allContacts, rawCallLogs, limit = 5)
    }

    fun openDetailsFor(number: String, fallbackName: String?, explicitContact: ContactItem? = null) {
        val norm = DialerRepository.normalizeNumberForGrouping(number)
        val matched = explicitContact ?: allContacts.firstOrNull { c ->
            DialerRepository.normalizeNumberForGrouping(c.number) == norm ||
                c.extraNumbers.any { DialerRepository.normalizeNumberForGrouping(it.number) == norm }
        }
        activeDetailsTarget = ContactDetailsTarget(
            contact = matched,
            fallbackName = fallbackName,
            number = number,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(appTheme.background)
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasActiveCalls) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(NothingSuccess.copy(alpha = 0.16f))
                    .border(1.dp, NothingSuccess.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .clickable {
                        val callIntent = Intent(context, com.nothing.island.ai.telephony.ActiveCallActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        runCatching { context.startActivity(callIntent) }
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "CALL IN PROGRESS",
                    color = NothingSuccess,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                )
                Text(
                    text = "RETURN TO CALL",
                    color = appTheme.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.SansSerif,
                )
            }
        }
        // Segmented Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(appTheme.elevatedSurface)
                    .border(1.dp, appTheme.divider, RoundedCornerShape(20.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf("RECENTS", "CONTACTS", "KEYPAD").forEachIndexed { index, title ->
                    val isSelected = selectedTab == index
                    val tabBg by animateColorAsState(
                        targetValue = if (isSelected) appTheme.cardSurface else Color.Transparent,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                        label = "tabBg",
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) appTheme.textPrimary else appTheme.textMuted,
                        label = "tabText",
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(tabBg)
                            .then(
                                if (isSelected) Modifier.border(1.dp, appTheme.divider, RoundedCornerShape(16.dp))
                                else Modifier,
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedTab = index
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            color = textColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = 0.8.sp,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                fadeIn(animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f)) togetherWith
                    fadeOut(animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f))
            },
            label = "tabTransition",
            modifier = Modifier.weight(1f),
        ) { tabIndex ->
            when (tabIndex) {
                0 -> RecentsTab(
                    callLogs = filteredCallLogs,
                    favorites = favoriteContacts,
                    selectedFilter = recentsFilter,
                    onFilterChange = { recentsFilter = it },
                    hasPermission = hasCallLogPerm,
                    onRequestPermission = { callLogPermLauncher.launch(Manifest.permission.READ_CALL_LOG) },
                    onCallNumber = { num ->
                        placeOutgoingCall(context, num) {
                            callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    },
                    onOpenDetails = { log ->
                        openDetailsFor(log.number, log.name)
                    },
                )
                1 -> ContactsTab(
                    contacts = allContacts,
                    hasPermission = hasContactsPerm,
                    onRequestPermission = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) },
                    onAddContact = {
                        createContactPrefillNumber = ""
                        showCreateContactSheet = true
                    },
                    onOpenContact = { contact ->
                        openDetailsFor(contact.number, contact.name, explicitContact = contact)
                    },
                    onCallNumber = { num ->
                        placeOutgoingCall(context, num) {
                            callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    },
                )
                2 -> KeypadTab(
                    typedNumber = typedNumber,
                    t9Matches = t9Matches,
                    onNumberChange = { typedNumber = it },
                    onCallClick = {
                        if (typedNumber.isNotBlank()) {
                            placeOutgoingCall(context, typedNumber) {
                                callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                            }
                        }
                    },
                    onAddNumberToContacts = {
                        createContactPrefillNumber = typedNumber
                        showCreateContactSheet = true
                    },
                    onSelectMatch = { match ->
                        typedNumber = match.number
                        placeOutgoingCall(context, match.number) {
                            callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    },
                    onInspectMatch = { match ->
                        val resolved = allContacts.firstOrNull { it.id == match.id }
                        openDetailsFor(match.number, match.name, explicitContact = resolved)
                    },
                )
            }
        }
    }

    activeDetailsTarget?.let { target ->
        val normTarget = DialerRepository.normalizeNumberForGrouping(target.number)
        val historyForNumber = remember(rawCallLogs, normTarget) {
            rawCallLogs.filter { DialerRepository.normalizeNumberForGrouping(it.number) == normTarget }
        }
        val latestContact = allContacts.firstOrNull { it.id == target.contact?.id } ?: target.contact
        ContactDetailsSheet(
            contact = latestContact,
            fallbackName = target.fallbackName,
            primaryNumber = target.number,
            callHistory = historyForNumber,
            onDismiss = { activeDetailsTarget = null },
            onCallNumber = { num ->
                placeOutgoingCall(context, num) {
                    callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                }
            },
            onContactsUpdated = {
                coroutineScope.launch {
                    refreshTrigger++
                }
            },
        )
    }

    if (showCreateContactSheet) {
        ContactEditorSheet(
            existingContact = null,
            prefillNumber = createContactPrefillNumber,
            onDismiss = { showCreateContactSheet = false },
            onSaved = {
                showCreateContactSheet = false
                refreshTrigger++
            },
        )
    }
}

@Composable
private fun RecentsTab(
    callLogs: List<GroupedCallLogItem>,
    favorites: List<ContactItem>,
    selectedFilter: CallLogFilter,
    onFilterChange: (CallLogFilter) -> Unit,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onCallNumber: (String) -> Unit,
    onOpenDetails: (GroupedCallLogItem) -> Unit,
) {
    val appTheme = LocalAppTheme.current
    val haptic = LocalHapticFeedback.current
    val missedRed = Color(0xFFD71920)

    if (!hasPermission) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            IslandCard(modifier = Modifier.padding(16.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "CALL HISTORY PERMISSION NEEDED",
                        color = appTheme.textPrimary,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Allow Dot Island to access call logs to display your recent calls and allow 1-tap call-back.",
                        color = appTheme.textSecondary,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(appTheme.accent)
                            .clickable { onRequestPermission() }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = "ALLOW ACCESS",
                            color = appTheme.onAccent,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (favorites.isNotEmpty()) {
            Text(
                text = "FAVORITES",
                color = appTheme.textMuted,
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                modifier = Modifier.padding(bottom = 6.dp),
            )
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(favorites, key = { it.id }) { fav ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCallNumber(fav.number)
                            }
                            .padding(vertical = 4.dp),
                    ) {
                        ContactAvatarView(
                            name = fav.name,
                            photoUri = fav.photoUri,
                            sizeDp = 42,
                            fontSizeSp = 15,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = fav.name.substringBefore(' ').ifBlank { fav.number },
                            color = appTheme.textPrimary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        // All | Missed filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(
                CallLogFilter.ALL to "ALL",
                CallLogFilter.MISSED to "MISSED",
            ).forEach { (filterOption, label) ->
                val active = selectedFilter == filterOption
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) appTheme.accent else appTheme.elevatedSurface)
                        .border(1.dp, if (active) appTheme.accent else appTheme.divider, RoundedCornerShape(14.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onFilterChange(filterOption)
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        color = if (active) appTheme.onAccent else appTheme.textSecondary,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        if (callLogs.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (selectedFilter == CallLogFilter.MISSED) "No missed calls." else "No recent call history.",
                    color = appTheme.textMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 84.dp),
            ) {
                items(callLogs, key = { "${it.id}_${it.count}" }) { log ->
                    val isMissed = log.type == CallLog.Calls.MISSED_TYPE
                    val (typeColor, typeGlyph) = when (log.type) {
                        CallLog.Calls.INCOMING_TYPE -> NothingSuccess to "↙"
                        CallLog.Calls.OUTGOING_TYPE -> appTheme.textPrimary to "↗"
                        CallLog.Calls.MISSED_TYPE -> missedRed to "✕"
                        CallLog.Calls.REJECTED_TYPE -> appTheme.textMuted to "⊘"
                        else -> appTheme.textSecondary to "☎"
                    }
                    val displayName = log.name?.takeIf { it.isNotBlank() } ?: log.number
                    val countSuffix = if (log.count > 1) " (${log.count})" else ""
                    val relTime = remember(log.dateMs) { DialerRepository.formatRelativeCallTime(log.dateMs) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(appTheme.cardSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onCallNumber(log.number)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            ContactAvatarView(
                                name = displayName,
                                photoUri = log.photoUri,
                                sizeDp = 38,
                                fontSizeSp = 13,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$displayName$countSuffix",
                                    color = if (isMissed) missedRed else appTheme.textPrimary,
                                    fontSize = 13.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = typeGlyph,
                                        color = typeColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = if (log.name.isNullOrBlank()) relTime else "${log.number} • $relTime",
                                        color = appTheme.textSecondary,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(appTheme.elevatedSurface)
                                .border(1.dp, appTheme.divider, CircleShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenDetails(log)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = "Call Info",
                                tint = appTheme.textSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactsTab(
    contacts: List<ContactItem>,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onAddContact: () -> Unit,
    onOpenContact: (ContactItem) -> Unit,
    onCallNumber: (String) -> Unit,
) {
    val appTheme = LocalAppTheme.current
    val haptic = LocalHapticFeedback.current
    var searchQuery by remember { mutableStateOf("") }

    val filteredContacts = remember(contacts, searchQuery) {
        if (searchQuery.isBlank()) contacts
        else contacts.filter { c ->
            c.name.contains(searchQuery, ignoreCase = true) ||
                c.number.contains(searchQuery) ||
                c.extraNumbers.any { it.number.contains(searchQuery) }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!hasPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IslandCard(modifier = Modifier.padding(16.dp)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "CONTACTS PERMISSION NEEDED",
                            color = appTheme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Allow Dot Island to access your contacts to search, edit caller photos, and place calls.",
                            color = appTheme.textSecondary,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(appTheme.accent)
                                .clickable { onRequestPermission() }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        ) {
                            Text(
                                text = "ALLOW ACCESS",
                                color = appTheme.onAccent,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            return
        }

        // Search bar + "+" Add Contact button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = "Search contacts...",
                        color = appTheme.textMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = appTheme.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = appTheme.textMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" },
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = appTheme.cardSurface,
                    unfocusedContainerColor = appTheme.cardSurface,
                    focusedBorderColor = appTheme.accent,
                    unfocusedBorderColor = appTheme.divider,
                    focusedTextColor = appTheme.textPrimary,
                    unfocusedTextColor = appTheme.textPrimary,
                ),
            )

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(appTheme.accent)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onAddContact()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add Contact",
                    tint = appTheme.onAccent,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        if (filteredContacts.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (searchQuery.isBlank()) "No contacts found." else "No contacts match '$searchQuery'.",
                    color = appTheme.textMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 84.dp),
            ) {
                items(filteredContacts, key = { "${it.id}_${it.number}" }) { contact ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(appTheme.cardSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenContact(contact)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            ContactAvatarView(
                                name = contact.name,
                                photoUri = contact.photoUri,
                                sizeDp = 40,
                                fontSizeSp = 14,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = contact.name,
                                        color = appTheme.textPrimary,
                                        fontSize = 13.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (contact.starred) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = "Favorite",
                                            tint = appTheme.accent,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "${contact.number} • ${contact.typeLabel}",
                                    color = appTheme.textSecondary,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(appTheme.elevatedSurface)
                                .border(1.dp, appTheme.divider, CircleShape)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCallNumber(contact.number)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = "Call Contact",
                                tint = NothingSuccess,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadTab(
    typedNumber: String,
    t9Matches: List<ContactItem>,
    onNumberChange: (String) -> Unit,
    onCallClick: () -> Unit,
    onAddNumberToContacts: () -> Unit,
    onSelectMatch: (ContactItem) -> Unit,
    onInspectMatch: (ContactItem) -> Unit,
) {
    val appTheme = LocalAppTheme.current
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 72.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // 1. Live T9 / Prefix Matches Bar (Contacts & Recents)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (t9Matches.isNotEmpty()) {
                val topMatch = t9Matches.first()
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(appTheme.cardSurface)
                        .border(1.dp, appTheme.divider, RoundedCornerShape(14.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMatch(topMatch)
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ContactAvatarView(
                        name = topMatch.name,
                        photoUri = topMatch.photoUri,
                        sizeDp = 24,
                        fontSizeSp = 10,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = topMatch.name,
                        color = appTheme.textPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = topMatch.number,
                        color = appTheme.textSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                    if (t9Matches.size > 1) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "+${t9Matches.size - 1}",
                            color = appTheme.accent,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Inspect Match",
                        tint = appTheme.textSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { onInspectMatch(topMatch) },
                    )
                }
            }
        }

        // 2. Number Readout + Save Contact / Backspace
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (typedNumber.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onAddNumberToContacts()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PersonAdd,
                        contentDescription = "Save Number",
                        tint = appTheme.accent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(36.dp))
            }

            Text(
                text = typedNumber.ifBlank { " " },
                color = appTheme.textPrimary,
                fontSize = if (typedNumber.length > 12) 24.sp else 32.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )

            if (typedNumber.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, CircleShape)
                        .combinedClickable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNumberChange(typedNumber.dropLast(1))
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onNumberChange("")
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                        contentDescription = "Backspace",
                        tint = appTheme.textPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(36.dp))
            }
        }

        // 3. Tactile 3x4 Circular Keypad
        val keys = listOf(
            listOf("1" to "", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to ""),
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            keys.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    row.forEach { (digit, letters) ->
                        KeypadButton(
                            digit = digit,
                            letters = letters,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNumberChange(typedNumber + digit)
                            },
                            onLongClick = {
                                if (digit == "0") {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onNumberChange(typedNumber + "+")
                                }
                            },
                        )
                    }
                }
            }
        }

        // 4. Prominent Call Button
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(NothingSuccess)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCallClick()
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Call,
                contentDescription = "Place Call",
                tint = Color.White,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KeypadButton(
    digit: String,
    letters: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
) {
    val appTheme = LocalAppTheme.current
    Box(
        modifier = Modifier
            .size(66.dp)
            .clip(CircleShape)
            .background(appTheme.cardSurface)
            .border(1.dp, appTheme.divider, CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = digit,
                color = appTheme.textPrimary,
                fontSize = 23.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
            if (letters.isNotBlank()) {
                Text(
                    text = letters,
                    color = appTheme.textMuted,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}
