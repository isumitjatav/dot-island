package com.nothing.island.ai.telephony

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.nothing.island.ai.IslandOverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale
import java.util.Properties
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class CallRecordingSource(
    val audioSource: Int,
    val label: String,
)

data class AudioSourceAttemptResult(
    val succeeded: Boolean,
    val selectedSource: CallRecordingSource?,
    val attemptedSources: List<String>,
    val failureReason: String? = null,
)

data class CallRecordingClip(
    val id: String,
    val displayName: String,
    val callerName: String,
    val phoneNumber: String,
    val durationMs: Long,
    val createdAtMs: Long,
    val fileSizeBytes: Long,
    val contentUriString: String? = null,
    val filePath: String? = null,
)

data class CallRecordingState(
    val isRecording: Boolean = false,
    val elapsedSeconds: Long = 0L,
    val activeSourceLabel: String? = null,
    val callerName: String? = null,
    val phoneNumber: String? = null,
    val lastError: String? = null,
    val lastSavedClip: CallRecordingClip? = null,
)

data class RecordingPlaybackState(
    val playingClipId: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
)

/**
 * Pure, JVM-testable audio source fallback & state transition engine for silent call recording.
 */
object CallRecordingSourceSelector {
    const val SILENCE_CHECK_WINDOW_MS = 1500L
    const val SILENT_CAPTURE_WARNING =
        "No audio captured — enable Speakerphone on Android 10+ devices"

    val CANDIDATE_SOURCES = listOf(
        CallRecordingSource(MediaRecorder.AudioSource.VOICE_CALL, "VOICE_CALL"),
        CallRecordingSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION, "VOICE_COMMUNICATION"),
        CallRecordingSource(MediaRecorder.AudioSource.VOICE_RECOGNITION, "VOICE_RECOGNITION"),
        CallRecordingSource(MediaRecorder.AudioSource.MIC, "MIC"),
    )

    fun findNextFallbackSource(
        attemptedSources: Collection<String>,
        sources: List<CallRecordingSource> = CANDIDATE_SOURCES,
    ): CallRecordingSource? = sources.firstOrNull { it.label !in attemptedSources }

    fun shouldFlagSilentCapture(
        durationMs: Long,
        peakMaxAmplitude: Int,
        silenceWindowMs: Long = SILENCE_CHECK_WINDOW_MS,
    ): Boolean = durationMs >= silenceWindowMs && peakMaxAmplitude <= 0

    fun selectFirstWorkingSource(
        sources: List<CallRecordingSource> = CANDIDATE_SOURCES,
        attemptStart: (CallRecordingSource) -> Boolean,
    ): AudioSourceAttemptResult {
        val attempted = mutableListOf<String>()
        for (source in sources) {
            attempted.add(source.label)
            val ok = runCatching { attemptStart(source) }.getOrDefault(false)
            if (ok) {
                return AudioSourceAttemptResult(
                    succeeded = true,
                    selectedSource = source,
                    attemptedSources = attempted,
                )
            }
        }
        return AudioSourceAttemptResult(
            succeeded = false,
            selectedSource = null,
            attemptedSources = attempted,
            failureReason = "All audio sources blocked or unavailable (${attempted.joinToString(" -> ")})",
        )
    }

    fun transitionStarted(
        current: CallRecordingState,
        sourceLabel: String,
        callerName: String?,
        phoneNumber: String?,
    ): CallRecordingState = current.copy(
        isRecording = true,
        elapsedSeconds = 0L,
        activeSourceLabel = sourceLabel,
        callerName = callerName,
        phoneNumber = phoneNumber,
        lastError = null,
    )

    fun transitionTick(current: CallRecordingState): CallRecordingState =
        if (!current.isRecording) current else current.copy(elapsedSeconds = current.elapsedSeconds + 1L)

    fun transitionStopped(
        current: CallRecordingState,
        savedClip: CallRecordingClip?,
        error: String? = null,
    ): CallRecordingState = current.copy(
        isRecording = false,
        elapsedSeconds = 0L,
        activeSourceLabel = null,
        lastError = error,
        lastSavedClip = savedClip ?: current.lastSavedClip,
    )

    fun transitionFailed(
        current: CallRecordingState,
        error: String,
    ): CallRecordingState = current.copy(
        isRecording = false,
        elapsedSeconds = 0L,
        activeSourceLabel = null,
        callerName = null,
        phoneNumber = null,
        lastError = error,
    )
}

