package com.nothing.island.ai.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Independent companion app appearance presets.
 * Preserves NOTHING_DARK as the default pure AMOLED experience.
 */
enum class AppThemeMode(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val background: Color,
    val secondaryBackground: Color,
    val cardSurface: Color,
    val elevatedSurface: Color,
    val accent: Color,
    val accentHex: Long,
    val accentDark: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val divider: Color,
    val borderSubtle: Color,
    val borderProminent: Color,
    val navContainer: Color,
    val navBorder: Color,
    val navSelectedPill: Color,
    val isLight: Boolean = false,
) {
    NOTHING_DARK(
        id = "nothing_dark",
        displayName = "Nothing AMOLED",
        subtitle = "Pure #000000 canvas & Nothing Red",
        background = Color(0xFF000000),
        secondaryBackground = Color(0xFF0A0A0A),
        cardSurface = Color(0xFF111111),
        elevatedSurface = Color(0xFF181818),
        accent = Color(0xFFD71920),
        accentHex = 0xFFD71920L,
        accentDark = Color(0xFF8A0F14),
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFA0A0A0),
        textMuted = Color(0xFF666666),
        divider = Color(0xFF292929),
        borderSubtle = Color(0x1AFFFFFF),
        borderProminent = Color(0x33FFFFFF),
        navContainer = Color(0xE018181C),
        navBorder = Color(0x38FFFFFF),
        navSelectedPill = Color(0xFF2B2B30),
        isLight = false,
    ),
    NOTHING_LIGHT(
        id = "nothing_light",
        displayName = "Nothing Light",
        subtitle = "Clean #F5F5F5 canvas & dark dot-matrix",
        background = Color(0xFFF5F5F5),
        secondaryBackground = Color(0xFFEBEBED),
        cardSurface = Color(0xFFFFFFFF),
        elevatedSurface = Color(0xFFE8E8EC),
        accent = Color(0xFFD71920),
        accentHex = 0xFFD71920L,
        accentDark = Color(0xFF9F1218),
        textPrimary = Color(0xFF111113),
        textSecondary = Color(0xFF4A4A52),
        textMuted = Color(0xFF686872),
        divider = Color(0xFFD4D4DC),
        borderSubtle = Color(0x1F000000),
        borderProminent = Color(0x3D000000),
        navContainer = Color(0xEBFFFFFF),
        navBorder = Color(0x26000000),
        navSelectedPill = Color(0xFFE6E6EA),
        isLight = true,
    ),
    GLASS_SLATE(
        id = "glass_slate",
        displayName = "Glass Slate",
        subtitle = "Cool #0D1117 slate with frosted rims",
        background = Color(0xFF0D1117),
        secondaryBackground = Color(0xFF121821),
        cardSurface = Color(0xCC161E29),
        elevatedSurface = Color(0xFF1E2836),
        accent = Color(0xFF60A5FA),
        accentHex = 0xFF60A5FAL,
        accentDark = Color(0xFF2563EB),
        textPrimary = Color(0xFFF0F6FC),
        textSecondary = Color(0xFFA5B4C8),
        textMuted = Color(0xFF6E7F96),
        divider = Color(0xFF283447),
        borderSubtle = Color(0x29FFFFFF),
        borderProminent = Color(0x4793C5FD),
        navContainer = Color(0xE0161E29),
        navBorder = Color(0x3893C5FD),
        navSelectedPill = Color(0xFF243142),
        isLight = false,
    ),
    MIDNIGHT_CYBER(
        id = "midnight_cyber",
        displayName = "Midnight Cyber",
        subtitle = "Obsidian #06090F with muted cyan",
        background = Color(0xFF06090F),
        secondaryBackground = Color(0xFF0A1019),
        cardSurface = Color(0xFF0F1622),
        elevatedSurface = Color(0xFF162030),
        accent = Color(0xFF38BDF8),
        accentHex = 0xFF38BDF8L,
        accentDark = Color(0xFF0284C7),
        textPrimary = Color(0xFFF0F9FF),
        textSecondary = Color(0xFF94A3B8),
        textMuted = Color(0xFF64748B),
        divider = Color(0xFF1E293B),
        borderSubtle = Color(0x2B38BDF8),
        borderProminent = Color(0x5238BDF8),
        navContainer = Color(0xE60D1522),
        navBorder = Color(0x4538BDF8),
        navSelectedPill = Color(0xFF19283D),
        isLight = false,
    ),
    WARM_TITANIUM(
        id = "warm_titanium",
        displayName = "Warm Titanium",
        subtitle = "Espresso #121110 with warm champagne",
        background = Color(0xFF121110),
        secondaryBackground = Color(0xFF171513),
        cardSurface = Color(0xFF1C1A17),
        elevatedSurface = Color(0xFF25221E),
        accent = Color(0xFFD4C5A9),
        accentHex = 0xFFD4C5A9L,
        accentDark = Color(0xFF8C7E65),
        textPrimary = Color(0xFFFAF8F5),
        textSecondary = Color(0xFFB8B0A2),
        textMuted = Color(0xFF7D7568),
        divider = Color(0xFF302C26),
        borderSubtle = Color(0x28D4C5A9),
        borderProminent = Color(0x4DD4C5A9),
        navContainer = Color(0xE61E1C18),
        navBorder = Color(0x3CD4C5A9),
        navSelectedPill = Color(0xFF302B24),
        isLight = false,
    );

    /** Contrasting foreground color for solid accent pills/buttons. */
    val onAccent: Color
        get() = if (accent.luminance() > 0.45f) Color(0xFF111113) else Color.White

    companion object {
        fun fromId(raw: String?): AppThemeMode {
            val normalized = raw?.trim().orEmpty()
            if (normalized.isEmpty()) return NOTHING_DARK
            return entries.firstOrNull {
                it.name.equals(normalized, ignoreCase = true) ||
                    it.id.equals(normalized, ignoreCase = true) ||
                    it.displayName.equals(normalized, ignoreCase = true)
            } ?: NOTHING_DARK
        }
    }
}

