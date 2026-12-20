package com.nothing.island.ai.telephony

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/**
 * Result of resolving a caller against Android ContactsContract.
 */
data class ResolvedCaller(
    val displayName: String,
    val photoThumbnailUri: Uri? = null,
    val photoUri: Uri? = null,
    val photoBitmap: Bitmap? = null,
    val normalizedPhone: String? = null,
    val matchedSavedContact: Boolean = false,
)

/**
 * ContactResolver
 *
 * Shared, permission-guarded caller lookup resolving saved contact [ContactsContract.PhoneLookup.DISPLAY_NAME],
 * [ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI], and [ContactsContract.PhoneLookup.PHOTO_URI]
 * via [ContactsContract.PhoneLookup.CONTENT_FILTER_URI] (handling E.164 `+91` / `91` / local 10-digit
 * Indian numbers and formatted phone variants).
 */
object ContactResolver {
    private data class CachedContactMeta(
        val displayName: String,
        val photoThumbnailUri: String?,
        val photoUri: String?,
        val lookupUri: String?,
    )

    private val contactMetaCache = BoundedLruCache<CachedContactMeta>(32)

    fun invalidateCache() {
        contactMetaCache.clear()
    }

    fun hasContactsPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS,
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Generates ordered lookup candidates for [ContactsContract.PhoneLookup.CONTENT_FILTER_URI],
     * handling `+91`, `91` without `+`, leading `0`, and local 10-digit formats.
     * Pure Kotlin (Android framework-free) so it is deterministic in JVM unit tests and runtime.
     */
    fun normalizePhoneCandidates(raw: String?): List<String> {
        val clean = normalizePhonePure(raw) ?: return emptyList()
        val candidates = LinkedHashSet<String>()
        candidates.add(clean)

        val digitsOnly = clean.filter { it.isDigit() }
        when {
            clean.startsWith("+91") && digitsOnly.length == 12 -> {
                val local10 = digitsOnly.substring(2)
                candidates.add(local10)
                candidates.add("0$local10")
            }
            digitsOnly.length == 12 && digitsOnly.startsWith("91") -> {
                val local10 = digitsOnly.substring(2)
                candidates.add("+$digitsOnly")
                candidates.add(local10)
                candidates.add("0$local10")
            }
            digitsOnly.length == 11 && digitsOnly.startsWith("0") -> {
                val local10 = digitsOnly.substring(1)
                candidates.add(local10)
                candidates.add("+91$local10")
            }
            digitsOnly.length == 10 && digitsOnly[0] in '6'..'9' -> {
                candidates.add("+91$digitsOnly")
                candidates.add("0$digitsOnly")
            }
        }
        return candidates.toList()
    }

    internal fun normalizePhonePure(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        val withoutTel = if (trimmed.startsWith("tel:", ignoreCase = true)) {
            trimmed.substring(4)
        } else {
            trimmed
        }
        val decoded = withoutTel
            .replace("%2B", "+", ignoreCase = true)
            .replace("%20", "")
        val digits = decoded.filter { it.isDigit() || it == '+' }
        return digits.takeIf { it.length >= 3 }
    }

