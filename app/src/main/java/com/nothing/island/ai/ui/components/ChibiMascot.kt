package com.nothing.island.ai.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.nothing.island.ai.CutoutType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Six expressive motion states for the articulated Chibi Companion. */
enum class ChibiState {
    IDLE,
    CALL,
    MUSIC,
    NOTIFICATION,
    CHARGING,
    PET,
}

/** Notification entrance transition: peek behind capsule top -> hang off capsule bottom. */
enum class NotifMascotPhase {
    PEEK,
    HANG,
}

/** Sub-phases of the IDLE cycle: left shoulder nap -> wake stretch -> hop over camera -> right wave. */
enum class IdleCyclePhase {
    SLEEP_LEFT,
    STRETCH,
    HOP_TO_RIGHT,
    WAVE_RIGHT,
    HOP_TO_LEFT,
}

/**
 * Curated companion roster: Matrix Dot Cat (default signature) + 11 Chibi-Minimalist Anime characters.
 */
enum class ChibiVariant(
    val displayName: String,
    val archetype: String,
    val accentColorHex: Long,
) {
    MATRIX_DOT_CAT("Matrix Dot Cat", "Dot-Matrix Cat", 0xFFD71921L),
    KITSUNE_SHRINE("Kitsune Shrine Spirit", "Shrine Spirit", 0xFFD71921L),
    NEKO_CAFE("Neko Café Chibi", "Maid Café", 0xFFFF80ABL),
    CYBER_NETRUNNER("Cyber Netrunner Chibi", "Netrunner", 0xFF00E5FFL),
    MECHA_PILOT("Mecha Pilot Chibi", "Ace Unit", 0xFFFFD60AL),
    MAGICAL_STAR_GIRL("Magical Star Girl", "Star Idol", 0xFFFF9EBBL),
    SAMURAI_RONIN("Samurai Ronin Chibi", "Blade Master", 0xFFD71921L),
    SHINOBI_SHADOW("Shinobi Shadow Chibi", "Night Ninja", 0xFF90A4AEL),
    ALCHEMIST_WITCH("Alchemist Witch Chibi", "Arcane Mage", 0xFFB388FFL),
    ONI_HORNED("Oni Horned Chibi", "Thunder Oni", 0xFFFFAB00L),
    SPACE_ASTRONAUT("Space Astronaut Chibi", "Cosmo Explorer", 0xFF40C4FFL),
    LOFI_STUDY("Lo-Fi Study Chibi", "Beat Scholar", 0xFF4DD0E1L),
}

private val ChibiWhite = Color(0xFFFFFFFF)
private val ChibiOutline = Color(0xFF141414)
private val ChibiRed = Color(0xFFD71921)
private val ChibiMuted = Color(0xFF9CA3AF)

/**
 * Resolves any persisted mascot identifier to [ChibiVariant].
 * Preserves legacy Matrix Dot Cat keys (`CAT`, `DOTCAT`, `DotCat`) and safely migrates any removed
 * or unknown legacy mascots (`GLYPH_ORB`, `TAPE_BUDDY`, `GHOST`, `OWL`, etc.) to [ChibiVariant.MATRIX_DOT_CAT].
 */
fun resolveChibiVariant(spriteName: String): ChibiVariant {
    val norm = spriteName.trim().uppercase()
    if (norm.isBlank() ||
        norm == "CAT" ||
        norm == "DOTCAT" ||
        norm == "DOT_CAT" ||
        norm == "DOT_CHIBI" ||
        norm == "MATRIX_DOT_CAT" ||
        norm == "MATRIX DOT CAT"
    ) {
        return ChibiVariant.MATRIX_DOT_CAT
    }
    return ChibiVariant.values().firstOrNull { variant ->
        variant.name.equals(norm, ignoreCase = true) ||
            variant.displayName.equals(spriteName.trim(), ignoreCase = true)
    } ?: ChibiVariant.MATRIX_DOT_CAT
}

/**
 * Pure priority resolver determining which [ChibiState] the companion adopts
 * for the current island state.
 */
fun resolveChibiState(
    isCallActive: Boolean,
    isMusicPlaying: Boolean,
    hasActiveNotification: Boolean,
    isCharging: Boolean,
    isPetActive: Boolean = false,
): ChibiState = when {
    isPetActive -> ChibiState.PET
    isCallActive -> ChibiState.CALL
    hasActiveNotification -> ChibiState.NOTIFICATION
    isMusicPlaying -> ChibiState.MUSIC
    isCharging -> ChibiState.CHARGING
    else -> ChibiState.IDLE
}

/**
 * Resolves the chibi's zIndex relative to the capsule layer (`zIndex = 1f`).
 * Notification peek slips behind the pill (`0f`), while hanging/dancing/pushing/pet sit in front (`2f`).
 */
fun resolveChibiZIndex(state: ChibiState, notifPhase: NotifMascotPhase): Float = when {
    state == ChibiState.NOTIFICATION && notifPhase == NotifMascotPhase.PEEK -> 0f
    else -> 2f
}

/**
 * Computes the horizontal and vertical bottom-rim walk patrol offset (in dp relative to capsule
 * top-center) during IDLE cycle progress, easing stride speed smoothly and stepping lightly
 * along the bottom rim beneath the center camera cutout without floating in mid-air.
 */
