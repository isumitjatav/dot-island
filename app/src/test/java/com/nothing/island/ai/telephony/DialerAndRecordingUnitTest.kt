package com.nothing.island.ai.telephony

import android.media.MediaRecorder
import android.provider.CallLog
import com.nothing.island.ai.ui.screens.CallLogItem
import com.nothing.island.ai.ui.screens.ContactItem
import com.nothing.island.ai.ui.screens.T9Matcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for:
 * 1. Consecutive call-log grouping (`count` + latest timestamp) and All/Missed filtering.
 * 2. T9 / prefix contact & recents matching with normalized deduplication.
 * 3. Audio source fallback (`VOICE_COMMUNICATION` -> `VOICE_RECOGNITION` -> `MIC`) & recording state transitions.
 */
class DialerAndRecordingUnitTest {

    @Test
    fun testConsecutiveCallLogGrouping_preservesOrderAndCountsDuplicates() {
        val entries = listOf(
            CallLogItem(id = 10L, number = "+91 98765-43210", name = "Alex", type = CallLog.Calls.MISSED_TYPE, dateMs = 5000L, durationSec = 0L),
            CallLogItem(id = 9L, number = "9876543210", name = null, type = CallLog.Calls.INCOMING_TYPE, dateMs = 4000L, durationSec = 25L),
            CallLogItem(id = 8L, number = "+91 91234-56789", name = "Sam", type = CallLog.Calls.OUTGOING_TYPE, dateMs = 3000L, durationSec = 60L),
            CallLogItem(id = 7L, number = "9876543210", name = "Alex", type = CallLog.Calls.OUTGOING_TYPE, dateMs = 2000L, durationSec = 10L),
        )

        val grouped = DialerRepository.groupConsecutiveCallLogs(entries)

        assertEquals(3, grouped.size)
        // First group: 2 consecutive calls from Alex, newest type MISSED, latest timestamp 5000L
        assertEquals(2, grouped[0].count)
        assertEquals("Alex", grouped[0].name)
        assertEquals(5000L, grouped[0].dateMs)
        assertEquals(CallLog.Calls.MISSED_TYPE, grouped[0].type)
        assertEquals(2, grouped[0].entries.size)

        // Second group: Sam (1)
        assertEquals(1, grouped[1].count)
        assertEquals("Sam", grouped[1].name)

        // Third group: non-consecutive Alex (1) stays separate
        assertEquals(1, grouped[2].count)
        assertEquals(2000L, grouped[2].dateMs)
    }

    @Test
    fun testCallLogFilter_allAndMissed() {
        val entries = listOf(
            CallLogItem(id = 1L, number = "9876500001", name = "Alex", type = CallLog.Calls.MISSED_TYPE, dateMs = 5000L, durationSec = 0L),
            CallLogItem(id = 2L, number = "9876500002", name = "Sam", type = CallLog.Calls.OUTGOING_TYPE, dateMs = 4000L, durationSec = 42L),
            CallLogItem(id = 3L, number = "9876500003", name = "Priya", type = CallLog.Calls.MISSED_TYPE, dateMs = 3000L, durationSec = 0L),
        )
        val grouped = DialerRepository.groupConsecutiveCallLogs(entries)

        val all = DialerRepository.filterGroupedCallLogs(grouped, CallLogFilter.ALL)
        val missed = DialerRepository.filterGroupedCallLogs(grouped, CallLogFilter.MISSED)

        assertEquals(3, all.size)
        assertEquals(2, missed.size)
        assertEquals(listOf("Alex", "Priya"), missed.map { it.name })
    }

    @Test
    fun testT9MatchDialCandidates_matchesContactsAndRecentsAndDeduplicates() {
        val contacts = listOf(
            ContactItem(id = "c1", name = "Alice Johnson", number = "+91 98765 11111"),
            ContactItem(id = "c2", name = "Carl Pei", number = "+44 7700 900123"),
        )
        val recents = listOf(
            // Duplicate number of Alice (should not appear twice)
            CallLogItem(id = 100L, number = "9876511111", name = "Alice Johnson", type = CallLog.Calls.INCOMING_TYPE, dateMs = 9000L, durationSec = 10L),
            // Recent-only caller matching "2539" (A-L-E-X -> 2-5-3-9)
            CallLogItem(id = 101L, number = "9988776655", name = "Alex Brown", type = CallLog.Calls.MISSED_TYPE, dateMs = 8000L, durationSec = 0L),
        )

        // "25" matches Alice (25423) and Alex (2539)
        val nameMatches = T9Matcher.matchDialCandidates("25", contacts, recents)
        assertEquals(listOf("Alice Johnson", "Alex Brown"), nameMatches.map { it.name })

        // Prefix number matching against Carl
        val numberMatches = T9Matcher.matchDialCandidates("9001", contacts, recents)
        assertEquals(listOf("Carl Pei"), numberMatches.map { it.name })

        // Empty query returns nothing
        assertTrue(T9Matcher.matchDialCandidates("", contacts, recents).isEmpty())
    }

