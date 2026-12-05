package com.nothing.island.ai.ui.components

import androidx.compose.ui.graphics.Color

/**
 * Companion catalog for Dot Island: preserves the signature Matrix Dot Cat pixel sprite
 * ([MATRIX_DOT_CAT]) and pairs it with 11 curated Chibi-Minimalist Anime companions.
 */
object MascotSprites {
    /** How a companion moves while patrolling in the pill. */
    enum class Motion { WALK, BOUNCE, FLOAT, WADDLE }

    data class Sprite(
        val name: String,
        val displayName: String = name,
        val archetype: String = "Dot-Matrix Cat",
        val variant: ChibiVariant = ChibiVariant.MATRIX_DOT_CAT,
        val accentColor: Color = Color(variant.accentColorHex),
        val rows: List<String>,
        val palette: Map<Char, Color>,
        val motion: Motion = Motion.WALK,
        /** Subtle idle blink / tail-wag frames for Matrix Dot Cat; null = vector canvas driven. */
        val idleFrames: List<List<String>>? = null,
        /** Alternate leg frames for a walk cycle; null = vector canvas driven. */
        val walkFrames: List<List<String>>? = null,
        /** Rhythmic playback frames when music is active. */
        val musicFrames: List<List<String>>? = null,
        /** Energized red/white pulse frames while charging. */
        val chargingFrames: List<List<String>>? = null,
        /** Perked ears / widened eyes when a call or alert arrives. */
        val alertFrames: List<List<String>>? = null,
        /** Happy tap / pet frames with pixel heart accent. */
        val happyFrames: List<List<String>>? = null,
    )

    /** Builds two leg-swap frames by shifting the bottom two rows left/right. */
    private fun legFrames(base: List<String>): List<List<String>> {
        val last = base.last()
        val secondLast = base[base.size - 2]
        val frameA = base.dropLast(2) + listOf("0$secondLast", "00$last")
        val frameB = base.dropLast(2) + listOf("${secondLast}0", "${last}00")
        return listOf(frameA, frameB)
    }

    private val RED = Color(0xFFD71921)
    private val WHITE = Color(0xFFFFFFFF)
    private val LIGHT_GRAY = Color(0xFFB8B8C0)

    private val dotCatBase = listOf(
        "1000001000",
        "1100011000",
        "1111111000",
        "1211121000",
        "1111111000",
        "0111110000",
        "0111111001",
        "1111111001",
        "1111111110",
        "1100011000",
    )

    private val dotCatTailWag = listOf(
        "1000001000",
        "1100011000",
        "1111111000",
        "1211121000",
        "1111111000",
        "0111110000",
        "0111111010",
        "1111111010",
        "1111111100",
        "1100011000",
    )

    private val dotCatBlink = listOf(
        "1000001000",
        "1100011000",
        "1111111000",
        "1311131000",
        "1111111000",
        "0111110000",
        "0111111001",
        "1111111001",
        "1111111110",
        "1100011000",
    )

    private val chibiBadgeGrid = listOf(
        "00111100",
        "01111110",
        "11211211",
        "11111111",
        "01111110",
        "00122100",
        "00111100",
        "00100100",
    )

