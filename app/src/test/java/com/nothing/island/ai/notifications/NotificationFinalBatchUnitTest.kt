package com.nothing.island.ai.notifications

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import com.nothing.island.ai.engine.DownloadProgressState
import com.nothing.island.ai.engine.IslandEvent
import com.nothing.island.ai.engine.IslandEventEngine
import com.nothing.island.ai.engine.IslandPriority
import com.nothing.island.ai.engine.IslandPriorityManager
import com.nothing.island.ai.telephony.DialerBridgeActivity
import com.nothing.island.ai.ui.components.NotificationCardResolver
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * NotificationFinalBatchUnitTest
 *
 * Exhaustive regression and validation test suite for R6 Final Implementation Batch:
 * 1. Inline Notification Replies (RemoteInput detection, reply dispatching, dead intent handling, zero persistence)
 * 2. Download Progress Tracking (Extraction, determinate/indeterminate/paused/completed/failed state computation, ongoing exemption)
 * 3. Grouping & In-Place Updates (Group summary suppression vs standalone, in-place deduplicated update stream)
 * 4. Readability & Formatting (Resolver typography, text wrapping, and progress projection)
 */
class NotificationFinalBatchUnitTest {

    private lateinit var filter: NotificationFilter
    private lateinit var repository: NotificationHistoryRepositoryImpl

    @Before
    fun setUp() {
        filter = NotificationFilter(hostPackageName = "com.nothing.island.ai")
        repository = NotificationHistoryRepositoryImpl()
        NotificationActionBridge.clearAll()
    }

    @After
    fun tearDown() {
        NotificationActionBridge.clearAll()
        repository.clearAll()
        filter.reset()
    }

    // =========================================================================
    // 1. INLINE NOTIFICATION REPLIES (RemoteInput)
    // =========================================================================

    @Test
    fun testRemoteInputActionDetection() {
        val replyAction = NotificationActionItem(
            title = "Reply",
            actionIntent = null,
            isReply = true,
            remoteInputs = null
        )
        val regularAction = NotificationActionItem(
            title = "Mark as Read",
            actionIntent = null,
            isReply = false,
            remoteInputs = null
        )

        assertTrue("Reply action must flag isReply=true", replyAction.isReply)
        assertFalse("Regular action must flag isReply=false", regularAction.isReply)
    }

    @Test
    fun testSendReplyToNonexistentNotificationReturnsNotFound() {
        val result = NotificationActionBridge.sendReply(
            context = null,
            key = "non_existent_key",
            actionIndex = 0,
            replyText = "Hello"
        )

        assertEquals("Missing key must yield ReplyResult.NOT_FOUND", ReplyResult.NOT_FOUND, result)
    }

    @Test
    fun testSendReplyToNonReplyActionReturnsNotReply() {
        val key = "msg_key_1"
        val regularAction = NotificationActionItem(
            title = "Archive",
            actionIntent = null,
            isReply = false
        )

        NotificationActionBridge.register(
            key = key,
            packageName = "com.google.android.gm",
            contentIntent = null,
            actions = listOf(regularAction)
        )

        val result = NotificationActionBridge.sendReply(
            context = null,
            key = key,
            actionIndex = 0,
            replyText = "Hello"
        )

        assertEquals("Invoking sendReply on non-reply action must yield ReplyResult.NOT_REPLY", ReplyResult.NOT_REPLY, result)
    }

    @Test
    fun testZeroReplyTextPersistence() {
        // Verify domain models do NOT contain fields to persist private user reply text
        val entry = NotificationHistoryEntry(
            key = "test_key",
            packageName = "com.whatsapp",
            appDisplayName = "WhatsApp",
            rawTitle = "Alice",
            rawText = "See you soon",
            firstPostTime = 1000L,
            lastUpdateTime = 1000L
        )

        val presentation = entry.toPrivacySafePresentation(
            isKeyguardLocked = false,
            preferences = NotificationPreferences.DEFAULTS
        )

        assertNotNull(presentation)
        // Check declared fields of NotificationHistoryEntry via reflection to guarantee zero reply text storage
        val entryFieldNames = NotificationHistoryEntry::class.java.declaredFields.map { it.name }
        assertFalse("NotificationHistoryEntry must never store reply text", entryFieldNames.contains("replyText"))
        assertFalse("NotificationHistoryEntry must never store userReply", entryFieldNames.contains("userReply"))

        val presentationFieldNames = PrivacySafeNotificationPresentation::class.java.declaredFields.map { it.name }
        assertFalse("PrivacySafeNotificationPresentation must never store reply text", presentationFieldNames.contains("replyText"))
    }

