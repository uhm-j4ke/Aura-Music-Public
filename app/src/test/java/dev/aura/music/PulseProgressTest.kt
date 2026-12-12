package dev.aura.music

import dev.aura.music.ui.pulseActivitySpan
import dev.aura.music.ui.pulseProgressFraction
import org.junit.Assert.*
import org.junit.Test

class PulseProgressTest {
    @Test fun unknownProgressStaysIndeterminateAndRealValuesAreBounded() {
        assertNull(pulseProgressFraction(null))
        assertNull(pulseProgressFraction(Float.NaN))
        assertNull(pulseProgressFraction(Float.POSITIVE_INFINITY))
        assertEquals(0f, requireNotNull(pulseProgressFraction(-.1f)), 0f)
        assertEquals(.42f, requireNotNull(pulseProgressFraction(.42f)), 0f)
        assertEquals(1f, requireNotNull(pulseProgressFraction(1.1f)), 0f)
    }

    @Test fun activityWaveTravelsAndStretchesWithoutLeavingItsTrack() {
        val spans = (0..200).map { pulseActivitySpan(it / 200f) }
        assertTrue(spans.all { it.start >= 0f && it.end <= 1f && it.end > it.start })
        assertTrue(spans.maxOf { it.start } - spans.minOf { it.start } > .5f)
        val lengths = spans.map { it.end - it.start }
        assertTrue(lengths.max() - lengths.min() > .1f)
        assertEquals(spans.first().start, spans.last().start, .0001f)
        assertEquals(spans.first().end, spans.last().end, .0001f)
    }
}
