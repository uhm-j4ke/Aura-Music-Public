package dev.aura.music

import dev.aura.music.playback.*
import org.junit.Assert.*
import org.junit.Test

class QueuePlaybackOrderTest {
    @Test
    fun shuffledReorderPreservesCurrentAndMovesAcrossRepeatBoundary() {
        val ids = listOf("a", "b", "c", "d", "e")
        assertEquals(listOf("e", "b", "c", "a", "d"), reorderPlaybackIds(ids, "c", true, "a", -2))
        assertEquals(listOf("a", "b", "c", "e", "d"), reorderPlaybackIds(ids, "c", false, "e", -1))
    }

    @Test
    fun currentAndPreviouslyPlayedEntriesAreProtected() {
        val ids = listOf("a", "b", "c", "d")
        assertEquals(ids, reorderPlaybackIds(ids, "c", false, "c", 2))
        assertEquals(ids, reorderPlaybackIds(ids, "c", false, "a", 1))
    }

    @Test
    fun longShuffleMovesNeverLoseOrDuplicateEntries() {
        val ids = (0..199).map { "entry-$it" }
        val moved = reorderPlaybackIds(ids, "entry-100", true, "entry-80", Int.MIN_VALUE)
        assertTrue(sameQueueMembers(ids, moved))
        assertEquals("entry-100", moved[100])
        assertEquals("entry-80", moved[101])
        val movedLast = reorderPlaybackIds(ids, "entry-100", true, "entry-101", Int.MAX_VALUE)
        assertEquals("entry-101", movedLast[99])
        assertTrue(sameQueueMembers(ids, movedLast))
    }

    @Test
    fun freshShuffleUsesEverySongEvenWhenRepeatIsOffAndCurrentWasInTheMiddle() {
        val ids = (0..119).map { "entry-$it" }
        val cycle = shuffleCycleIds(ids, "entry-80", kotlin.random.Random(42))
        assertEquals("entry-80", cycle.first())
        assertTrue(sameQueueMembers(ids, cycle))
        assertEquals(119, cycle.drop(1).size)
        assertEquals(120, cycle.distinct().size)
        assertNotEquals(ids.filter { it != "entry-80" }, cycle.drop(1))
    }

    @Test
    fun pendingNextStaysTogetherAcrossFreshShuffleCycles() {
        val pending = listOf("swiped-newest", "swiped-first")
        val queue = listOf("a", "swiped-first", "b", "c", "swiped-newest", "d")
        repeat(12) { seed ->
            val shuffled = shuffleCycleIds(queue, "c", kotlin.random.Random(seed))
            val ordered = priorityNext(shuffled, "c", pending)
            assertEquals(listOf("c") + pending, ordered.take(3))
            assertEquals(shuffled.filterNot(pending::contains), ordered.filterNot(pending::contains))
            assertTrue(sameQueueMembers(queue, ordered))
        }
    }

    @Test
    fun priorityIsInsertedAfterSelectedSongAndCurrentIsNeverDuplicated() {
        val context = listOf("before", "selected", "after")
        assertEquals(listOf("before", "selected", "manual-two", "manual-one", "after"),
            priorityNext(context, "selected", listOf("manual-two", "manual-one")))
        assertEquals(listOf("before", "selected", "manual-one", "after"),
            priorityNext(context, "selected", listOf("selected", "manual-one")))
    }

    @Test fun aPriorityCopyKeepsTheOriginalQueueEntryInItsExistingOrder() {
        val queue = listOf("current", "other", "song-original", "last", "song-copy")
        val order = priorityNext(queue, "current", listOf("song-copy"))
        assertEquals(listOf("current", "song-copy", "other", "song-original", "last"), order)
        assertTrue(sameQueueMembers(queue, order))
    }
}
