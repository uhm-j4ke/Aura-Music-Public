package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.lyrics.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LyricsLatencyTest {
    @get:Rule val files = TemporaryFolder()
    private val track =
        Track("latency", "Original fixture", "Fixture artist", "Fixture album", 10000)
    private val record =
        LyricsRecord(
            1,
            track.title,
            track.artist,
            track.album,
            10.0,
            false,
            "[00:01.00]Primary timed line",
            null,
        )

    @Test
    fun slowPrimaryDoesNotHideAvailableLyricsAndCanUpgradeThem() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val repo =
            LyricsRepository(
                files.root,
                object : LyricsLookup {
                    override suspend fun find(track: Track): LyricsRecord {
                        gate.await()
                        return record
                    }
                },
                { "[00:01.00]Fallback timed line" },
            )
        val updates = Channel<LyricsDocument>(2)
        val job = launch { repo.observe(track).collect { updates.send(it) } }
        val first = withTimeout(3000) { updates.receive() }
        assertEquals("YouTube Music", first.source)
        assertFalse(gate.isCompleted)
        gate.complete(Unit)
        assertEquals("LRCLIB", withTimeout(1000) { updates.receive() }.source)
        job.join()
    }

    @Test
    fun cacheReadsNeverWaitBehindAnUnrelatedSlowRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val repo =
            LyricsRepository(
                files.root,
                object : LyricsLookup {
                    override suspend fun find(track: Track): LyricsRecord? {
                        if (track.id == "slow") {
                            started.complete(Unit)
                            gate.await()
                            return null
                        }
                        return record
                    }
                },
                { null },
            )
        repo.load(track)
        val slow = launch { repo.load(track.copy(id = "slow", source = "file:///slow")) }
        started.await()
        assertEquals("LRCLIB", withTimeout(1000) { repo.load(track) }.source)
        slow.cancelAndJoin()
    }

    @Test
    fun cancellingAnOldSongCancelsItsPendingProviders() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val repo =
            LyricsRepository(
                files.root,
                object : LyricsLookup {
                    override suspend fun find(track: Track): LyricsRecord? {
                        started.complete(Unit)
                        try {
                            awaitCancellation()
                        } finally {
                            stopped.complete(Unit)
                        }
                    }
                },
                { null },
            )
        val job = launch { repo.observe(track).collect() }
        started.await()
        job.cancelAndJoin()
        withTimeout(1000) { stopped.await() }
    }

    @Test
    fun songTimingCorrectionDoesNotShiftAnotherSong() {
        val prefs =
            mapOf(
                "lyricOffset" to "500",
                songLyricOffsetKey("first") to "1000",
                songLyricOffsetKey("second") to "-250",
            )
        assertEquals(1500L, effectiveLyricOffset(prefs, "first"))
        assertEquals(250L, effectiveLyricOffset(prefs, "second"))
        assertEquals(500L, effectiveLyricOffset(prefs, "third"))
    }
}
