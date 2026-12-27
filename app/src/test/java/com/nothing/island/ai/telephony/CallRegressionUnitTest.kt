package com.nothing.island.ai.telephony

import android.app.Notification
import android.telecom.Call
import android.telecom.VideoProfile
import com.nothing.island.ai.engine.IslandEvent
import com.nothing.island.ai.engine.IslandPriorityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for CallStyle incoming call classification (CallPhase.INCOMING)
 * and CallController speaker state toggles.
 */
class CallRegressionUnitTest {

    @Test
    fun incomingCallStyleWithAnswerIntentStaysRingingWithoutEnglishActionLabels() {
        val signal = CallSignal(
            category = Notification.CATEGORY_CALL,
            title = "Aarav Sharma",
            text = "Mobile",
            actionTitles = listOf("उत्तर दें", "अस्वीकार करें"),
            showChronometer = false,
            subText = null,
            callType = CallNotificationParser.CALL_TYPE_INCOMING,
            hasAnswerIntent = true,
        )

        val info = CallNotificationParser.parse(signal)
        assertNotNull(info)
        assertEquals("Aarav Sharma", info!!.callerDisplayName)
        assertEquals(CallPhase.INCOMING, info.phase)
    }

    @Test
    fun incomingCallTypeWithoutAnswerTitleNeverBecomesDialingOrEnded() {
        val signal = CallSignal(
            category = Notification.CATEGORY_CALL,
            title = "WhatsApp Voice",
            text = "Ringing...",
            actionTitles = emptyList(),
            showChronometer = false,
            callType = CallNotificationParser.CALL_TYPE_INCOMING,
            hasAnswerIntent = false,
        )

        val info = CallNotificationParser.parse(signal)
        assertNotNull(info)
        assertEquals(CallPhase.INCOMING, info!!.phase)
    }

    @Test
    fun ongoingCallTypeWithChronometerClassifiesAsOngoing() {
        val signal = CallSignal(
            category = Notification.CATEGORY_CALL,
            title = "Aarav Sharma",
            text = "On call",
            actionTitles = listOf("Hang up"),
            showChronometer = true,
            callType = CallNotificationParser.CALL_TYPE_ONGOING,
            hasAnswerIntent = false,
            notificationWhenMs = 1_700_000_000_000L,
        )

        val info = CallNotificationParser.parse(signal)
        assertNotNull(info)
        assertEquals(CallPhase.ONGOING, info!!.phase)
        assertFalse(info.isDialing)
        assertEquals(1_700_000_000_000L, info.connectedAtMs)
    }

    @Test
    fun callControllerSpeakerStateToggleComputesInverseAndUpdatesFlow() {
        CallController.setSpeakerStateForTesting(false)
        assertFalse(CallController.isSpeakerOn.value)

        val nextOn = CallController.computeNextSpeakerState(CallController.isSpeakerOn.value)
        assertTrue(nextOn)
        CallController.setSpeakerStateForTesting(nextOn)
        assertTrue(CallController.isSpeakerOn.value)

        val nextOff = CallController.computeNextSpeakerState(CallController.isSpeakerOn.value)
        assertFalse(nextOff)
        CallController.setSpeakerStateForTesting(nextOff)
        assertFalse(CallController.isSpeakerOn.value)
    }

    @Test
    fun extractsSpeakerMuteHoldAndRecordFromCallStyleActions() {
        val actions = listOf(
            RawCallAction(title = "Mute", intent = "intent_mute"),
            RawCallAction(title = "Speaker", intent = "intent_speaker"),
            RawCallAction(title = "Hold", intent = "intent_hold"),
            RawCallAction(title = "Record", intent = "intent_record"),
            RawCallAction(title = "Hang up", intent = "intent_hangup"),
        )

        val matched = CallNotificationParser.matchCallActions(actions)
        assertEquals("intent_mute", matched.mute)
        assertEquals("intent_speaker", matched.speaker)
        assertEquals("intent_hold", matched.hold)
        assertEquals("intent_record", matched.record)
        assertEquals("intent_hangup", matched.hangUp)
        assertEquals(false, matched.muteStateHint)
        assertEquals(false, matched.holdStateHint)
        assertEquals(false, matched.recordStateHint)
        assertEquals(null, matched.speakerStateHint)
    }