    // =========================================================================
    // 2. DOWNLOAD PROGRESS TRACKING
    // =========================================================================

    @Test
    fun testDeterminateDownloadProgressState() {
        val raw = RawNotificationData(
            key = "download_1",
            packageName = "com.android.providers.downloads",
            appLabel = "Downloads",
            title = "ubuntu-24.04.iso",
            text = "Downloading... 45%",
            category = Notification.CATEGORY_PROGRESS,
            isOngoing = true,
            progress = 45,
            maxProgress = 100,
            isIndeterminate = false,
            hasProgress = true,
            progressState = DownloadProgressState.DOWNLOADING
        )

        val event = filter.filter(raw, NotificationPreferences.DEFAULTS)
        assertNotNull(event)
        assertEquals("Download event priority must be NOTIFICATION", IslandPriority.NOTIFICATION, event!!.priority)
        assertEquals("Actively downloading events must have timeoutMs=0 (persistent)", 0L, event.timeoutMs)
        assertTrue("Event must flag hasProgress=true", event.hasProgress)
        assertEquals(45, event.progress)
        assertEquals(100, event.maxProgress)
        assertEquals(DownloadProgressState.DOWNLOADING, event.progressState)
    }

    @Test
    fun testIndeterminateDownloadProgressState() {
        val raw = RawNotificationData(
            key = "download_indet",
            packageName = "com.google.android.apps.docs",
            appLabel = "Drive",
            title = "Uploading video",
            text = "Preparing upload...",
            category = Notification.CATEGORY_PROGRESS,
            isOngoing = true,
            progress = 0,
            maxProgress = 0,
            isIndeterminate = true,
            hasProgress = true,
            progressState = DownloadProgressState.INDETERMINATE
        )

        val event = filter.filter(raw, NotificationPreferences.DEFAULTS)
        assertNotNull(event)
        assertEquals(0L, event!!.timeoutMs)
        assertTrue(event.isIndeterminate)
        assertEquals(DownloadProgressState.INDETERMINATE, event.progressState)
    }

    @Test
    fun testPausedDownloadState() {
        val raw = RawNotificationData(
            key = "download_paused",
            packageName = "com.android.providers.downloads",
            appLabel = "Downloads",
            title = "game_assets.zip",
            text = "Download paused - Wi-Fi required",
            category = Notification.CATEGORY_PROGRESS,
            isOngoing = false,
            progress = 60,
            maxProgress = 100,
            isIndeterminate = false,
            hasProgress = true,
            progressState = DownloadProgressState.PAUSED
        )

        val event = filter.filter(raw, NotificationPreferences.DEFAULTS)
        assertNotNull(event)
        assertEquals(DownloadProgressState.PAUSED, event!!.progressState)
        assertEquals("Paused download should obey normal display timeout", 4500L, event.timeoutMs)
    }

    @Test
    fun testCompletedDownloadState() {
        val raw = RawNotificationData(
            key = "download_done",
            packageName = "com.android.providers.downloads",
            appLabel = "Downloads",
            title = "document.pdf",
            text = "Download complete",
            category = Notification.CATEGORY_PROGRESS,
            isOngoing = false,
            progress = 100,
            maxProgress = 100,
            isIndeterminate = false,
            hasProgress = true,
            progressState = DownloadProgressState.COMPLETED
        )

        val event = filter.filter(raw, NotificationPreferences.DEFAULTS)
        assertNotNull(event)
        assertEquals(DownloadProgressState.COMPLETED, event!!.progressState)
    }