/**
 * Independent floating Island pill & expanded card overlay styles.
 * Preserves PITCH_BLACK as the default AMOLED cutout-blending pill.
 */
enum class PillThemeMode(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val backgroundColorHex: Long,
    val backgroundColor: Color,
    val surfaceColor: Color,
    val borderColor: Color,
    val topBorderColor: Color,
    val bottomBorderColor: Color,
    val borderWidthDp: Float,
    val textPrimary: Color,
    val textSecondary: Color,
    val hasDynamicAccentBorder: Boolean = false,
    val hasDotMatrixTexture: Boolean = false,
    val hasGlyphIndicator: Boolean = false,
    val isFrostedGlass: Boolean = false,
    val isLightSurface: Boolean = false,
    val hasFrostRim: Boolean = false,
    val legacyIds: List<String> = emptyList(),
) {
    PITCH_BLACK(
        id = "pitch_black",
        displayName = "Pitch Black",
        subtitle = "Obsidian #000000, zero border, melts into cutout",
        backgroundColorHex = 0xFF000000L,
        backgroundColor = Color(0xFF000000),
        surfaceColor = Color(0xFF141414),
        borderColor = Color.Transparent,
        topBorderColor = Color.Transparent,
        bottomBorderColor = Color.Transparent,
        borderWidthDp = 0f,
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFF9E9E9E),
    ),
    NOTHING_GLYPH(
        id = "nothing_glyph",
        displayName = "Nothing Glyph",
        subtitle = "Obsidian with specular rim & Nothing Red dot",
        backgroundColorHex = 0xFF000000L,
        backgroundColor = Color(0xFF000000),
        surfaceColor = Color(0xFF121214),
        borderColor = Color(0x8CE5E5E5),
        topBorderColor = Color(0x8CE5E5E5),
        bottomBorderColor = Color(0x28E5E5E5),
        borderWidthDp = 1f,
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFB3B3B8),
        hasGlyphIndicator = true,
        legacyIds = listOf("border_accent", "Border Accent"),
    ),
    FROSTED_GLASS(
        id = "frosted_glass",
        displayName = "Frosted Glass",
        subtitle = "Smoked 78% glass with dual specular rim",
        backgroundColorHex = 0xC7141416L,
        backgroundColor = Color(0xC7141416),
        surfaceColor = Color(0xB3222226),
        borderColor = Color(0x38FFFFFF),
        topBorderColor = Color(0x38FFFFFF),
        bottomBorderColor = Color(0x0FFFFFFF),
        borderWidthDp = 1f,
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xCCFFFFFF),
        isFrostedGlass = true,
    ),
    DOT_MATRIX(
        id = "dot_matrix",
        displayName = "Dot Matrix",
        subtitle = "Pure black with subtle dot grid & #2A2A2E rim",
        backgroundColorHex = 0xFF000000L,
        backgroundColor = Color(0xFF000000),
        surfaceColor = Color(0xFF101012),
        borderColor = Color(0xFF2A2A2E),
        topBorderColor = Color(0xFF2A2A2E),
        bottomBorderColor = Color(0xFF2A2A2E),
        borderWidthDp = 1f,
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFB4B4BA),
        hasDotMatrixTexture = true,
        legacyIds = listOf("neon_matrix", "Neon Matrix"),
    ),
    MATTE_CERAMIC(
        id = "matte_ceramic",
        displayName = "Matte Ceramic",
        subtitle = "Alabaster #F2F2F4 light pill with dark ink",
        backgroundColorHex = 0xFFF2F2F4L,
        backgroundColor = Color(0xFFF2F2F4),
        surfaceColor = Color(0xFFE4E4E8),
        borderColor = Color(0x1A000000),
        topBorderColor = Color(0x1A000000),
        bottomBorderColor = Color(0x1A000000),
        borderWidthDp = 1f,
        textPrimary = Color(0xFF111113),
        textSecondary = Color(0xFF5A5A62),
        isLightSurface = true,
        legacyIds = listOf("matte_graphite", "Matte Graphite"),
    ),
    WINTER_FROST(
        id = "winter_frost",
        displayName = "Winter Frost",
        subtitle = "Glacial obsidian #070B12 with crisp frost rim",
        backgroundColorHex = 0xFF070B12L,
        backgroundColor = Color(0xFF070B12),
        surfaceColor = Color(0xFF111824),
        borderColor = Color(0x99BAE6FD),
        topBorderColor = Color(0xCCDFEEFF),
        bottomBorderColor = Color(0x387DD3FC),
        borderWidthDp = 1f,
        textPrimary = Color(0xFFFFFFFF),
        textSecondary = Color(0xFFB8D4EC),
        hasFrostRim = true,
    );

    companion object {
        fun fromId(raw: String?): PillThemeMode {
            val normalized = raw?.trim().orEmpty()
            if (normalized.isEmpty()) return PITCH_BLACK
            return entries.firstOrNull { mode ->
                mode.name.equals(normalized, ignoreCase = true) ||
                    mode.id.equals(normalized, ignoreCase = true) ||
                    mode.displayName.equals(normalized, ignoreCase = true) ||
                    mode.legacyIds.any { it.equals(normalized, ignoreCase = true) }
            } ?: PITCH_BLACK
        }
    }
}

