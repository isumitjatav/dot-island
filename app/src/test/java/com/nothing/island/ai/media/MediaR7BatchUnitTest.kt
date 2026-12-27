package com.nothing.island.ai.media

import androidx.compose.ui.graphics.Color
import com.nothing.island.ai.switcher.IslandActivitySwitcher
import com.nothing.island.ai.switcher.IslandInterface
import com.nothing.island.ai.switcher.SwipeDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Unit test suite for Nothing Island R7 Media Player, Activity Switcher, and Music Style Studio models.
 */
class MediaR7BatchUnitTest {

    @Before
    fun setUp() {
        MediaArtworkCache.clear()
    }

    // =========================================================================
    // 1. MUSIC PREFERENCES & STYLE STUDIO TESTS
    // =========================================================================

    @Test
    fun testMusicPreferences_defaultValues_conformToSpecification() {
        val defaults = MusicPreferences.DEFAULTS
        assertEquals(MusicVisualizerStyle.VERTICAL_EQUALIZER, defaults.visualizerStyle)
        assertEquals(0xFFD71920L, defaults.accentColorHex) // Nothing Red default
        assertTrue(defaults.useAdaptiveAccent)
        assertEquals(1.0f, defaults.animationSpeed, 0.001f)
        assertEquals(1.0f, defaults.animationIntensity, 0.001f)
        assertTrue(defaults.albumRotationEnabled)
        assertEquals(ArtworkShape.CIRCLE, defaults.artworkShape)
        assertEquals(0.6f, defaults.glowIntensity, 0.001f)
        assertFalse(defaults.reducedMotion)
        assertEquals(4.5f, defaults.autoExpandDurationSeconds, 0.001f)
        assertTrue(defaults.isAutoExpandEnabled)
        assertTrue("Background blur enabled by default", defaults.backgroundBlurEnabled)
        assertTrue("Fast forward buttons enabled by default", defaults.fastForwardButtonsEnabled)
        assertTrue("Only show while playing enabled by default", defaults.onlyShowWhilePlaying)
        assertTrue("Excluded packages empty by default", defaults.excludedPackages.isEmpty())
    }

    @Test
    fun testMusicPreferences_allVisualizerStylesAvailable() {
        val styles = MusicVisualizerStyle.values()
        assertEquals(5, styles.size)
        assertTrue(styles.contains(MusicVisualizerStyle.VERTICAL_EQUALIZER))
        assertTrue(styles.contains(MusicVisualizerStyle.WAVEFORM))
        assertTrue(styles.contains(MusicVisualizerStyle.CIRCULAR))
        assertTrue(styles.contains(MusicVisualizerStyle.VINYL))
        assertTrue(styles.contains(MusicVisualizerStyle.MINIMAL_PULSE))
    }

    @Test
    fun testMusicPreferences_artworkShapesAvailable() {
        val shapes = ArtworkShape.values()
        assertEquals(3, shapes.size)
        assertTrue(shapes.contains(ArtworkShape.CIRCLE))
        assertTrue(shapes.contains(ArtworkShape.SQUIRCLE))
        assertTrue(shapes.contains(ArtworkShape.ROUNDED_RECT))
    }

    @Test
    fun testMusicPreferences_resolveAccent_adaptiveVsStatic() {
        val adaptivePrefs = MusicPreferences.DEFAULTS.copy(
            useAdaptiveAccent = true,
            accentColorHex = 0xFFD71920L
        )
        val extractedColor = Color(0xFF00FF00) // Vibrant green from artwork
        val resolvedAdaptive = adaptivePrefs.resolveAccent(extractedColor)
        assertEquals(extractedColor, resolvedAdaptive)

        val staticPrefs = adaptivePrefs.copy(useAdaptiveAccent = false)
        val resolvedStatic = staticPrefs.resolveAccent(extractedColor)
        assertEquals(Color(0xFFD71920L), resolvedStatic)

        // When extracted color is null, fallback to configured hex accent
        val fallback = adaptivePrefs.resolveAccent(null)
        assertEquals(Color(0xFFD71920L), fallback)
    }

    // =========================================================================
    // 2. MEDIA TRACK STATE TESTS
    // =========================================================================

