package com.nothing.island.ai.ui

import com.nothing.island.ai.ui.components.MascotReactionState
import com.nothing.island.ai.ui.components.MascotSprites
import com.nothing.island.ai.ui.components.mascotByName
import com.nothing.island.ai.ui.components.resolveMascotReactionState
import com.nothing.island.ai.ui.components.selectMascotFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Dot Island's upgraded mascot registry, legacy alias mapping,
 * reactive state precedence, and multi-frame sprite selection.
 */
class MascotReactionUnitTest {

    @Test
    fun testFlagshipSpritesAndLegacyAliasResolution() {
        assertEquals(12, MascotSprites.ALL.size)
        assertEquals(MascotSprites.MATRIX_DOT_CAT, MascotSprites.ALL[0])
        assertEquals(MascotSprites.MATRIX_DOT_CAT, MascotSprites.DOTCAT)

        assertEquals(MascotSprites.MATRIX_DOT_CAT, mascotByName("CAT"))
        assertEquals(MascotSprites.MATRIX_DOT_CAT, mascotByName("DOTCAT"))
        assertEquals(MascotSprites.MATRIX_DOT_CAT, mascotByName("DotCat"))
        assertEquals(MascotSprites.MATRIX_DOT_CAT, mascotByName("MATRIX_DOT_CAT"))

        // All 11 new Chibi-Minimalist Anime companions
        assertEquals(MascotSprites.KITSUNE_SHRINE, mascotByName("KITSUNE_SHRINE"))
        assertEquals(MascotSprites.NEKO_CAFE, mascotByName("NEKO_CAFE"))
        assertEquals(MascotSprites.CYBER_NETRUNNER, mascotByName("CYBER_NETRUNNER"))
        assertEquals(MascotSprites.MECHA_PILOT, mascotByName("MECHA_PILOT"))
        assertEquals(MascotSprites.MAGICAL_STAR_GIRL, mascotByName("MAGICAL_STAR_GIRL"))
        assertEquals(MascotSprites.SAMURAI_RONIN, mascotByName("SAMURAI_RONIN"))
        assertEquals(MascotSprites.SHINOBI_SHADOW, mascotByName("SHINOBI_SHADOW"))
        assertEquals(MascotSprites.ALCHEMIST_WITCH, mascotByName("ALCHEMIST_WITCH"))
        assertEquals(MascotSprites.ONI_HORNED, mascotByName("ONI_HORNED"))
        assertEquals(MascotSprites.SPACE_ASTRONAUT, mascotByName("SPACE_ASTRONAUT"))
        assertEquals(MascotSprites.LOFI_STUDY, mascotByName("LOFI_STUDY"))

        // Removed / unknown mascots safely fall back to Matrix Dot Cat
        listOf("GLYPH_ORB", "TAPE_BUDDY", "GHOST", "ROBOT", "FOX", "OWL", "SLIME", "ALIEN", "BEE", "UNKNOWN_SPRITE").forEach { legacy ->
            assertEquals(MascotSprites.MATRIX_DOT_CAT, mascotByName(legacy))
        }
    }

    @Test
    fun testReactionStatePrecedenceOrder() {
        assertEquals(
            MascotReactionState.PET_HOP,
            resolveMascotReactionState(
                isCallOrAlertActive = true,
                isMusicPlaying = true,
                isCharging = true,
                isPetActive = true
            )
        )
        assertEquals(
            MascotReactionState.ALERT_CALL,
            resolveMascotReactionState(
                isCallOrAlertActive = true,
                isMusicPlaying = true,
                isCharging = true
            )
        )
        assertEquals(
            MascotReactionState.CHARGING,
            resolveMascotReactionState(
                isCallOrAlertActive = false,
                isMusicPlaying = true,
                isCharging = true
            )
        )
        assertEquals(
            MascotReactionState.MUSIC_PLAYING,
            resolveMascotReactionState(
                isCallOrAlertActive = false,
                isMusicPlaying = true,
                isCharging = false
            )
        )
        assertEquals(
            MascotReactionState.IDLE,
            resolveMascotReactionState(
                isCallOrAlertActive = false,
                isMusicPlaying = false,
                isCharging = false
            )
        )
    }

    @Test
    fun testDotCatProvidesDistinctFramesPerReactionState() {
        val idle = selectMascotFrame(MascotSprites.DOTCAT, MascotReactionState.IDLE, 0)
        val music = selectMascotFrame(MascotSprites.DOTCAT, MascotReactionState.MUSIC_PLAYING, 1)
        val charging = selectMascotFrame(MascotSprites.DOTCAT, MascotReactionState.CHARGING, 0)
        val alert = selectMascotFrame(MascotSprites.DOTCAT, MascotReactionState.ALERT_CALL, 0)
        val happy = selectMascotFrame(MascotSprites.DOTCAT, MascotReactionState.PET_HOP, 0)

        assertEquals(10, idle.size)
        assertNotEquals(idle, music)
        assertNotEquals(idle, charging)
        assertNotEquals(idle, alert)
        assertNotEquals(idle, happy)
    }
}