/**
 * Silent, opt-in local call recorder.
 * - Plays zero start/stop announcement tones or TTS prompts.
 * - Falls back gracefully across VOICE_COMMUNICATION -> VOICE_RECOGNITION -> MIC.
 * - Stores local .m4a clips under Music/DotIslandRecordings (MediaStore) or app-private call_recordings/.
 */
object CallRecordingManager {
    private const val TAG = "CallRecordingManager"
    private const val RELATIVE_RECORDINGS_DIR = "DotIslandRecordings"
    private const val PRIVATE_DIR_NAME = "call_recordings"
    private const val META_INDEX_FILENAME = "call_recordings_meta.properties"
    private const val META_KEYSTORE_ALIAS = "dot_island_call_rec_meta_aes_v1"
    private const val META_ENC_PREFIX = "DI_ENC_V1:"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128
    private const val FILENAME_PREFIX = "DotIslandCall"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(CallRecordingState())
    val state: StateFlow<CallRecordingState> = _state.asStateFlow()

    private val _recordings = MutableStateFlow<List<CallRecordingClip>>(emptyList())
    val recordings: StateFlow<List<CallRecordingClip>> = _recordings.asStateFlow()

    private val _playbackState = MutableStateFlow(RecordingPlaybackState())
    val playbackState: StateFlow<RecordingPlaybackState> = _playbackState.asStateFlow()

    private var activeRecorder: MediaRecorder? = null
    private var activePfd: ParcelFileDescriptor? = null
    private var activeMediaStoreUri: Uri? = null
    private var activePrivateFile: File? = null
    private var recordingStartedAtMs: Long = 0L
    @Volatile
    private var segmentStartedAtMs: Long = 0L
    @Volatile
    private var peakAmplitudeDuringRecording: Int = 0
    private val attemptedSessionSources = mutableListOf<String>()
    private var activeCallerName: String = "Unknown"
    private var activePhoneNumber: String = ""
    private var activeFileDisplayName: String = ""
    private var tickerJob: Job? = null

    private var mediaPlayer: MediaPlayer? = null
    private var playbackTickerJob: Job? = null

    fun hasRecordPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    @Synchronized
    fun startRecording(
        context: Context,
        callerName: String?,
        phoneNumber: String?,
    ): Boolean {
        val appContext = context.applicationContext ?: context
        if (_state.value.isRecording) return true
        if (!hasRecordPermission(appContext)) {
            _state.value = CallRecordingSourceSelector.transitionFailed(
                _state.value,
                "Microphone permission is required for call recording.",
            )
            return false
        }

        // Android 14–16 (targetSdk 36) silently zeros mic frames unless a MICROPHONE FGS is active.
        IslandOverlayService.promoteMicrophoneForeground(appContext)
        logAudioRoutingSnapshot(appContext)

        val nowMs = System.currentTimeMillis()
        val resolvedCaller = callerName?.trim()?.takeIf { it.isNotEmpty() } ?: "Unknown"
        val resolvedPhone = phoneNumber?.trim().orEmpty()
        val fileName = buildRecordingFileName(nowMs, resolvedCaller, resolvedPhone)

        attemptedSessionSources.clear()
        peakAmplitudeDuringRecording = 0
        val result = startRecorderWithSources(appContext, CallRecordingSourceSelector.CANDIDATE_SOURCES, fileName)
        attemptedSessionSources.addAll(result.attemptedSources)

        if (!result.succeeded || result.selectedSource == null) {
            IslandOverlayService.demoteMicrophoneForeground(appContext)
            _state.value = CallRecordingSourceSelector.transitionFailed(
                _state.value,
                result.failureReason ?: "Device blocked call audio capture.",
            )
            Log.w(TAG, "Call recording failed to initialize any audio source (${result.attemptedSources.joinToString(" -> ")})")
            return false
        }

        recordingStartedAtMs = nowMs
        segmentStartedAtMs = nowMs
        activeCallerName = resolvedCaller
        activePhoneNumber = resolvedPhone
        activeFileDisplayName = fileName
        _state.value = CallRecordingSourceSelector.transitionStarted(
            current = _state.value,
            sourceLabel = result.selectedSource.label,
            callerName = resolvedCaller,
            phoneNumber = resolvedPhone,
        )
        startTicker(appContext)
        Log.i(
            TAG,
            "Silent call recording started using ${result.selectedSource.label} (tried=${result.attemptedSources.joinToString(" -> ")}) -> $fileName",
        )
        return true
    }