    @Test
    fun testMediaTrackState_computeCurrentPosition_honorsSpeedAndPause() {
        val baseTime = 1000000L
        val playingTrack = MediaTrackState(
            sessionId = "test_sess",
            packageName = "com.spotify.music",
            trackTitle = "Track 1",
            artistName = "Artist 1",
            isPlaying = true,
            durationMs = 200000L,
            currentPositionMs = 50000L,
            playbackSpeed = 1.0f,
            lastPositionUpdateTime = baseTime
        )

        // Playing at 1.0x after 5000ms
        val simulatedNow = baseTime + 5000L
        val calculated = playingTrack.computeCurrentPosition(nowMs = simulatedNow)
        assertEquals(55000L, calculated)

        // Paused track does NOT advance
        val pausedTrack = playingTrack.copy(isPlaying = false)
        val pausedPos = pausedTrack.computeCurrentPosition(nowMs = simulatedNow)
        assertEquals(50000L, pausedPos)

        // Coerces to duration boundary
        val pastEnd = playingTrack.computeCurrentPosition(nowMs = baseTime + 300000L)
        assertEquals(200000L, pastEnd)
    }

    @Test
    fun testMediaTrackState_progressFraction() {
        val track = MediaTrackState(
            sessionId = "s1",
            packageName = "pkg",
            trackTitle = "Song",
            artistName = "Band",
            durationMs = 100000L,
            currentPositionMs = 25000L
        )
        assertEquals(0.25f, track.progressFraction(), 0.001f)
        assertEquals(0.50f, track.copy(currentPositionMs = 50000L).progressFraction(), 0.001f)
        assertEquals(0.0f, track.copy(currentPositionMs = 0L).progressFraction(), 0.001f)
        assertEquals(1.0f, track.copy(currentPositionMs = 150000L).progressFraction(), 0.001f)

        // Zero duration returns 0
        val zeroDurationTrack = track.copy(durationMs = 0L)
        assertEquals(0f, zeroDurationTrack.progressFraction(), 0.001f)
    }

    @Test
    fun testMediaTrackState_isSameTrack() {
        val t1 = MediaTrackState(sessionId = "s1", packageName = "p1", trackTitle = "Song A", artistName = "Art 1")
        val t1Clone = MediaTrackState(sessionId = "s1", packageName = "p1", trackTitle = "Song A", artistName = "Art 1", currentPositionMs = 2000L)
        val t2 = MediaTrackState(sessionId = "s1", packageName = "p1", trackTitle = "Song B", artistName = "Art 1")

        assertTrue(t1.isSameTrack(t1Clone))
        assertFalse(t1.isSameTrack(t2))
        assertFalse(t1.isSameTrack(null))
    }

    // =========================================================================
    // 3. ACTIVITY SWITCHER NAVIGATION TESTS
    // =========================================================================

    @Test
    fun testActivitySwitcher_initialState_isDashboard() {
        val switcher = IslandActivitySwitcher()
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_navigateTo_updatesCurrentAndPushesBackStack() {
        val switcher = IslandActivitySwitcher()
        switcher.navigateTo(IslandInterface.MUSIC)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)

        // Swipe right traverses backward to DASHBOARD
        val candidates = setOf(IslandInterface.DASHBOARD, IslandInterface.MUSIC)
        val handled = switcher.handleSwipe(SwipeDirection.RIGHT, candidates)
        assertTrue(handled)
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_swipeLeft_navigatesToForwardStackOrNextCandidate() {
        val switcher = IslandActivitySwitcher()
        val candidates = setOf(IslandInterface.DASHBOARD, IslandInterface.MUSIC)

        // From Dashboard with Music candidate available, swipe LEFT advances to Music
        val handled = switcher.handleSwipe(SwipeDirection.LEFT, candidates)
        assertTrue(handled)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)

        // Swipe RIGHT goes back to Dashboard
        switcher.handleSwipe(SwipeDirection.RIGHT, candidates)
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)