    @Test
    fun toggledDialerLabelsAndSemanticActionsReflectActiveStates() {
        val actions = listOf(
            RawCallAction(title = "Unmute", intent = "intent_unmute", semanticAction = 9),
            RawCallAction(title = "Turn off speaker", intent = "intent_speaker_off"),
            RawCallAction(title = "Resume", intent = "intent_resume"),
            RawCallAction(title = "Stop recording", intent = "intent_rec_stop"),
        )

        val matched = CallNotificationParser.matchCallActions(
            actions = actions,
            callSubText = "On hold"
        )
        assertEquals("intent_unmute", matched.mute)
        assertEquals("intent_speaker_off", matched.speaker)
        assertEquals("intent_resume", matched.hold)
        assertEquals("intent_rec_stop", matched.record)
        assertEquals(true, matched.muteStateHint)
        assertEquals(true, matched.speakerStateHint)
        assertEquals(true, matched.holdStateHint)
        assertEquals(true, matched.recordStateHint)
    }

    @Test
    fun midCallVideoUpgradeUpdatesSameCallStateAndReplacesActivePriorityEvent() = runBlocking {
        val callId = "call_upgrade_1"
        val audioState = InCallTelecomState(
            callState = Call.STATE_ACTIVE,
            videoState = VideoProfile.STATE_AUDIO_ONLY,
            pendingVideoRequestState = null,
        )
        assertFalse(audioState.isVideoCall)
        assertFalse(audioState.hasVideoUpgradeRequest)
        assertFalse(InCallTelecomState.isVideoProfileState(VideoProfile.STATE_AUDIO_ONLY))

        val requestedState = audioState.copy(
            pendingVideoRequestState = VideoProfile.STATE_BIDIRECTIONAL,
        )
        assertFalse(requestedState.isVideoCall)
        assertTrue(requestedState.hasVideoUpgradeRequest)

        val activeVideoState = InCallTelecomState(
            callState = Call.STATE_ACTIVE,
            videoState = VideoProfile.STATE_BIDIRECTIONAL,
            pendingVideoRequestState = null,
        )
        assertTrue(activeVideoState.isVideoCall)
        assertFalse(activeVideoState.hasVideoUpgradeRequest)
        assertTrue(InCallTelecomState.isVideoProfileState(VideoProfile.STATE_TX_ENABLED))
        assertTrue(InCallTelecomState.isVideoProfileState(VideoProfile.STATE_RX_ENABLED))
        assertTrue(InCallTelecomState.isVideoProfileState(VideoProfile.STATE_BIDIRECTIONAL))

        val audioEvent = IslandEvent.CallConnected(
            id = "call_telecom_1",
            callId = callId,
            callerDisplayName = "Riya",
            durationSeconds = 12L,
            connectedAtMs = 1_000L,
            videoState = VideoProfile.STATE_AUDIO_ONLY,
            isVideoCall = false,
            pendingVideoRequestState = null,
        )
        val videoRequestedEvent = audioEvent.copy(
            durationSeconds = 13L,
            pendingVideoRequestState = VideoProfile.STATE_BIDIRECTIONAL,
        )
        val videoActiveEvent = audioEvent.copy(
            durationSeconds = 15L,
            videoState = VideoProfile.STATE_BIDIRECTIONAL,
            isVideoCall = true,
            pendingVideoRequestState = null,
        )

        val sameSecondRequested = audioEvent.copy(
            pendingVideoRequestState = VideoProfile.STATE_BIDIRECTIONAL,
        )
        val sameSecondActive = audioEvent.copy(
            videoState = VideoProfile.STATE_BIDIRECTIONAL,
            isVideoCall = true,
            pendingVideoRequestState = null,
        )

        assertFalse(audioEvent.hasIdenticalBusinessPayload(sameSecondRequested))
        assertFalse(sameSecondRequested.hasIdenticalBusinessPayload(sameSecondActive))

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val manager = IslandPriorityManager(scope = scope, onStateResolved = { _, _, _ -> })
        try {
            manager.processEvent(audioEvent)
            val initialActive = manager.activeEvent as IslandEvent.CallConnected
            assertEquals(callId, initialActive.callId)
            assertFalse(initialActive.isVideoCall)
            assertEquals(null, initialActive.pendingVideoRequestState)

            manager.processEvent(videoRequestedEvent)
            val requestedActive = manager.activeEvent as IslandEvent.CallConnected
            assertEquals(callId, requestedActive.callId)
            assertEquals(VideoProfile.STATE_BIDIRECTIONAL, requestedActive.pendingVideoRequestState)
            assertFalse(requestedActive.isVideoCall)

            manager.processEvent(videoActiveEvent)
            val upgradedActive = manager.activeEvent as IslandEvent.CallConnected
            assertEquals(callId, upgradedActive.callId)
            assertEquals(VideoProfile.STATE_BIDIRECTIONAL, upgradedActive.videoState)
            assertTrue(upgradedActive.isVideoCall)
            assertEquals(null, upgradedActive.pendingVideoRequestState)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun hasAnyNonDisconnectedCallTracksMultiCallDisconnectsAndZeroCalls() {
        assertFalse(IslandInCallService.hasActiveCallsFlow.value)
        assertFalse(IslandInCallService.hasAnyNonDisconnectedCall(emptyList()))
        assertFalse(IslandInCallService.hasAnyNonDisconnectedCall(listOf(Call.STATE_DISCONNECTED)))
        assertTrue(
            IslandInCallService.hasAnyNonDisconnectedCall(
                listOf(Call.STATE_DISCONNECTED, Call.STATE_HOLDING),
            ),
        )
        assertTrue(IslandInCallService.hasAnyNonDisconnectedCall(listOf(Call.STATE_ACTIVE)))
    }

    @Test
    fun previewSurfaceRequiresCameraPermissionAndTxVideoStateAndTelecomTracksTelemetry() {
        assertFalse(
            shouldBindVideoPreviewSurface(
                hasCameraPermission = false,
                videoState = VideoProfile.STATE_BIDIRECTIONAL,
            ),
        )
        assertFalse(
            shouldBindVideoPreviewSurface(
                hasCameraPermission = true,
                videoState = VideoProfile.STATE_RX_ENABLED,
            ),
        )
        assertFalse(
            shouldBindVideoPreviewSurface(
                hasCameraPermission = true,
                videoState = VideoProfile.STATE_AUDIO_ONLY,
            ),
        )
        assertTrue(
            shouldBindVideoPreviewSurface(
                hasCameraPermission = true,
                videoState = VideoProfile.STATE_TX_ENABLED,
            ),
        )
        assertTrue(
            shouldBindVideoPreviewSurface(
                hasCameraPermission = true,
                videoState = VideoProfile.STATE_BIDIRECTIONAL,
            ),
        )

        val updatedTelemetry = InCallTelecomState(
            callState = Call.STATE_ACTIVE,
            videoState = VideoProfile.STATE_BIDIRECTIONAL,
            videoSessionEvent = 3,
            peerVideoWidth = 720,
            peerVideoHeight = 1280,
            hasCameraCapabilities = true,
            cameraSupportsVideo = true,
        )
        assertEquals(3, updatedTelemetry.videoSessionEvent)
        assertEquals(720, updatedTelemetry.peerVideoWidth)
        assertEquals(1280, updatedTelemetry.peerVideoHeight)
        assertTrue(updatedTelemetry.hasCameraCapabilities)
        assertTrue(updatedTelemetry.cameraSupportsVideo)
    }

    @Test
    fun twoCallsActiveAndHoldingExposeCanSwapAndCanMergeAndDecideMergeAction() {
        val caps = InCallTelecomState.computeMultiCallCapabilities(
            topLevelCallStates = listOf(Call.STATE_ACTIVE, Call.STATE_HOLDING),
            primaryCapabilities = 0,
            conferenceableCallCount = 1,
            isConferenceParent = false,
        )
        assertTrue(caps.hasSecondCall)
        assertTrue(caps.canSwap)
        assertTrue(caps.canMerge)

        assertEquals(
            IslandInCallService.MergeAction.CONFERENCE_CALLS,
            IslandInCallService.decideMergeAction(
                isConferenceParent = false,
                hasMergeCapability = false,
                hasSeparateSecondCall = true,
                hasConferenceablePeer = true,
            ),
        )
        assertEquals(
            IslandInCallService.MergeAction.MERGE_CONFERENCE,
            IslandInCallService.decideMergeAction(
                isConferenceParent = true,
                hasMergeCapability = true,
                hasSeparateSecondCall = false,
                hasConferenceablePeer = false,
            ),
        )
    }

    @Test
    fun mergingCallsIntoConferenceParentPreservesActiveCallsState() {
        // Simulates child calls re-parenting/disconnecting while conference parent stays ACTIVE
        assertTrue(
            IslandInCallService.hasAnyNonDisconnectedCall(
                listOf(Call.STATE_DISCONNECTED, Call.STATE_DISCONNECTED, Call.STATE_ACTIVE),
            ),
        )
        assertTrue(IslandInCallService.hasAnyNonDisconnectedCall(listOf(Call.STATE_ACTIVE)))

        val confCaps = InCallTelecomState.computeMultiCallCapabilities(
            topLevelCallStates = listOf(Call.STATE_ACTIVE),
            primaryCapabilities = Call.Details.CAPABILITY_MERGE_CONFERENCE or Call.Details.CAPABILITY_SWAP_CONFERENCE,
            conferenceableCallCount = 0,
            isConferenceParent = true,
        )
        assertFalse(confCaps.hasSecondCall)
        assertTrue(confCaps.canSwap)
        assertTrue(confCaps.canMerge)
    }

    @Test
    fun sessionModifyResponseTransitionsVoiceVideoDowngradeAndHandlesFailure() {
        assertTrue(
            InCallTelecomState.supportsBidirectionalVideo(
                callCapabilities = Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL,
                hasVideoCallInterface = true,
            ),
        )
        assertFalse(
            InCallTelecomState.supportsBidirectionalVideo(
                callCapabilities = Call.Details.CAPABILITY_SUPPORTS_VT_LOCAL_BIDIRECTIONAL,
                hasVideoCallInterface = false,
            ),
        )

        // Voice -> Video upgrade succeeds
        val upgraded = IslandInCallService.resolveSessionModifyResponseVideoState(
            status = 1, // SESSION_MODIFY_REQUEST_SUCCESS
            currentVideoState = VideoProfile.STATE_AUDIO_ONLY,
            requestedVideoState = VideoProfile.STATE_BIDIRECTIONAL,
            responseVideoState = VideoProfile.STATE_BIDIRECTIONAL,
        )
        assertEquals(VideoProfile.STATE_BIDIRECTIONAL, upgraded)
        assertTrue(InCallTelecomState.isVideoProfileState(upgraded))

        // Failed upgrade must NOT remain stuck in video state
        val failedUpgrade = IslandInCallService.resolveSessionModifyResponseVideoState(
            status = 2, // failure
            currentVideoState = VideoProfile.STATE_AUDIO_ONLY,
            requestedVideoState = VideoProfile.STATE_BIDIRECTIONAL,
            responseVideoState = null,
        )
        assertEquals(VideoProfile.STATE_AUDIO_ONLY, failedUpgrade)
        assertFalse(InCallTelecomState.isVideoProfileState(failedUpgrade))

        // Video -> Voice downgrade succeeds cleanly
        val downgraded = IslandInCallService.resolveSessionModifyResponseVideoState(
            status = 1,
            currentVideoState = VideoProfile.STATE_BIDIRECTIONAL,
            requestedVideoState = VideoProfile.STATE_AUDIO_ONLY,
            responseVideoState = VideoProfile.STATE_AUDIO_ONLY,
        )
        assertEquals(VideoProfile.STATE_AUDIO_ONLY, downgraded)
        assertFalse(InCallTelecomState.isVideoProfileState(downgraded))
    }
}