/**
 * Resolved visual palette applied across compact pill and expanded overlay cards.
 */
data class ResolvedPillStyle(
    val mode: PillThemeMode,
    val backgroundColor: Color,
    val surfaceColor: Color,
    val borderColor: Color,
    val topBorderColor: Color,
    val bottomBorderColor: Color,
    val borderWidthDp: Float,
    val textPrimary: Color,
    val textSecondary: Color,
    val accentColor: Color,
    val hasDynamicAccentBorder: Boolean,
    val hasDotMatrixTexture: Boolean,
    val hasGlyphIndicator: Boolean,
    val isFrostedGlass: Boolean,
    val isLightSurface: Boolean,
    val hasFrostRim: Boolean = false,
    val glyphDotColor: Color = Color(0xFFD71921),
)

object PillThemeResolver {
    val DEFAULT = ResolvedPillStyle(
        mode = PillThemeMode.PITCH_BLACK,
        backgroundColor = PillThemeMode.PITCH_BLACK.backgroundColor,
        surfaceColor = PillThemeMode.PITCH_BLACK.surfaceColor,
        borderColor = PillThemeMode.PITCH_BLACK.borderColor,
        topBorderColor = PillThemeMode.PITCH_BLACK.topBorderColor,
        bottomBorderColor = PillThemeMode.PITCH_BLACK.bottomBorderColor,
        borderWidthDp = PillThemeMode.PITCH_BLACK.borderWidthDp,
        textPrimary = PillThemeMode.PITCH_BLACK.textPrimary,
        textSecondary = PillThemeMode.PITCH_BLACK.textSecondary,
        accentColor = Color(0xFFD71921),
        hasDynamicAccentBorder = false,
        hasDotMatrixTexture = false,
        hasGlyphIndicator = false,
        isFrostedGlass = false,
        isLightSurface = false,
    )