        // Swipe LEFT now uses the forward stack to return to Music
        switcher.handleSwipe(SwipeDirection.LEFT, candidates)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_pruningRemovesEndedActivities() {
        val switcher = IslandActivitySwitcher()
        switcher.navigateTo(IslandInterface.MUSIC)
        switcher.navigateTo(IslandInterface.NOTIFICATION_FOCUSED)
        assertEquals(IslandInterface.NOTIFICATION_FOCUSED, switcher.currentInterface.value)

        // Now Music ends (e.g. playback stopped, app killed), so candidates only include DASHBOARD and NOTIFICATION
        val reducedCandidates = setOf(IslandInterface.DASHBOARD, IslandInterface.NOTIFICATION_FOCUSED)

        // Swiping RIGHT should bypass the pruned MUSIC entry and go directly to DASHBOARD
        val handled = switcher.handleSwipe(SwipeDirection.RIGHT, reducedCandidates)
        assertTrue(handled)
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_interruptPreservation_restoresInterface() {
        val switcher = IslandActivitySwitcher()
        switcher.navigateTo(IslandInterface.MUSIC)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)

        // Incoming call or notification interrupts
        switcher.onInterruptStarted()
        switcher.navigateTo(IslandInterface.NOTIFICATION_FOCUSED)
        assertEquals(IslandInterface.NOTIFICATION_FOCUSED, switcher.currentInterface.value)

        // Interruption finishes while Music candidate is still active
        val candidates = setOf(IslandInterface.DASHBOARD, IslandInterface.MUSIC)
        switcher.onInterruptEnded(candidates)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_interruptPreservation_fallsBackIfPreservedEnded() {
        val switcher = IslandActivitySwitcher()
        switcher.navigateTo(IslandInterface.MUSIC)

        switcher.onInterruptStarted()
        switcher.navigateTo(IslandInterface.NOTIFICATION_FOCUSED)

        // During the interruption, media was killed, so candidates only have DASHBOARD
        val remainingCandidates = setOf(IslandInterface.DASHBOARD)
        switcher.onInterruptEnded(remainingCandidates)
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_swipeRight_fallback_whenBackStackEmpty() {
        val switcher = IslandActivitySwitcher()
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)

        // With candidates DASHBOARD and MUSIC, swiping RIGHT when backStack is empty falls back to MUSIC
        val candidates = setOf(IslandInterface.DASHBOARD, IslandInterface.MUSIC)
        val handled = switcher.handleSwipe(SwipeDirection.RIGHT, candidates)
        assertTrue(handled)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)
    }

    @Test
    fun testActivitySwitcher_syncCurrentInterface() {
        val switcher = IslandActivitySwitcher()
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)

        // External tap expands Music
        switcher.syncCurrentInterface(IslandInterface.MUSIC)
        assertEquals(IslandInterface.MUSIC, switcher.currentInterface.value)