fun computeIdlePatrolPose(
    cycleElapsedMs: Long,
    shoulderXAbsDp: Float = 38f,
    cameraSafeHalfWidthDp: Float = 18f,
    cutoutType: CutoutType = CutoutType.PUNCH_HOLE,
): Triple<IdleCyclePhase, Float, Float> {
    val totalMs = 18_000L
    val t = ((cycleElapsedMs % totalMs) + totalMs) % totalMs
    val isWaterdrop = cutoutType == CutoutType.WATERDROP
    val effectiveShoulderX = if (isWaterdrop && shoulderXAbsDp == 38f) 46f else shoulderXAbsDp
    val restingY = if (isWaterdrop) 18f else 15.5f
    val minY = if (isWaterdrop) 4f else 0.5f

    fun smoothstep(p: Float): Float {
        val c = p.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    return when {
        t < 9_000L -> Triple(IdleCyclePhase.SLEEP_LEFT, -effectiveShoulderX, restingY)
        t < 10_000L -> {
            val p = (t - 9_000L) / 1_000f
            Triple(IdleCyclePhase.STRETCH, -effectiveShoulderX, (restingY - sin(p * PI).toFloat() * 1.8f).coerceAtLeast(minY))
        }
        t < 11_500L -> {
            val p = (t - 10_000L) / 1_500f
            val x = -effectiveShoulderX + (2f * effectiveShoulderX * smoothstep(p))
            val stepLift = abs(sin(p * 6f * PI.toFloat())) * 1.4f
            val cameraStepDown = if (abs(x) <= cameraSafeHalfWidthDp) 1.5f else 0f
            val y = (restingY - stepLift + cameraStepDown).coerceIn(minY, if (isWaterdrop) 22f else 18f)
            Triple(IdleCyclePhase.HOP_TO_RIGHT, x, y)
        }
        t < 16_500L -> Triple(IdleCyclePhase.WAVE_RIGHT, effectiveShoulderX, restingY)
        else -> {
            val p = (t - 16_500L) / 1_500f
            val x = effectiveShoulderX - (2f * effectiveShoulderX * smoothstep(p))
            val stepLift = abs(sin(p * 6f * PI.toFloat())) * 1.4f
            val cameraStepDown = if (abs(x) <= cameraSafeHalfWidthDp) 1.5f else 0f
            val y = (restingY - stepLift + cameraStepDown).coerceIn(minY, if (isWaterdrop) 22f else 18f)
            Triple(IdleCyclePhase.HOP_TO_LEFT, x, y)
        }
    }
}

internal data class IdleMotionDetail(
    val facingDir: Float,
    val isWalking: Boolean,
    val isSitting: Boolean,
)

/**
 * Resolves facing gaze (-1 left .. +1 right), walking stride, and relaxed edge sitting pose
 * from [cycleElapsedMs], [patrolEnabled], and [isOnHomeScreen].
 * Inside foreground apps ([isOnHomeScreen] == false), the companion stays quietly asleep.
 */
internal fun resolveIdleMotionDetail(
    cycleElapsedMs: Long,
    patrolEnabled: Boolean = true,
    isOnHomeScreen: Boolean = true,
): IdleMotionDetail {
    if (!patrolEnabled || !isOnHomeScreen) {
        return IdleMotionDetail(facingDir = -0.35f, isWalking = false, isSitting = true)
    }
    val totalMs = 18_000L
    val t = ((cycleElapsedMs % totalMs) + totalMs) % totalMs
    return when {
        t < 9_000L -> IdleMotionDetail(facingDir = -0.35f, isWalking = false, isSitting = true)
        t < 10_000L -> IdleMotionDetail(facingDir = 0.25f, isWalking = false, isSitting = false)
        t < 11_500L -> IdleMotionDetail(facingDir = 1f, isWalking = true, isSitting = false)
        t < 12_800L -> IdleMotionDetail(facingDir = 0f, isWalking = false, isSitting = false)
        t < 16_500L -> IdleMotionDetail(facingDir = -0.35f, isWalking = false, isSitting = true)
        else -> IdleMotionDetail(facingDir = -1f, isWalking = true, isSitting = false)
    }
}

/** Tight compact overlay window specification matching visible capsule + active chibi overhang only. */
data class CompactStageWindowSpec(
    val widthDp: Float,
    val heightDp: Float,
    val capsuleWidthDp: Float,
    val capsuleHeightDp: Float,
)

fun computeCallCompactChibiXOffsetDp(pillWidthDp: Float): Float =
    (pillWidthDp / 2f) - 4f

fun computeCallCompactChibiYOffsetDp(pillTopDp: Float = 0f, pillHeightDp: Float = 36f): Float =
    pillTopDp + (pillHeightDp - 14f).coerceAtLeast(20f)

fun computeCompactStageWindowSpec(
    compactWidthDp: Float,
    compactHeightDp: Float,
    mascotEnabled: Boolean,
    isDualPill: Boolean,
    isEarbudActive: Boolean,
    isSystemAlertActive: Boolean,
    isCallActive: Boolean,
    hasActiveNotification: Boolean,
    isMusicPlaying: Boolean,
    isChargingActive: Boolean,
    cutoutType: com.nothing.island.ai.CutoutType = com.nothing.island.ai.CutoutType.PUNCH_HOLE,
): CompactStageWindowSpec {
    val isWaterdrop = cutoutType == com.nothing.island.ai.CutoutType.WATERDROP
    val effectiveCompactH = if (isWaterdrop) maxOf(compactHeightDp, 40f) else compactHeightDp
    return when {
        isDualPill -> {
            val w = if (isWaterdrop) 236f else 220f
            CompactStageWindowSpec(w, effectiveCompactH, w, effectiveCompactH)
        }
        isEarbudActive -> {
            val h = maxOf(effectiveCompactH, 38f)
            CompactStageWindowSpec(236f, h, 236f, h)
        }
        isSystemAlertActive -> {
            val h = maxOf(effectiveCompactH, 36f)
            CompactStageWindowSpec(220f, h, 220f, h)
        }
        isCallActive -> {
            val capsuleW = if (isWaterdrop) 216f else 200f
            CompactStageWindowSpec(
                widthDp = if (mascotEnabled) maxOf(capsuleW + 32f, 232f) else capsuleW,
                heightDp = if (mascotEnabled) maxOf(effectiveCompactH, 44f) else effectiveCompactH,
                capsuleWidthDp = capsuleW,
                capsuleHeightDp = effectiveCompactH,
            )
        }
        hasActiveNotification -> CompactStageWindowSpec(
            widthDp = maxOf(200f, compactWidthDp),
            heightDp = if (mascotEnabled) 68f else effectiveCompactH,
            capsuleWidthDp = maxOf(200f, compactWidthDp),
            capsuleHeightDp = effectiveCompactH,
        )
        isMusicPlaying && !isChargingActive -> {
            val capsuleW = if (isWaterdrop) 232f else 224f
            CompactStageWindowSpec(
                widthDp = if (mascotEnabled) 300f else capsuleW,
                heightDp = if (mascotEnabled) 44f else effectiveCompactH,
                capsuleWidthDp = capsuleW,
                capsuleHeightDp = effectiveCompactH,
            )
        }
        isChargingActive -> CompactStageWindowSpec(
            widthDp = maxOf(200f, compactWidthDp),
            heightDp = if (mascotEnabled) 64f else effectiveCompactH,
            capsuleWidthDp = maxOf(200f, compactWidthDp),
            capsuleHeightDp = effectiveCompactH,
        )
        else -> CompactStageWindowSpec(
            widthDp = compactWidthDp,
            heightDp = compactHeightDp,
            capsuleWidthDp = compactWidthDp,
            capsuleHeightDp = compactHeightDp,
        )
    }
}

/**
 * Stage container constants: centered black capsule (`zIndex = 1f`).
 */
object ChibiStageMetrics {
    const val STAGE_WIDTH_DP = 280f
    const val STAGE_HEIGHT_DP = 92f
    const val CAPSULE_Z_INDEX = 1f
    const val IDLE_CHIBI_SPRITE_DP = 16f
    const val CHIBI_SPRITE_DP = 28f
}

/**
 * Overlay-hosted articulated Chibi Companion rendered on a transparent 280x92dp stage.
 * Physically interacts with the capsule edges across all 6 motion states and reports its live
 * screen-root hitbox via [onMascotBoundsChanged] so outside touches pass through cleanly.
 */
@Composable
fun ChibiStageCompanion(
    state: ChibiState,
    variant: ChibiVariant = ChibiVariant.MATRIX_DOT_CAT,
    pillWidthDp: Float,
    pillHeightDp: Float,
    pillTopDp: Float,
    batteryPercent: Int = 50,
    isCallRinging: Boolean = false,
    notificationKey: String? = null,
    reducedMotionEnabled: Boolean = false,
    holidaySantaHatEnabled: Boolean = false,
    patrolEnabled: Boolean = true,
    isOnHomeScreen: Boolean = true,
    recentSwipeDirection: Float = 0f,
    cutoutType: CutoutType = CutoutType.PUNCH_HOLE,
    onPet: () -> Unit = {},
    onMascotBoundsChanged: (Int, Int, Int, Int) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val petHop = remember { Animatable(0f) }
    val heartProgress = remember { Animatable(0f) }
    var isPetPlaying by remember { mutableStateOf(false) }
    var petCount by remember { mutableIntStateOf(0) }

    var notifPhase by remember(notificationKey, state) {
        mutableStateOf(NotifMascotPhase.PEEK)
    }
    LaunchedEffect(notificationKey, state) {
        if (state == ChibiState.NOTIFICATION) {
            notifPhase = NotifMascotPhase.PEEK
            if (!reducedMotionEnabled) {
                delay(1_050L)
                notifPhase = NotifMascotPhase.HANG
            } else {
                notifPhase = NotifMascotPhase.HANG
            }
        }
    }

    var idleClockMs by remember { mutableStateOf(0L) }
    LaunchedEffect(state, reducedMotionEnabled, patrolEnabled, isOnHomeScreen) {
        if (state == ChibiState.IDLE && !reducedMotionEnabled && patrolEnabled && isOnHomeScreen) {
            while (true) {
                delay(32L)
                idleClockMs += 32L
            }
        }
    }

    fun triggerPet() {
        petCount++
        onPet()
        scope.launch {
            isPetPlaying = true
            launch {
                heartProgress.snapTo(0f)
                heartProgress.animateTo(1f, animationSpec = tween(700, easing = FastOutSlowInEasing))
            }
            if (!reducedMotionEnabled) {
                petHop.snapTo(0f)
                petHop.animateTo(-14f, animationSpec = tween(110, easing = FastOutSlowInEasing))
                petHop.animateTo(0f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 460f))
            }
            delay(280L)
            isPetPlaying = false
        }
    }

    val activeState = if (isPetPlaying) ChibiState.PET else state
    val infinite = rememberInfiniteTransition(label = "chibiInfinite")
    val animBeat by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "chibiBeat",
    )

    val isWaterdrop = cutoutType == CutoutType.WATERDROP
    val idlePose = when {
        reducedMotionEnabled || !patrolEnabled ->
            Triple(IdleCyclePhase.WAVE_RIGHT, if (isWaterdrop) 46f else 38f, if (isWaterdrop) 18f else 15.5f)
        !isOnHomeScreen ->
            Triple(IdleCyclePhase.SLEEP_LEFT, if (isWaterdrop) -46f else -38f, if (isWaterdrop) 18f else 15.5f)
        else ->
            computeIdlePatrolPose(idleClockMs, cutoutType = cutoutType)
    }
    val idleDetail = if (reducedMotionEnabled) {
        IdleMotionDetail(facingDir = 0f, isWalking = false, isSitting = !patrolEnabled || !isOnHomeScreen)
    } else {
        resolveIdleMotionDetail(idleClockMs, patrolEnabled = patrolEnabled, isOnHomeScreen = isOnHomeScreen)
    }

    val targetZIndex = resolveChibiZIndex(activeState, notifPhase)
    val spriteSizeDp = if (activeState == ChibiState.IDLE || activeState == ChibiState.CALL) {
        if (variant == ChibiVariant.MATRIX_DOT_CAT) ChibiStageMetrics.IDLE_CHIBI_SPRITE_DP else 20f
    } else {
        ChibiStageMetrics.CHIBI_SPRITE_DP
    }

    // Compute (xDp from stage horizontal center, yDp from stage top)
    val pillBottomDp = pillTopDp + pillHeightDp
    val halfPill = pillWidthDp / 2f

    var targetX = 38f
    var targetY = pillTopDp + 10f
    var bodyTiltDeg = 0f
    var leftArmAngle = 0f
    var rightArmAngle = 0f
    var effectiveFacingDir = if (recentSwipeDirection != 0f) recentSwipeDirection else 0f
    var effectiveWalking = false
    var effectiveSitting = false

    val pulse = if (reducedMotionEnabled) 0f else sin(animBeat)
    val fastPulse = if (reducedMotionEnabled) 0f else sin(animBeat * 2f)

    val topSafeFloorDp = if (isWaterdrop) pillTopDp + 4f else pillTopDp

    when (activeState) {
        ChibiState.IDLE -> {
            val (phase, patrolX, idleOffsetY) = idlePose
            targetX = patrolX
            // Keep characters strictly clear of the top bezel edge (y >= topSafeFloorDp)
            targetY = (pillTopDp + idleOffsetY).coerceAtLeast(topSafeFloorDp)
            effectiveFacingDir = if (recentSwipeDirection != 0f) recentSwipeDirection else idleDetail.facingDir
            effectiveWalking = idleDetail.isWalking
            effectiveSitting = idleDetail.isSitting && recentSwipeDirection == 0f
            when (phase) {
                IdleCyclePhase.SLEEP_LEFT -> {
                    bodyTiltDeg = -4f
                    leftArmAngle = 15f
                    rightArmAngle = 15f
                }
                IdleCyclePhase.STRETCH -> {
                    bodyTiltDeg = 0f
                    leftArmAngle = -135f
                    rightArmAngle = -135f
                }
                IdleCyclePhase.HOP_TO_RIGHT, IdleCyclePhase.HOP_TO_LEFT -> {
                    val strideSwing = if (reducedMotionEnabled) 0f else sin(animBeat * 4f) * 32f
                    bodyTiltDeg = (if (phase == IdleCyclePhase.HOP_TO_RIGHT) 4.5f else -4.5f) +
                        (if (reducedMotionEnabled) 0f else sin(animBeat * 4f) * 2.5f)
                    leftArmAngle = strideSwing
                    rightArmAngle = -strideSwing
                }
                IdleCyclePhase.WAVE_RIGHT -> {
                    if (effectiveSitting) {
                        bodyTiltDeg = pulse * 1.5f
                        leftArmAngle = 20f
                        rightArmAngle = 20f
                    } else {
                        bodyTiltDeg = pulse * 3f
                        leftArmAngle = 12f
                        rightArmAngle = -125f + fastPulse * 20f
                    }
                }
            }
        }

        ChibiState.CALL -> {
            // Nudged downward onto the lower-right curve of the call pill so status icons stay unobstructed.
            targetX = computeCallCompactChibiXOffsetDp(pillWidthDp)
            targetY = (computeCallCompactChibiYOffsetDp(pillTopDp, pillHeightDp) - abs(fastPulse) * 1.5f).coerceAtLeast(pillTopDp + 12f)
            if (isCallRinging) {
                bodyTiltDeg = fastPulse * 6f
                leftArmAngle = if (fastPulse > 0f) 35f else -65f
                rightArmAngle = if (fastPulse <= 0f) 35f else -65f
            } else {
                bodyTiltDeg = pulse * 4f
                leftArmAngle = -130f + pulse * 12f
                rightArmAngle = -130f - pulse * 12f
            }
        }

        ChibiState.MUSIC -> {
            // Steps outside the right edge of the music pill and grooves with rhythmic head-bop
            targetX = halfPill + 6f + (spriteSizeDp / 2f)
            targetY = (pillTopDp + (if (isWaterdrop) 7f else 6f) - abs(fastPulse) * 3.5f).coerceAtLeast(topSafeFloorDp)
            bodyTiltDeg = pulse * 9f
            leftArmAngle = -75f + fastPulse * 42f
            rightArmAngle = -75f - fastPulse * 42f
        }

        ChibiState.NOTIFICATION -> {
            targetX = if (isWaterdrop) 64f else 56f
            if (notifPhase == NotifMascotPhase.PEEK) {
                // Behind top edge of pill (zIndex 0f); shifted down slightly on flush waterdrop bezel
                targetY = if (isWaterdrop) topSafeFloorDp else pillTopDp
                leftArmAngle = -35f
                rightArmAngle = -35f
            } else {
                // Gripping bottom border with feet dangling/swaying underneath (zIndex 2f)
                targetY = pillBottomDp - 4f
                bodyTiltDeg = pulse * 10f
                leftArmAngle = -155f
                rightArmAngle = -155f
            }
        }

        ChibiState.CHARGING -> {
            val rawLeadX = (-76f + 148f * (batteryPercent.coerceIn(0, 100) / 100f))
            targetX = if (abs(rawLeadX) < (if (isWaterdrop) 32f else 24f)) {
                if (isWaterdrop) 46f else 38f
            } else {
                rawLeadX
            }
            targetY = pillBottomDp - 6f
            bodyTiltDeg = 16f + abs(fastPulse) * 4f
            leftArmAngle = -85f
            rightArmAngle = -95f
        }

        ChibiState.PET -> {
            targetX = if (isWaterdrop) 46f else 38f
            targetY = (pillTopDp + 10f).coerceAtLeast(topSafeFloorDp)
            bodyTiltDeg = fastPulse * 8f
            leftArmAngle = -140f
            rightArmAngle = -140f
        }
    }

    val animatedX by animateFloatAsState(
        targetValue = targetX,
        animationSpec = if (reducedMotionEnabled) tween(1) else spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "chibiX",
    )
    val animatedY by animateFloatAsState(
        targetValue = targetY,
        animationSpec = if (reducedMotionEnabled) tween(1) else spring(dampingRatio = 0.72f, stiffness = 360f),
        label = "chibiY",
    )

    val petHopY = if (activeState == ChibiState.IDLE || activeState == ChibiState.CALL) {
        (animatedY + (petHop.value * 0.5f)).coerceAtLeast(topSafeFloorDp)
    } else {
        (animatedY + petHop.value).coerceAtLeast(topSafeFloorDp)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(targetZIndex),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = Modifier
                .offset {
                    IntOffset(
                        x = animatedX.dp.roundToPx(),
                        y = petHopY.dp.roundToPx(),
                    )
                }
                .onGloballyPositioned { coords ->
                    val p = coords.positionInRoot()
                    val s = coords.size
                    onMascotBoundsChanged(
                        p.x.toInt(),
                        p.y.toInt(),
                        (p.x + s.width).toInt(),
                        (p.y + s.height).toInt(),
                    )
                }
                .size(spriteSizeDp.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    triggerPet()
                }
                .graphicsLayer {
                    rotationZ = if (reducedMotionEnabled) 0f else bodyTiltDeg
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawArticulatedChibi(
                    variant = variant,
                    state = activeState,
                    idlePhase = idlePose.first,
                    notifPhase = notifPhase,
                    isCallRinging = isCallRinging,
                    beatRad = if (reducedMotionEnabled) 0f else animBeat,
                    leftArmDeg = leftArmAngle,
                    rightArmDeg = rightArmAngle,
                    heartProgress = heartProgress.value,
                    reducedMotion = reducedMotionEnabled,
                    holidaySantaHatEnabled = holidaySantaHatEnabled,
                    facingDir = effectiveFacingDir,
                    isWalking = effectiveWalking,
                    isSitting = effectiveSitting,
                )
            }
        }
    }
}

