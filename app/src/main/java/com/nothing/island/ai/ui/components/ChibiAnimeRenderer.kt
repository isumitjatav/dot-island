package com.nothing.island.ai.ui.components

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
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class ChibiPalette(
    val headFill: Color,
    val skinFill: Color,
    val outfitFill: Color,
    val accent: Color,
    val rimLight: Color,
)

private val ChibiDarkOutline = Color(0xFF141414)
private val ChibiSkinCream = Color(0xFFFFF1E6)

private fun paletteFor(variant: ChibiVariant): ChibiPalette = when (variant) {
    ChibiVariant.MATRIX_DOT_CAT -> ChibiPalette(Color.White, Color.White, Color.White, Color(0xFFD71921), Color.White.copy(alpha = 0.45f))
    ChibiVariant.KITSUNE_SHRINE -> ChibiPalette(Color.White, Color.White, Color.White, Color(0xFFD71921), Color.White.copy(alpha = 0.50f))
    ChibiVariant.NEKO_CAFE -> ChibiPalette(Color(0xFF2D2228), ChibiSkinCream, Color(0xFF2D2228), Color(0xFFFF80AB), Color(0xFFFF80AB).copy(alpha = 0.48f))
    ChibiVariant.CYBER_NETRUNNER -> ChibiPalette(Color(0xFF1A1D29), Color(0xFFE0F7FA), Color(0xFF1A1D29), Color(0xFF00E5FF), Color(0xFF00E5FF).copy(alpha = 0.55f))
    ChibiVariant.MECHA_PILOT -> ChibiPalette(Color(0xFFF5F7FA), Color(0xFF18202C), Color(0xFFF5F7FA), Color(0xFFFFD60A), Color.White.copy(alpha = 0.52f))
    ChibiVariant.MAGICAL_STAR_GIRL -> ChibiPalette(Color(0xFFFF9EBB), ChibiSkinCream, Color(0xFFFF9EBB), Color(0xFFFFD60A), Color(0xFFFFC1D9).copy(alpha = 0.52f))
    ChibiVariant.SAMURAI_RONIN -> ChibiPalette(Color(0xFF232630), Color(0xFFF5EFE6), Color(0xFF232630), Color(0xFFD71921), Color(0xFFB0BEC5).copy(alpha = 0.45f))
    ChibiVariant.SHINOBI_SHADOW -> ChibiPalette(Color(0xFF181A20), Color(0xFFF3E9DF), Color(0xFF181A20), Color(0xFFD71921), Color(0xFF90A4AE).copy(alpha = 0.52f))
    ChibiVariant.ALCHEMIST_WITCH -> ChibiPalette(Color(0xFF241B35), ChibiSkinCream, Color(0xFF241B35), Color(0xFFB388FF), Color(0xFFB388FF).copy(alpha = 0.52f))
    ChibiVariant.ONI_HORNED -> ChibiPalette(Color(0xFF231F20), Color(0xFFFFF3E0), Color(0xFFFFAB00), Color(0xFFFFAB00), Color(0xFFFFAB00).copy(alpha = 0.48f))
    ChibiVariant.SPACE_ASTRONAUT -> ChibiPalette(Color.White, Color(0xFF102038), Color.White, Color(0xFF40C4FF), Color(0xFF40C4FF).copy(alpha = 0.55f))
    ChibiVariant.LOFI_STUDY -> ChibiPalette(Color(0xFF1E2B33), ChibiSkinCream, Color(0xFF1E2B33), Color(0xFF4DD0E1), Color(0xFF4DD0E1).copy(alpha = 0.48f))
}

/**
 * Shared chibi-minimalist vector renderer optimized for 20dp–32dp AMOLED islands:
 * - Oversized chibi head (~68–70% of height) with compact rounded collar/torso
 * - Subtle ~1dp tinted/light rim highlight so dark hair, hats, and hoods never melt into #000000
 * - Strict 2–3 color palettes and high-legibility minimalist eyes (`• •`, blink `- -`, `^ ^`, `> <`)
 */
