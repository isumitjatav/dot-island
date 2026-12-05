package com.nothing.island.ai.ui

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.nothing.island.ai.CutoutDetector
import com.nothing.island.ai.CutoutRectBounds
import com.nothing.island.ai.CutoutType
import com.nothing.island.ai.data.IslandPreferencesRepository
import com.nothing.island.ai.ui.components.computeCompactStageWindowSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class WaterdropCutoutSupportUnitTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private lateinit var testDispatcher: TestDispatcher
    private lateinit var testScope: TestScope
    private lateinit var repoScope: CoroutineScope
    private lateinit var testDataStoreFile: File
    private lateinit var testDataStore: DataStore<Preferences>
    private lateinit var repository: IslandPreferencesRepository

    @Before
    fun setUp() {
        testDispatcher = StandardTestDispatcher()
        testScope = TestScope(testDispatcher)
        repoScope = CoroutineScope(SupervisorJob() + testDispatcher)
        testDataStoreFile = temporaryFolder.newFile("waterdrop_prefs.preferences_pb")
        testDataStore = PreferenceDataStoreFactory.create(
            scope = repoScope,
            produceFile = { testDataStoreFile },
        )
        repository = IslandPreferencesRepository.createForTesting(testDataStore, repoScope)
    }

    @After
    fun tearDown() {
        repository.close()
        repoScope.cancel()
    }

    @Test
    fun punchHolePreset_preservesExisting124x36BaselineWithoutRegression() {
        val punch = CutoutDetector.presetFor(CutoutType.PUNCH_HOLE)
        assertEquals(124.0f, punch.compactWidthDp, 0.001f)
        assertEquals(36.0f, punch.compactHeightDp, 0.001f)
        assertEquals(18.0f, punch.cornerRadiusDp, 0.001f)
        assertEquals(9.0f, punch.topMarginDp, 0.001f)

        val defaults = IslandPreferencesRepository.HARDWARE_DEFAULTS
        assertEquals(CutoutType.PUNCH_HOLE, defaults.cutoutType)
        assertEquals(punch.compactWidthDp, defaults.compactWidthDp, 0.001f)
        assertEquals(punch.compactHeightDp, defaults.compactHeightDp, 0.001f)
    }

    @Test
    fun waterdropPreset_hasFlushTopAnchorAndTeardropClearanceDimensions() {
        val waterdrop = CutoutDetector.presetFor(CutoutType.WATERDROP)
        assertEquals(156.0f, waterdrop.compactWidthDp, 0.001f)
        assertEquals(40.0f, waterdrop.compactHeightDp, 0.001f)
        assertEquals(20.0f, waterdrop.cornerRadiusDp, 0.001f)
        assertEquals(0.0f, waterdrop.topMarginDp, 0.001f)
        assertEquals(4.0f, waterdrop.compactTopCornerRadiusDp, 0.001f)
        assertEquals(8.0f, waterdrop.expandedTopCornerRadiusDp, 0.001f)
        assertEquals(20.0f, waterdrop.expandedBottomCornerRadiusDp, 0.001f)
    }

    @Test
    fun cutoutType_andPreset_persistInDataStore() = testScope.runTest {
        assertEquals(CutoutType.PUNCH_HOLE, repository.preferencesFlow.first().cutoutType)

        repository.applyCutoutPreset(CutoutType.WATERDROP)
        advanceUntilIdle()

        val persistedWaterdrop = repository.preferencesFlow.first()
        assertEquals(CutoutType.WATERDROP, persistedWaterdrop.cutoutType)
        assertEquals(156.0f, persistedWaterdrop.compactWidthDp, 0.001f)
        assertEquals(40.0f, persistedWaterdrop.compactHeightDp, 0.001f)
        assertEquals(20.0f, persistedWaterdrop.cornerRadiusDp, 0.001f)
        assertEquals(0.0f, persistedWaterdrop.topMarginDp, 0.001f)
        assertTrue(persistedWaterdrop.hasManualCalibration)

        repository.applyCutoutPreset(CutoutType.PUNCH_HOLE)
        advanceUntilIdle()

        val persistedPunch = repository.preferencesFlow.first()
        assertEquals(CutoutType.PUNCH_HOLE, persistedPunch.cutoutType)
        assertEquals(124.0f, persistedPunch.compactWidthDp, 0.001f)
        assertEquals(36.0f, persistedPunch.compactHeightDp, 0.001f)
        assertEquals(9.0f, persistedPunch.topMarginDp, 0.001f)
    }

    @Test
    fun autoApplyDetectedCutout_appliesOnFreshInstallButRespectsManualCustomization() = testScope.runTest {
        val applied = repository.autoApplyDetectedCutoutIfUnset(CutoutType.WATERDROP)
        advanceUntilIdle()
        assertTrue("Fresh install should auto-apply detected waterdrop preset", applied)
        assertEquals(CutoutType.WATERDROP, repository.preferencesFlow.first().cutoutType)
        assertEquals(156.0f, repository.livePreferences.value.compactWidthDp, 0.001f)

        // Switching manually to Punch-Hole sets hasManualCalibration = true
        repository.applyCutoutPreset(CutoutType.PUNCH_HOLE, isAutoApplied = false)
        advanceUntilIdle()
        val secondAttempt = repository.autoApplyDetectedCutoutIfUnset(CutoutType.WATERDROP)
        advanceUntilIdle()
        assertFalse("Must never override user's manual calibration", secondAttempt)
        assertEquals(CutoutType.PUNCH_HOLE, repository.preferencesFlow.first().cutoutType)
    }

    @Test
    fun classifyCutoutType_detectsTopCenterWaterdropBoundingRect() {
        // 1080px screen, top=0, centered 140px wide teardrop bounding rect
        val waterdropRect = listOf(CutoutRectBounds(left = 470, top = 0, right = 610, bottom = 92))
        assertEquals(
            CutoutType.WATERDROP,
            CutoutDetector.classifyCutoutType(
                boundingRects = waterdropRect,
                displayWidthPx = 1080,
                cutoutPathTopPx = null,
            ),
        )

        // With API 31+ cutoutPath also touching top=0 -> WATERDROP
        assertEquals(
            CutoutType.WATERDROP,
            CutoutDetector.classifyCutoutType(
                boundingRects = waterdropRect,
                displayWidthPx = 1080,
                cutoutPathTopPx = 0f,
                density = 3.0f,
            ),
        )

        // Punch-hole camera where cutoutPath sits 47.6px below top bezel -> PUNCH_HOLE
        val a069PunchRect = listOf(CutoutRectBounds(left = 559, top = 0, right = 665, bottom = 162))
        assertEquals(
            CutoutType.PUNCH_HOLE,
            CutoutDetector.classifyCutoutType(
                boundingRects = a069PunchRect,
                displayWidthPx = 1224,
                cutoutPathTopPx = 47.6f,
                density = 3.0f,
            ),
        )

        // Off-center corner hole or out-of-range width -> PUNCH_HOLE
        val leftCornerRect = listOf(CutoutRectBounds(left = 40, top = 0, right = 160, bottom = 110))
        assertEquals(
            CutoutType.PUNCH_HOLE,
            CutoutDetector.classifyCutoutType(
                boundingRects = leftCornerRect,
                displayWidthPx = 1080,
                cutoutPathTopPx = null,
            ),
        )

        val tooWideRect = listOf(CutoutRectBounds(left = 300, top = 0, right = 780, bottom = 110))
        assertEquals(
            CutoutType.PUNCH_HOLE,
            CutoutDetector.classifyCutoutType(
                boundingRects = tooWideRect,
                displayWidthPx = 1080,
                cutoutPathTopPx = null,
            ),
        )
    }

    @Test
    fun compactStageWindowSpec_scalesUpCleanlyForWaterdropWithoutBreakingPunchHole() {
        val punchMusic = computeCompactStageWindowSpec(
            compactWidthDp = 124f,
            compactHeightDp = 36f,
            mascotEnabled = false,
            isDualPill = false,
            isEarbudActive = false,
            isSystemAlertActive = false,
            isCallActive = false,
            hasActiveNotification = false,
            isMusicPlaying = true,
            isChargingActive = false,
            cutoutType = CutoutType.PUNCH_HOLE,
        )
        assertEquals(224f, punchMusic.capsuleWidthDp, 0.001f)
        assertEquals(36f, punchMusic.capsuleHeightDp, 0.001f)

        val waterdropMusic = computeCompactStageWindowSpec(
            compactWidthDp = 156f,
            compactHeightDp = 40f,
            mascotEnabled = false,
            isDualPill = false,
            isEarbudActive = false,
            isSystemAlertActive = false,
            isCallActive = false,
            hasActiveNotification = false,
            isMusicPlaying = true,
            isChargingActive = false,
            cutoutType = CutoutType.WATERDROP,
        )
        assertEquals(232f, waterdropMusic.capsuleWidthDp, 0.001f)
        assertEquals(40f, waterdropMusic.capsuleHeightDp, 0.001f)
    }
}