        // Now swiping RIGHT traverses backStack to DASHBOARD
        val candidates = setOf(IslandInterface.DASHBOARD, IslandInterface.MUSIC)
        val handled = switcher.handleSwipe(SwipeDirection.RIGHT, candidates)
        assertTrue(handled)
        assertEquals(IslandInterface.DASHBOARD, switcher.currentInterface.value)
    }

    @Test
    fun testMediaTrackState_repeatModeAndSessionActivity() {
        val defaultState = MediaTrackState.EMPTY
        assertNull(defaultState.sessionActivity)
        assertEquals(0, defaultState.repeatMode)

        val customState = defaultState.copy(
            repeatMode = 2 // REPEAT_MODE_ALL
        )
        assertEquals(2, customState.repeatMode)
    }

    @Test
    fun testRepeatModeCycle_noneToAllToOneToNone() {
        val none = 0 // PlaybackStateCompat.REPEAT_MODE_NONE
        val all = 2  // PlaybackStateCompat.REPEAT_MODE_ALL
        val one = 1  // PlaybackStateCompat.REPEAT_MODE_ONE

        fun nextMode(current: Int): Int = when (current) {
            0 -> 2
            2 -> 1
            1 -> 0
            else -> 2
        }

        assertEquals(all, nextMode(none))
        assertEquals(one, nextMode(all))
        assertEquals(none, nextMode(one))
    }

    @Test
    fun testShouldEmitMediaPlaybackEvent_ignoresPureProgressTicksOnSameTrack() {
        val base = MediaTrackState(
            sessionId = "s1",
            packageName = "com.metrolist.music",
            appDisplayName = "Metrolist",
            trackTitle = "Midnight City",
            artistName = "M83",
            isPlaying = true,
            playbackState = android.media.session.PlaybackState.STATE_PLAYING,
            durationMs = 240_000L,
            currentPositionMs = 12_000L,
        )
        val sameTrackLaterTick = base.copy(currentPositionMs = 45_000L)
        assertFalse(MediaSessionTracker.shouldEmitMediaPlaybackEvent(base, sameTrackLaterTick))

        val pausedTrack = base.copy(isPlaying = false, playbackState = android.media.session.PlaybackState.STATE_PAUSED)
        assertTrue(MediaSessionTracker.shouldEmitMediaPlaybackEvent(base, pausedTrack))

        val nextTrack = base.copy(trackTitle = "Wait")
        assertTrue(MediaSessionTracker.shouldEmitMediaPlaybackEvent(base, nextTrack))
    }

    @Test
    fun testSameTrackRepeatOneLoop_resetsAnchorAndProgressFractionCleanly() {
        val baseTime = 2_000_000L
        val endOfPass = MediaTrackState(
            sessionId = "s_loop",
            packageName = "com.spotify.music",
            appDisplayName = "Spotify",
            trackTitle = "Repeat Track",
            artistName = "Artist",
            albumName = "Album",
            isPlaying = true,
            playbackState = android.media.session.PlaybackState.STATE_PLAYING,
            durationMs = 180_000L,
            currentPositionMs = 180_000L,
            playbackSpeed = 1.0f,
            lastPositionUpdateTime = baseTime,
            repeatMode = 1, // REPEAT_MODE_ONE
        )
        assertEquals(1.0f, endOfPass.progressFraction(nowMs = baseTime), 0.001f)

        // Same track wraps back to 0ms while still playing (even if wall clock stayed within same ms)
        val loopedStart = endOfPass.copy(
            currentPositionMs = 0L,
            lastPositionUpdateTime = baseTime,
        )
        val resolvedLoop = MediaSessionTracker.resolveTrackAnchorUpdate(
            previous = endOfPass,
            incoming = loopedStart,
        )

        assertTrue("Anchor timestamp must advance monotonically on same-track loop", resolvedLoop.lastPositionUpdateTime > endOfPass.lastPositionUpdateTime)
        assertEquals(0L, resolvedLoop.currentPositionMs)
        assertEquals(0.0f, resolvedLoop.progressFraction(nowMs = resolvedLoop.lastPositionUpdateTime), 0.001f)
        // Progress advances smoothly from 0% -> 50% -> 100% on the new pass
        assertEquals(0.5f, resolvedLoop.progressFraction(nowMs = resolvedLoop.lastPositionUpdateTime + 90_000L), 0.001f)
        assertEquals(1.0f, resolvedLoop.progressFraction(nowMs = resolvedLoop.lastPositionUpdateTime + 180_000L), 0.001f)
        // Pure same-track loop should not spam IslandEventEngine auto-expansion
        assertFalse(MediaSessionTracker.shouldEmitMediaPlaybackEvent(endOfPass, resolvedLoop))
    }

    @Test
    fun testMediaSessionTracker_releaseResetsStaleRegistrationState() {
        val mockContext = object : android.content.ContextWrapper(null) {
            override fun getSystemService(name: String): Any? = null
            override fun getPackageManager(): android.content.pm.PackageManager? = null
        }
        val engine = com.nothing.island.ai.engine.IslandEventEngine()
        val scope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.test.StandardTestDispatcher(),
        )
        val tracker = MediaSessionTracker(
            context = mockContext,
            eventEngine = engine,
            scope = scope,
        )

        tracker.setRegisteredForTesting(true)
        assertTrue(tracker.isTrackingRegistered())

        // Release must always reset isRegistered so subsequent rebinds succeed cleanly
        tracker.release()
        assertFalse(tracker.isTrackingRegistered())

        // Safe when invoked again (including static companion helper)
        tracker.release()
        MediaSessionTracker.release()
        assertFalse(tracker.isTrackingRegistered())
    }
}