/**
 * Smiling chibi badge rendered cleanly above the Answer/Decline controls in ExpandedViewType.CALL.
 */
@Composable
fun ChibiExpandedCallHeaderBadge(
    spriteName: String,
    reducedMotionEnabled: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val variant = resolveChibiVariant(spriteName)
    val infinite = rememberInfiniteTransition(label = "chibiCallHeader")
    val beat by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "chibiCallHeaderBeat",
    )
    val bobDp = if (reducedMotionEnabled) 0f else -abs(sin(beat)) * 1.5f
    Box(
        modifier = modifier
            .offset { IntOffset(0, bobDp.dp.roundToPx()) }
            .size(20.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArticulatedChibi(
                variant = variant,
                state = ChibiState.CALL,
                idlePhase = IdleCyclePhase.WAVE_RIGHT,
                notifPhase = NotifMascotPhase.PEEK,
                isCallRinging = false,
                beatRad = if (reducedMotionEnabled) 0f else beat,
                leftArmDeg = -130f,
                rightArmDeg = -130f,
                heartProgress = 0f,
                reducedMotion = reducedMotionEnabled,
            )
        }
    }
}

/**
 * Lightweight standalone animated preview canvas for companion cards & pickers.
 */
@Composable
fun ChibiCharacterPreviewCanvas(
    variant: ChibiVariant,
    state: ChibiState = ChibiState.IDLE,
    reducedMotion: Boolean = false,
    holidaySantaHatEnabled: Boolean = false,
    sizeDp: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    val infinite = rememberInfiniteTransition(label = "chibiPreviewAnim")
    val beat by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "chibiPreviewBeat",
    )
    val pulse = if (reducedMotion) 0f else sin(beat)
    val fastPulse = if (reducedMotion) 0f else sin(beat * 2f)
    val bobDp = when {
        reducedMotion -> 0f
        state == ChibiState.MUSIC -> -abs(fastPulse) * 2.5f
        else -> -abs(pulse) * 1.5f
    }
    val tiltDeg = when {
        reducedMotion -> 0f
        state == ChibiState.MUSIC -> pulse * 8f
        else -> pulse * 3f
    }
    val (lArm, rArm) = when (state) {
        ChibiState.MUSIC -> (-75f + fastPulse * 35f) to (-75f - fastPulse * 35f)
        ChibiState.CHARGING -> -85f to -95f
        ChibiState.CALL -> -125f to -125f
        else -> 12f to (-115f + fastPulse * 15f)
    }
    Box(
        modifier = modifier
            .offset { IntOffset(0, bobDp.dp.roundToPx()) }
            .size(sizeDp)
            .graphicsLayer { rotationZ = tiltDeg },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawArticulatedChibi(
                variant = variant,
                state = state,
                idlePhase = IdleCyclePhase.WAVE_RIGHT,
                notifPhase = NotifMascotPhase.PEEK,
                isCallRinging = state == ChibiState.CALL,
                beatRad = if (reducedMotion) 0f else beat,
                leftArmDeg = lArm,
                rightArmDeg = rArm,
                heartProgress = 0f,
                reducedMotion = reducedMotion,
                holidaySantaHatEnabled = holidaySantaHatEnabled,
            )
        }
    }
}

