package dev.aura.music

import dev.aura.music.playback.ExperimentalStreamEngine
import dev.aura.music.playback.ExperimentalFormatChanged
import dev.aura.music.playback.RejectedAudioStream
import dev.aura.music.playback.ResolvedPlaybackSource
import dev.aura.music.playback.StreamCandidate
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ExperimentalStreamEngineTest {
    private class NoEncoding : IOException()
    private class ProviderDenied : IOException()

    private fun candidate(format: Int) =
        StreamCandidate(ResolvedPlaybackSource("https://example.com/$format"), format, Long.MAX_VALUE)

    @Test
    fun aLater403TriesAnotherEncodingBeforeRefreshingTheSession() = runBlocking {
        val attempts = mutableListOf<Set<Int>>()
        val offsets = mutableListOf<Long?>()
        val engine = ExperimentalStreamEngine(verify = { stream, failedRead ->
            offsets += failedRead
            if (stream.formatId == 251) throw RejectedAudioStream(403, 1_190_000L)
        }, isUnavailableFormat = { it is NoEncoding })

        val selected = engine.resolve(null, 1_190_000L, emptySet(), source = { _, excluded ->
            attempts += excluded
            candidate(if (251 in excluded) 140 else 251)
        }, refresh = { fail("Another encoding was available in the active session") }, onRejected = { _, _, _ -> })

        assertEquals(140, selected.formatId)
        assertEquals(listOf(emptySet(), setOf(251)), attempts)
        assertEquals(listOf(1_190_000L, 1_190_000L), offsets)
    }

    @Test
    fun anOpeningRejectionRefreshesOnceBeforeTryingAnotherEncoding() = runBlocking {
        var refreshed = 0
        val attempts = mutableListOf<Set<Int>>()
        val engine = ExperimentalStreamEngine(verify = { stream, _ ->
            if (stream.formatId == 251) throw RejectedAudioStream(403, 0)
        }, isUnavailableFormat = { false })

        val selected = engine.resolve(null, null, emptySet(), source = { _, excluded ->
            attempts += excluded
            candidate(if (251 in excluded) 140 else 251)
        }, refresh = { refreshed++ }, onRejected = { _, _, _ -> })

        assertEquals(140, selected.formatId)
        assertEquals(1, refreshed)
        assertEquals(listOf(emptySet(), emptySet(), setOf(251)), attempts)
    }

    @Test
    fun aSingleEncodingCanBeRetriedWithAFreshSession() = runBlocking {
        var refreshed = 0
        val attempts = mutableListOf<Set<Int>>()
        val engine = ExperimentalStreamEngine(verify = { _, _ ->
            if (refreshed == 0) throw RejectedAudioStream(403, 1_190_000L)
        }, isUnavailableFormat = { it is NoEncoding })

        val selected = engine.resolve(null, null, setOf(140), source = { _, excluded ->
            attempts += excluded
            if (251 in excluded) throw NoEncoding()
            candidate(251)
        }, refresh = { refreshed++ }, onRejected = { _, _, _ -> })

        assertEquals(251, selected.formatId)
        assertEquals(1, refreshed)
        assertEquals(listOf(setOf(140), setOf(140, 251), setOf(140)), attempts)
    }

    @Test
    fun aSeekOrReopenKeepsItsEncodingUntilThePlayerIsReset() = runBlocking {
        var refreshed = false
        val engine = ExperimentalStreamEngine(verify = { _, _ ->
            if (!refreshed) throw RejectedAudioStream(403, 1_190_000L)
        }, isUnavailableFormat = { false })
        val requests = mutableListOf<Int?>()
        engine.keepQueueEntries(setOf("first", "repeat"))
        engine.bind("first", "song", "account", 251)
        engine.bind("repeat", "song", "account", 140)
        val pin = engine.boundFormat("first", "song", "account")
        val selected = engine.resolve(pin, null, emptySet(), source = { format, _ ->
            requests += format
            candidate(format ?: 140)
        }, refresh = { refreshed = true }, onRejected = { _, _, _ -> })

        assertEquals(251, selected.formatId)
        assertEquals(listOf(251, 251), requests)
        assertEquals(140, engine.boundFormat("repeat", "song", "account"))
        assertNull(engine.boundFormat("first", "song", "different account"))
        assertNull(engine.boundFormat("first", "other song", "account"))
        engine.keepQueueEntries(setOf("repeat"))
        engine.bind("first", "song", "account", 251)
        assertNull(engine.boundFormat("first", "song", "account"))
        engine.release("song")
        assertNull(engine.boundFormat("repeat", "song", "account"))
    }

    @Test
    fun aDifferentEncodingNeverReachesAnExistingDecoder() = runBlocking {
        val engine = ExperimentalStreamEngine(verify = { _, _ -> fail("Encoding must be checked before probing") },
            isUnavailableFormat = { false })
        try {
            engine.resolve(251, null, emptySet(), source = { _, _ -> candidate(140) },
                refresh = { fail("Unexpected refresh") }, onRejected = { _, _, _ -> })
            fail("Must reject the wrong format")
        } catch (error: ExperimentalFormatChanged) {
            assertEquals(251, error.formatId)
        }
    }

    @Test
    fun providerDenialRateLimitingAndCancellationAreTerminal() = runBlocking {
        val limited = RejectedAudioStream(429, 0)
        val denied = ProviderDenied()
        val cancelled = CancellationException("Playback was cancelled")
        for (failure in listOf(limited, denied, cancelled)) {
            var attempts = 0
            val engine = ExperimentalStreamEngine(verify = { _, _ -> throw failure }, isUnavailableFormat = { false })
            try {
                engine.resolve(null, null, emptySet(), source = { _, _ ->
                    attempts++
                    if (failure === denied) throw denied
                    candidate(251)
                }, refresh = { fail("Unexpected refresh") }, onRejected = { _, _, _ -> })
                fail("Expected the original failure")
            } catch (error: Exception) {
                assertSame(failure, error)
            }
            assertEquals(1, attempts)
        }
    }
}
