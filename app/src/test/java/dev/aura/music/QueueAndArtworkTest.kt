package dev.aura.music

import androidx.compose.ui.graphics.*
import dev.aura.music.artwork.artworkAtSize
import dev.aura.music.data.Track
import dev.aura.music.playback.*
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class QueueAndArtworkTest {
    private val queue =
        (0..119).map { QueueEntry("entry-$it", Track("track-${it%3}", "Song $it", "Artist")) }

    @Test
    fun longQueueContainsEveryEntryBeyondTheScreen() {
        val future = upcomingInOrder(queue, "entry-3", false)
        assertEquals(116, future.size)
        assertEquals("entry-119", future.last().id)
    }

    @Test
    fun repeatAllWrapsWithoutDuplicatingThePlayingEntry() {
        val future = upcomingInOrder(queue, "entry-80", true)
        assertEquals(119, future.size)
        assertFalse(future.any { it.id == "entry-80" })
        assertEquals(119, future.map { it.id }.toSet().size)
    }

    @Test
    fun reorderIntegrityDistinguishesMovingFromDeletion() {
        val ids = queue.map { it.id }
        assertTrue(sameQueueMembers(ids, ids.reversed()))
        assertFalse(sameQueueMembers(ids, ids.dropLast(1)))
        assertFalse(sameQueueMembers(ids, listOf(ids.first())))
    }

    @Test
    fun publicThumbnailProfilesCanRequestActualCoverResolution() {
        assertEquals(
            "https://lh3.googleusercontent.com/photo=w1280-h1280-l90-rj",
            artworkAtSize("https://lh3.googleusercontent.com/photo=w60-h60-l90-rj", 1190),
        )
        assertEquals(
            "https://yt3.ggpht.com/photo=s640-c-k",
            artworkAtSize("https://yt3.ggpht.com/photo=s60-c-k", 500),
        )
    }

    @Test
    fun signedAndUnrelatedArtworkIsNeverRewritten() {
        for (url in
            listOf(
                "https://lh3.googleusercontent.com/photo=w60?sig=secret",
                "https://example.com/photo=w60",
                "content://photos/image",
            )) assertEquals(url, artworkAtSize(url, 1280))
    }

    @Test
    fun animatedColourFamiliesMaintainBlackOrWhiteTextContrast() {
        for (fg in listOf(Color.Black, Color.White)) for (r in listOf(0f, .5f, 1f)) for (g in
            listOf(0f, .5f, 1f)) for (b in listOf(0f, .5f, 1f)) {
            val bg = contrastSafeArtworkTone(Color(r, g, b), fg)
            val contrast =
                (maxOf(bg.luminance(), fg.luminance()) + .05f) /
                    (minOf(bg.luminance(), fg.luminance()) + .05f)
            assertTrue("contrast=$contrast", contrast >= 4.5f)
        }
    }

    @Test fun photoScrimKeepsMainTextReadableAcrossMixedBlackAndWhiteArtwork() {
        for (ink in listOf(Color.Black, Color.White)) for (r in listOf(0f, .5f, 1f))
            for (g in listOf(0f, .5f, 1f)) for (b in listOf(0f, .5f, 1f)) {
                val bg = coverReadabilityScrim(ink).compositeOver(Color(r,g,b))
                val ratio = (maxOf(bg.luminance(),ink.luminance())+.05f) /
                    (minOf(bg.luminance(),ink.luminance())+.05f)
                assertTrue("Photo contrast $ratio", ratio >= 4.5f)
            }
    }

    @Test
    fun homeColoursVaryByVisitButRemainDeterministicPerVisit() {
        assertEquals(homeGradientLook(true, 1), homeGradientLook(true, 1))
        assertNotEquals(homeGradientLook(true, 1).accents, homeGradientLook(true, 2).accents)
        assertEquals(Color.Black, homeGradientLook(true, 1).foreground)
        assertEquals(Color.White, homeGradientLook(false, 1).foreground)
    }

    @Test
    fun audioFormatsCannotMixBytesInTheStreamingCache() {
        val opus = ResolvedPlaybackSource("https://r1.googlevideo.com/audio", audioFormatId = 251)
        val aac = opus.copy(audioFormatId = 140)
        assertNotEquals(playbackCacheKey("recording", opus), playbackCacheKey("recording", aac))
        assertEquals(
            "recording",
            playbackCacheKey(
                "recording",
                ResolvedPlaybackSource("https://permitted.example/audio"),
            ),
        )
    }

    @Test
    fun everyCyclicReorderPreservesTheCurrentSongAndDisplayedOrder() {
        val ids = (0..5).map { "entry-$it" }
        for (current in ids) for (id in ids.filter { it != current }) for (delta in -5..5) {
            val active = ids.indexOf(current)
            val future = ids.drop(active + 1) + ids.take(active)
            val index = future.indexOf(id)
            val to = (index + delta).coerceIn(0, future.lastIndex)
            val expected = future.toMutableList().apply { add(to, removeAt(index)) }
            val target = queueMoveTarget(ids, current, true, id, delta)
            val after =
                ids.toMutableList().apply { if (target != null) add(target, removeAt(indexOf(id))) }
            assertTrue(sameQueueMembers(ids, after))
            val now = after.indexOf(current)
            assertEquals(expected, after.drop(now + 1) + after.take(now))
        }
    }
}