    private fun startRecorderWithSources(
        appContext: Context,
        sources: List<CallRecordingSource>,
        fileName: String,
    ): AudioSourceAttemptResult {
        var pendingUri: Uri? = null
        var pendingPrivateFile: File? = null
        var preparedPfd: ParcelFileDescriptor? = null
        var startedRecorder: MediaRecorder? = null

        val result = CallRecordingSourceSelector.selectFirstWorkingSource(sources) { source ->
            cleanupPendingHandles(appContext.contentResolver, pendingUri, pendingPrivateFile, preparedPfd, startedRecorder)
            pendingUri = null
            pendingPrivateFile = null
            preparedPfd = null
            startedRecorder = null

            val target = prepareOutputTarget(appContext, fileName) ?: return@selectFirstWorkingSource false
            pendingUri = target.mediaStoreUri
            pendingPrivateFile = target.privateFile
            preparedPfd = target.pfd

            val recorder = createMediaRecorder(appContext)
            try {
                recorder.setAudioSource(source.audioSource)
                recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                recorder.setAudioEncodingBitRate(128_000)
                recorder.setAudioSamplingRate(44_100)
                recorder.setAudioChannels(1)
                if (preparedPfd != null) {
                    recorder.setOutputFile(preparedPfd!!.fileDescriptor)
                } else if (pendingPrivateFile != null) {
                    recorder.setOutputFile(pendingPrivateFile!!.absolutePath)
                } else {
                    return@selectFirstWorkingSource false
                }
                recorder.prepare()
                recorder.start()
                startedRecorder = recorder
                true
            } catch (e: Exception) {
                Log.w(TAG, "AudioSource ${source.label} unavailable: ${e.message}")
                runCatching { recorder.release() }
                cleanupPendingHandles(appContext.contentResolver, pendingUri, pendingPrivateFile, preparedPfd, null)
                pendingUri = null
                pendingPrivateFile = null
                preparedPfd = null
                false
            }
        }

        if (result.succeeded && startedRecorder != null) {
            activeRecorder = startedRecorder
            activeMediaStoreUri = pendingUri
            activePrivateFile = pendingPrivateFile
            activePfd = preparedPfd
        } else {
            cleanupPendingHandles(appContext.contentResolver, pendingUri, pendingPrivateFile, preparedPfd, startedRecorder)
        }
        return result
    }

    @Synchronized
    private fun attemptSilentFallbackLocked(appContext: Context) {
        if (!_state.value.isRecording || activeRecorder == null) return
        if (peakAmplitudeDuringRecording > 0) return

        val remainingSources = CallRecordingSourceSelector.CANDIDATE_SOURCES.filter {
            it.label !in attemptedSessionSources
        }
        val previousLabel = _state.value.activeSourceLabel ?: "UNKNOWN"
        if (remainingSources.isEmpty()) {
            if (_state.value.lastError == null) {
                Log.w(TAG, "AudioSource $previousLabel captured silence (maxAmplitude=0); no fallback sources left.")
                _state.value = _state.value.copy(lastError = CallRecordingSourceSelector.SILENT_CAPTURE_WARNING)
            }
            return
        }

        val oldRecorder = activeRecorder
        val oldPfd = activePfd
        val oldUri = activeMediaStoreUri
        val oldFile = activePrivateFile
        activeRecorder = null
        activePfd = null
        activeMediaStoreUri = null
        activePrivateFile = null

        runCatching { oldRecorder?.stop() }
        runCatching { oldRecorder?.reset() }
        runCatching { oldRecorder?.release() }
        runCatching { oldPfd?.close() }
        deleteQuietly(appContext.contentResolver, oldUri, oldFile)

        val fallbackFileName = buildRecordingFileName(System.currentTimeMillis())
        val fallbackResult = startRecorderWithSources(appContext, remainingSources, fallbackFileName)
        attemptedSessionSources.addAll(fallbackResult.attemptedSources)

        if (fallbackResult.succeeded && fallbackResult.selectedSource != null) {
            activeFileDisplayName = fallbackFileName
            segmentStartedAtMs = System.currentTimeMillis()
            peakAmplitudeDuringRecording = 0
            _state.value = _state.value.copy(
                activeSourceLabel = fallbackResult.selectedSource.label,
                lastError = null,
            )
            Log.w(
                TAG,
                "AudioSource $previousLabel captured silence (maxAmplitude=0); switched to ${fallbackResult.selectedSource.label}",
            )
        } else {
            Log.w(
                TAG,
                "Fallback after silent $previousLabel failed (${fallbackResult.attemptedSources.joinToString(" -> ")})",
            )
            tickerJob?.cancel()
            tickerJob = null
            IslandOverlayService.demoteMicrophoneForeground(appContext)
            _state.value = CallRecordingSourceSelector.transitionFailed(
                _state.value,
                CallRecordingSourceSelector.SILENT_CAPTURE_WARNING,
            )
        }
    }