    @Test
    fun testFailedDownloadState() {
        val raw = RawNotificationData(
            key = "download_failed",
            packageName = "com.android.providers.downloads",
            appLabel = "Downloads",
            title = "large_archive.tar.gz",
            text = "Download failed: storage full",
            category = Notification.CATEGORY_PROGRESS,
            isOngoing = false,
            progress = 20,
            maxProgress = 100,
            isIndeterminate = false,
            hasProgress = true,
            progressState = DownloadProgressState.FAILED
        )

        val event = filter.filter(raw, NotificationPreferences.DEFAULTS)
        assertNotNull(event)
        assertEquals(DownloadProgressState.FAILED, event!!.progressState)
    }

    @Test
    fun testDownloadOngoingNotificationExemptedFromOngoingSuppression() {
        // By default, allowOngoingNotifications is FALSE
        val prefs = NotificationPreferences(allowOngoingNotifications = false)

        val downloadRaw = RawNotificationData(
            key = "dl_ongoing",
            packageName = "com.example.downloader",
            appLabel = "Downloader",
            title = "firmware.bin",
            text = "Downloading... 15%",
            isOngoing = true,
            hasProgress = true,
            progress = 15,
            maxProgress = 100,
            progressState = DownloadProgressState.DOWNLOADING
        )

        val result = filter.filter(downloadRaw, prefs)
        assertNotNull("Active download must be exempted from generic ongoing suppression", result)
        assertEquals(DownloadProgressState.DOWNLOADING, result!!.progressState)

        // Non-download generic ongoing notification MUST still be dropped
        val genericOngoingRaw = RawNotificationData(
            key = "generic_ongoing",
            packageName = "com.example.service",
            appLabel = "Service",
            title = "Background Service",
            text = "Service is active",
            isOngoing = true,
            hasProgress = false
        )

        val droppedResult = filter.filter(genericOngoingRaw, prefs)
        assertNull("Generic ongoing service must be dropped when allowOngoingNotifications=false", droppedResult)
    }

    // =========================================================================
    // 3. GROUPING & IN-PLACE DEDUPLICATED UPDATES
    // =========================================================================

    @Test
    fun testGroupSummarySuppressedWhenActiveChildExists() {
        val groupKey = "0|com.whatsapp|family_chat"

        val child1 = RawNotificationData(
            key = "child_1",
            packageName = "com.whatsapp",
            title = "Alice",
            text = "Dinner is ready",
            isGroupSummary = false,
            groupKey = groupKey
        )
        val summary = RawNotificationData(
            key = "summary_1",
            packageName = "com.whatsapp",
            title = "WhatsApp",
            text = "2 new messages",
            isGroupSummary = true,
            groupKey = groupKey
        )

        // First child notification allowed
        val childResult = filter.filter(child1, NotificationPreferences.DEFAULTS)
        assertNotNull("Child alert must be allowed", childResult)

        // Subsequent group summary for the same group MUST be suppressed
        val summaryResult = filter.filter(summary, NotificationPreferences.DEFAULTS)
        assertNull("Group summary must be suppressed when active child notifications exist", summaryResult)
    }

    @Test
    fun testStandaloneGroupSummaryAllowedWhenNoActiveChildrenExist() {
        val groupKey = "0|com.whatsapp|work_chat"

        val summary = RawNotificationData(
            key = "summary_standalone",
            packageName = "com.whatsapp",
            title = "WhatsApp",
            text = "3 new messages from Work",
            isGroupSummary = true,
            groupKey = groupKey
        )

        val result = filter.filter(summary, NotificationPreferences.DEFAULTS)
        assertNotNull("Standalone group summary without prior active child alerts must be allowed", result)
    }

