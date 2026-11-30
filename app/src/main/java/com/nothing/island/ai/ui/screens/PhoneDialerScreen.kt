package com.nothing.island.ai.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.nothing.island.ai.ui.components.IslandCard
import com.nothing.island.ai.ui.theme.NothingDivider
import com.nothing.island.ai.ui.theme.NothingElevatedSurface
import com.nothing.island.ai.ui.theme.NothingMutedText
import com.nothing.island.ai.ui.theme.NothingPrimaryAccent
import com.nothing.island.ai.ui.theme.NothingPrimaryBackground
import com.nothing.island.ai.ui.theme.NothingPrimaryText
import com.nothing.island.ai.ui.theme.NothingSecondaryText
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * T9 Letter-to-Digit Matching Engine.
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
        'w' to '9', 'x' to '9', 'y' to '9', 'z' to '9'
    )

    fun toT9Digits(name: String): String {
        return buildString {
            for (ch in name.lowercase()) {
                val digit = T9_MAP[ch]
                if (digit != null) {
                    append(digit)
                }
            }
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
}

data class CallLogItem(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val dateMs: Long,
    val durationSec: Long
)

data class ContactItem(
    val id: String,
    val name: String,
    val number: String,
    val typeLabel: String = "Mobile"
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

/**
 * Consumer-grade Nothing OS Phone & Contacts screen featuring Keypad with T9 search,
 * Recent call history, and full Contacts browser with 1-tap calling.
 */
@Composable
fun PhoneDialerScreen(
    initialNumber: String? = null,
    onNavigateBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) } // 0: Keypad, 1: Recents, 2: Contacts
    var typedNumber by remember { mutableStateOf(initialNumber.orEmpty()) }

    var hasCallPhonePerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED)
    }
    var hasContactsPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
    }
    var hasCallLogPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED)
    }

    val callPhoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCallPhonePerm = granted
        if (granted && typedNumber.isNotBlank()) {
            placeOutgoingCall(context, typedNumber) {}
        }
    }

    val contactsPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasContactsPerm = granted
    }

    val callLogPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCallLogPerm = granted
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasCallPhonePerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
                hasContactsPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                hasCallLogPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Load contacts in background
    var allContacts by remember { mutableStateOf<List<ContactItem>>(emptyList()) }
    LaunchedEffect(hasContactsPerm) {
        if (hasContactsPerm) {
            withContext(Dispatchers.IO) {
                val list = mutableListOf<ContactItem>()
                try {
                    val cursor = context.contentResolver.query(
                        ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        arrayOf(
                            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                            ContactsContract.CommonDataKinds.Phone.NUMBER,
                            ContactsContract.CommonDataKinds.Phone.TYPE
                        ),
                        null,
                        null,
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY + " ASC"
                    )
                    cursor?.use { c ->
                        val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                        val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                        val idIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                        while (c.moveToNext()) {
                            val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty() else ""
                            val num = if (numIdx >= 0) c.getString(numIdx).orEmpty() else ""
                            val id = if (idIdx >= 0) c.getString(idIdx).orEmpty() else ""
                            if (num.isNotBlank()) {
                                list.add(ContactItem(id = id, name = name.ifBlank { num }, number = num))
                            }
                        }
                    }
                } catch (_: Exception) {}
                withContext(Dispatchers.Main) {
                    allContacts = list.distinctBy { it.number.filter { ch -> ch.isDigit() } }
                }
            }
        }
    }

    // Load call log in background
    var allCallLogs by remember { mutableStateOf<List<CallLogItem>>(emptyList()) }
    LaunchedEffect(hasCallLogPerm, selectedTab) {
        if (hasCallLogPerm && selectedTab == 1) {
            withContext(Dispatchers.IO) {
                val list = mutableListOf<CallLogItem>()
                try {
                    val cursor = context.contentResolver.query(
                        CallLog.Calls.CONTENT_URI,
                        arrayOf(
                            CallLog.Calls._ID,
                            CallLog.Calls.NUMBER,
                            CallLog.Calls.CACHED_NAME,
                            CallLog.Calls.TYPE,
                            CallLog.Calls.DATE,
                            CallLog.Calls.DURATION
                        ),
                        null,
                        null,
                        CallLog.Calls.DATE + " DESC LIMIT 60"
                    )
                    cursor?.use { c ->
                        val idIdx = c.getColumnIndex(CallLog.Calls._ID)
                        val numIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                        val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
                        val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                        val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
                        val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
                        while (c.moveToNext()) {
                            list.add(
                                CallLogItem(
                                    id = if (idIdx >= 0) c.getLong(idIdx) else 0L,
                                    number = if (numIdx >= 0) c.getString(numIdx).orEmpty() else "",
                                    name = if (nameIdx >= 0) c.getString(nameIdx) else null,
                                    type = if (typeIdx >= 0) c.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE,
                                    dateMs = if (dateIdx >= 0) c.getLong(dateIdx) else 0L,
                                    durationSec = if (durIdx >= 0) c.getLong(durIdx) else 0L
                                )
                            )
                        }
                    }
                } catch (_: Exception) {}
                withContext(Dispatchers.Main) {
                    allCallLogs = list
                }
            }
        }
    }

    // Live T9 matches
    val t9Matches = remember(typedNumber, allContacts) {
        if (typedNumber.isBlank()) emptyList()
        else allContacts.filter { T9Matcher.matches(it.name, it.number, typedNumber) }.take(5)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(NothingPrimaryBackground)
            .statusBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Top Navigation Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Liquid Glass 3-Segment Switcher
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(NothingElevatedSurface)
                    .border(1.dp, NothingDivider, RoundedCornerShape(20.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("KEYPAD", "RECENTS", "CONTACTS").forEachIndexed { index, title ->
                    val isSelected = selectedTab == index
                    val tabBg by animateColorAsState(
                        targetValue = if (isSelected) NothingPrimaryBackground else Color.Transparent,
                        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
                        label = "tabBg"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (isSelected) NothingPrimaryText else NothingMutedText,
                        label = "tabText"
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(tabBg)
                            .then(
                                if (isSelected) Modifier.border(1.dp, NothingDivider, RoundedCornerShape(16.dp))
                                else Modifier
                            )
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                selectedTab = index
                            }
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = title,
                            color = textColor,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            letterSpacing = 0.8.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Content Area with fluid spring transition
        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                fadeIn(animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f)) togetherWith
                        fadeOut(animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f))
            },
            label = "tabTransition",
            modifier = Modifier.weight(1f)
        ) { tabIndex ->
            when (tabIndex) {
                0 -> KeypadTab(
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
                    onSelectMatch = { match ->
                        typedNumber = match.number
                        placeOutgoingCall(context, match.number) {
                            callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    }
                )
                1 -> RecentsTab(
                    callLogs = allCallLogs,
                    hasPermission = hasCallLogPerm,
                    onRequestPermission = { callLogPermLauncher.launch(Manifest.permission.READ_CALL_LOG) },
                    onCallNumber = { num ->
                        placeOutgoingCall(context, num) {
                            callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    }
                )
                2 -> ContactsTab(
                    contacts = allContacts,
                    hasPermission = hasContactsPerm,
                    onRequestPermission = { contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS) },
                    onCallNumber = { num ->
                        placeOutgoingCall(context, num) {
                            callPhoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    }
                )
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun KeypadTab(
    typedNumber: String,
    t9Matches: List<ContactItem>,
    onNumberChange: (String) -> Unit,
    onCallClick: () -> Unit,
    onSelectMatch: (ContactItem) -> Unit
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // 1. T9 Predictive Match Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp),
            contentAlignment = Alignment.Center
        ) {
            if (t9Matches.isNotEmpty()) {
                val topMatch = t9Matches.first()
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(NothingElevatedSurface)
                        .border(1.dp, NothingDivider, RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectMatch(topMatch)
                        }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = topMatch.name,
                        color = NothingPrimaryText,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = topMatch.number,
                        color = NothingSecondaryText,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        // 2. Large Number Display + Clear/Backspace
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(modifier = Modifier.size(36.dp))

            Text(
                text = typedNumber.ifBlank { " " },
                color = NothingPrimaryText,
                fontSize = if (typedNumber.length > 12) 26.sp else 34.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            if (typedNumber.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(NothingElevatedSurface)
                        .border(1.dp, NothingDivider, CircleShape)
                        .combinedClickable(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onNumberChange(typedNumber.dropLast(1))
                            },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onNumberChange("")
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "⌫",
                        color = NothingPrimaryText,
                        fontSize = 14.sp
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(36.dp))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // 3. Tactile 3x4 Keypad Grid
        val keys = listOf(
            listOf("1" to "", "2" to "ABC", "3" to "DEF"),
            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
            listOf("*" to "", "0" to "+", "#" to "")
        )

        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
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
                            }
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Prominent Nothing Red Call Button
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(NothingPrimaryAccent)
                .clickable {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCallClick()
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Call,
                contentDescription = "Place Call",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun KeypadButton(
    digit: String,
    letters: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .background(NothingElevatedSurface)
            .border(1.dp, NothingDivider, CircleShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = digit,
                color = NothingPrimaryText,
                fontSize = 24.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
            if (letters.isNotBlank()) {
                Text(
                    text = letters,
                    color = NothingMutedText,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp
                )
            }
        }
    }
}

@Composable
private fun RecentsTab(
    callLogs: List<CallLogItem>,
    hasPermission: Boolean,
    onRequestPermission: () -> Unit,
    onCallNumber: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val dateFormat = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    if (!hasPermission) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            IslandCard(modifier = Modifier.padding(16.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "CALL HISTORY PERMISSION NEEDED",
                        color = NothingPrimaryText,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Allow Dot Island to access call logs to display your recent calls and allow 1-tap call-back.",
                        color = NothingSecondaryText,
                        fontSize = 11.5.sp,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(NothingPrimaryAccent)
                            .clickable { onRequestPermission() }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "ALLOW ACCESS",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    } else if (callLogs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No recent call history.",
                color = NothingMutedText,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(callLogs, key = { it.id }) { log ->
                val (typeLabel, typeColor, typeGlyph) = when (log.type) {
                    CallLog.Calls.INCOMING_TYPE -> Triple("INCOMING", NothingSuccess, "↙")
                    CallLog.Calls.OUTGOING_TYPE -> Triple("OUTGOING", NothingPrimaryText, "↗")
                    CallLog.Calls.MISSED_TYPE -> Triple("MISSED", NothingPrimaryAccent, "✕")
                    CallLog.Calls.REJECTED_TYPE -> Triple("DECLINED", NothingMutedText, "⊘")
                    else -> Triple("CALL", NothingSecondaryText, "☎")
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(NothingElevatedSurface)
                        .border(1.dp, NothingDivider, RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCallNumber(log.number)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Text(
                            text = typeGlyph,
                            color = typeColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = log.name?.takeIf { it.isNotBlank() } ?: log.number,
                                color = if (log.type == CallLog.Calls.MISSED_TYPE) NothingPrimaryAccent else NothingPrimaryText,
                                fontSize = 13.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${log.number} • ${dateFormat.format(Date(log.dateMs))}",
                                color = NothingMutedText,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(NothingPrimaryBackground)
                            .border(1.dp, NothingDivider, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Call Back",
                            tint = NothingSuccess,
                            modifier = Modifier.size(16.dp)
                        )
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
    onCallNumber: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var searchQuery by remember { mutableStateOf("") }

    val filteredContacts = remember(contacts, searchQuery) {
        if (searchQuery.isBlank()) contacts
        else contacts.filter {
            it.name.contains(searchQuery, ignoreCase = true) || it.number.contains(searchQuery)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (!hasPermission) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                IslandCard(modifier = Modifier.padding(16.dp)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "CONTACTS PERMISSION NEEDED",
                            color = NothingPrimaryText,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Allow Dot Island to access your contacts to search and place calls directly.",
                            color = NothingSecondaryText,
                            fontSize = 11.5.sp,
                            textAlign = TextAlign.Center
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(NothingPrimaryAccent)
                                .clickable { onRequestPermission() }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "ALLOW ACCESS",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        } else {
            // Live Search Bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
                placeholder = {
                    Text(
                        text = "Search contacts by name or number...",
                        color = NothingMutedText,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = NothingMutedText,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            tint = NothingMutedText,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = NothingElevatedSurface,
                    unfocusedContainerColor = NothingElevatedSurface,
                    focusedBorderColor = NothingPrimaryAccent,
                    unfocusedBorderColor = NothingDivider,
                    focusedTextColor = NothingPrimaryText,
                    unfocusedTextColor = NothingPrimaryText
                )
            )

            if (filteredContacts.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = if (searchQuery.isBlank()) "No contacts found." else "No contacts match '$searchQuery'.",
                        color = NothingMutedText,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredContacts, key = { it.id + it.number }) { contact ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(NothingElevatedSurface)
                                .border(1.dp, NothingDivider, RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onCallNumber(contact.number)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                // Monogram Avatar
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(NothingPrimaryBackground)
                                        .border(1.dp, NothingDivider, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = contact.name.firstOrNull()?.uppercase() ?: "#",
                                        color = NothingPrimaryText,
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = contact.name,
                                        color = NothingPrimaryText,
                                        fontSize = 13.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = contact.number,
                                        color = NothingMutedText,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(NothingPrimaryBackground)
                                    .border(1.dp, NothingDivider, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "Call Contact",
                                    tint = NothingSuccess,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