private fun DrawScope.drawArticulatedChibi(
    variant: ChibiVariant,
    state: ChibiState,
    idlePhase: IdleCyclePhase,
    notifPhase: NotifMascotPhase,
    isCallRinging: Boolean,
    beatRad: Float,
    leftArmDeg: Float,
    rightArmDeg: Float,
    heartProgress: Float,
    reducedMotion: Boolean,
    holidaySantaHatEnabled: Boolean = false,
    facingDir: Float = 0f,
    isWalking: Boolean = false,
    isSitting: Boolean = false,
) {
    if (variant != ChibiVariant.MATRIX_DOT_CAT) {
        drawChibiAnimeCharacter(
            variant = variant,
            state = state,
            idlePhase = idlePhase,
            notifPhase = notifPhase,
            isCallRinging = isCallRinging,
            beatRad = beatRad,
            leftArmDeg = leftArmDeg,
            rightArmDeg = rightArmDeg,
            heartProgress = heartProgress,
            reducedMotion = reducedMotion,
            facingDir = facingDir,
            isWalking = isWalking,
            isSitting = isSitting,
        )
        if (holidaySantaHatEnabled) {
            drawCompanionSantaHat(brimBottomY = size.height * 0.21f, outlineColor = ChibiOutline, facingDir = facingDir)
        }
        return
    }
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val strokeW = (w * 0.06f).coerceAtLeast(1.5f)
    val outlineStroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)

    // 1. Grounded walking footsteps, sitting tuck, or gentle dangle
    val legSwing = if (state == ChibiState.NOTIFICATION && notifPhase == NotifMascotPhase.HANG && !reducedMotion) {
        sin(beatRad * 2f) * (w * 0.06f)
    } else if (isWalking && !reducedMotion) {
        sin(beatRad * 4f) * (w * 0.09f)
    } else {
        0f
    }
    val leftFootLift = if (isWalking && !reducedMotion) (-sin(beatRad * 4f)).coerceAtLeast(0f) * h * 0.06f else 0f
    val rightFootLift = if (isWalking && !reducedMotion) (sin(beatRad * 4f)).coerceAtLeast(0f) * h * 0.06f else 0f
    val footBaseY = if (isSitting) h * 0.80f else h * 0.84f
    val footR = w * 0.075f
    drawCircle(ChibiWhite, radius = footR, center = Offset(cx - w * 0.11f + legSwing, footBaseY - leftFootLift))
    drawCircle(ChibiOutline, radius = footR, center = Offset(cx - w * 0.11f + legSwing, footBaseY - leftFootLift), style = outlineStroke)
    drawCircle(ChibiWhite, radius = footR, center = Offset(cx + w * 0.11f - legSwing, footBaseY - rightFootLift))
    drawCircle(ChibiOutline, radius = footR, center = Offset(cx + w * 0.11f - legSwing, footBaseY - rightFootLift), style = outlineStroke)

    // 2. Compact torso pill (subtle sit settle when perched quietly)
    val sitDropY = if (isSitting) h * 0.03f else 0f
    val torsoW = w * 0.34f
    val torsoH = h * 0.24f
    val torsoTop = h * 0.58f + sitDropY
    drawRoundRect(
        color = ChibiWhite,
        topLeft = Offset(cx - torsoW / 2f, torsoTop),
        size = Size(torsoW, torsoH),
        cornerRadius = CornerRadius(torsoW / 2f, torsoW / 2f),
    )
    drawRoundRect(
        color = ChibiOutline,
        topLeft = Offset(cx - torsoW / 2f, torsoTop),
        size = Size(torsoW, torsoH),
        cornerRadius = CornerRadius(torsoW / 2f, torsoW / 2f),
        style = outlineStroke,
    )
    // Red collar badge dot
    drawCircle(color = ChibiRed, radius = w * 0.045f, center = Offset(cx, torsoTop + torsoH * 0.45f))

    // 3. Articulated left & right arms
    val armLen = w * 0.19f
    val armStroke = w * 0.095f
    val lShoulder = Offset(cx - torsoW * 0.46f, torsoTop + torsoH * 0.28f)
    val rShoulder = Offset(cx + torsoW * 0.46f, torsoTop + torsoH * 0.28f)

    rotate(degrees = leftArmDeg, pivot = lShoulder) {
        drawLine(ChibiOutline, start = lShoulder, end = Offset(lShoulder.x - armLen, lShoulder.y), strokeWidth = armStroke + strokeW, cap = StrokeCap.Round)
        drawLine(ChibiWhite, start = lShoulder, end = Offset(lShoulder.x - armLen, lShoulder.y), strokeWidth = armStroke, cap = StrokeCap.Round)
    }
    rotate(degrees = rightArmDeg, pivot = rShoulder) {
        drawLine(ChibiOutline, start = rShoulder, end = Offset(rShoulder.x + armLen, rShoulder.y), strokeWidth = armStroke + strokeW, cap = StrokeCap.Round)
        drawLine(ChibiWhite, start = rShoulder, end = Offset(rShoulder.x + armLen, rShoulder.y), strokeWidth = armStroke, cap = StrokeCap.Round)
    }

    // 4. Rounded Chibi Head + Ears
    val headCenter = Offset(cx, h * 0.38f)
    val headRx = w * 0.29f
    val headRy = h * 0.25f

    // Pointed cat/fox ears (or visor/halo accent for variants)
    val leftEar = Path().apply {
        moveTo(cx - headRx * 0.80f, headCenter.y - headRy * 0.25f)
        lineTo(cx - headRx * 0.92f, headCenter.y - headRy * 1.38f)
        lineTo(cx - headRx * 0.18f, headCenter.y - headRy * 0.85f)
        close()
    }
    val rightEar = Path().apply {
        moveTo(cx + headRx * 0.80f, headCenter.y - headRy * 0.25f)
        lineTo(cx + headRx * 0.92f, headCenter.y - headRy * 1.38f)
        lineTo(cx + headRx * 0.18f, headCenter.y - headRy * 0.85f)
        close()
    }
    drawPath(leftEar, ChibiWhite)
    drawPath(leftEar, ChibiOutline, style = outlineStroke)
    drawPath(rightEar, ChibiWhite)
    drawPath(rightEar, ChibiOutline, style = outlineStroke)

    // Red inner ear accents
    drawCircle(ChibiRed, radius = w * 0.036f, center = Offset(cx - headRx * 0.65f, headCenter.y - headRy * 0.90f))
    drawCircle(ChibiRed, radius = w * 0.036f, center = Offset(cx + headRx * 0.65f, headCenter.y - headRy * 0.90f))

    // Head oval
    val headTopLeft = Offset(cx - headRx, headCenter.y - headRy)
    val headSize = Size(headRx * 2f, headRy * 2f)
    drawRoundRect(
        color = ChibiWhite,
        topLeft = headTopLeft,
        size = headSize,
        cornerRadius = CornerRadius(headRx * 0.95f, headRy * 0.95f),
    )
    drawRoundRect(
        color = ChibiOutline,
        topLeft = headTopLeft,
        size = headSize,
        cornerRadius = CornerRadius(headRx * 0.95f, headRy * 0.95f),
        style = outlineStroke,
    )

    // Signature red/white Matrix Dot Cat face contour

    // 5. Expressive Eyes & Mouth (gaze shifts smoothly toward facingDir + periodic calm blink)
    val gazeX = facingDir.coerceIn(-1f, 1f) * headRx * 0.16f
    val eyeY = headCenter.y + headRy * 0.05f
    val eyeSpread = headRx * 0.42f
    val eyeR = w * 0.05f
    val isSleeping = state == ChibiState.IDLE && idlePhase == IdleCyclePhase.SLEEP_LEFT
    val isPeriodicBlink = !reducedMotion && isSitting && ((beatRad % (2f * PI.toFloat())) > 5.3f)

    if (isSleeping || isPeriodicBlink) {
        // Closed calm eyes + floating Zzz during sleep
        drawLine(ChibiOutline, Offset(cx + gazeX - eyeSpread - eyeR, eyeY), Offset(cx + gazeX - eyeSpread + eyeR, eyeY), strokeWidth = strokeW, cap = StrokeCap.Round)
        drawLine(ChibiOutline, Offset(cx + gazeX + eyeSpread - eyeR, eyeY), Offset(cx + gazeX + eyeSpread + eyeR, eyeY), strokeWidth = strokeW, cap = StrokeCap.Round)

        if (isSleeping && !reducedMotion) {
            val zRise = ((beatRad / (2f * PI.toFloat())) % 1f)
            // Keep Zzz strictly inside sprite vertical bounds [strokeW .. h*0.30] below top capsule edge
            val zY = (h * (0.28f - zRise * 0.16f)).coerceAtLeast(strokeW)
            val zX = cx + headRx * 0.85f
            val zs = w * 0.085f
            val zAlpha = (1f - zRise).coerceIn(0.2f, 1f)
            drawLine(ChibiRed.copy(alpha = zAlpha), Offset(zX, zY), Offset(zX + zs, zY), strokeWidth = strokeW * 0.85f, cap = StrokeCap.Round)
            drawLine(ChibiRed.copy(alpha = zAlpha), Offset(zX + zs, zY), Offset(zX, zY + zs), strokeWidth = strokeW * 0.85f, cap = StrokeCap.Round)
            drawLine(ChibiRed.copy(alpha = zAlpha), Offset(zX, zY + zs), Offset(zX + zs, zY + zs), strokeWidth = strokeW * 0.85f, cap = StrokeCap.Round)
        }
    } else if (state == ChibiState.CHARGING) {
        // Determined push eyes
        drawCircle(ChibiRed, radius = eyeR, center = Offset(cx + gazeX - eyeSpread, eyeY))
        drawCircle(ChibiRed, radius = eyeR, center = Offset(cx + gazeX + eyeSpread, eyeY))
        // Spark flecks at leading push hands
        if (!reducedMotion) {
            val sparkShift = (sin(beatRad * 3f) * w * 0.05f)
            drawCircle(ChibiRed, radius = w * 0.032f, center = Offset(cx + headRx + w * 0.14f, torsoTop + sparkShift))
            drawCircle(ChibiWhite, radius = w * 0.025f, center = Offset(cx + headRx + w * 0.22f, torsoTop - sparkShift))
        }
    } else {
        // Signature red glowing eyes
        drawCircle(ChibiRed, radius = eyeR, center = Offset(cx + gazeX - eyeSpread, eyeY))
        drawCircle(ChibiRed, radius = eyeR, center = Offset(cx + gazeX + eyeSpread, eyeY))
        // Happy tiny smile
        val mouthY = headCenter.y + headRy * 0.42f
        drawArc(
            color = ChibiOutline,
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(cx + gazeX - w * 0.075f, mouthY - w * 0.04f),
            size = Size(w * 0.15f, w * 0.09f),
            style = Stroke(width = strokeW * 0.8f, cap = StrokeCap.Round),
        )
    }

    // 6. Floating music notes (♪) or rising pet pixel heart (♥)
    if (state == ChibiState.MUSIC && !reducedMotion) {
        val noteLift = ((beatRad / (2f * PI.toFloat())) % 1f) * h * 0.22f
        val noteX = cx + headRx * 0.9f
        val noteY = h * 0.25f - noteLift
        drawCircle(ChibiRed, radius = w * 0.04f, center = Offset(noteX, noteY))
        drawLine(ChibiRed, start = Offset(noteX + w * 0.03f, noteY), end = Offset(noteX + w * 0.03f, noteY - h * 0.14f), strokeWidth = strokeW * 0.85f, cap = StrokeCap.Round)
        drawLine(ChibiRed, start = Offset(noteX + w * 0.03f, noteY - h * 0.14f), end = Offset(noteX + w * 0.12f, noteY - h * 0.10f), strokeWidth = strokeW * 0.85f, cap = StrokeCap.Round)
    }

    if (heartProgress > 0.01f && heartProgress < 0.99f) {
        val hx = cx
        val hy = h * (0.14f - heartProgress * 0.14f)
        val alpha = (1f - heartProgress).coerceIn(0f, 1f)
        val p = w * 0.038f
        val heartColor = ChibiRed.copy(alpha = alpha)
        drawRect(heartColor, Offset(hx - 2 * p, hy), Size(p, p))
        drawRect(heartColor, Offset(hx + p, hy), Size(p, p))
        drawRect(heartColor, Offset(hx - 3 * p, hy + p), Size(2 * p, p))
        drawRect(heartColor, Offset(hx, hy + p), Size(2 * p, p))
        drawRect(heartColor, Offset(hx - 2 * p, hy + 2 * p), Size(3 * p, p))
        drawRect(heartColor, Offset(hx - p, hy + 3 * p), Size(p, p))
    }

    if (state == ChibiState.CALL && isCallRinging && !reducedMotion) {
        // Subtle happy cheek dots + tight hand-tap ripple rings anchored strictly within ±6dp of hands
        drawCircle(ChibiRed.copy(alpha = 0.65f), radius = w * 0.025f, center = Offset(cx - eyeSpread * 1.25f, eyeY + eyeR * 1.6f))
        drawCircle(ChibiRed.copy(alpha = 0.65f), radius = w * 0.025f, center = Offset(cx + eyeSpread * 1.25f, eyeY + eyeR * 1.6f))

        val ripplePhase = ((beatRad / PI.toFloat()) % 1f).let { if (it < 0f) it + 1f else it }
        val maxRipplePx = 6.dp.toPx()
        val rippleRadius = (maxRipplePx * (0.35f + 0.65f * ripplePhase)).coerceAtMost(maxRipplePx)
        val rippleAlpha = (1f - ripplePhase) * 0.55f
        val leftHandCenter = computeCallHandTip(lShoulder, armLen, leftArmDeg, isLeft = true)
        val rightHandCenter = computeCallHandTip(rShoulder, armLen, rightArmDeg, isLeft = false)
        drawCircle(
            color = ChibiRed.copy(alpha = rippleAlpha),
            radius = rippleRadius,
            center = leftHandCenter,
            style = Stroke(width = strokeW * 0.65f),
        )
        drawCircle(
            color = ChibiRed.copy(alpha = rippleAlpha),
            radius = rippleRadius,
            center = rightHandCenter,
            style = Stroke(width = strokeW * 0.65f),
        )
    }
    if (holidaySantaHatEnabled) {
        drawCompanionSantaHat(brimBottomY = h * 0.21f, outlineColor = ChibiOutline, facingDir = facingDir)
    }
    if (ChibiMuted != Color.Transparent) { /* keeps ChibiMuted referenced cleanly if extended */ }
}