    /** Signature Matrix Dot Cat companion (default). Preserved verbatim from original DotCat sprites. */
    val MATRIX_DOT_CAT = Sprite(
        name = ChibiVariant.MATRIX_DOT_CAT.name,
        displayName = ChibiVariant.MATRIX_DOT_CAT.displayName,
        archetype = ChibiVariant.MATRIX_DOT_CAT.archetype,
        variant = ChibiVariant.MATRIX_DOT_CAT,
        accentColor = RED,
        rows = dotCatBase,
        palette = mapOf(
            '1' to WHITE,
            '2' to RED,
            '3' to LIGHT_GRAY,
        ),
        motion = Motion.WALK,
        idleFrames = listOf(dotCatBase, dotCatBase, dotCatTailWag, dotCatBlink),
        walkFrames = listOf(
            listOf(
                "1000001000",
                "1100011000",
                "1111111000",
                "1211121000",
                "1111111000",
                "0111110000",
                "0111111001",
                "1111111001",
                "1111111110",
                "1000011000",
            ),
            listOf(
                "1000001000",
                "1100011000",
                "1111111000",
                "1211121000",
                "1111111000",
                "0111110000",
                "0111111010",
                "1111111010",
                "1111111100",
                "1100001000",
            ),
        ),
        musicFrames = listOf(
            dotCatBase,
            listOf(
                "0000000000",
                "1000001000",
                "1100011000",
                "1111111000",
                "1211121000",
                "1111111000",
                "0111111010",
                "1111111010",
                "1111111100",
                "1100011000",
            ),
        ),
        chargingFrames = listOf(
            listOf(
                "1000001000",
                "1100011000",
                "1111111000",
                "1211121000",
                "1111111000",
                "0112110000",
                "0111111002",
                "1111111002",
                "1111111120",
                "1100011000",
            ),
            listOf(
                "1000001000",
                "1100011000",
                "1111111000",
                "1211121000",
                "1111111000",
                "0111110000",
                "0112211001",
                "1112211001",
                "1111111110",
                "1100011000",
            ),
        ),
        alertFrames = listOf(
            listOf(
                "1000001000",
                "1000001000",
                "1111111000",
                "1211121000",
                "1211121000",
                "1111111000",
                "0111111010",
                "1111111010",
                "1111111100",
                "1100011000",
            ),
            listOf(
                "1000001000",
                "1100011000",
                "1111111000",
                "1211121000",
                "1211121000",
                "1111111000",
                "0111111001",
                "1111111001",
                "1111111110",
                "1100011000",
            ),
        ),
        happyFrames = listOf(
            listOf(
                "1020201000",
                "1102011000",
                "1111111000",
                "1211121000",
                "1111111000",
                "0111110000",
                "0111111010",
                "1111111010",
                "1111111100",
                "1100011000",
            ),
        ),
    )

    /** Backward-compatible aliases mapping legacy DotCat / CAT constants to [MATRIX_DOT_CAT]. */
    val DOTCAT: Sprite = MATRIX_DOT_CAT
    val CAT: Sprite = MATRIX_DOT_CAT

    private fun chibiAnimeSprite(
        variant: ChibiVariant,
        motion: Motion,
    ): Sprite {
        val accent = Color(variant.accentColorHex)
        return Sprite(
            name = variant.name,
            displayName = variant.displayName,
            archetype = variant.archetype,
            variant = variant,
            accentColor = accent,
            rows = chibiBadgeGrid,
            palette = mapOf('1' to WHITE, '2' to accent),
            motion = motion,
            walkFrames = if (motion == Motion.WALK) legFrames(chibiBadgeGrid) else null,
        )
    }

    val KITSUNE_SHRINE = chibiAnimeSprite(ChibiVariant.KITSUNE_SHRINE, Motion.FLOAT)
    val NEKO_CAFE = chibiAnimeSprite(ChibiVariant.NEKO_CAFE, Motion.BOUNCE)
    val CYBER_NETRUNNER = chibiAnimeSprite(ChibiVariant.CYBER_NETRUNNER, Motion.WALK)
    val MECHA_PILOT = chibiAnimeSprite(ChibiVariant.MECHA_PILOT, Motion.FLOAT)
    val MAGICAL_STAR_GIRL = chibiAnimeSprite(ChibiVariant.MAGICAL_STAR_GIRL, Motion.FLOAT)
    val SAMURAI_RONIN = chibiAnimeSprite(ChibiVariant.SAMURAI_RONIN, Motion.WALK)
    val SHINOBI_SHADOW = chibiAnimeSprite(ChibiVariant.SHINOBI_SHADOW, Motion.BOUNCE)
    val ALCHEMIST_WITCH = chibiAnimeSprite(ChibiVariant.ALCHEMIST_WITCH, Motion.FLOAT)
    val ONI_HORNED = chibiAnimeSprite(ChibiVariant.ONI_HORNED, Motion.BOUNCE)
    val SPACE_ASTRONAUT = chibiAnimeSprite(ChibiVariant.SPACE_ASTRONAUT, Motion.FLOAT)
    val LOFI_STUDY = chibiAnimeSprite(ChibiVariant.LOFI_STUDY, Motion.WADDLE)

    /** Matrix Dot Cat first, followed by all 11 curated Chibi-Minimalist Anime companions. */
    val ALL: List<Sprite> = listOf(
        MATRIX_DOT_CAT,
        KITSUNE_SHRINE,
        NEKO_CAFE,
        CYBER_NETRUNNER,
        MECHA_PILOT,
        MAGICAL_STAR_GIRL,
        SAMURAI_RONIN,
        SHINOBI_SHADOW,
        ALCHEMIST_WITCH,
        ONI_HORNED,
        SPACE_ASTRONAUT,
        LOFI_STUDY,
    )
}