    /**
     * Resolves caller display name and photo, always preferring saved contact `DISPLAY_NAME`
     * over [fallbackName] or raw [phoneNumber] whenever [Manifest.permission.READ_CONTACTS] is granted.
     */
    fun resolveCaller(
        context: Context,
        phoneNumber: String?,
        fallbackName: String?,
        notificationExtras: Bundle? = null,
    ): ResolvedCaller {
        val cleanFallback = fallbackName?.trim()?.takeIf { it.isNotEmpty() }
        val rawPhone = phoneNumber?.trim()?.takeIf { it.isNotEmpty() }
            ?: cleanFallback?.takeIf { looksLikePhoneNumber(it) }
        val normalizedPrimary = normalizePhonePure(rawPhone)
        val candidates = normalizePhoneCandidates(rawPhone)

        if (!hasContactsPermission(context)) {
            val notifPhoto = CallerPhotoResolver.resolve(
                context = context,
                callerDisplayName = cleanFallback,
                phoneNumberOrUri = rawPhone,
                notificationExtras = notificationExtras,
            )
            return ResolvedCaller(
                displayName = cleanFallback ?: rawPhone ?: "Call",
                photoBitmap = notifPhoto,
                normalizedPhone = normalizedPrimary,
                matchedSavedContact = false,
            )
        }

        val cached = candidates.firstNotNullOfOrNull { contactMetaCache.get(it) }
        val meta = cached ?: candidates.firstNotNullOfOrNull { queryPhoneLookup(context, it) }
            ?.also { resolved ->
                candidates.forEach { key -> contactMetaCache.put(key, resolved) }
            }

        if (meta != null) {
            val thumbUri = meta.photoThumbnailUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val fullPhotoUri = meta.photoUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val bitmap = decodeContactPhoto(context, meta, thumbUri, fullPhotoUri)
                ?: CallerPhotoResolver.resolve(
                    context = context,
                    callerDisplayName = meta.displayName,
                    phoneNumberOrUri = rawPhone,
                    notificationExtras = notificationExtras,
                )
            return ResolvedCaller(
                displayName = meta.displayName,
                photoThumbnailUri = thumbUri,
                photoUri = fullPhotoUri,
                photoBitmap = bitmap,
                normalizedPhone = normalizedPrimary,
                matchedSavedContact = true,
            )
        }

        val resolvedBitmap = CallerPhotoResolver.resolve(
            context = context,
            callerDisplayName = cleanFallback,
            phoneNumberOrUri = rawPhone,
            notificationExtras = notificationExtras,
        )
        return ResolvedCaller(
            displayName = cleanFallback ?: rawPhone ?: "Call",
            photoBitmap = resolvedBitmap,
            normalizedPhone = normalizedPrimary,
            matchedSavedContact = false,
        )
    }

    internal fun looksLikePhoneNumber(value: String): Boolean {
        val digits = value.count { it.isDigit() }
        return digits >= 6 && value.all { it.isDigit() || it in "+- ()" }
    }

    private fun queryPhoneLookup(context: Context, phoneCandidate: String): CachedContactMeta? = runCatching {
        val lookupUri = Uri.withAppendedPath(
            ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
            Uri.encode(phoneCandidate),
        )
        val projection = arrayOf(
            ContactsContract.PhoneLookup._ID,
            ContactsContract.PhoneLookup.LOOKUP_KEY,
            ContactsContract.PhoneLookup.DISPLAY_NAME,
            ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI,
            ContactsContract.PhoneLookup.PHOTO_URI,
        )
        context.contentResolver.query(lookupUri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val idIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup._ID)
            val keyIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.LOOKUP_KEY)
            val nameIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
            val thumbIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI)
            val photoIdx = cursor.getColumnIndex(ContactsContract.PhoneLookup.PHOTO_URI)

            val savedName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim() else null
            if (savedName.isNullOrEmpty()) return@use null

            val thumbUri = if (thumbIdx >= 0) cursor.getString(thumbIdx) else null
            val photoUri = if (photoIdx >= 0) cursor.getString(photoIdx) else null
            val contactLookupUri = if (idIdx >= 0 && keyIdx >= 0) {
                val contactId = cursor.getLong(idIdx)
                val lookupKey = cursor.getString(keyIdx)
                ContactsContract.Contacts.getLookupUri(contactId, lookupKey)?.toString()
            } else {
                null
            }
            CachedContactMeta(
                displayName = savedName,
                photoThumbnailUri = thumbUri,
                photoUri = photoUri,
                lookupUri = contactLookupUri,
            )
        }
    }.getOrNull()

    private fun decodeContactPhoto(
        context: Context,
        meta: CachedContactMeta,
        thumbUri: Uri?,
        photoUri: Uri?,
    ): Bitmap? {
        meta.lookupUri?.let { raw ->
            runCatching {
                ContactsContract.Contacts.openContactPhotoInputStream(
                    context.contentResolver,
                    Uri.parse(raw),
                    true,
                )?.use { stream -> BitmapFactory.decodeStream(stream) }
            }.getOrNull()?.let { return it }
        }
        val uriToDecode = photoUri ?: thumbUri ?: return null
        return runCatching {
            context.contentResolver.openInputStream(uriToDecode)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }
}