/**
 * Draws a crisp Nothing Red (#D71921) Santa hat with white plush brim & pom-pom
 * anchored cleanly inside the companion canvas bounds above the head crown.
 */
private fun DrawScope.drawCompanionSantaHat(
    brimBottomY: Float,
    outlineColor: Color,
    facingDir: Float = 0f,
) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val strokeW = (w * 0.055f).coerceAtLeast(1.4f)
    val outlineStroke = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val hatHalfW = w * 0.25f
    val brimH = (h * 0.085f).coerceAtLeast(2.2f)
    val tipY = strokeW.coerceAtLeast(1f)
    val tipDir = if (facingDir > 0.2f) -1f else 1f
    val tipX = cx + tipDir * w * 0.16f

    // Red conical cap trailing behind motion direction
    val capPath = Path().apply {
        moveTo(cx - hatHalfW * 0.90f, brimBottomY - brimH * 0.35f)
        quadraticTo(cx - tipDir * hatHalfW * 0.15f, tipY, tipX, tipY + brimH * 0.2f)
        quadraticTo(cx + hatHalfW * 0.85f, brimBottomY - brimH * 0.7f, cx + hatHalfW * 0.90f, brimBottomY - brimH * 0.35f)
        close()
    }
    drawPath(capPath, ChibiRed)
    drawPath(capPath, outlineColor, style = outlineStroke)

    // Plush white brim band
    drawRoundRect(
        color = ChibiWhite,
        topLeft = Offset(cx - hatHalfW, brimBottomY - brimH),
        size = Size(hatHalfW * 2f, brimH),
        cornerRadius = CornerRadius(brimH / 2f, brimH / 2f),
    )
    drawRoundRect(
        color = outlineColor,
        topLeft = Offset(cx - hatHalfW, brimBottomY - brimH),
        size = Size(hatHalfW * 2f, brimH),
        cornerRadius = CornerRadius(brimH / 2f, brimH / 2f),
        style = outlineStroke,
    )

    // White pom-pom at hat tip
    val pomR = (w * 0.062f).coerceAtLeast(1.6f)
    val pomCenter = Offset(tipX + pomR * 0.25f, tipY + brimH * 0.35f)
    drawCircle(ChibiWhite, radius = pomR, center = pomCenter)
    drawCircle(outlineColor, radius = pomR, center = pomCenter, style = outlineStroke)
}

internal fun computeCallHandTip(
    shoulder: Offset,
    armLength: Float,
    armAngleDeg: Float,
    isLeft: Boolean,
): Offset {
    val rad = armAngleDeg * (PI.toFloat() / 180f)
    val baseX = if (isLeft) -armLength else armLength
    val dx = baseX * kotlin.math.cos(rad)
    val dy = baseX * kotlin.math.sin(rad)
    return Offset(shoulder.x + dx, shoulder.y + dy)
}
