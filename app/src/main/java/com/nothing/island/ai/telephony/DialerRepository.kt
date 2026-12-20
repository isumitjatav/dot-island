package com.nothing.island.ai.telephony

import android.Manifest
import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.nothing.island.ai.ui.screens.CallLogItem
import com.nothing.island.ai.ui.screens.ContactItem
import com.nothing.island.ai.ui.screens.LabeledPhone
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class CallLogFilter {
    ALL,
    MISSED,
}

data class GroupedCallLogItem(
    val id: Long,
    val number: String,
    val name: String?,
    val type: Int,
    val dateMs: Long,
    val durationSec: Long,
    val count: Int,
    val entries: List<CallLogItem>,
    val contactId: String? = null,
    val photoUri: String? = null,
)

/**
 * Pure, JVM-testable grouping, filtering, time formatting, and bitmap cropping helpers
 * paired with ContactsContract & CallLog queries/mutations.
 */
object DialerRepository {
    private const val TAG = "DialerRepository"

    fun hasWriteContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

    fun hasReadContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

    fun hasReadCallLogPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG,
        ) == PackageManager.PERMISSION_GRANTED

    fun normalizeNumberForGrouping(number: String?): String {
        val raw = number?.trim().orEmpty()
        if (raw.isEmpty()) return ""
        val digits = raw.filter { it.isDigit() }
        if (digits.length >= 10) {
            return digits.takeLast(10)
        }
        return raw.filter { it.isDigit() || it == '+' }
    }

    /**
     * Groups consecutive duplicates from the same normalized phone number (`Alex (2)`),
     * preserving chronological descending order and exposing full nested entries.
     */
    fun groupConsecutiveCallLogs(entries: List<CallLogItem>): List<GroupedCallLogItem> {
        if (entries.isEmpty()) return emptyList()
        val grouped = mutableListOf<GroupedCallLogItem>()
        var currentRun = mutableListOf(entries.first())
        var currentKey = normalizeNumberForGrouping(entries.first().number)

        fun flushRun() {
            val head = currentRun.first()
            grouped.add(
                GroupedCallLogItem(
                    id = head.id,
                    number = head.number,
                    name = currentRun.firstNotNullOfOrNull { it.name?.takeIf { n -> n.isNotBlank() } },
                    type = head.type,
                    dateMs = head.dateMs,
                    durationSec = head.durationSec,
                    count = currentRun.size,
                    entries = currentRun.toList(),
                ),
            )
        }

        for (i in 1 until entries.size) {
            val item = entries[i]
            val key = normalizeNumberForGrouping(item.number)
            val sameGroup = currentKey.isNotEmpty() && key == currentKey
            if (sameGroup) {
                currentRun.add(item)
            } else {
                flushRun()
                currentRun = mutableListOf(item)
                currentKey = key
            }
        }
        flushRun()
        return grouped
    }

    fun filterGroupedCallLogs(
        items: List<GroupedCallLogItem>,
        filter: CallLogFilter,
    ): List<GroupedCallLogItem> = when (filter) {
        CallLogFilter.ALL -> items
        CallLogFilter.MISSED -> items.filter { it.type == CallLog.Calls.MISSED_TYPE }
    }

    fun formatRelativeCallTime(
        timestampMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        if (timestampMs <= 0L) return ""
        val deltaMs = (nowMs - timestampMs).coerceAtLeast(0L)
        val minutes = deltaMs / 60_000L
        val hours = deltaMs / 3_600_000L
        if (deltaMs < 60_000L) return "Just now"
        if (minutes < 60L) return "${minutes}m ago"

        val calNow = Calendar.getInstance().apply { timeInMillis = nowMs }
        val calTarget = Calendar.getInstance().apply { timeInMillis = timestampMs }
        val sameDay = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        if (sameDay) {
            return if (hours <= 6L) "${hours}h ago"
            else SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestampMs))
        }

        calNow.add(Calendar.DAY_OF_YEAR, -1)
        val isYesterday = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        if (isYesterday) return "Yesterday"

        return if (deltaMs < 6L * 86_400_000L) {
            SimpleDateFormat("EEE", Locale.getDefault()).format(Date(timestampMs))
        } else {
            SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
        }
    }

    fun cropAndScaleSquareBitmap(source: Bitmap, maxSizePx: Int = 512): Bitmap {
        val side = minOf(source.width, source.height).coerceAtLeast(1)
        val x = ((source.width - side) / 2).coerceAtLeast(0)
        val y = ((source.height - side) / 2).coerceAtLeast(0)
        val squared = if (source.width == source.height) source else Bitmap.createBitmap(source, x, y, side, side)
        if (side <= maxSizePx) return squared
        val scaled = Bitmap.createScaledBitmap(squared, maxSizePx, maxSizePx, true)
        if (squared !== source && squared !== scaled) {
            squared.recycle()
        }
        return scaled
    }

    fun loadContacts(context: Context): List<ContactItem> {
        if (!hasReadContactsPermission(context)) return emptyList()
        val resolver = context.contentResolver

        data class MutableContact(
            val id: String,
            val lookupKey: String?,
            val name: String,
            val photoUri: String?,
            val photoThumbnailUri: String?,
            val starred: Boolean,
            val phones: MutableList<LabeledPhone> = mutableListOf(),
            var email: String? = null,
        )

        val contactMap = LinkedHashMap<String, MutableContact>()

        // 1. Base contact metadata (photo URI, starred, lookupKey)
        runCatching {
            resolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.LOOKUP_KEY,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Contacts.PHOTO_URI,
                    ContactsContract.Contacts.PHOTO_THUMBNAIL_URI,
                    ContactsContract.Contacts.STARRED,
                ),
                "${ContactsContract.Contacts.HAS_PHONE_NUMBER} > 0",
                null,
                "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                val keyIdx = cursor.getColumnIndex(ContactsContract.Contacts.LOOKUP_KEY)
                val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                val photoIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_URI)
                val thumbIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_THUMBNAIL_URI)
                val starIdx = cursor.getColumnIndex(ContactsContract.Contacts.STARRED)
                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                    if (id.isBlank()) continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else ""
                    contactMap[id] = MutableContact(
                        id = id,
                        lookupKey = if (keyIdx >= 0) cursor.getString(keyIdx) else null,
                        name = name,
                        photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null,
                        photoThumbnailUri = if (thumbIdx >= 0) cursor.getString(thumbIdx) else null,
                        starred = starIdx >= 0 && cursor.getInt(starIdx) == 1,
                    )
                }
            }
        }

        // 2. Phone numbers
        runCatching {
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.TYPE,
                    ContactsContract.CommonDataKinds.Phone.LABEL,
                ),
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.IS_PRIMARY} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                val labelIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.LABEL)
                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                    val number = if (numIdx >= 0) cursor.getString(numIdx)?.trim().orEmpty() else ""
                    if (number.isBlank()) continue
                    val typeInt = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val customLabel = if (labelIdx >= 0) cursor.getString(labelIdx) else null
                    val labelText = ContactsContract.CommonDataKinds.Phone
                        .getTypeLabel(context.resources, typeInt, customLabel)
                        .toString()
                    val entry = contactMap.getOrPut(id) {
                        val fallbackName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim().orEmpty() else number
                        MutableContact(
                            id = id,
                            lookupKey = null,
                            name = fallbackName.ifBlank { number },
                            photoUri = null,
                            photoThumbnailUri = null,
                            starred = false,
                        )
                    }
                    val norm = normalizeNumberForGrouping(number)
                    if (entry.phones.none { normalizeNumberForGrouping(it.number) == norm }) {
                        entry.phones.add(LabeledPhone(number = number, label = labelText, type = typeInt))
                    }
                }
            }
        }

        // 3. Emails
        runCatching {
            resolver.query(
                ContactsContract.CommonDataKinds.Email.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Email.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Email.ADDRESS,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
                val addrIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getString(idIdx) else null
                    val addr = if (addrIdx >= 0) cursor.getString(addrIdx)?.trim() else null
                    if (!id.isNullOrBlank() && !addr.isNullOrBlank()) {
                        val entry = contactMap[id]
                        if (entry != null && entry.email.isNullOrBlank()) {
                            entry.email = addr
                        }
                    }
                }
            }
        }

        return contactMap.values
            .filter { it.phones.isNotEmpty() }
            .map { c ->
                val primary = c.phones.first()
                ContactItem(
                    id = c.id,
                    name = c.name.ifBlank { primary.number },
                    number = primary.number,
                    typeLabel = primary.label,
                    extraNumbers = c.phones,
                    email = c.email,
                    starred = c.starred,
                    photoUri = c.photoThumbnailUri ?: c.photoUri,
                    lookupKey = c.lookupKey,
                )
            }
            .sortedWith(compareByDescending<ContactItem> { it.starred }.thenBy { it.name.lowercase(Locale.getDefault()) })
    }

    fun loadCallLogs(context: Context, limit: Int = 120): List<CallLogItem> {
        if (!hasReadCallLogPermission(context)) return emptyList()
        val list = mutableListOf<CallLogItem>()
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls._ID,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION,
                ),
                null,
                null,
                "${CallLog.Calls.DATE} DESC LIMIT $limit",
            )?.use { c ->
                val idIdx = c.getColumnIndex(CallLog.Calls._ID)
                val numIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = c.getColumnIndex(CallLog.Calls.DURATION)
                while (c.moveToNext()) {
                    val number = if (numIdx >= 0) c.getString(numIdx).orEmpty() else ""
                    if (number.isBlank()) continue
                    list.add(
                        CallLogItem(
                            id = if (idIdx >= 0) c.getLong(idIdx) else 0L,
                            number = number,
                            name = if (nameIdx >= 0) c.getString(nameIdx) else null,
                            type = if (typeIdx >= 0) c.getInt(typeIdx) else CallLog.Calls.INCOMING_TYPE,
                            dateMs = if (dateIdx >= 0) c.getLong(dateIdx) else 0L,
                            durationSec = if (durIdx >= 0) c.getLong(durIdx) else 0L,
                        ),
                    )
                }
            }
        }
        return list
    }

    fun enrichGroupedCallLogs(
        grouped: List<GroupedCallLogItem>,
        contacts: List<ContactItem>,
    ): List<GroupedCallLogItem> {
        if (grouped.isEmpty() || contacts.isEmpty()) return grouped
        val byNormalized = HashMap<String, ContactItem>(contacts.size * 2)
        for (c in contacts) {
            for (phone in c.extraNumbers.ifEmpty { listOf(LabeledPhone(c.number, c.typeLabel)) }) {
                val key = normalizeNumberForGrouping(phone.number)
                if (key.isNotEmpty() && key !in byNormalized) {
                    byNormalized[key] = c
                }
            }
        }
        return grouped.map { item ->
            val match = byNormalized[normalizeNumberForGrouping(item.number)]
            if (match != null) {
                item.copy(
                    name = item.name?.takeIf { it.isNotBlank() } ?: match.name,
                    contactId = match.id,
                    photoUri = match.photoUri,
                )
            } else {
                item
            }
        }
    }

    fun insertContact(
        context: Context,
        name: String,
        phone: String,
        phoneType: Int = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
        email: String? = null,
        starred: Boolean = false,
        photoBitmap: Bitmap? = null,
    ): String? {
        if (!hasWriteContactsPermission(context)) return null
        val ops = ArrayList<ContentProviderOperation>()
        val rawIdx = 0
        ops.add(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null)
                .withValue(ContactsContract.RawContacts.STARRED, if (starred) 1 else 0)
                .build(),
        )
        if (name.isNotBlank()) {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIdx)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name.trim())
                    .build(),
            )
        }
        if (phone.isNotBlank()) {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIdx)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.trim())
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, phoneType)
                    .build(),
            )
        }
        if (!email.isNullOrBlank()) {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIdx)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.trim())
                    .build(),
            )
        }
        if (photoBitmap != null) {
            val bytes = encodePhotoJpeg(photoBitmap)
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, rawIdx)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, bytes)
                    .build(),
            )
        }

        return runCatching {
            val res = context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            val rawUri = res.firstOrNull()?.uri ?: return@runCatching null
            val rawId = ContentUris.parseId(rawUri)
            val contactId = queryContactIdForRawId(context, rawId)
            notifyContactsChanged(context)
            contactId
        }.onFailure { Log.w(TAG, "insertContact failed", it) }.getOrNull()
    }

    fun updateContact(
        context: Context,
        contactId: String,
        name: String,
        phone: String,
        phoneType: Int = ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE,
        email: String? = null,
        starred: Boolean = false,
    ): Boolean {
        if (!hasWriteContactsPermission(context)) return false
        val rawIds = queryRawContactIds(context, contactId)
        val rawId = rawIds.firstOrNull() ?: return false
        val ops = ArrayList<ContentProviderOperation>()

        // Name upsert
        val nameExists = hasDataRow(context, contactId, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
        if (nameExists) {
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                        arrayOf(contactId, ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE),
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name.trim())
                    .build(),
            )
        } else {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                    .withValue(
                        ContactsContract.Data.MIMETYPE,
                        ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE,
                    )
                    .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name.trim())
                    .build(),
            )
        }

        // Primary Phone upsert
        val phoneExists = hasDataRow(context, contactId, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
        if (phoneExists) {
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                        arrayOf(contactId, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE),
                    )
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.trim())
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, phoneType)
                    .build(),
            )
        } else {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, phone.trim())
                    .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, phoneType)
                    .build(),
            )
        }

        // Email upsert/delete
        val emailExists = hasDataRow(context, contactId, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
        if (!email.isNullOrBlank()) {
            if (emailExists) {
                ops.add(
                    ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                        .withSelection(
                            "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                            arrayOf(contactId, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE),
                        )
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.trim())
                        .build(),
                )
            } else {
                ops.add(
                    ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                        .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                        .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE)
                        .withValue(ContactsContract.CommonDataKinds.Email.ADDRESS, email.trim())
                        .build(),
                )
            }
        } else if (emailExists) {
            ops.add(
                ContentProviderOperation.newDelete(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                        arrayOf(contactId, ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE),
                    )
                    .build(),
            )
        }

        return runCatching {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            setContactStarred(context, contactId, starred)
            notifyContactsChanged(context)
            true
        }.onFailure { Log.w(TAG, "updateContact failed", it) }.getOrDefault(false)
    }

    fun setContactStarred(context: Context, contactId: String, starred: Boolean): Boolean {
        if (!hasWriteContactsPermission(context)) return false
        return runCatching {
            val values = ContentValues().apply {
                put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0)
            }
            val updated = context.contentResolver.update(
                ContactsContract.Contacts.CONTENT_URI,
                values,
                "${ContactsContract.Contacts._ID}=?",
                arrayOf(contactId),
            )
            updated > 0
        }.onFailure { Log.w(TAG, "setContactStarred failed", it) }.getOrDefault(false)
    }

    fun saveContactPhoto(context: Context, contactId: String, sourceBitmap: Bitmap): Boolean {
        if (!hasWriteContactsPermission(context)) return false
        val bytes = encodePhotoJpeg(sourceBitmap)
        val rawIds = queryRawContactIds(context, contactId)
        val rawId = rawIds.firstOrNull() ?: return false
        val ops = ArrayList<ContentProviderOperation>()
        val hasPhotoRow = hasDataRow(context, contactId, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
        if (hasPhotoRow) {
            ops.add(
                ContentProviderOperation.newUpdate(ContactsContract.Data.CONTENT_URI)
                    .withSelection(
                        "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                        arrayOf(contactId, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE),
                    )
                    .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, bytes)
                    .build(),
            )
        } else {
            ops.add(
                ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
                    .withValue(ContactsContract.Data.RAW_CONTACT_ID, rawId)
                    .withValue(ContactsContract.Data.MIMETYPE, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE)
                    .withValue(ContactsContract.CommonDataKinds.Photo.PHOTO, bytes)
                    .build(),
            )
        }
        return runCatching {
            context.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
            notifyContactsChanged(context)
            true
        }.onFailure { Log.w(TAG, "saveContactPhoto failed", it) }.getOrDefault(false)
    }

    fun removeContactPhoto(context: Context, contactId: String): Boolean {
        if (!hasWriteContactsPermission(context)) return false
        return runCatching {
            context.contentResolver.delete(
                ContactsContract.Data.CONTENT_URI,
                "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                arrayOf(contactId, ContactsContract.CommonDataKinds.Photo.CONTENT_ITEM_TYPE),
            )
            notifyContactsChanged(context)
            true
        }.onFailure { Log.w(TAG, "removeContactPhoto failed", it) }.getOrDefault(false)
    }

    fun deleteContact(context: Context, contactId: String): Boolean {
        if (!hasWriteContactsPermission(context)) return false
        return runCatching {
            val lookupUri = context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts.LOOKUP_KEY),
                "${ContactsContract.Contacts._ID}=?",
                arrayOf(contactId),
                null,
            )?.use { c ->
                if (c.moveToFirst()) {
                    val key = c.getString(0)
                    ContactsContract.Contacts.getLookupUri(contactId.toLong(), key)
                } else null
            } ?: return@runCatching false

            val deleted = context.contentResolver.delete(lookupUri, null, null) > 0
            if (deleted) {
                notifyContactsChanged(context)
            }
            deleted
        }.onFailure { Log.w(TAG, "deleteContact failed", it) }.getOrDefault(false)
    }

    fun launchSystemInsertContactFallback(context: Context, name: String?, phone: String?) {
        runCatching {
            val intent = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                if (!name.isNullOrBlank()) putExtra(ContactsContract.Intents.Insert.NAME, name)
                if (!phone.isNullOrBlank()) putExtra(ContactsContract.Intents.Insert.PHONE, phone)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    private fun notifyContactsChanged(context: Context) {
        ContactResolver.invalidateCache()
        CallerPhotoResolver.invalidateCache()
        IslandInCallService.instance?.refreshActiveCallCallerInfo()
    }

    private fun encodePhotoJpeg(source: Bitmap): ByteArray {
        val cropped = cropAndScaleSquareBitmap(source, maxSizePx = 512)
        return ByteArrayOutputStream().use { baos ->
            cropped.compress(Bitmap.CompressFormat.JPEG, 88, baos)
            baos.toByteArray()
        }
    }

    private fun queryRawContactIds(context: Context, contactId: String): List<Long> {
        val ids = mutableListOf<Long>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.RawContacts.CONTENT_URI,
                arrayOf(ContactsContract.RawContacts._ID),
                "${ContactsContract.RawContacts.CONTACT_ID}=? AND ${ContactsContract.RawContacts.DELETED}=0",
                arrayOf(contactId),
                null,
            )?.use { c ->
                while (c.moveToNext()) {
                    ids.add(c.getLong(0))
                }
            }
        }
        return ids
    }

    private fun queryContactIdForRawId(context: Context, rawId: Long): String? = runCatching {
        context.contentResolver.query(
            ContactsContract.RawContacts.CONTENT_URI,
            arrayOf(ContactsContract.RawContacts.CONTACT_ID),
            "${ContactsContract.RawContacts._ID}=?",
            arrayOf(rawId.toString()),
            null,
        )?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun hasDataRow(context: Context, contactId: String, mimeType: String): Boolean = runCatching {
        context.contentResolver.query(
            ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data._ID),
            "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
            arrayOf(contactId, mimeType),
            null,
        )?.use { it.moveToFirst() } ?: false
    }.getOrDefault(false)
}