    private fun logAudioRoutingSnapshot(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            @Suppress("DEPRECATION")
            val speakerOn = am.isSpeakerphoneOn
            Log.i(TAG, "Recording audio routing snapshot: mode=${am.mode}, speaker=$speakerOn, micMuted=${am.isMicrophoneMute}")
        }
    }

    @Synchronized
    fun stopRecording(context: Context): CallRecordingClip? {
        val appContext = context.applicationContext ?: context
        tickerJob?.cancel()
        tickerJob = null

        val recorder = activeRecorder
        val pfd = activePfd
        val uri = activeMediaStoreUri
        val file = activePrivateFile
        val wasRecording = _state.value.isRecording || recorder != null
        val usedSource = _state.value.activeSourceLabel

        activeRecorder = null
        activePfd = null
        activeMediaStoreUri = null
        activePrivateFile = null
        IslandOverlayService.demoteMicrophoneForeground(appContext)

        if (!wasRecording) {
            _state.value = CallRecordingSourceSelector.transitionStopped(_state.value, null)
            return null
        }

        val sampleBeforeStop = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        if (sampleBeforeStop > peakAmplitudeDuringRecording) {
            peakAmplitudeDuringRecording = sampleBeforeStop
        }

        val totalDurationMs = (System.currentTimeMillis() - recordingStartedAtMs).coerceAtLeast(0L)
        val segmentDurationMs = (System.currentTimeMillis() - segmentStartedAtMs).coerceAtLeast(0L)
        var stopFailed = false
        try {
            recorder?.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "MediaRecorder stop failed (short or empty stream): ${e.message}")
            stopFailed = true
        } finally {
            runCatching { recorder?.reset() }
            runCatching { recorder?.release() }
            runCatching { pfd?.close() }
        }

        if (stopFailed || totalDurationMs < 400L) {
            deleteQuietly(appContext.contentResolver, uri, file)
            _state.value = CallRecordingSourceSelector.transitionStopped(
                _state.value,
                savedClip = null,
                error = if (stopFailed) "Recording stopped cleanly with no valid audio frames." else null,
            )
            return null
        }

        if (CallRecordingSourceSelector.shouldFlagSilentCapture(segmentDurationMs, peakAmplitudeDuringRecording)) {
            deleteQuietly(appContext.contentResolver, uri, file)
            Log.w(TAG, "Discarding silent call recording (durationMs=$totalDurationMs, maxAmplitude=0, source=$usedSource)")
            _state.value = CallRecordingSourceSelector.transitionStopped(
                _state.value,
                savedClip = null,
                error = CallRecordingSourceSelector.SILENT_CAPTURE_WARNING,
            )
            return null
        }

        var fileSize = 0L
        if (uri != null) {
            val values = ContentValues().apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.IS_PENDING, 0)
                }
                put(MediaStore.Audio.Media.DURATION, totalDurationMs)
            }
            runCatching { appContext.contentResolver.update(uri, values, null, null) }
            fileSize = queryUriSize(appContext.contentResolver, uri)
        } else if (file != null && file.exists()) {
            fileSize = file.length()
        }

        if (fileSize <= 0L) {
            deleteQuietly(appContext.contentResolver, uri, file)
            _state.value = CallRecordingSourceSelector.transitionStopped(
                _state.value,
                savedClip = null,
                error = "Empty recording discarded.",
            )
            return null
        }

        val clip = CallRecordingClip(
            id = uri?.toString() ?: file?.absolutePath ?: activeFileDisplayName,
            displayName = activeFileDisplayName,
            callerName = activeCallerName,
            phoneNumber = activePhoneNumber,
            durationMs = totalDurationMs,
            createdAtMs = recordingStartedAtMs,
            fileSizeBytes = fileSize,
            contentUriString = uri?.toString(),
            filePath = file?.absolutePath,
        )
        if (file != null) {
            savePrivateMetadata(
                context = appContext,
                fileName = file.name,
                callerName = activeCallerName,
                phoneNumber = activePhoneNumber,
                createdAtMs = recordingStartedAtMs,
                durationMs = totalDurationMs,
            )
        }
        _state.value = CallRecordingSourceSelector.transitionStopped(_state.value, savedClip = clip, error = null)
        refreshRecordings(appContext)
        Log.i(
            TAG,
            "Silent call recording saved privately: ${clip.displayName} (source=$usedSource, peakAmp=$peakAmplitudeDuringRecording, ${fileSize}B, ${totalDurationMs}ms)",
        )
        return clip
    }

    fun refreshRecordings(context: Context) {
        val appContext = context.applicationContext ?: context
        scope.launch {
            val list = loadRecordingsSync(appContext)
            _recordings.value = list
        }
    }

    fun loadRecordingsSync(context: Context): List<CallRecordingClip> {
        val results = mutableListOf<CallRecordingClip>()
        val seenNames = HashSet<String>()

        // 1. MediaStore Music/DotIslandRecordings
        runCatching {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.RELATIVE_PATH,
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val args = arrayOf("%$RELATIVE_RECORDINGS_DIR%")
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                "${MediaStore.Audio.Media.DATE_ADDED} DESC",
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Audio.Media._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val durIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val dateIdx = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                while (cursor.moveToNext()) {
                    val mediaId = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val displayName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else continue
                    if (displayName.isBlank()) continue
                    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                    val parsed = parseRecordingMetadata(displayName)
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    if (size <= 0L) continue
                    seenNames.add(displayName)
                    results.add(
                        CallRecordingClip(
                            id = uri.toString(),
                            displayName = displayName,
                            callerName = parsed.callerName,
                            phoneNumber = parsed.phoneNumber,
                            durationMs = if (durIdx >= 0) cursor.getLong(durIdx) else 0L,
                            createdAtMs = parsed.timestampMs ?: ((if (dateIdx >= 0) cursor.getLong(dateIdx) else 0L) * 1000L),
                            fileSizeBytes = size,
                            contentUriString = uri.toString(),
                        ),
                    )
                }
            }
        }

        // 2. App-private recordings directory (default for all new clips)
        val privateMeta = loadPrivateMetadataMap(context)
        val privateDir = File(context.filesDir, PRIVATE_DIR_NAME)
        if (privateDir.exists() && privateDir.isDirectory) {
            privateDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".m4a") && it.length() > 0L && it.name !in seenNames }
                ?.forEach { file ->
                    val stored = privateMeta[file.name]
                    val parsed = parseRecordingMetadata(file.name)
                    results.add(
                        CallRecordingClip(
                            id = file.absolutePath,
                            displayName = file.name,
                            callerName = stored?.callerName ?: parsed.callerName,
                            phoneNumber = stored?.phoneNumber ?: parsed.phoneNumber,
                            durationMs = stored?.durationMs ?: 0L,
                            createdAtMs = stored?.createdAtMs ?: parsed.timestampMs ?: file.lastModified(),
                            fileSizeBytes = file.length(),
                            filePath = file.absolutePath,
                        ),
                    )
                }
        }

        return results.sortedByDescending { it.createdAtMs }
    }

    @Synchronized
    fun playRecording(context: Context, clip: CallRecordingClip) {
        val current = _playbackState.value
        if (current.playingClipId == clip.id && mediaPlayer != null) {
            val mp = mediaPlayer ?: return
            if (mp.isPlaying) {
                mp.pause()
                playbackTickerJob?.cancel()
                _playbackState.value = _playbackState.value.copy(isPlaying = false, positionMs = mp.currentPosition.toLong())
            } else {
                mp.start()
                startPlaybackTicker()
                _playbackState.value = _playbackState.value.copy(isPlaying = true)
            }
            return
        }

        stopPlayback()
        val player = MediaPlayer()
        try {
            if (!clip.contentUriString.isNullOrBlank()) {
                player.setDataSource(context, Uri.parse(clip.contentUriString))
            } else if (!clip.filePath.isNullOrBlank()) {
                player.setDataSource(clip.filePath)
            } else {
                player.release()
                return
            }
            player.prepare()
            player.setOnCompletionListener {
                stopPlayback()
            }
            player.start()
            mediaPlayer = player
            _playbackState.value = RecordingPlaybackState(
                playingClipId = clip.id,
                isPlaying = true,
                positionMs = 0L,
                durationMs = player.duration.toLong().coerceAtLeast(clip.durationMs),
            )
            startPlaybackTicker()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to play recording clip (contentUri=${!clip.contentUriString.isNullOrBlank()})", e)
            runCatching { player.release() }
            stopPlayback()
        }
    }

    @Synchronized
    fun stopPlayback() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.stop()
            }
        }
        runCatching { mediaPlayer?.reset() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        _playbackState.value = RecordingPlaybackState()
    }

    @Synchronized
    fun release(context: Context? = null) {
        if (context != null) {
            runCatching { stopRecording(context) }
        } else {
            tickerJob?.cancel()
            tickerJob = null
            runCatching { activeRecorder?.reset() }
            runCatching { activeRecorder?.release() }
            activeRecorder = null
            runCatching { activePfd?.close() }
            activePfd = null
            activeMediaStoreUri = null
            activePrivateFile = null
        }
        stopPlayback()
    }

    fun deleteRecording(context: Context, clip: CallRecordingClip): Boolean {
        if (_playbackState.value.playingClipId == clip.id) {
            stopPlayback()
        }
        var deleted = false
        if (!clip.contentUriString.isNullOrBlank()) {
            deleted = runCatching {
                context.contentResolver.delete(Uri.parse(clip.contentUriString), null, null) > 0
            }.getOrDefault(false)
        }
        if (!clip.filePath.isNullOrBlank()) {
            val f = File(clip.filePath)
            val fileDeleted = runCatching { f.delete() }.getOrDefault(false)
            if (fileDeleted) {
                removePrivateMetadata(context, f.name)
            }
            deleted = deleted || fileDeleted
        }
        if (deleted) {
            refreshRecordings(context)
        }
        return deleted
    }

    fun buildShareIntent(context: Context, clip: CallRecordingClip): Intent? {
        val shareUri: Uri? = when {
            !clip.contentUriString.isNullOrBlank() -> Uri.parse(clip.contentUriString)
            !clip.filePath.isNullOrBlank() -> {
                val f = File(clip.filePath)
                if (!f.exists()) null
                else runCatching {
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                }.getOrNull()
            }
            else -> null
        } ?: return null

        return Intent(Intent.ACTION_SEND).apply {
            type = "audio/mp4"
            putExtra(Intent.EXTRA_STREAM, shareUri)
            putExtra(Intent.EXTRA_SUBJECT, "Call recording - ${clip.callerName}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun formatDurationMs(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
    }

    private fun startTicker(appContext: Context) {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var subTick = 0
            while (isActive && _state.value.isRecording) {
                delay(250L)
                if (!_state.value.isRecording) break
                val recorder = activeRecorder
                if (recorder != null) {
                    val sample = runCatching { recorder.maxAmplitude }.getOrDefault(0)
                    if (sample > peakAmplitudeDuringRecording) {
                        peakAmplitudeDuringRecording = sample
                    }
                    val segmentElapsedMs = System.currentTimeMillis() - segmentStartedAtMs
                    if (segmentElapsedMs >= CallRecordingSourceSelector.SILENCE_CHECK_WINDOW_MS &&
                        peakAmplitudeDuringRecording <= 0
                    ) {
                        attemptSilentFallbackLocked(appContext)
                    }
                }
                subTick++
                if (subTick >= 4) {
                    subTick = 0
                    if (_state.value.isRecording) {
                        _state.value = CallRecordingSourceSelector.transitionTick(_state.value)
                    }
                }
            }
        }
    }

    private fun startPlaybackTicker() {
        playbackTickerJob?.cancel()
        playbackTickerJob = scope.launch {
            while (isActive) {
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(0L)
                val dur = runCatching { mp.duration.toLong() }.getOrDefault(_playbackState.value.durationMs)
                _playbackState.value = _playbackState.value.copy(
                    isPlaying = true,
                    positionMs = pos,
                    durationMs = dur.coerceAtLeast(1L),
                )
                delay(250L)
            }
        }
    }

    private data class OutputTarget(
        val mediaStoreUri: Uri? = null,
        val privateFile: File? = null,
        val pfd: ParcelFileDescriptor? = null,
    )

    private fun prepareOutputTarget(context: Context, fileName: String): OutputTarget? {
        val dir = File(context.filesDir, PRIVATE_DIR_NAME).apply { mkdirs() }
        val file = File(dir, fileName)
        return OutputTarget(privateFile = file)
    }

    private fun createMediaRecorder(context: Context): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    private fun cleanupPendingHandles(
        resolver: ContentResolver,
        uri: Uri?,
        file: File?,
        pfd: ParcelFileDescriptor?,
        recorder: MediaRecorder?,
    ) {
        runCatching { recorder?.release() }
        runCatching { pfd?.close() }
        deleteQuietly(resolver, uri, file)
    }

    private fun deleteQuietly(resolver: ContentResolver, uri: Uri?, file: File?) {
        if (uri != null) {
            runCatching { resolver.delete(uri, null, null) }
        }
        if (file != null && file.exists()) {
            runCatching { file.delete() }
        }
    }

    private fun queryUriSize(resolver: ContentResolver, uri: Uri): Long {
        return runCatching {
            resolver.query(uri, arrayOf(MediaStore.Audio.Media.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else 0L
            } ?: 0L
        }.getOrDefault(0L)
    }

    internal fun buildRecordingFileName(
        timestampMs: Long,
        @Suppress("UNUSED_PARAMETER") callerName: String = "",
        @Suppress("UNUSED_PARAMETER") phoneNumber: String = "",
        uniqueId: String = UUID.randomUUID().toString().replace("-", "").take(12),
    ): String {
        val safeId = uniqueId.filter { it.isLetterOrDigit() }.ifBlank { "clip" }.take(16)
        return "${FILENAME_PREFIX}__${timestampMs}__${safeId}.m4a"
    }

    internal data class ParsedRecordingMeta(
        val timestampMs: Long?,
        val callerName: String,
        val phoneNumber: String,
        val durationMs: Long = 0L,
        val createdAtMs: Long? = timestampMs,
    )

    internal fun parseRecordingMetadata(displayName: String): ParsedRecordingMeta {
        val stem = displayName.removeSuffix(".m4a")
        val parts = stem.split("__")
        if (parts.size >= 4 && parts[0] == FILENAME_PREFIX) {
            val ts = parts[1].toLongOrNull()
            val caller = parts[2].replace('-', ' ').ifBlank { "Unknown" }
            val phone = if (parts[3] == "Private") "" else parts[3]
            return ParsedRecordingMeta(ts, caller, phone)
        }
        if (parts.size >= 3 && parts[0] == FILENAME_PREFIX) {
            val ts = parts[1].toLongOrNull()
            return ParsedRecordingMeta(ts, "Private Call", "")
        }
        return ParsedRecordingMeta(null, stem, "")
    }

    private fun metadataFile(context: Context): File {
        val dir = File(context.filesDir, PRIVATE_DIR_NAME).apply { mkdirs() }
        return File(dir, META_INDEX_FILENAME)
    }

    private fun resolveMetadataCipherKey(context: Context): SecretKey {
        val keystoreKey = runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore")
            ks.load(null)
            (ks.getKey(META_KEYSTORE_ALIAS, null) as? SecretKey) ?: run {
                val spec = android.security.keystore.KeyGenParameterSpec.Builder(
                    META_KEYSTORE_ALIAS,
                    android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                        android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
                val gen = KeyGenerator.getInstance(
                    android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
                    "AndroidKeyStore",
                )
                gen.init(spec)
                gen.generateKey()
            }
        }.getOrNull()
        if (keystoreKey != null) return keystoreKey

        // Deterministic fallback strictly for non-Android JVM unit tests; fail closed on Android devices.
        val isJvmUnitTest = Build.FINGERPRINT == null
        if (!isJvmUnitTest) {
            throw IllegalStateException("AndroidKeyStore unavailable for call recording metadata")
        }
        val seed = "${context.filesDir.absolutePath}::dot_island_call_rec_meta_v1".toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(seed)
        return SecretKeySpec(digest, "AES")
    }

    private fun readMetadataPropertiesLocked(context: Context): Properties {
        val metaFile = metadataFile(context)
        val props = Properties()
        if (!metaFile.exists()) return props

        val rawText = runCatching { metaFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (rawText.startsWith(META_ENC_PREFIX)) {
            val encoded = rawText.removePrefix(META_ENC_PREFIX).trim()
            val payload = Base64.getDecoder().decode(encoded)
            if (payload.size <= GCM_IV_LEN) return props
            val iv = payload.copyOfRange(0, GCM_IV_LEN)
            val cipherText = payload.copyOfRange(GCM_IV_LEN, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, resolveMetadataCipherKey(context), GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherText)
            ByteArrayInputStream(plainBytes).use { props.load(it) }
            return props
        }

        // Safe migration path for legacy plaintext .properties entries -> re-encrypt in-place
        if (rawText.isNotBlank()) {
            ByteArrayInputStream(rawText.toByteArray(Charsets.UTF_8)).use { props.load(it) }
            writeMetadataPropertiesLocked(context, props)
        }
        return props
    }

    private fun writeMetadataPropertiesLocked(context: Context, props: Properties) {
        val metaFile = metadataFile(context)
        val plainOut = ByteArrayOutputStream()
        props.store(plainOut, null)
        val plainBytes = plainOut.toByteArray()

        val key = resolveMetadataCipherKey(context)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Note: AndroidKeyStore forbids caller-supplied IV during ENCRYPT_MODE (auto-generates random IV)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv ?: ByteArray(GCM_IV_LEN).also { SecureRandom().nextBytes(it) }
        val cipherText = cipher.doFinal(plainBytes)
        val combined = ByteArray(iv.size + cipherText.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherText, 0, combined, iv.size, cipherText.size)
        val serialized = META_ENC_PREFIX + Base64.getEncoder().encodeToString(combined)
        metaFile.writeText(serialized, Charsets.UTF_8)
    }

    @Synchronized
    internal fun savePrivateMetadata(
        context: Context,
        fileName: String,
        callerName: String,
        phoneNumber: String,
        createdAtMs: Long,
        durationMs: Long,
    ) {
        runCatching {
            val props = readMetadataPropertiesLocked(context)
            props.setProperty("$fileName.caller", callerName)
            props.setProperty("$fileName.phone", phoneNumber)
            props.setProperty("$fileName.ts", createdAtMs.toString())
            props.setProperty("$fileName.dur", durationMs.toString())
            writeMetadataPropertiesLocked(context, props)
        }
    }

    @Synchronized
    internal fun removePrivateMetadata(context: Context, fileName: String) {
        runCatching {
            val metaFile = metadataFile(context)
            if (!metaFile.exists()) return
            val props = readMetadataPropertiesLocked(context)
            var changed = false
            listOf("caller", "phone", "ts", "dur").forEach { suffix ->
                if (props.remove("$fileName.$suffix") != null) changed = true
            }
            if (changed) {
                writeMetadataPropertiesLocked(context, props)
            }
        }
    }

    @Synchronized
    internal fun loadPrivateMetadataMap(context: Context): Map<String, ParsedRecordingMeta> {
        return runCatching {
            val metaFile = metadataFile(context)
            if (!metaFile.exists()) return emptyMap()
            val props = readMetadataPropertiesLocked(context)
            val fileNames = props.stringPropertyNames()
                .mapNotNull { key ->
                    val dotIdx = key.lastIndexOf('.')
                    if (dotIdx > 0) key.substring(0, dotIdx) else null
                }
                .toSet()
            buildMap {
                for (name in fileNames) {
                    val ts = props.getProperty("$name.ts")?.toLongOrNull()?.takeIf { it > 0L }
                    val dur = props.getProperty("$name.dur")?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    val caller = props.getProperty("$name.caller")?.takeIf { it.isNotBlank() } ?: "Private Call"
                    val phone = props.getProperty("$name.phone").orEmpty()
                    put(
                        name,
                        ParsedRecordingMeta(
                            timestampMs = ts,
                            callerName = caller,
                            phoneNumber = phone,
                            durationMs = dur,
                            createdAtMs = ts,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }
}
