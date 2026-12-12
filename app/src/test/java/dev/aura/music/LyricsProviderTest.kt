package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.importing.LyricsParser
import dev.aura.music.lyrics.*
import dev.aura.music.ui.activeLyricIndex
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LyricsProviderTest {
    @get:Rule val files = TemporaryFolder()
    private val track =
        Track("song-id", "Midnight (Official Video)", "Test Artist", "Album", 200000)
    private val record =
        LyricsRecord(
            1,
            "Midnight",
            "Test Artist",
            "Album",
            201.0,
            false,
            "[00:10.00]Original fixture line\n[00:15.00]Another fixture line",
            null,
        )

    private fun lookup(block: suspend (Track) -> LyricsRecord?) =
        object : LyricsLookup {
            override suspend fun find(track: Track) = block(track)
        }

    @Test
    fun lyricsRequestsIdentifyOnlyTheAppVersionAndPlatform() {
        assertEquals("Aura/${BuildConfig.VERSION_NAME} (Android)", LrcLibClient.userAgent)
    }

    @Test
    fun correctTitleArtistAndDurationMatch() {
        assertTrue(LyricsMatching.matches(track, record))
    }

    @Test
    fun rejectsDifferentRecordingVersion() {
        assertFalse(LyricsMatching.matches(track, record.copy(title = "Midnight (Live)")))
    }

    @Test
    fun rejectsWrongArtistAndDuration() {
        assertFalse(LyricsMatching.matches(track, record.copy(artist = "Another Artist")))
        assertFalse(LyricsMatching.matches(track, record.copy(duration = 220.0)))
    }

    @Test
    fun unknownDurationNeedsMatchingAlbum() {
        assertTrue(LyricsMatching.matches(track.copy(duration = 0), record))
        assertFalse(LyricsMatching.matches(track.copy(duration = 0, album = ""), record))
    }

    @Test
    fun matchingAlbumWinsOverOtherRecordings() {
        assertEquals(
            1L,
            LyricsMatching.select(track, listOf(record.copy(id = 2, album = "Other"), record))?.id,
        )
    }

    @Test
    fun syncedResultIsCachedAcrossRepositoryInstances() = runBlocking {
        val repo =
            LyricsRepository(
                files.root,
                lookup { record },
                { throw AssertionError("Synced result should avoid fallback") },
            )
        assertTrue(repo.load(track).synced)
        val offline =
            LyricsRepository(files.root, lookup { throw IOException("Offline") }, { null })
        assertEquals("LRCLIB", offline.load(track).source)
        assertEquals(2, offline.load(track).lines.size)
    }

    @Test
    fun metadataChangeDoesNotReuseAnotherTracksLyrics() = runBlocking {
        LyricsRepository(files.root, lookup { record }, { null }).load(track)
        val repo = LyricsRepository(files.root, lookup { null }, { null })
        assertTrue(repo.load(track.copy(title = "Other Song")).lines.isEmpty())
    }

    @Test
    fun providerFailureCanFallBackToYoutubePlainLyrics() = runBlocking {
        val repo =
            LyricsRepository(
                files.root,
                lookup { throw IOException("Offline") },
                { "Original plain fixture" },
            )
        val result = repo.load(track)
        assertEquals("YouTube Music", result.source)
        assertFalse(result.synced)
    }

    @Test
    fun instrumentalsDoNotFetchOrInventLyrics() = runBlocking {
        val result =
            LyricsRepository(
                    files.root,
                    lookup { record.copy(instrumental = true, synced = null) },
                    { throw AssertionError() },
                )
                .load(track)
        assertTrue(result.instrumental)
        assertTrue(result.lines.isEmpty())
    }

    @Test
    fun cancellationIsPreserved() = runBlocking {
        try {
            LyricsRepository(
                    files.root,
                    lookup { throw CancellationException("changed track") },
                    { throw AssertionError() },
                )
                .load(track)
            fail()
        } catch (expected: CancellationException) {
            assertEquals("changed track", expected.message)
        }
    }

    @Test
    fun noLineIsActiveBeforeFirstTimestamp() {
        val lines = LyricsParser.parse("[00:10.00]First\n[00:20.00]Second")
        assertEquals(-1, activeLyricIndex(lines, 9999))
        assertEquals(0, activeLyricIndex(lines, 10000))
        assertEquals(1, activeLyricIndex(lines, 20000))
    }

    @Test
    fun enhancedLrcUsesOnlySuppliedWordTimes() {
        val lines = LyricsParser.parse("[00:10.00]<00:10.00>Original <00:10.50>fixture")
        assertEquals(listOf(10000L, 10500L), lines.single().words.map { it.time })
        assertEquals("Original fixture", lines.single().text)
        assertTrue(LyricsParser.parse("[00:10.00]Line timing only").single().words.isEmpty())
    }

    @Test
    fun rateLimitAcceptsSecondsAndHttpDates() {
        assertEquals(120000L, lyricsRetryDelayMillis("120", 0))
        assertEquals(60000L, lyricsRetryDelayMillis("Thu, 01 Jan 1970 00:01:00 GMT", 0))
    }

    @Test
    fun invalidOrExtremeRetryHeadersDoNotCauseImmediateRetries() {
        assertEquals(60000L, lyricsRetryDelayMillis("invalid", 0))
        assertEquals(Long.MAX_VALUE, lyricsRetryDelayMillis(Long.MAX_VALUE.toString(), 0))
        assertEquals(1000L, lyricsRetryDelayMillis("-1", 0))
    }

    @Test
    fun equivalentCollaborationCreditsMatchWithoutLosingFeaturedArtistIdentity() {
        val duet =
            track.copy(
                title = "Midnight (feat. Second Artist)",
                artist = "Test Artist, Second Artist",
            )
        assertTrue(
            LyricsMatching.matches(duet, record.copy(artist = "Test Artist & Second Artist"))
        )
        assertTrue(LyricsMatching.matches(duet, record.copy(artist = "Test Artist; Second Artist")))
        assertTrue(
            LyricsMatching.matches(
                duet,
                record.copy(artist = "Test Artist", album = "Album (feat. Second Artist)"),
            )
        )
        assertFalse(LyricsMatching.matches(duet, record.copy(artist = "Test Artist & Wrong Guest")))
        assertFalse(LyricsMatching.matches(duet, record))
        assertFalse(
            LyricsMatching.matches(
                duet,
                record.copy(artist = "Test Artist & Second Artist", duration = 240.0),
            )
        )
    }

    @Test
    fun groupNamesDoNotMatchASoloArtistWithAPartialName() {
        assertTrue(
            LyricsMatching.matches(
                track.copy(artist = "Singer & The Band"),
                record.copy(artist = "Singer & The Band"),
            )
        )
        assertFalse(
            LyricsMatching.matches(
                track.copy(artist = "Singer & The Band"),
                record.copy(artist = "Singer"),
            )
        )
    }
}
