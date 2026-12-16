package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.ui.queueSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BrowseUsabilityTest {
    private fun row(id: String, duration: Long) =
        QueueEntry(id, Track("song", "Amber Skies", "Nova Lane", duration = duration))

    @Test fun queueCountsEachScheduledCopyAndSumsBeforeRounding() {
        assertEquals("2 songs · 1 hr 1 min", queueSummary(listOf(row("first", 1_830_000), row("copy", 1_830_000))))
    }

    @Test fun unknownOrInvalidDurationNeverProducesAPartialTotal() {
        for (duration in listOf(0L, -1L, Long.MAX_VALUE)) {
            assertEquals("2 songs", queueSummary(listOf(row("first", 180_000), row("unknown", duration))))
        }
    }

    @Test fun emptyAndSingleSongQueuesUseAppropriateLabels() {
        assertNull(queueSummary(emptyList()))
        assertEquals("1 song · <1 min", queueSummary(listOf(row("clip", 35_000))))
    }
}
