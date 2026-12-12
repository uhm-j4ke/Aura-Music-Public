package dev.aura.music

import dev.aura.music.playback.*
import org.junit.Assert.*
import org.junit.Test

class PlaybackRecoveryBudgetTest {
    @Test
    fun lateRejectionRefreshesThenExcludesActualFailedFormatAndStops() {
        val budget = PlaybackRecoveryBudget()
        assertFalse(budget.next("entry", 403)!!.excludeRejectedFormat)
        assertTrue(budget.next("entry", 403)!!.excludeRejectedFormat)
        assertNull(budget.next("entry", 403))
        assertFalse(budget.next("another-entry", 403)!!.excludeRejectedFormat)
        budget.reset()
        assertFalse(budget.next("entry", 403)!!.excludeRejectedFormat)
        assertNull(budget.next("entry", 429))
    }

    @Test
    fun failedFormatsExpireAndClearWithAccountState() {
        var now = 0L
        val formats = RejectedStreamFormats { now }
        formats.reject("one", 251)
        formats.reject("one", 140)
        assertEquals(setOf(251, 140), formats.get("one"))
        assertTrue(formats.get("two").isEmpty())
        now = 300001
        assertTrue(formats.get("one").isEmpty())
        formats.reject("one", 251)
        formats.clear()
        assertTrue(formats.get("one").isEmpty())
    }

    @Test
    fun aTrackIdentifierIsNeverMisreadAsAnAudioFormat() {
        assertNull(playbackFormatFromKey("12345"))
        assertEquals(251, playbackFormatFromKey("video:itag:251"))
        assertEquals(251, playbackFormatFromKey("video:itag:251:visionos"))
    }
}