    @Test
    fun testInPlaceDownloadProgressUpdateDoesNotDuplicateOrReorderHistory() {
        val key = "download_repo_test"

        // Step 1: Initial download post at 10%
        val firstCommit = repository.recordNotification(
            key = key,
            packageName = "com.android.providers.downloads",
            appDisplayName = "Downloads",
            title = "big_file.zip",
            text = "10%",
            postTime = 1000L,
            sourcePostTime = 1000L,
            ingestSequence = 1L,
            isOngoing = true,
            hasProgress = true,
            progress = 10,
            maxProgress = 100,
            progressState = DownloadProgressState.DOWNLOADING
        )
        assertTrue(firstCommit)
        assertEquals(1, repository.size)

        // Add a second unrelated notification
        repository.recordNotification(
            key = "other_alert",
            packageName = "com.google.android.gm",
            appDisplayName = "Gmail",
            title = "Invoice",
            text = "Your bill",
            postTime = 2000L,
            sourcePostTime = 2000L,
            ingestSequence = 2L
        )
        assertEquals(2, repository.size)

        // The order is now: other_alert (index 0), big_file.zip (index 1)
        val initialHistory = repository.history.value
        assertEquals("other_alert", initialHistory[0].key)
        assertEquals("download_repo_test", initialHistory[1].key)

        // Step 2: Download progress tick to 50%
        val updateCommit = repository.recordNotification(
            key = key,
            packageName = "com.android.providers.downloads",
            appDisplayName = "Downloads",
            title = "big_file.zip",
            text = "50%",
            postTime = 3000L,
            sourcePostTime = 3000L,
            ingestSequence = 3L,
            isOngoing = true,
            hasProgress = true,
            progress = 50,
            maxProgress = 100,
            progressState = DownloadProgressState.DOWNLOADING
        )
        assertTrue(updateCommit)
        assertEquals("History size must not grow on progress update (zero duplicates)", 2, repository.size)

        // Verify in-place update: progress updated, entry retained at index 1 without jarring reshuffle
        val updatedHistory = repository.history.value
        assertEquals("other_alert", updatedHistory[0].key)
        assertEquals("download_repo_test", updatedHistory[1].key)
        assertEquals(50, updatedHistory[1].progress)
        assertEquals(DownloadProgressState.DOWNLOADING, updatedHistory[1].progressState)
    }

    // =========================================================================
    // 4. READABILITY & NOTIFICATION CARD RESOLVER
    // =========================================================================

    @Test
    fun testNotificationCardResolverWithProgressMetadata() {
        val state = NotificationCardResolver.resolve(
            packageName = "com.android.providers.downloads",
            rawTitle = "backup.tar.gz",
            rawText = "Downloading archive",
            timestamp = 1000L,
            previewMode = NotificationPreviewMode.FULL,
            appLabel = "Downloads",
            currentTimeMillis = 2000L,
            progress = 75,
            maxProgress = 100,
            hasProgress = true,
            progressState = DownloadProgressState.DOWNLOADING
        )

        assertTrue(state.shouldRender)
        assertEquals("Downloads", state.appDisplayName)
        assertEquals("backup.tar.gz", state.title)
        assertEquals("Downloading archive", state.body)
        assertTrue(state.hasProgress)
        assertEquals(75, state.progress)
        assertEquals(100, state.maxProgress)
        assertEquals(DownloadProgressState.DOWNLOADING, state.progressState)
    }

    @Test
    fun testNotificationCardResolverSuppressionUnderHiddenPreviewMode() {
        val state = NotificationCardResolver.resolve(
            packageName = "com.whatsapp",
            rawTitle = "Alice",
            rawText = "Secret message",
            previewMode = NotificationPreviewMode.HIDDEN
        )

        assertFalse("HIDDEN preview mode must yield shouldRender=false", state.shouldRender)
        assertNull(state.title)
        assertNull(state.body)
    }

    // =========================================================================
    // 5. DOWNLOAD -> INSTALL -> COMPLETE / REMOVED LIFECYCLE & SECURITY
    // =========================================================================

