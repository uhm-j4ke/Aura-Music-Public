package dev.aura.music

import dev.aura.music.ui.recapBloom
import dev.aura.music.ui.recapBackdropBlend
import dev.aura.music.ui.recapEntryProgress
import dev.aura.music.ui.recapFlickStrength
import dev.aura.music.ui.recapLandingPulse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecapSwipeMotionTest {
    @Test fun everyLayerSettlesAndLaterElementsWaitForMoreOfTheSwipe() {
        for (part in 0..6) {
            assertEquals(0f, recapEntryProgress(1f, part), .0001f)
            assertEquals(1f, recapEntryProgress(0f, part), .0001f)
            assertEquals(recapEntryProgress(.38f, part), recapEntryProgress(-.38f, part), .0001f)
            assertTrue(recapEntryProgress(.20f, part) > recapEntryProgress(.60f, part))
        }
        assertTrue(recapEntryProgress(.38f, 0) > .75f)
        assertTrue(recapEntryProgress(.38f, 5) < .10f)
    }

    @Test fun bloomAndPaletteBlendHaveNoJumpAtSettledCards() {
        assertEquals(0f, recapBloom(0f), .0001f)
        assertEquals(1f, recapBloom(.5f), .0001f)
        assertEquals(0f, recapBloom(1f), .0001f)
        for (step in listOf(0f, .08f, .35f, .5f, 1f)) {
            assertEquals(1f, recapBackdropBlend(step) + recapBackdropBlend(1f - step), .0001f)
            assertEquals(recapBloom(step), recapBloom(1f - step), .0001f)
        }
        assertEquals(0f, recapBackdropBlend(0f), .0001f)
        assertEquals(.5f, recapBackdropBlend(.5f), .0001f)
        assertEquals(1f, recapBackdropBlend(1f), .0001f)
    }

    @Test fun slowReleaseHasNoExtraBounceAndFlickStrengthFollowsSpeed() {
        assertEquals(0f, recapFlickStrength(500f, 1000), .0001f)
        val moderate = recapFlickStrength(1500f, 1000)
        assertTrue(moderate > 0f)
        assertEquals(moderate, recapFlickStrength(-1500f, 1000), .0001f)
        assertEquals(1f, recapFlickStrength(3000f, 1000), .0001f)
        assertTrue(recapLandingPulse(.18f, 0) > .3f)
        assertEquals(0f, recapLandingPulse(.18f, 4), .0001f)
        assertEquals(0f, recapLandingPulse(1f, 4), .0001f)
    }
}