    @Test
    fun testCallRecordingAudioSourceFallback_selectsFirstWorkingOrFailsCleanly() {
        // 1. VOICE_CALL succeeds when OEM permits Default Dialer call capture
        val voiceCallOk = CallRecordingSourceSelector.selectFirstWorkingSource { src ->
            src.audioSource == MediaRecorder.AudioSource.VOICE_CALL
        }
        assertTrue(voiceCallOk.succeeded)
        assertEquals("VOICE_CALL", voiceCallOk.selectedSource?.label)
        assertEquals(listOf("VOICE_CALL"), voiceCallOk.attemptedSources)

        // 2. VOICE_CALL blocked -> falls back to VOICE_COMMUNICATION
        val commFallback = CallRecordingSourceSelector.selectFirstWorkingSource { src ->
            src.audioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION
        }
        assertTrue(commFallback.succeeded)
        assertEquals("VOICE_COMMUNICATION", commFallback.selectedSource?.label)
        assertEquals(listOf("VOICE_CALL", "VOICE_COMMUNICATION"), commFallback.attemptedSources)

        // 3. VOICE_CALL + VOICE_COMMUNICATION blocked -> falls back to VOICE_RECOGNITION
        val recognitionFallback = CallRecordingSourceSelector.selectFirstWorkingSource { src ->
            when (src.audioSource) {
                MediaRecorder.AudioSource.VOICE_CALL,
                MediaRecorder.AudioSource.VOICE_COMMUNICATION -> error("OEM blocked call uplink")
                MediaRecorder.AudioSource.VOICE_RECOGNITION -> true
                else -> false
            }
        }
        assertTrue(recognitionFallback.succeeded)
        assertEquals("VOICE_RECOGNITION", recognitionFallback.selectedSource?.label)
        assertEquals(
            listOf("VOICE_CALL", "VOICE_COMMUNICATION", "VOICE_RECOGNITION"),
            recognitionFallback.attemptedSources,
        )

        // 4. Falls all the way back to MIC
        val micFallback = CallRecordingSourceSelector.selectFirstWorkingSource { src ->
            src.audioSource == MediaRecorder.AudioSource.MIC
        }
        assertTrue(micFallback.succeeded)
        assertEquals("MIC", micFallback.selectedSource?.label)
        assertEquals(
            listOf("VOICE_CALL", "VOICE_COMMUNICATION", "VOICE_RECOGNITION", "MIC"),
            micFallback.attemptedSources,
        )

        // 5. All blocked -> fails gracefully with diagnostic message
        val allBlocked = CallRecordingSourceSelector.selectFirstWorkingSource { false }
        assertFalse(allBlocked.succeeded)
        assertNull(allBlocked.selectedSource)
        assertTrue(
            allBlocked.failureReason.orEmpty().contains("VOICE_CALL -> VOICE_COMMUNICATION -> VOICE_RECOGNITION -> MIC"),
        )
    }

    @Test
    fun testSilenceDetectionAndFallbackSelection_flagsZeroAmplitudeAfterWindow() {
        assertFalse(CallRecordingSourceSelector.shouldFlagSilentCapture(durationMs = 800L, peakMaxAmplitude = 0))
        assertTrue(CallRecordingSourceSelector.shouldFlagSilentCapture(durationMs = 1500L, peakMaxAmplitude = 0))
        assertFalse(CallRecordingSourceSelector.shouldFlagSilentCapture(durationMs = 2000L, peakMaxAmplitude = 42))
        assertTrue(CallRecordingSourceSelector.SILENT_CAPTURE_WARNING.contains("Speakerphone"))

        val tried = mutableListOf("VOICE_CALL", "VOICE_COMMUNICATION")
        val next = CallRecordingSourceSelector.findNextFallbackSource(tried)
        assertEquals("VOICE_RECOGNITION", next?.label)
        tried.add("VOICE_RECOGNITION")
        assertEquals("MIC", CallRecordingSourceSelector.findNextFallbackSource(tried)?.label)
        tried.add("MIC")
        assertNull(CallRecordingSourceSelector.findNextFallbackSource(tried))
    }

    @Test
    fun testCallRecordingStateTransitions_andDefaultOptInOff() {
        // Opt-in defaults to off
        assertFalse(CallPreferences.DEFAULTS.callRecordingOptIn)

        val idle = CallRecordingState()
        val started = CallRecordingSourceSelector.transitionStarted(
            current = idle,
            sourceLabel = "VOICE_RECOGNITION",
            callerName = "Alex",
            phoneNumber = "+919876543210",
        )
        assertTrue(started.isRecording)
        assertEquals("VOICE_RECOGNITION", started.activeSourceLabel)
        assertEquals(0L, started.elapsedSeconds)

        val ticked = CallRecordingSourceSelector.transitionTick(
            CallRecordingSourceSelector.transitionTick(started),
        )
        assertEquals(2L, ticked.elapsedSeconds)

        val savedClip = CallRecordingClip(
            id = "clip_1",
            displayName = "DotIslandCall__1700000000000__Alex__+919876543210.m4a",
            callerName = "Alex",
            phoneNumber = "+919876543210",
            durationMs = 2000L,
            createdAtMs = 1700000000000L,
            fileSizeBytes = 12345L,
        )
        val stopped = CallRecordingSourceSelector.transitionStopped(ticked, savedClip)
        assertFalse(stopped.isRecording)
        assertEquals(0L, stopped.elapsedSeconds)
        assertNull(stopped.activeSourceLabel)
        assertEquals(savedClip, stopped.lastSavedClip)

        val failed = CallRecordingSourceSelector.transitionFailed(started, "Permission denied")
        assertFalse(failed.isRecording)
        assertEquals("Permission denied", failed.lastError)
    }