    fun resolve(
        pillTheme: PillThemeMode,
        appTheme: AppThemeMode,
        syncPillAccentWithAppTheme: Boolean,
        customAccentHex: Long,
        dynamicEventAccent: Color? = null,
        fallbackSignatureTheme: IslandSignatureTheme = IslandSignatureTheme.NOTHING_CLASSIC,
    ): ResolvedPillStyle {
        val baseAccent = if (syncPillAccentWithAppTheme) appTheme.accent else Color(customAccentHex)
        val effectiveAccent = dynamicEventAccent ?: baseAccent

        val useSignatureOverride = pillTheme == PillThemeMode.PITCH_BLACK &&
            fallbackSignatureTheme != IslandSignatureTheme.NOTHING_CLASSIC

        if (useSignatureOverride) {
            return ResolvedPillStyle(
                mode = pillTheme,
                backgroundColor = fallbackSignatureTheme.pillBackgroundColor,
                surfaceColor = fallbackSignatureTheme.surfaceColor,
                borderColor = fallbackSignatureTheme.borderColor,
                topBorderColor = fallbackSignatureTheme.borderColor,
                bottomBorderColor = fallbackSignatureTheme.borderColor,
                borderWidthDp = 1f,
                textPrimary = fallbackSignatureTheme.textColorPrimary,
                textSecondary = fallbackSignatureTheme.textColorSecondary,
                accentColor = baseAccent,
                hasDynamicAccentBorder = false,
                hasDotMatrixTexture = false,
                hasGlyphIndicator = false,
                isFrostedGlass = fallbackSignatureTheme.isGlassmorphic,
                isLightSurface = fallbackSignatureTheme.isInverted,
            )
        }

        val resolvedBorder = when {
            pillTheme.hasDynamicAccentBorder -> effectiveAccent.copy(alpha = 0.88f)
            else -> pillTheme.borderColor
        }

        return ResolvedPillStyle(
            mode = pillTheme,
            backgroundColor = pillTheme.backgroundColor,
            surfaceColor = pillTheme.surfaceColor,
            borderColor = resolvedBorder,
            topBorderColor = pillTheme.topBorderColor,
            bottomBorderColor = pillTheme.bottomBorderColor,
            borderWidthDp = pillTheme.borderWidthDp,
            textPrimary = pillTheme.textPrimary,
            textSecondary = pillTheme.textSecondary,
            accentColor = effectiveAccent,
            hasDynamicAccentBorder = pillTheme.hasDynamicAccentBorder,
            hasDotMatrixTexture = pillTheme.hasDotMatrixTexture,
            hasGlyphIndicator = pillTheme.hasGlyphIndicator,
            isFrostedGlass = pillTheme.isFrostedGlass,
            isLightSurface = pillTheme.isLightSurface,
            hasFrostRim = pillTheme.hasFrostRim,
        )
    }

    @Composable
    fun applySurface(
        modifier: Modifier,
        style: ResolvedPillStyle,
        shape: Shape,
        overrideBorderColor: Color? = null,
        showActiveGlyphDot: Boolean = false,
        dotMatrixRippleState: DotMatrixRippleState? = LocalDotMatrixRippleState.current,
    ): Modifier = modifier.pillThemeSurface(
        style = style,
        shape = shape,
        overrideBorderColor = overrideBorderColor,
        showActiveGlyphDot = showActiveGlyphDot,
        dotMatrixRippleState = dotMatrixRippleState,
    )
}

@Stable
class DotMatrixRippleState {
    var isActive by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
}

/**
 * Shared Pill Theme container surface: clips cleanly to punch-hole / waterdrop [shape],
 * draws smoked-glass depth or subtle monochrome dot-matrix grid strictly inside bounds,
 * renders dual-rim specular borders (or zero border for Obsidian PITCH_BLACK), and places
 * a subtle Nothing Red (#D71921) active indicator dot when NOTHING_GLYPH is active.
 */
