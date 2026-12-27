package com.nothing.island.ai.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.nothing.island.ai.telephony.CallRecordingClip
import com.nothing.island.ai.telephony.CallRecordingManager
import com.nothing.island.ai.telephony.DialerRepository
import com.nothing.island.ai.telephony.RecordingPlaybackState
import com.nothing.island.ai.ui.screens.CallLogItem
import com.nothing.island.ai.ui.screens.ContactItem
import com.nothing.island.ai.ui.theme.LocalAppTheme
import com.nothing.island.ai.ui.theme.NothingSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Contact avatar that renders saved contact photo URI cleanly or falls back to monogram.
 */
@Composable
fun ContactAvatarView(
    name: String,
    photoUri: String?,
    sizeDp: Int,
    fontSizeSp: Int,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    var bitmap by remember(photoUri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(photoUri) {
        bitmap = if (photoUri.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(Uri.parse(photoUri))?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()
            }
        }
    }

    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(appTheme.elevatedSurface)
            .border(1.dp, appTheme.divider, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null && !loaded.isRecycled) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val initials = name.trim()
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { "#" }
            Text(
                text = initials,
                color = appTheme.textPrimary,
                fontSize = fontSizeSp.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/**
 * Modal Contact Details, Caller Photo Manager, Call History & Saved Recordings sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactDetailsSheet(
    contact: ContactItem?,
    fallbackName: String?,
    primaryNumber: String,
    callHistory: List<CallLogItem>,
    onDismiss: () -> Unit,
    onCallNumber: (String) -> Unit,
    onContactsUpdated: () -> Unit,
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val displayName = contact?.name ?: fallbackName?.takeIf { it.isNotBlank() } ?: primaryNumber
    var currentContact by remember(contact, primaryNumber) { mutableStateOf(contact) }
    var showEditSheet by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingPhotoAction by remember { mutableStateOf(false) }

    val allRecordings by CallRecordingManager.recordings.collectAsState()
    val playbackState by CallRecordingManager.playbackState.collectAsState()

    LaunchedEffect(Unit) {
        CallRecordingManager.refreshRecordings(context)
    }

    DisposableEffect(Unit) {
        onDispose {
            CallRecordingManager.stopPlayback()
        }
    }

    val matchingRecordings = remember(allRecordings, primaryNumber, displayName) {
        val normTarget = DialerRepository.normalizeNumberForGrouping(primaryNumber)
        allRecordings.filter { clip ->
            val clipNorm = DialerRepository.normalizeNumberForGrouping(clip.phoneNumber)
            (normTarget.isNotEmpty() && clipNorm == normTarget) ||
                (displayName.isNotBlank() && clip.callerName.equals(displayName, ignoreCase = true))
        }
    }

    var hasWritePerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED,
        )
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val targetId = currentContact?.id
        if (uri != null && !targetId.isNullOrBlank()) {
            scope.launch(Dispatchers.IO) {
                val decoded = decodeSampledBitmap(context, uri)
                val saved = if (decoded != null) {
                    DialerRepository.saveContactPhoto(context, targetId, decoded)
                } else false
                withContext(Dispatchers.Main) {
                    if (saved) {
                        Toast.makeText(context, "Caller photo updated", Toast.LENGTH_SHORT).show()
                        onContactsUpdated()
                    } else {
                        Toast.makeText(context, "Could not update photo", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val writeContactsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasWritePerm = granted
        if (granted && pendingPhotoAction) {
            pendingPhotoAction = false
            pickImageLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        } else if (!granted && pendingPhotoAction) {
            pendingPhotoAction = false
            Toast.makeText(context, "Contacts write permission required to edit", Toast.LENGTH_SHORT).show()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = appTheme.cardSurface,
        contentColor = appTheme.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Top bar: Star + Edit / Create + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (currentContact != null) {
                    val isStarred = currentContact?.starred == true
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                            .clickable {
                                val c = currentContact ?: return@clickable
                                if (!hasWritePerm) {
                                    writeContactsLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                                    return@clickable
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch(Dispatchers.IO) {
                                    val ok = DialerRepository.setContactStarred(context, c.id, !isStarred)
                                    withContext(Dispatchers.Main) {
                                        if (ok) {
                                            currentContact = c.copy(starred = !isStarred)
                                            onContactsUpdated()
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Favorite",
                                tint = if (isStarred) appTheme.accent else appTheme.textSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (isStarred) "FAVORITE" else "STAR",
                                color = appTheme.textPrimary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                } else {
                    Text(
                        text = "CALLER DETAILS",
                        color = appTheme.textMuted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                showEditSheet = true
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit",
                                tint = appTheme.accent,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (currentContact != null) "EDIT" else "SAVE CONTACT",
                                color = appTheme.textPrimary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(appTheme.elevatedSurface)
                            .clickable { onDismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = appTheme.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Hero Avatar + Name + Photo controls
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ContactAvatarView(
                    name = displayName,
                    photoUri = currentContact?.photoUri,
                    sizeDp = 82,
                    fontSizeSp = 28,
                )

                Text(
                    text = displayName,
                    color = appTheme.textPrimary,
                    fontSize = 20.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                if (primaryNumber.isNotBlank() && primaryNumber != displayName) {
                    Text(
                        text = primaryNumber,
                        color = appTheme.textSecondary,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }

                // Caller photo controls when contact is saved
                if (currentContact != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(appTheme.elevatedSurface)
                                .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                .clickable {
                                    if (!hasWritePerm) {
                                        pendingPhotoAction = true
                                        writeContactsLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                                    } else {
                                        pickImageLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                        )
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddAPhoto,
                                    contentDescription = "Set Photo",
                                    tint = appTheme.accent,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = if (currentContact?.photoUri != null) "CHANGE PHOTO" else "SET PHOTO",
                                    color = appTheme.textPrimary,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        if (currentContact?.photoUri != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(appTheme.elevatedSurface)
                                    .border(1.dp, appTheme.divider, RoundedCornerShape(10.dp))
                                    .clickable {
                                        val c = currentContact ?: return@clickable
                                        if (!hasWritePerm) {
                                            writeContactsLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                                            return@clickable
                                        }
                                        scope.launch(Dispatchers.IO) {
                                            val ok = DialerRepository.removeContactPhoto(context, c.id)
                                            withContext(Dispatchers.Main) {
                                                if (ok) {
                                                    currentContact = c.copy(photoUri = null)
                                                    onContactsUpdated()
                                                    Toast.makeText(context, "Photo removed", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = "REMOVE",
                                    color = appTheme.accent,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }

            // Quick Actions Row: Call, Message, Copy, Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.Call,
                    label = "CALL",
                    tint = NothingSuccess,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDismiss()
                        onCallNumber(primaryNumber)
                    },
                )
                QuickActionTile(
                    icon = Icons.Rounded.Sms,
                    label = "MESSAGE",
                    tint = appTheme.textPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val sanitized = com.nothing.island.ai.telephony.DialerBridgeActivity.sanitizeDialNumber(primaryNumber)
                        if (sanitized != null) {
                            runCatching {
                                val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(sanitized)}")).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(smsIntent)
                            }
                        } else {
                            Toast.makeText(context, "Invalid phone number", Toast.LENGTH_SHORT).show()
                        }
                    },
                )
                QuickActionTile(
                    icon = Icons.Rounded.ContentCopy,
                    label = "COPY",
                    tint = appTheme.textPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        clipboard.setText(AnnotatedString(primaryNumber))
                        Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show()
                    },
                )
                QuickActionTile(
                    icon = Icons.Rounded.Share,
                    label = "SHARE",
                    tint = appTheme.textPrimary,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val shareText = if (displayName != primaryNumber) "$displayName: $primaryNumber" else primaryNumber
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(shareIntent, "Share Contact").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                )
            }

            // Numbers & Email Card
            val phones = currentContact?.extraNumbers.orEmpty().ifEmpty {
                listOf(com.nothing.island.ai.ui.screens.LabeledPhone(primaryNumber, currentContact?.typeLabel ?: "Mobile"))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(appTheme.elevatedSurface)
                    .border(1.dp, appTheme.divider, RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                phones.forEach { phone ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCallNumber(phone.number) },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = phone.label.uppercase(Locale.US),
                                color = appTheme.textMuted,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = phone.number,
                                color = appTheme.textPrimary,
                                fontSize = 13.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Dial",
                            tint = NothingSuccess,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                val email = currentContact?.email
                if (!email.isNullOrBlank()) {
                    Column {
                        Text(
                            text = "EMAIL",
                            color = appTheme.textMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                        Text(
                            text = email,
                            color = appTheme.textPrimary,
                            fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }

            // Recent Call History with this number
            if (callHistory.isNotEmpty()) {
                Text(
                    text = "RECENT CALL HISTORY",
                    color = appTheme.textMuted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }
                    callHistory.take(8).forEach { entry ->
                        val typeLabel = when (entry.type) {
                            android.provider.CallLog.Calls.INCOMING_TYPE -> "Incoming"
                            android.provider.CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                            android.provider.CallLog.Calls.MISSED_TYPE -> "Missed"
                            android.provider.CallLog.Calls.REJECTED_TYPE -> "Declined"
                            else -> "Call"
                        }
                        val durText = if (entry.durationSec > 0) "${entry.durationSec}s" else ""
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = typeLabel,
                                color = if (entry.type == android.provider.CallLog.Calls.MISSED_TYPE) appTheme.accent else appTheme.textPrimary,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = listOfNotNull(fmt.format(Date(entry.dateMs)), durText.takeIf { it.isNotEmpty() }).joinToString(" • "),
                                color = appTheme.textSecondary,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }

            // Recorded Clips for this Caller
            if (matchingRecordings.isNotEmpty()) {
                Text(
                    text = "CALL RECORDINGS (${matchingRecordings.size})",
                    color = appTheme.textMuted,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    matchingRecordings.forEach { clip ->
                        RecordingClipRow(
                            clip = clip,
                            playbackState = playbackState,
                            onPlayPause = { CallRecordingManager.playRecording(context, clip) },
                            onShare = {
                                CallRecordingManager.buildShareIntent(context, clip)?.let { shareIntent ->
                                    context.startActivity(
                                        Intent.createChooser(shareIntent, "Share Recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                            onDelete = {
                                CallRecordingManager.deleteRecording(context, clip)
                            },
                        )
                    }
                }
            }

            // Block/System & Delete Contact actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (primaryNumber.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(12.dp))
                            .clickable {
                                val blockedIntent = Intent(ContactsContract.Intents.SHOW_OR_CREATE_CONTACT, Uri.parse("tel:$primaryNumber")).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(blockedIntent) }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Block,
                                contentDescription = "Manage / Block",
                                tint = appTheme.textSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "SYSTEM / BLOCK",
                                color = appTheme.textSecondary,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                if (currentContact != null) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .clickable {
                                if (!confirmDelete) {
                                    confirmDelete = true
                                    return@clickable
                                }
                                val id = currentContact?.id ?: return@clickable
                                if (!hasWritePerm) {
                                    writeContactsLauncher.launch(Manifest.permission.WRITE_CONTACTS)
                                    return@clickable
                                }
                                scope.launch(Dispatchers.IO) {
                                    val ok = DialerRepository.deleteContact(context, id)
                                    withContext(Dispatchers.Main) {
                                        if (ok) {
                                            Toast.makeText(context, "Contact deleted", Toast.LENGTH_SHORT).show()
                                            onContactsUpdated()
                                            onDismiss()
                                        }
                                    }
                                }
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete Contact",
                                tint = appTheme.accent,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = if (confirmDelete) "TAP TO DELETE" else "DELETE",
                                color = appTheme.accent,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditSheet) {
        ContactEditorSheet(
            existingContact = currentContact,
            prefillNumber = primaryNumber,
            prefillName = if (displayName != primaryNumber) displayName else "",
            onDismiss = { showEditSheet = false },
            onSaved = {
                showEditSheet = false
                onContactsUpdated()
                onDismiss()
            },
        )
    }
}

/**
 * In-app Create / Edit Contact Modal Bottom Sheet with optional caller photo picker
 * and Android system ACTION_INSERT fallback if WRITE_CONTACTS isn't granted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactEditorSheet(
    existingContact: ContactItem?,
    prefillNumber: String = "",
    prefillName: String = "",
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember { mutableStateOf(existingContact?.name ?: prefillName) }
    var phone by remember { mutableStateOf(existingContact?.number ?: prefillNumber) }
    var email by remember { mutableStateOf(existingContact?.email.orEmpty()) }
    var starred by remember { mutableStateOf(existingContact?.starred ?: false) }
    var selectedType by remember {
        mutableIntStateOf(
            existingContact?.extraNumbers?.firstOrNull()?.type ?: ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
        )
    }
    var selectedPhotoBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var hasWritePerm by remember {
        mutableStateOf(DialerRepository.hasWriteContactsPermission(context))
    }

    val writePermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasWritePerm = granted
    }

    val pickPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                val decoded = decodeSampledBitmap(context, uri)
                withContext(Dispatchers.Main) {
                    selectedPhotoBitmap = decoded?.let { DialerRepository.cropAndScaleSquareBitmap(it, 512) }
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = appTheme.cardSurface,
        contentColor = appTheme.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (existingContact != null) "EDIT CONTACT" else "NEW CONTACT",
                    color = appTheme.textPrimary,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(appTheme.elevatedSurface)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = appTheme.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // Optional photo picker on new contact
            if (existingContact == null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, CircleShape)
                            .clickable {
                                pickPhotoLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val preview = selectedPhotoBitmap
                        if (preview != null) {
                            Image(
                                bitmap = preview.asImageBitmap(),
                                contentDescription = "Selected photo",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AddAPhoto,
                                contentDescription = "Pick Photo",
                                tint = appTheme.accent,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Text(
                        text = if (selectedPhotoBitmap != null) "Caller photo ready (tap to change)" else "Tap to add caller photo",
                        color = appTheme.textSecondary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = appTheme.elevatedSurface,
                unfocusedContainerColor = appTheme.elevatedSurface,
                focusedBorderColor = appTheme.accent,
                unfocusedBorderColor = appTheme.divider,
                focusedTextColor = appTheme.textPrimary,
                unfocusedTextColor = appTheme.textPrimary,
                focusedLabelColor = appTheme.accent,
                unfocusedLabelColor = appTheme.textSecondary,
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it },
                label = { Text("Phone number") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            // Label chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE to "MOBILE",
                    ContactsContract.CommonDataKinds.Phone.TYPE_HOME to "HOME",
                    ContactsContract.CommonDataKinds.Phone.TYPE_WORK to "WORK",
                    ContactsContract.CommonDataKinds.Phone.TYPE_OTHER to "OTHER",
                ).forEach { (typeConst, label) ->
                    val active = selectedType == typeConst
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) appTheme.accent else appTheme.elevatedSurface)
                            .border(1.dp, if (active) appTheme.accent else appTheme.divider, RoundedCornerShape(10.dp))
                            .clickable { selectedType = typeConst }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (active) appTheme.onAccent else appTheme.textPrimary,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            OutlinedTextField(
                value = email,
                onValueChange = { email = it },
                label = { Text("Email (optional)") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(appTheme.elevatedSurface)
                    .border(1.dp, appTheme.divider, RoundedCornerShape(12.dp))
                    .clickable { starred = !starred }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Favorite / Starred Contact",
                    color = appTheme.textPrimary,
                    fontSize = 12.5.sp,
                    fontFamily = FontFamily.Monospace,
                )
                Icon(
                    imageVector = if (starred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = "Favorite",
                    tint = if (starred) appTheme.accent else appTheme.textSecondary,
                )
            }

            if (!hasWritePerm) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.accent)
                            .clickable { writePermLauncher.launch(Manifest.permission.WRITE_CONTACTS) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "GRANT WRITE ACCESS",
                            color = appTheme.onAccent,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(appTheme.elevatedSurface)
                            .border(1.dp, appTheme.divider, RoundedCornerShape(12.dp))
                            .clickable {
                                DialerRepository.launchSystemInsertContactFallback(context, name, phone)
                                onDismiss()
                            }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "SYSTEM CONTACTS",
                            color = appTheme.textPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(appTheme.accent)
                        .clickable {
                            if (phone.isBlank() && name.isBlank()) {
                                Toast.makeText(context, "Enter name or number", Toast.LENGTH_SHORT).show()
                                return@clickable
                            }
                            scope.launch(Dispatchers.IO) {
                                val ok = if (existingContact != null) {
                                    DialerRepository.updateContact(
                                        context = context,
                                        contactId = existingContact.id,
                                        name = name.ifBlank { phone },
                                        phone = phone,
                                        phoneType = selectedType,
                                        email = email.takeIf { it.isNotBlank() },
                                        starred = starred,
                                    )
                                } else {
                                    DialerRepository.insertContact(
                                        context = context,
                                        name = name.ifBlank { phone },
                                        phone = phone,
                                        phoneType = selectedType,
                                        email = email.takeIf { it.isNotBlank() },
                                        starred = starred,
                                        photoBitmap = selectedPhotoBitmap,
                                    ) != null
                                }
                                withContext(Dispatchers.Main) {
                                    if (ok) {
                                        Toast.makeText(context, "Contact saved", Toast.LENGTH_SHORT).show()
                                        onSaved()
                                    } else {
                                        Toast.makeText(context, "Failed to save contact", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (existingContact != null) "SAVE CHANGES" else "SAVE CONTACT",
                        color = appTheme.onAccent,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/**
 * Reusable Call Recordings manager modal sheet (accessible from SettingsScreen / CallStudioScreen).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallRecordingsSheet(
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val appTheme = LocalAppTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val recordings by CallRecordingManager.recordings.collectAsState()
    val playbackState by CallRecordingManager.playbackState.collectAsState()

    LaunchedEffect(Unit) {
        CallRecordingManager.refreshRecordings(context)
    }
    DisposableEffect(Unit) {
        onDispose { CallRecordingManager.stopPlayback() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = appTheme.cardSurface,
        contentColor = appTheme.textPrimary,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "CALL RECORDINGS",
                        color = appTheme.textPrimary,
                        fontSize = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Stored locally in Music/DotIslandRecordings",
                        color = appTheme.textMuted,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(appTheme.elevatedSurface)
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = appTheme.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            if (recordings.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(appTheme.elevatedSurface)
                        .border(1.dp, appTheme.divider, RoundedCornerShape(14.dp))
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = appTheme.textMuted,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = "No call recordings yet.",
                            color = appTheme.textSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            } else {
                recordings.forEach { clip ->
                    RecordingClipRow(
                        clip = clip,
                        playbackState = playbackState,
                        onPlayPause = { CallRecordingManager.playRecording(context, clip) },
                        onShare = {
                            CallRecordingManager.buildShareIntent(context, clip)?.let { intent ->
                                context.startActivity(
                                    Intent.createChooser(intent, "Share Recording").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                        },
                        onDelete = { CallRecordingManager.deleteRecording(context, clip) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordingClipRow(
    clip: CallRecordingClip,
    playbackState: RecordingPlaybackState,
    onPlayPause: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val appTheme = LocalAppTheme.current
    val isThisPlaying = playbackState.playingClipId == clip.id && playbackState.isPlaying
    val isThisActive = playbackState.playingClipId == clip.id
    val fmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(appTheme.elevatedSurface)
            .border(1.dp, if (isThisActive) appTheme.accent else appTheme.divider, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (isThisPlaying) appTheme.accent else appTheme.cardSurface)
                        .border(1.dp, appTheme.divider, CircleShape)
                        .clickable { onPlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isThisPlaying) "Pause" else "Play",
                        tint = if (isThisPlaying) appTheme.onAccent else appTheme.textPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = clip.callerName,
                        color = appTheme.textPrimary,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val timeLabel = if (clip.createdAtMs > 0L) fmt.format(Date(clip.createdAtMs)) else ""
                    val durLabel = if (isThisActive && playbackState.durationMs > 0L) {
                        "${CallRecordingManager.formatDurationMs(playbackState.positionMs)} / ${CallRecordingManager.formatDurationMs(playbackState.durationMs)}"
                    } else if (clip.durationMs > 0L) {
                        CallRecordingManager.formatDurationMs(clip.durationMs)
                    } else ""
                    Text(
                        text = listOfNotNull(timeLabel.takeIf { it.isNotEmpty() }, durLabel.takeIf { it.isNotEmpty() }).joinToString(" • "),
                        color = appTheme.textSecondary,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(appTheme.cardSurface)
                        .clickable { onShare() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share recording",
                        tint = appTheme.textSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(appTheme.cardSurface)
                        .clickable { onDelete() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete recording",
                        tint = appTheme.accent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        AnimatedVisibility(visible = isThisActive && playbackState.durationMs > 0L) {
            val fraction = (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(appTheme.divider),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(3.dp)
                        .background(appTheme.accent),
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val appTheme = LocalAppTheme.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(appTheme.elevatedSurface)
            .border(1.dp, appTheme.divider, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            color = appTheme.textPrimary,
            fontSize = 9.5.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun decodeSampledBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(context.contentResolver, uri)
            ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                val maxDim = maxOf(info.size.width, info.size.height)
                if (maxDim > 1024) {
                    val sample = (maxDim / 512).coerceAtLeast(1)
                    decoder.setTargetSampleSize(sample)
                }
                decoder.isMutableRequired = true
            }
        } else {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }
    }.getOrNull()
}