    @Test
    fun testRecordingFilenameOmitsPiiAndLegacyMetadataStillParses() {
        val privateName = CallRecordingManager.buildRecordingFileName(
            timestampMs = 1700000001234L,
            callerName = "Carl Pei",
            phoneNumber = "+1 555-0199",
            uniqueId = "a1b2c3d4e5f6",
        )
        assertEquals("DotIslandCall__1700000001234__a1b2c3d4e5f6.m4a", privateName)
        assertFalse("Private filename must not expose caller name", privateName.contains("Carl", ignoreCase = true))
        assertFalse("Private filename must not expose caller surname", privateName.contains("Pei", ignoreCase = true))
        assertFalse("Private filename must not expose phone number", privateName.contains("0199"))

        val parsedPrivate = CallRecordingManager.parseRecordingMetadata(privateName)
        assertEquals(1700000001234L, parsedPrivate.timestampMs)
        assertEquals("Private Call", parsedPrivate.callerName)
        assertEquals("", parsedPrivate.phoneNumber)

        // Legacy MediaStore filenames remain readable without data loss
        val legacyParsed = CallRecordingManager.parseRecordingMetadata(
            "DotIslandCall__1700000001234__Carl-Pei__+1555-0199.m4a",
        )
        assertEquals(1700000001234L, legacyParsed.timestampMs)
        assertEquals("Carl Pei", legacyParsed.callerName)
        assertEquals("+1555-0199", legacyParsed.phoneNumber)
    }

    @Test
    fun testPrivateRecordingDirectoryAndMetadataIsolation() {
        val tempRoot = java.nio.file.Files.createTempDirectory("dot_island_rec_test").toFile()
        try {
            val mockContext = object : android.content.ContextWrapper(null) {
                override fun getFilesDir(): java.io.File = tempRoot
            }
            val fileName = CallRecordingManager.buildRecordingFileName(1700000005678L, "Anoop", "+919876543210")
            val clipFile = java.io.File(java.io.File(tempRoot, "call_recordings").apply { mkdirs() }, fileName)
            clipFile.writeBytes(byteArrayOf(1, 2, 3, 4))

            CallRecordingManager.savePrivateMetadata(
                context = mockContext,
                fileName = fileName,
                callerName = "Anoop",
                phoneNumber = "+919876543210",
                createdAtMs = 1700000005678L,
                durationMs = 4200L,
            )

            val metaFile = java.io.File(java.io.File(tempRoot, "call_recordings"), "call_recordings_meta.properties")
            val encryptedText = metaFile.readText(Charsets.UTF_8)
            assertTrue("Metadata file must be encrypted with DI_ENC_V1 prefix", encryptedText.startsWith("DI_ENC_V1:"))
            assertFalse("Metadata file must not store caller name in plaintext", encryptedText.contains("Anoop"))
            assertFalse("Metadata file must not store phone number in plaintext", encryptedText.contains("9876543210"))

            val loaded = CallRecordingManager.loadPrivateMetadataMap(mockContext)
            assertTrue(loaded.containsKey(fileName))
            assertEquals("Anoop", loaded[fileName]?.callerName)
            assertEquals("+919876543210", loaded[fileName]?.phoneNumber)
            assertEquals(4200L, loaded[fileName]?.durationMs)

            CallRecordingManager.removePrivateMetadata(mockContext, fileName)
            assertFalse(CallRecordingManager.loadPrivateMetadataMap(mockContext).containsKey(fileName))

            // Legacy plaintext properties migrate cleanly to encrypted storage on read
            metaFile.writeText(
                "legacy_clip.m4a.caller=Legacy Caller\nlegacy_clip.m4a.phone=+15550100\nlegacy_clip.m4a.ts=1700000009999\nlegacy_clip.m4a.dur=3100\n",
                Charsets.UTF_8,
            )
            val migrated = CallRecordingManager.loadPrivateMetadataMap(mockContext)
            assertEquals("Legacy Caller", migrated["legacy_clip.m4a"]?.callerName)
            assertEquals("+15550100", migrated["legacy_clip.m4a"]?.phoneNumber)
            val rewrittenText = metaFile.readText(Charsets.UTF_8)
            assertTrue("Legacy plaintext metadata must be migrated to DI_ENC_V1", rewrittenText.startsWith("DI_ENC_V1:"))
            assertFalse(rewrittenText.contains("Legacy Caller"))
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun testReleaseCleansPlaybackAndRecordingStateWithoutCrash() {
        CallRecordingManager.release()
        assertFalse(CallRecordingManager.state.value.isRecording)
        assertEquals(RecordingPlaybackState(), CallRecordingManager.playbackState.value)
    }
}
