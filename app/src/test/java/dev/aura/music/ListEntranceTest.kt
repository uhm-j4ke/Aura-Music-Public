package dev.aura.music

import dev.aura.music.ui.AuraMotion
import dev.aura.music.ui.LIST_ENTRANCE_SLOTS
import dev.aura.music.ui.MotionStyle
import dev.aura.music.ui.listEntranceTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListEntranceTest {
    @Test fun earlyCardsPopInOrderAcrossEveryAppearanceAndMotionStyle() {
        for (appearance in AuraMotion.entries) for (style in MotionStyle.entries) {
            val timing = listEntranceTiming(style, appearance)
            val elapsed = timing.stagger * 2.5f
            assertEquals(0f, timing.progress(0f, 0), 0f)
            assertTrue(timing.progress(elapsed, 0) > timing.progress(elapsed, 1))
            assertTrue(timing.progress(elapsed, 1) > timing.progress(elapsed, 2))
            assertEquals(0f, timing.progress(elapsed, 3), 0f)
            for (slot in 0 until LIST_ENTRANCE_SLOTS) {
                assertEquals(1f, timing.progress(timing.totalDuration.toFloat(), slot), 0f)
            }
            assertTrue(timing.totalDuration < 550)
        }
    }

    @Test fun matchAppearanceKeepsPulseTimingAndDistinguishesTheOtherLooks() {
        val pulse = listEntranceTiming(MotionStyle.MatchAppearance, AuraMotion.Pulse)
        val classic = listEntranceTiming(MotionStyle.MatchAppearance, AuraMotion.Classic)
        val spotify = listEntranceTiming(MotionStyle.MatchAppearance, AuraMotion.Spotify)
        assertEquals(205, pulse.duration)
        assertEquals(27, pulse.stagger)
        assertTrue(pulse.initialScale < classic.initialScale)
        assertTrue(spotify.duration < classic.duration)
    }

    @Test fun laterCardsAreAlwaysSettled() {
        val timing = listEntranceTiming(MotionStyle.Springy, AuraMotion.Pulse)
        assertEquals(1f, timing.progress(0f, LIST_ENTRANCE_SLOTS), 0f)
        assertEquals(1f, timing.progress(0f, 5_000), 0f)
    }
}