fun Modifier.pillThemeSurface(
    style: ResolvedPillStyle,
    shape: Shape,
    overrideBorderColor: Color? = null,
    showActiveGlyphDot: Boolean = false,
    dotMatrixRippleState: DotMatrixRippleState? = null,
): Modifier = this
    .clip(shape)
    .background(style.backgroundColor)
    .drawWithContent {
        if (style.isFrostedGlass) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.08f),
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.22f),
                    ),
                ),
            )
        }
        if (style.hasFrostRim) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFBAE6FD).copy(alpha = 0.14f),
                        Color.Transparent,
                        Color(0xFF38BDF8).copy(alpha = 0.06f),
                    ),
                ),
            )
        }
        if (style.hasDotMatrixTexture) {
            val stepPx = 6.dp.toPx()
            val dotRadiusPx = 0.85.dp.toPx()
            val dotColor = Color.White.copy(alpha = 0.10f)
            var y = stepPx * 0.5f
            while (y < size.height) {
                var x = stepPx * 0.5f
                while (x < size.width) {
                    drawCircle(
                        color = dotColor,
                        radius = dotRadiusPx,
                        center = Offset(x, y),
                    )
                    x += stepPx
                }
                y += stepPx
            }
        }
        drawContent()
        if (dotMatrixRippleState != null && dotMatrixRippleState.isActive && size.height > 56.dp.toPx()) {
            val p = dotMatrixRippleState.progress.coerceIn(0f, 1f)
            val envelope = kotlin.math.sin(p * kotlin.math.PI).toFloat().coerceIn(0f, 1f)
            if (envelope > 0.01f) {
                val originX = size.width * 0.5f
                val originY = 18.dp.toPx().coerceAtMost(size.height * 0.25f)
                val maxRadius = kotlin.math.hypot((size.width * 0.55f).toDouble(), size.height.toDouble())
                    .toFloat()
                    .coerceAtLeast(1f)
                val waveFront = p * maxRadius * 1.18f
                val bandHalfWidth = (maxRadius * 0.30f).coerceAtLeast(1f)
                val stepPx = 9.dp.toPx()
                val baseDotRadius = 1.55.dp.toPx()
                val pulseBoostRadius = 0.65.dp.toPx()
                val maxAlpha = 0.45f
                var y = stepPx * 0.5f
                while (y < size.height) {
                    val dy = (y - originY).toDouble()
                    var x = stepPx * 0.5f
                    while (x < size.width) {
                        val dx = (x - originX).toDouble()
                        val dist = kotlin.math.hypot(dx, dy).toFloat()
                        val delta = kotlin.math.abs(dist - waveFront)
                        if (delta < bandHalfWidth) {
                            val linearWeight = 1f - (delta / bandHalfWidth)
                            val weight = linearWeight * linearWeight
                            val alpha = maxAlpha * weight * envelope
                            if (alpha > 0.015f) {
                                val dotColor = if (style.isLightSurface) {
                                    Color(0xFF111113)
                                } else {
                                    androidx.compose.ui.graphics.lerp(
                                        Color.White,
                                        Color(0xFF00E5FF),
                                        weight * 0.55f,
                                    )
                                }
                                drawCircle(
                                    color = dotColor.copy(alpha = alpha),
                                    radius = baseDotRadius + pulseBoostRadius * weight,
                                    center = Offset(x, y),
                                )
                            }
                        }
                        x += stepPx
                    }
                    y += stepPx
                }
            }
        }
        if (style.hasGlyphIndicator && showActiveGlyphDot) {
            val dotRadius = 2.25.dp.toPx()
            val isCompact = size.height < 64.dp.toPx()
            val insetX = if (isCompact) {
                (size.width - 12.dp.toPx()).coerceAtLeast(dotRadius * 2f)
            } else {
                (size.width - 18.dp.toPx()).coerceAtLeast(dotRadius * 2f)
            }
            val insetY = if (isCompact) {
                6.dp.toPx().coerceAtMost(size.height * 0.5f)
            } else {
                13.dp.toPx().coerceAtMost(size.height * 0.5f)
            }
            drawCircle(
                color = style.glyphDotColor,
                radius = dotRadius,
                center = Offset(insetX, insetY),
            )
        }
    }
    .then(
        when {
            overrideBorderColor != null -> Modifier.border(1.dp, overrideBorderColor, shape)
            style.borderWidthDp > 0f -> Modifier.border(
                width = style.borderWidthDp.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(style.topBorderColor, style.bottomBorderColor),
                ),
                shape = shape,
            )
            else -> Modifier
        },
    )

val LocalAppTheme = staticCompositionLocalOf { AppThemeMode.NOTHING_DARK }
val LocalResolvedPillStyle = staticCompositionLocalOf { PillThemeResolver.DEFAULT }
val LocalDotMatrixRippleState = staticCompositionLocalOf<DotMatrixRippleState?> { null }