internal fun DrawScope.drawChibiAnimeCharacter(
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
    facingDir: Float = 0f,
    isWalking: Boolean = false,
    isSitting: Boolean = false,
) {
    val w = size.width
    val h = size.height
    val cx = w / 2f
    val pal = paletteFor(variant)
    val rimPx = 1.dp.toPx().coerceIn(1.1f, (w * 0.055f).coerceAtLeast(1.2f))
    val rimStroke = Stroke(width = rimPx, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val finePx = (w * 0.055f).coerceAtLeast(1.3f)

    // 1. Back hair / rear silhouettes (drawn behind head & torso)
    if (variant == ChibiVariant.MAGICAL_STAR_GIRL) {
        val tailSpread = sin(beatRad * 2f) * (if (reducedMotion) 0f else w * 0.03f)
        drawOval(
            color = pal.headFill,
            topLeft = Offset(cx - w * 0.47f, h * 0.30f + tailSpread),
            size = Size(w * 0.22f, h * 0.40f),
        )
        drawOval(
            color = pal.rimLight,
            topLeft = Offset(cx - w * 0.47f, h * 0.30f + tailSpread),
            size = Size(w * 0.22f, h * 0.40f),
            style = rimStroke,
        )
        drawOval(
            color = pal.headFill,
            topLeft = Offset(cx + w * 0.25f, h * 0.30f - tailSpread),
            size = Size(w * 0.22f, h * 0.40f),
        )
        drawOval(
            color = pal.rimLight,
            topLeft = Offset(cx + w * 0.25f, h * 0.30f - tailSpread),
            size = Size(w * 0.22f, h * 0.40f),
            style = rimStroke,
        )
    } else if (variant == ChibiVariant.KITSUNE_SHRINE) {
        val tailWag = if (reducedMotion) 0f else sin(beatRad * 2.5f) * w * 0.06f
        val tailCenter = Offset(cx + w * 0.36f, h * 0.72f + tailWag)
        drawCircle(color = Color.White, radius = w * 0.13f, center = tailCenter)
        drawCircle(color = pal.accent, radius = w * 0.065f, center = Offset(tailCenter.x + w * 0.04f, tailCenter.y - w * 0.03f))
    }

    // 2. Stubby chibi feet (alternating stride when walking, seated tuck when resting)
    val legSwing = when {
        state == ChibiState.NOTIFICATION && notifPhase == NotifMascotPhase.HANG && !reducedMotion ->
            sin(beatRad * 2f) * (w * 0.05f)
        isWalking && !reducedMotion ->
            sin(beatRad * 4f) * (w * 0.075f)
        else -> 0f
    }
    val leftFootLift = if (isWalking && !reducedMotion) (-sin(beatRad * 4f)).coerceAtLeast(0f) * h * 0.045f else 0f
    val rightFootLift = if (isWalking && !reducedMotion) (sin(beatRad * 4f)).coerceAtLeast(0f) * h * 0.045f else 0f
    val footY = if (isSitting) h * 0.85f else h * 0.88f
    val footR = w * 0.065f
    drawCircle(pal.outfitFill, radius = footR, center = Offset(cx - w * 0.11f + legSwing, footY - leftFootLift))
    drawCircle(pal.rimLight, radius = footR, center = Offset(cx - w * 0.11f + legSwing, footY - leftFootLift), style = rimStroke)
    drawCircle(pal.outfitFill, radius = footR, center = Offset(cx + w * 0.11f - legSwing, footY - rightFootLift))
    drawCircle(pal.rimLight, radius = footR, center = Offset(cx + w * 0.11f - legSwing, footY - rightFootLift), style = rimStroke)

    // 3. Compact rounded torso & collar (~22% height)
    val torsoW = w * 0.34f
    val torsoH = h * 0.22f
    val torsoTop = h * 0.67f
    drawRoundRect(
        color = pal.outfitFill,
        topLeft = Offset(cx - torsoW / 2f, torsoTop),
        size = Size(torsoW, torsoH),
        cornerRadius = CornerRadius(torsoW / 2f, torsoW / 2f),
    )
    drawRoundRect(
        color = pal.rimLight,
        topLeft = Offset(cx - torsoW / 2f, torsoTop),
        size = Size(torsoW, torsoH),
        cornerRadius = CornerRadius(torsoW / 2f, torsoW / 2f),
        style = rimStroke,
    )
    // Collar accent
    val collarColor = if (variant == ChibiVariant.KITSUNE_SHRINE) Color(0xFFFFD60A) else pal.accent
    drawCircle(color = collarColor, radius = w * 0.045f, center = Offset(cx, torsoTop + torsoH * 0.42f))

    // Articulated mini arms
    val armLen = w * 0.15f
    val armStroke = (w * 0.08f).coerceAtLeast(1.8f)
    val lShoulder = Offset(cx - torsoW * 0.45f, torsoTop + torsoH * 0.30f)
    val rShoulder = Offset(cx + torsoW * 0.45f, torsoTop + torsoH * 0.30f)
    rotate(degrees = leftArmDeg, pivot = lShoulder) {
        drawLine(pal.rimLight, lShoulder, Offset(lShoulder.x - armLen, lShoulder.y), strokeWidth = armStroke + rimPx * 0.6f, cap = StrokeCap.Round)
        drawLine(pal.outfitFill, lShoulder, Offset(lShoulder.x - armLen, lShoulder.y), strokeWidth = armStroke, cap = StrokeCap.Round)
    }
    rotate(degrees = rightArmDeg, pivot = rShoulder) {
        drawLine(pal.rimLight, rShoulder, Offset(rShoulder.x + armLen, rShoulder.y), strokeWidth = armStroke + rimPx * 0.6f, cap = StrokeCap.Round)
        drawLine(pal.outfitFill, rShoulder, Offset(rShoulder.x + armLen, rShoulder.y), strokeWidth = armStroke, cap = StrokeCap.Round)
    }

    // 4. Oversized Chibi Head (~68% of character silhouette)
    val headCenter = Offset(cx, h * 0.42f)
    val headRx = w * 0.32f
    val headRy = h * 0.27f
    val headTopLeft = Offset(cx - headRx, headCenter.y - headRy)
    val headSize = Size(headRx * 2f, headRy * 2f)

    // Pre-head outer ears/hoods
    drawPreHeadSilhouette(variant, cx, headCenter, headRx, headRy, pal, rimStroke)

    // Main head dome + 1dp AMOLED rim contrast stroke
    drawRoundRect(
        color = pal.headFill,
        topLeft = headTopLeft,
        size = headSize,
        cornerRadius = CornerRadius(headRx * 0.92f, headRy * 0.92f),
    )
    drawRoundRect(
        color = pal.rimLight,
        topLeft = headTopLeft,
        size = headSize,
        cornerRadius = CornerRadius(headRx * 0.92f, headRy * 0.92f),
        style = rimStroke,
    )

    // Inner face oval where hair/helmet frames the face
    if (variant != ChibiVariant.KITSUNE_SHRINE) {
        val faceRx = if (variant == ChibiVariant.SPACE_ASTRONAUT) headRx * 0.72f else headRx * 0.78f
        val faceRy = if (variant == ChibiVariant.SPACE_ASTRONAUT) headRy * 0.64f else headRy * 0.68f
        val faceCy = headCenter.y + headRy * 0.14f
        drawRoundRect(
            color = pal.skinFill,
            topLeft = Offset(cx - faceRx, faceCy - faceRy),
            size = Size(faceRx * 2f, faceRy * 2f),
            cornerRadius = CornerRadius(faceRx * 0.85f, faceRy * 0.85f),
        )
    }

    // 5. Shinobi face wrap OR character-specific headwear/crest/headphones
    drawHeadgearAndAccessories(variant, cx, headCenter, headRx, headRy, pal, rimStroke, finePx, beatRad, reducedMotion)

    // 6. Expressive minimalist eyes (`• •`, blink `- -`, music `^ ^`, charge `> <`, sleep `- -`)
    val eyeY = headCenter.y + headRy * 0.16f
    val eyeSpread = headRx * 0.36f
    val gazeCx = cx + facingDir.coerceIn(-1f, 1f) * headRx * 0.14f
    drawChibiEyesAndMouth(
        variant = variant,
        state = state,
        idlePhase = idlePhase,
        cx = gazeCx,
        eyeY = eyeY,
        eyeSpread = eyeSpread,
        headRx = headRx,
        headRy = headRy,
        pal = pal,
        beatRad = beatRad,
        finePx = finePx,
        isCallRinging = isCallRinging,
        reducedMotion = reducedMotion,
    )

    // 7. Expressive aura / state props (Music ♪, Charging ⚡ sparkle, Call !, Pet ♥)
    drawStateFloatingOverlays(
        variant = variant,
        state = state,
        cx = cx,
        w = w,
        h = h,
        headRx = headRx,
        torsoTop = torsoTop,
        pal = pal,
        beatRad = beatRad,
        finePx = finePx,
        heartProgress = heartProgress,
        isCallRinging = isCallRinging,
        reducedMotion = reducedMotion,
    )
}

private fun DrawScope.drawPreHeadSilhouette(
    variant: ChibiVariant,
    cx: Float,
    headCenter: Offset,
    headRx: Float,
    headRy: Float,
    pal: ChibiPalette,
    rimStroke: Stroke,
) {
    when (variant) {
        ChibiVariant.KITSUNE_SHRINE -> {
            val lEar = Path().apply {
                moveTo(cx - headRx * 0.78f, headCenter.y - headRy * 0.25f)
                lineTo(cx - headRx * 0.96f, headCenter.y - headRy * 1.48f)
                lineTo(cx - headRx * 0.16f, headCenter.y - headRy * 0.84f)
                close()
            }
            val rEar = Path().apply {
                moveTo(cx + headRx * 0.78f, headCenter.y - headRy * 0.25f)
                lineTo(cx + headRx * 0.96f, headCenter.y - headRy * 1.48f)
                lineTo(cx + headRx * 0.16f, headCenter.y - headRy * 0.84f)
                close()
            }
            drawPath(lEar, Color.White)
            drawPath(rEar, Color.White)
            drawPath(lEar, pal.rimLight, style = rimStroke)
            drawPath(rEar, pal.rimLight, style = rimStroke)
            // Crimson tips on fox ears
            drawCircle(pal.accent, radius = headRx * 0.16f, center = Offset(cx - headRx * 0.86f, headCenter.y - headRy * 1.24f))
            drawCircle(pal.accent, radius = headRx * 0.16f, center = Offset(cx + headRx * 0.86f, headCenter.y - headRy * 1.24f))
        }
        ChibiVariant.NEKO_CAFE -> {
            val lEar = Path().apply {
                moveTo(cx - headRx * 0.74f, headCenter.y - headRy * 0.38f)
                lineTo(cx - headRx * 0.85f, headCenter.y - headRy * 1.32f)
                lineTo(cx - headRx * 0.20f, headCenter.y - headRy * 0.82f)
                close()
            }
            val rEar = Path().apply {
                moveTo(cx + headRx * 0.74f, headCenter.y - headRy * 0.38f)
                lineTo(cx + headRx * 0.85f, headCenter.y - headRy * 1.32f)
                lineTo(cx + headRx * 0.20f, headCenter.y - headRy * 0.82f)
                close()
            }
            drawPath(lEar, pal.headFill)
            drawPath(rEar, pal.headFill)
            drawPath(lEar, pal.rimLight, style = rimStroke)
            drawPath(rEar, pal.rimLight, style = rimStroke)
        }
        ChibiVariant.CYBER_NETRUNNER -> {
            // Bold spiky hair silhouette (no thin strands)
            val spikes = Path().apply {
                moveTo(cx - headRx * 0.86f, headCenter.y - headRy * 0.22f)
                lineTo(cx - headRx * 0.96f, headCenter.y - headRy * 1.22f)
                lineTo(cx - headRx * 0.34f, headCenter.y - headRy * 0.88f)
                lineTo(cx, headCenter.y - headRy * 1.42f)
                lineTo(cx + headRx * 0.34f, headCenter.y - headRy * 0.88f)
                lineTo(cx + headRx * 0.96f, headCenter.y - headRy * 1.22f)
                lineTo(cx + headRx * 0.86f, headCenter.y - headRy * 0.22f)
                close()
            }
            drawPath(spikes, pal.headFill)
            drawPath(spikes, pal.rimLight, style = rimStroke)
        }
        ChibiVariant.SAMURAI_RONIN -> {
            // Topknot bun behind/above brow
            val bunTop = Offset(cx, headCenter.y - headRy * 1.15f)
            drawRoundRect(
                color = pal.headFill,
                topLeft = Offset(bunTop.x - headRx * 0.26f, bunTop.y - headRy * 0.26f),
                size = Size(headRx * 0.52f, headRy * 0.44f),
                cornerRadius = CornerRadius(headRx * 0.22f, headRy * 0.22f),
            )
            drawRoundRect(
                color = pal.rimLight,
                topLeft = Offset(bunTop.x - headRx * 0.26f, bunTop.y - headRy * 0.26f),
                size = Size(headRx * 0.52f, headRy * 0.44f),
                cornerRadius = CornerRadius(headRx * 0.22f, headRy * 0.22f),
                style = rimStroke,
            )
        }
        ChibiVariant.ONI_HORNED -> {
            // Twin ivory horns
            val hornBaseY = headCenter.y - headRy * 0.62f
            val lHorn = Path().apply {
                moveTo(cx - headRx * 0.58f, hornBaseY)
                lineTo(cx - headRx * 0.72f, headCenter.y - headRy * 1.44f)
                lineTo(cx - headRx * 0.22f, hornBaseY - headRy * 0.14f)
                close()
            }
            val rHorn = Path().apply {
                moveTo(cx + headRx * 0.58f, hornBaseY)
                lineTo(cx + headRx * 0.72f, headCenter.y - headRy * 1.44f)
                lineTo(cx + headRx * 0.22f, hornBaseY - headRy * 0.14f)
                close()
            }
            drawPath(lHorn, Color(0xFFFFF8E7))
            drawPath(rHorn, Color(0xFFFFF8E7))
            drawPath(lHorn, pal.rimLight, style = rimStroke)
            drawPath(rHorn, pal.rimLight, style = rimStroke)
        }
        else -> Unit
    }
}

private fun DrawScope.drawHeadgearAndAccessories(
    variant: ChibiVariant,
    cx: Float,
    headCenter: Offset,
    headRx: Float,
    headRy: Float,
    pal: ChibiPalette,
    rimStroke: Stroke,
    finePx: Float,
    beatRad: Float,
    reducedMotion: Boolean,
) {
    when (variant) {
        ChibiVariant.NEKO_CAFE -> {
            // Pastel pink bow near right ear
            val bx = cx + headRx * 0.56f
            val by = headCenter.y - headRy * 0.74f
            drawCircle(pal.accent, radius = headRx * 0.17f, center = Offset(bx - headRx * 0.12f, by))
            drawCircle(pal.accent, radius = headRx * 0.17f, center = Offset(bx + headRx * 0.12f, by))
            drawCircle(Color.White, radius = headRx * 0.07f, center = Offset(bx, by))
        }
        ChibiVariant.MECHA_PILOT -> {
            // Red/gold V-fin crest on helmet forehead
            val vCenter = Offset(cx, headCenter.y - headRy * 0.44f)
            drawLine(pal.accent, vCenter, Offset(cx - headRx * 0.84f, headCenter.y - headRy * 1.24f), strokeWidth = finePx * 1.4f, cap = StrokeCap.Round)
            drawLine(pal.accent, vCenter, Offset(cx + headRx * 0.84f, headCenter.y - headRy * 1.24f), strokeWidth = finePx * 1.4f, cap = StrokeCap.Round)
            drawCircle(Color(0xFFD71921), radius = headRx * 0.14f, center = vCenter)
        }
        ChibiVariant.MAGICAL_STAR_GIRL -> {
            // Gold star hairclip on left bangs
            val sx = cx - headRx * 0.44f
            val sy = headCenter.y - headRy * 0.46f
            val starR = headRx * 0.22f
            drawLine(pal.accent, Offset(sx - starR, sy), Offset(sx + starR, sy), strokeWidth = finePx, cap = StrokeCap.Round)
            drawLine(pal.accent, Offset(sx, sy - starR), Offset(sx, sy + starR), strokeWidth = finePx, cap = StrokeCap.Round)
            drawCircle(pal.accent, radius = starR * 0.45f, center = Offset(sx, sy))
        }
        ChibiVariant.SAMURAI_RONIN -> {
            // Fluttering crimson scarf wrap + tail
            val scarfY = headCenter.y + headRy * 0.85f
            drawLine(pal.accent, Offset(cx - headRx * 0.55f, scarfY), Offset(cx + headRx * 0.55f, scarfY), strokeWidth = finePx * 1.8f, cap = StrokeCap.Round)
            val flutter = if (reducedMotion) 0f else sin(beatRad * 2.5f) * headRy * 0.18f
            drawLine(
                color = pal.accent,
                start = Offset(cx + headRx * 0.45f, scarfY),
                end = Offset(cx + headRx * 1.05f, scarfY + headRy * 0.22f + flutter),
                strokeWidth = finePx * 1.5f,
                cap = StrokeCap.Round,
            )
        }
        ChibiVariant.SHINOBI_SHADOW -> {
            // Metallic forehead band + dark mask wrap across lower half of face
            drawRoundRect(
                color = Color(0xFFB0BEC5),
                topLeft = Offset(cx - headRx * 0.65f, headCenter.y - headRy * 0.64f),
                size = Size(headRx * 1.30f, headRy * 0.30f),
                cornerRadius = CornerRadius(headRx * 0.12f, headRy * 0.12f),
            )
            drawRoundRect(
                color = pal.headFill,
                topLeft = Offset(cx - headRx * 0.78f, headCenter.y + headRy * 0.24f),
                size = Size(headRx * 1.56f, headRy * 0.62f),
                cornerRadius = CornerRadius(headRx * 0.35f, headRy * 0.35f),
            )
            drawCircle(color = pal.accent, radius = headRx * 0.08f, center = Offset(cx, headCenter.y - headRy * 0.49f))
        }
        ChibiVariant.ALCHEMIST_WITCH -> {
            // Pointed witch hat + gold buckle
            val brimY = headCenter.y - headRy * 0.48f
            val hatPath = Path().apply {
                moveTo(cx - headRx * 1.15f, brimY)
                lineTo(cx + headRx * 1.15f, brimY)
                lineTo(cx + headRx * 0.18f, headCenter.y - headRy * 1.62f)
                lineTo(cx - headRx * 0.52f, brimY - headRy * 0.24f)
                close()
            }
            drawPath(hatPath, pal.headFill)
            drawPath(hatPath, pal.rimLight, style = rimStroke)
            drawLine(pal.rimLight, Offset(cx - headRx * 1.15f, brimY), Offset(cx + headRx * 1.15f, brimY), strokeWidth = rimStroke.width, cap = StrokeCap.Round)
            drawRoundRect(
                color = Color(0xFFFFD60A),
                topLeft = Offset(cx - headRx * 0.22f, brimY - headRy * 0.28f),
                size = Size(headRx * 0.44f, headRy * 0.22f),
                cornerRadius = CornerRadius(2f, 2f),
            )
        }
        ChibiVariant.ONI_HORNED -> {
            // Amber/black tiger-stripe headband
            val bandTop = headCenter.y - headRy * 0.56f
            val bandW = headRx * 1.50f
            val bandH = headRy * 0.32f
            drawRoundRect(
                color = pal.accent,
                topLeft = Offset(cx - bandW / 2f, bandTop),
                size = Size(bandW, bandH),
                cornerRadius = CornerRadius(bandH / 2f, bandH / 2f),
            )
            drawLine(ChibiDarkOutline, Offset(cx - bandW * 0.22f, bandTop), Offset(cx - bandW * 0.14f, bandTop + bandH), strokeWidth = finePx * 0.9f, cap = StrokeCap.Round)
            drawLine(ChibiDarkOutline, Offset(cx + bandW * 0.16f, bandTop), Offset(cx + bandW * 0.24f, bandTop + bandH), strokeWidth = finePx * 0.9f, cap = StrokeCap.Round)
        }
        ChibiVariant.SPACE_ASTRONAUT -> {
            // Antenna tip + glass helmet highlight arc
            val antBase = Offset(cx, headCenter.y - headRy)
            val antTip = Offset(cx, headCenter.y - headRy * 1.46f)
            drawLine(pal.rimLight, antBase, antTip, strokeWidth = finePx, cap = StrokeCap.Round)
            val blinkAlpha = if (reducedMotion || sin(beatRad * 3f) >= 0f) 1f else 0.35f
            drawCircle(pal.accent.copy(alpha = blinkAlpha), radius = headRx * 0.14f, center = antTip)
            drawArc(
                color = Color.White.copy(alpha = 0.50f),
                startAngle = 205f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = Offset(cx - headRx * 0.62f, headCenter.y - headRy * 0.52f),
                size = Size(headRx * 1.24f, headRy * 0.96f),
                style = Stroke(width = rimStroke.width, cap = StrokeCap.Round),
            )
        }
        ChibiVariant.LOFI_STUDY -> {
            // Oversized curved top studio headband + mint ear-cups
            drawArc(
                color = pal.accent,
                startAngle = 195f,
                sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(cx - headRx * 1.06f, headCenter.y - headRy * 1.10f),
                size = Size(headRx * 2.12f, headRy * 1.75f),
                style = Stroke(width = finePx * 1.3f, cap = StrokeCap.Round),
            )
            drawRoundRect(
                color = pal.accent,
                topLeft = Offset(cx - headRx * 1.18f, headCenter.y - headRy * 0.12f),
                size = Size(headRx * 0.34f, headRy * 0.64f),
                cornerRadius = CornerRadius(headRx * 0.17f, headRx * 0.17f),
            )
            drawRoundRect(
                color = pal.accent,
                topLeft = Offset(cx + headRx * 0.84f, headCenter.y - headRy * 0.12f),
                size = Size(headRx * 0.34f, headRy * 0.64f),
                cornerRadius = CornerRadius(headRx * 0.17f, headRx * 0.17f),
            )
        }
        else -> Unit
    }
}

private fun DrawScope.drawChibiEyesAndMouth(
    variant: ChibiVariant,
    state: ChibiState,
    idlePhase: IdleCyclePhase,
    cx: Float,
    eyeY: Float,
    eyeSpread: Float,
    headRx: Float,
    headRy: Float,
    pal: ChibiPalette,
    beatRad: Float,
    finePx: Float,
    isCallRinging: Boolean,
    reducedMotion: Boolean,
) {
    // Cyber Netrunner & Mecha Pilot wear signature visor bars
    if (variant == ChibiVariant.CYBER_NETRUNNER) {
        val pulseAlpha = if (state == ChibiState.MUSIC || state == ChibiState.CHARGING) 1f else 0.88f
        drawRoundRect(
            color = pal.accent.copy(alpha = pulseAlpha),
            topLeft = Offset(cx - headRx * 0.64f, eyeY - headRy * 0.15f),
            size = Size(headRx * 1.28f, headRy * 0.30f),
            cornerRadius = CornerRadius(headRy * 0.15f, headRy * 0.15f),
        )
        return
    }
    if (variant == ChibiVariant.MECHA_PILOT) {
        val visorColor = if (state == ChibiState.CHARGING) Color(0xFFD71921) else pal.accent
        drawLine(visorColor, Offset(cx - eyeSpread * 1.25f, eyeY - headRy * 0.04f), Offset(cx - eyeSpread * 0.45f, eyeY + headRy * 0.04f), strokeWidth = finePx * 1.4f, cap = StrokeCap.Round)
        drawLine(visorColor, Offset(cx + eyeSpread * 1.25f, eyeY - headRy * 0.04f), Offset(cx + eyeSpread * 0.45f, eyeY + headRy * 0.04f), strokeWidth = finePx * 1.4f, cap = StrokeCap.Round)
        return
    }

    val eyeColor = if (variant == ChibiVariant.SPACE_ASTRONAUT) Color(0xFF40C4FF) else ChibiDarkOutline
    val eyeR = (headRx * 0.14f).coerceAtLeast(1.5f)
    val isBlinking = !reducedMotion && state == ChibiState.IDLE && (sin(beatRad) > 0.92f)
    val isSleeping = state == ChibiState.IDLE && idlePhase == IdleCyclePhase.SLEEP_LEFT

    when {
        isSleeping || isBlinking -> {
            // Minimalist `- -` closed / blink eyes
            drawLine(eyeColor, Offset(cx - eyeSpread - eyeR, eyeY), Offset(cx - eyeSpread + eyeR, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
            drawLine(eyeColor, Offset(cx + eyeSpread - eyeR, eyeY), Offset(cx + eyeSpread + eyeR, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
        }
        state == ChibiState.MUSIC || (variant == ChibiVariant.NEKO_CAFE && state == ChibiState.PET) -> {
            // Happy closed arcs `^ ^`
            drawArc(eyeColor, 200f, 140f, false, Offset(cx - eyeSpread - eyeR * 1.2f, eyeY - eyeR * 0.6f), Size(eyeR * 2.4f, eyeR * 1.6f), style = Stroke(finePx, cap = StrokeCap.Round))
            drawArc(eyeColor, 200f, 140f, false, Offset(cx + eyeSpread - eyeR * 1.2f, eyeY - eyeR * 0.6f), Size(eyeR * 2.4f, eyeR * 1.6f), style = Stroke(finePx, cap = StrokeCap.Round))
        }
        state == ChibiState.CHARGING -> {
            // Excited `> <` eyes
            drawLine(eyeColor, Offset(cx - eyeSpread - eyeR, eyeY - eyeR * 0.7f), Offset(cx - eyeSpread + eyeR * 0.5f, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
            drawLine(eyeColor, Offset(cx - eyeSpread - eyeR, eyeY + eyeR * 0.7f), Offset(cx - eyeSpread + eyeR * 0.5f, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
            drawLine(eyeColor, Offset(cx + eyeSpread + eyeR, eyeY - eyeR * 0.7f), Offset(cx + eyeSpread - eyeR * 0.5f, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
            drawLine(eyeColor, Offset(cx + eyeSpread + eyeR, eyeY + eyeR * 0.7f), Offset(cx + eyeSpread - eyeR * 0.5f, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
        }
        variant == ChibiVariant.SHINOBI_SHADOW -> {
            // Left alert eye + right `>` wink
            drawCircle(Color.White, radius = eyeR, center = Offset(cx - eyeSpread, eyeY))
            drawLine(Color.White, Offset(cx + eyeSpread + eyeR, eyeY - eyeR * 0.7f), Offset(cx + eyeSpread - eyeR * 0.5f, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
            drawLine(Color.White, Offset(cx + eyeSpread + eyeR, eyeY + eyeR * 0.7f), Offset(cx + eyeSpread - eyeR * 0.5f, eyeY), strokeWidth = finePx, cap = StrokeCap.Round)
        }
        else -> {
            // Expressive `• •` dot eyes (+ crimson Kitsune irises)
            val iris = if (variant == ChibiVariant.KITSUNE_SHRINE) pal.accent else eyeColor
            drawCircle(iris, radius = eyeR, center = Offset(cx - eyeSpread, eyeY))
            drawCircle(iris, radius = eyeR, center = Offset(cx + eyeSpread, eyeY))
            if (variant == ChibiVariant.NEKO_CAFE || variant == ChibiVariant.MAGICAL_STAR_GIRL) {
                val blushColor = pal.accent.copy(alpha = 0.55f)
                drawCircle(blushColor, radius = eyeR * 0.75f, center = Offset(cx - eyeSpread * 1.4f, eyeY + eyeR * 1.5f))
                drawCircle(blushColor, radius = eyeR * 0.75f, center = Offset(cx + eyeSpread * 1.4f, eyeY + eyeR * 1.5f))
            }
        }
    }

    // Subtle smile or playful Oni fang when awake (skip covered Shinobi mask / Astronaut helmet)
    if (!isSleeping && variant != ChibiVariant.SHINOBI_SHADOW && variant != ChibiVariant.SPACE_ASTRONAUT) {
        val mouthY = eyeY + headRy * 0.30f
        drawArc(
            color = eyeColor,
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(cx - headRx * 0.18f, mouthY - headRy * 0.08f),
            size = Size(headRx * 0.36f, headRy * 0.22f),
            style = Stroke(width = finePx * 0.8f, cap = StrokeCap.Round),
        )
        if (variant == ChibiVariant.ONI_HORNED) {
            drawCircle(Color.White, radius = eyeR * 0.45f, center = Offset(cx + headRx * 0.12f, mouthY + headRy * 0.03f))
        }
    }
    if (isCallRinging && variant == ChibiVariant.KITSUNE_SHRINE) {
        drawCircle(pal.accent.copy(alpha = 0.7f), radius = eyeR * 0.55f, center = Offset(cx - eyeSpread * 1.3f, eyeY + eyeR * 1.4f))
    }
}

private fun DrawScope.drawStateFloatingOverlays(
    variant: ChibiVariant,
    state: ChibiState,
    cx: Float,
    w: Float,
    h: Float,
    headRx: Float,
    torsoTop: Float,
    pal: ChibiPalette,
    beatRad: Float,
    finePx: Float,
    heartProgress: Float,
    isCallRinging: Boolean,
    reducedMotion: Boolean,
) {
    // Character-intrinsic subtle floating prop (Netrunner data pixel / Witch potion bubble / Star sparkle / Mecha thruster puff)
    if (!reducedMotion && (state == ChibiState.IDLE || state == ChibiState.MUSIC)) {
        val floatShift = sin(beatRad * 2f) * h * 0.05f
        when (variant) {
            ChibiVariant.CYBER_NETRUNNER -> {
                drawRect(pal.accent, Offset(cx + headRx * 1.05f, h * 0.24f + floatShift), Size(w * 0.09f, w * 0.09f))
            }
            ChibiVariant.ALCHEMIST_WITCH -> {
                drawCircle(pal.accent.copy(alpha = 0.85f), radius = w * 0.065f, center = Offset(cx + headRx * 1.08f, h * 0.26f - floatShift))
            }
            ChibiVariant.MAGICAL_STAR_GIRL -> {
                val sx = cx + headRx * 1.02f
                val sy = h * 0.20f + floatShift
                val r = w * 0.065f
                drawLine(pal.accent, Offset(sx - r, sy), Offset(sx + r, sy), strokeWidth = finePx * 0.8f, cap = StrokeCap.Round)
                drawLine(pal.accent, Offset(sx, sy - r), Offset(sx, sy + r), strokeWidth = finePx * 0.8f, cap = StrokeCap.Round)
            }
            ChibiVariant.MECHA_PILOT -> {
                val puffR = w * (0.06f + 0.02f * abs(sin(beatRad * 3f)))
                drawCircle(pal.accent, radius = puffR, center = Offset(cx - headRx * 1.05f, torsoTop + h * 0.06f))
            }
            else -> Unit
        }
    }

    if (state == ChibiState.MUSIC && !reducedMotion) {
        val noteLift = ((beatRad / (2f * PI.toFloat())) % 1f) * h * 0.16f
        val noteX = cx + headRx * 0.88f
        val noteY = (h * 0.24f - noteLift).coerceAtLeast(finePx)
        drawCircle(pal.accent, radius = w * 0.042f, center = Offset(noteX, noteY))
        drawLine(pal.accent, Offset(noteX + w * 0.03f, noteY), Offset(noteX + w * 0.03f, noteY - h * 0.12f), strokeWidth = finePx * 0.85f, cap = StrokeCap.Round)
        drawLine(pal.accent, Offset(noteX + w * 0.03f, noteY - h * 0.12f), Offset(noteX + w * 0.11f, noteY - h * 0.08f), strokeWidth = finePx * 0.85f, cap = StrokeCap.Round)
    }

    if (state == ChibiState.CHARGING && !reducedMotion) {
        val sparkShift = sin(beatRad * 3f) * w * 0.045f
        drawCircle(pal.accent, radius = w * 0.04f, center = Offset(cx + headRx + w * 0.08f, torsoTop + sparkShift))
        drawCircle(Color.White, radius = w * 0.03f, center = Offset(cx - headRx - w * 0.06f, h * 0.35f - sparkShift))
    }

    if (state == ChibiState.CALL) {
        val alertColor = Color(0xFFD71921)
        val ax = cx + headRx * 1.02f
        val pulseY = if (isCallRinging && !reducedMotion) sin(beatRad * 4f) * h * 0.03f else 0f
        drawLine(alertColor, Offset(ax, h * 0.12f + pulseY), Offset(ax, h * 0.25f + pulseY), strokeWidth = finePx, cap = StrokeCap.Round)
        drawCircle(alertColor, radius = finePx * 0.55f, center = Offset(ax, h * 0.31f + pulseY))
    }

    if (heartProgress > 0.01f && heartProgress < 0.99f) {
        val hx = cx
        val hy = (h * (0.14f - heartProgress * 0.12f)).coerceAtLeast(1f)
        val alpha = (1f - heartProgress).coerceIn(0f, 1f)
        val p = w * 0.038f
        val heartColor = Color(0xFFD71921).copy(alpha = alpha)
        drawRect(heartColor, Offset(hx - 2 * p, hy), Size(p, p))
        drawRect(heartColor, Offset(hx + p, hy), Size(p, p))
        drawRect(heartColor, Offset(hx - 3 * p, hy + p), Size(2 * p, p))
        drawRect(heartColor, Offset(hx, hy + p), Size(2 * p, p))
        drawRect(heartColor, Offset(hx - 2 * p, hy + 2 * p), Size(3 * p, p))
        drawRect(heartColor, Offset(hx - p, hy + 3 * p), Size(p, p))
    }
}