    @Test
    fun testDownloadToInstallToCompleteMetadataTransitions() {
        val downloading = NotificationFilter.resolveProgressMetadata(
            hasProgressExtra = true,
            hasMaxExtra = true,
            hasIndeterminateExtra = false,
            category = Notification.CATEGORY_PROGRESS,
            progress = 40,
            maxProgress = 100,
            isIndeterminate = false,
            title = "Dot Island APK",
            text = "Downloading 40%",
        )
        assertEquals(true to DownloadProgressState.DOWNLOADING, downloading)

        val downloaded100 = NotificationFilter.resolveProgressMetadata(
            hasProgressExtra = true,
            hasMaxExtra = true,
            hasIndeterminateExtra = false,
            category = Notification.CATEGORY_PROGRESS,
            progress = 100,
            maxProgress = 100,
            isIndeterminate = false,
            title = "Dot Island APK",
            text = "Downloading 100%",
        )
        assertEquals(true to DownloadProgressState.COMPLETED, downloaded100)

        // Package installer/Play Store often flips text to "Installing..." while maxProgress stays 100 or clears to 0
        val installingWith100 = NotificationFilter.resolveProgressMetadata(
            hasProgressExtra = true,
            hasMaxExtra = true,
            hasIndeterminateExtra = false,
            category = Notification.CATEGORY_PROGRESS,
            progress = 100,
            maxProgress = 100,
            isIndeterminate = false,
            title = "Dot Island APK",
            text = "Installing...",
        )
        assertEquals(true to DownloadProgressState.INDETERMINATE, installingWith100)

        val installingOnlyIndeterminate = NotificationFilter.resolveProgressMetadata(
            hasProgressExtra = false,
            hasMaxExtra = false,
            hasIndeterminateExtra = true,
            category = null,
            progress = 0,
            maxProgress = 0,
            isIndeterminate = true,
            title = "Dot Island",
            text = "Installing...",
        )
        assertEquals(true to DownloadProgressState.INDETERMINATE, installingOnlyIndeterminate)

        // Cleared progress bar (0/0, non-indeterminate) with no completion text stops active progress ring
        val clearedProgress = NotificationFilter.resolveProgressMetadata(
            hasProgressExtra = true,
            hasMaxExtra = true,
            hasIndeterminateExtra = false,
            category = Notification.CATEGORY_PROGRESS,
            progress = 0,
            maxProgress = 0,
            isIndeterminate = false,
            title = "Dot Island",
            text = "Tap to open",
        )
        assertEquals(false to DownloadProgressState.NONE, clearedProgress)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun testProgressLifecycle_downloadingToInstallingToCompleteAndRemoved_updatesAndClearsCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val managerScope = TestScope(dispatcher)
        val engine = IslandEventEngine()
        var resolvedEvent: IslandEvent? = null
        var resolvedPresentationId = ""
        val priorityManager = IslandPriorityManager(managerScope) { event, _, presId ->
            resolvedEvent = event
            resolvedPresentationId = presId
        }

        val key = "pkg|app|42"
        val step40 = filter.filter(
            RawNotificationData(
                key = key,
                packageName = "com.android.vending",
                appLabel = "Play Store",
                title = "App Update",
                text = "Downloading 40%",
                category = Notification.CATEGORY_PROGRESS,
                isOngoing = true,
                progress = 40,
                maxProgress = 100,
                hasProgress = true,
                progressState = DownloadProgressState.DOWNLOADING,
            ),
            NotificationPreferences.DEFAULTS,
        )!!
        val step100 = filter.filter(
            RawNotificationData(
                key = key,
                packageName = "com.android.vending",
                appLabel = "Play Store",
                title = "App Update",
                text = "Downloading 100%",
                category = Notification.CATEGORY_PROGRESS,
                isOngoing = true,
                progress = 100,
                maxProgress = 100,
                hasProgress = true,
                progressState = DownloadProgressState.COMPLETED,
            ),
            NotificationPreferences.DEFAULTS,
        )!!
        val stepInstalling = filter.filter(
            RawNotificationData(
                key = key,
                packageName = "com.android.vending",
                appLabel = "Play Store",
                title = "App Update",
                text = "Installing...",
                category = Notification.CATEGORY_PROGRESS,
                isOngoing = true,
                progress = 0,
                maxProgress = 0,
                isIndeterminate = true,
                hasProgress = true,
                progressState = DownloadProgressState.INDETERMINATE,
            ),
            NotificationPreferences.DEFAULTS,
        )!!
        val stepInstalledNoProgress = filter.filter(
            RawNotificationData(
                key = key,
                packageName = "com.android.vending",
                appLabel = "Play Store",
                title = "App Update",
                text = "Installed",
                category = null,
                isOngoing = false,
                progress = 0,
                maxProgress = 0,
                isIndeterminate = false,
                hasProgress = false,
                progressState = DownloadProgressState.NONE,
            ),
            NotificationPreferences.DEFAULTS,
        )!!

        assertTrue("40% event must pass engine", engine.emit(step40))
        priorityManager.processEvent(step40)
        val initialPresId = resolvedPresentationId
        assertEquals(40, (resolvedEvent as IslandEvent.NotificationPosted).progress)

        // Rapid update (0ms later) must NOT be throttled by IslandEventEngine
        assertTrue("100% update must not be dropped/throttled", engine.emit(step100))
        priorityManager.processEvent(step100)
        assertEquals(initialPresId, resolvedPresentationId)
        assertEquals(DownloadProgressState.COMPLETED, (resolvedEvent as IslandEvent.NotificationPosted).progressState)

        // Transition into indeterminate "Installing..." cancels any completion timer and stays persistent
        assertTrue("Installing transition must pass engine", engine.emit(stepInstalling))
        priorityManager.processEvent(stepInstalling)
        assertEquals(DownloadProgressState.INDETERMINATE, (resolvedEvent as IslandEvent.NotificationPosted).progressState)
        assertEquals(0L, stepInstalling.timeoutMs)
        managerScope.advanceTimeBy(10_000L)
        managerScope.runCurrent()
        assertNotNull("Active Installing pill must not time out prematurely", resolvedEvent)

        // Transition to terminal "Installed" with no progress extra schedules terminal timeout & auto-clears
        assertTrue("Installed transition must pass engine", engine.emit(stepInstalledNoProgress))
        priorityManager.processEvent(stepInstalledNoProgress)
        assertEquals(DownloadProgressState.NONE, (resolvedEvent as IslandEvent.NotificationPosted).progressState)
        assertEquals("Installed", (resolvedEvent as IslandEvent.NotificationPosted).text)

        managerScope.advanceTimeBy(5_000L)
        managerScope.runCurrent()
        assertNull("Completed/Installed pill must auto-clear instead of sticking", resolvedEvent)

        // Also verify immediate removal via onNotificationRemoved + repository cleanup
        val stepRestart = step40.copy(progress = 65)
        priorityManager.processEvent(stepRestart)
        repository.recordNotification(
            key = key,
            packageName = "com.android.vending",
            appDisplayName = "Play Store",
            title = "App Update",
            text = "Downloading 65%",
            category = Notification.CATEGORY_PROGRESS,
            postTime = 2000L,
            sourcePostTime = 2000L,
            ingestSequence = 1L,
            isOngoing = true,
            isClearable = false,
            visibility = 0,
            previewMode = NotificationPreviewMode.FULL,
            actionGeneration = 1L,
            progress = 65,
            maxProgress = 100,
            isIndeterminate = false,
            hasProgress = true,
            progressState = DownloadProgressState.DOWNLOADING,
        )
        repository.markSystemNotificationRemoved(key, removalPostTime = 3000L, removalSequence = 2L)
        priorityManager.processEvent(IslandEvent.NotificationDismissed(id = key, targetNotificationId = key, packageName = "com.android.vending"))
        assertNull("Removed notification must immediately clear active pill", resolvedEvent)
        val entry = repository.getEntry(key)!!
        assertFalse("Removed notification must be inactive", entry.isSystemActive)
        assertFalse("Removed notification must clear active progress flag", entry.hasProgress)
        assertEquals(DownloadProgressState.NONE, entry.progressState)
    }

    @Test
    fun testDialerBridgeSanitizeDialNumber() {
        assertEquals("+91 98765-43210", DialerBridgeActivity.sanitizeDialNumber("+91 98765-43210"))
        assertEquals("(555) 123-4567", DialerBridgeActivity.sanitizeDialNumber("(555) 123-4567"))
        assertEquals("*123#", DialerBridgeActivity.sanitizeDialNumber("*123#"))
        assertEquals("9876543210", DialerBridgeActivity.sanitizeDialNumber("9876543210;javascript:alert(1)"))
        assertEquals("+919876543210", DialerBridgeActivity.sanitizeDialNumber("+919876543210;phone-context=evil.com"))
        assertEquals("9876543210", DialerBridgeActivity.sanitizeDialNumber("9876543210;foo=bar@evil"))
        assertNull(DialerBridgeActivity.sanitizeDialNumber(";12345"))
        assertNull(DialerBridgeActivity.sanitizeDialNumber("hello world"))
        assertNull(DialerBridgeActivity.sanitizeDialNumber("   "))
        assertEquals(32, DialerBridgeActivity.sanitizeDialNumber("1".repeat(50))!!.length)
    }
}
