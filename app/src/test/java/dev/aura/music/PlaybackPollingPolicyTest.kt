package dev.aura.music

import androidx.media3.common.C
import dev.aura.music.playback.withinInfiniteLookAhead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackPollingPolicyTest {
    @Test fun infinitePollingStopsWhenThreeEntriesRemain() {
        var steps = 0
        assertFalse(withinInfiniteLookAhead(5) { steps++; it + 1 })
        assertEquals(3, steps)
    }

    @Test fun infinitePollingKeepsTheSameTwoEntryBoundaryInShuffleOrder() {
        val next = mapOf(4 to 0, 0 to 3, 3 to 1, 1 to 2)
        fun following(index: Int) = next[index] ?: C.INDEX_UNSET
        assertFalse(withinInfiniteLookAhead(0, ::following))
        assertTrue(withinInfiniteLookAhead(3, ::following))
        assertTrue(withinInfiniteLookAhead(2, ::following))
    }
}
