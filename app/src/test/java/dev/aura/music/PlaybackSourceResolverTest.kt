package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.playback.PlaybackSourceResolver
import dev.aura.music.playback.ResolvedPlaybackSource
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class PlaybackSourceResolverTest {
    private val track = Track("test", "Test recording", "Test artist")

    @Test
    fun providerRuntimeFailureBecomesReadableSourceError() = runBlocking {
        val original = IllegalStateException("Provider requires authentication")
        val resolver = PlaybackSourceResolver({ track }, { false }, { throw original })
        try {
            resolver.resolve(track.id)
            fail("Expected a source error")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("Provider requires authentication"))
            assertSame(original, e.cause)
        }
    }

    @Test
    fun preservesProviderIoReason() = runBlocking {
        val original = IOException("Recording unavailable in this region")
        val resolver = PlaybackSourceResolver({ track }, { false }, { throw original })
        try {
            resolver.resolve(track.id)
            fail("Expected IOException")
        } catch (e: IOException) {
            assertSame(original, e)
        }
    }

    @Test
    fun aDownloadedTrackNeverContactsOnlineProvider() = runBlocking {
        val saved =
            track.copy(source = "https://permitted.example/audio.mp3", downloadAllowed = true)
        val resolver =
            PlaybackSourceResolver(
                { saved },
                { true },
                { throw AssertionError("Offline playback contacted provider") },
            )
        assertEquals(saved.source, resolver.resolve(track.id).uri)
    }

    @Test
    fun onlineSuccessPreservesTheExactRecordingUrl() = runBlocking {
        val url = "https://permitted.example/exact-recording.mp3"
        val resolver =
            PlaybackSourceResolver(
                { track },
                { false },
                {
                    assertEquals(track, it)
                    ResolvedPlaybackSource(url)
                },
            )
        assertEquals(url, resolver.resolve(track.id).uri)
    }

    @Test
    fun missingTrackIsAnExpectedSourceError() = runBlocking {
        val resolver =
            PlaybackSourceResolver(
                { null },
                { false },
                { throw AssertionError("Missing track resolved online") },
            )
        try {
            resolver.resolve("missing")
            fail("Expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("missing from the local library"))
        }
    }

    @Test
    fun emptySourceCannotBePassedToMedia3() = runBlocking {
        val resolver = PlaybackSourceResolver({ track }, { false }, { ResolvedPlaybackSource("") })
        try {
            resolver.resolve(track.id)
            fail("Expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("empty audio source"))
        }
    }

    @Test
    fun cancellationIsNotTurnedIntoAnUnavailableTrack() = runBlocking {
        val cancel = CancellationException("Stopped by user")
        val resolver = PlaybackSourceResolver({ track }, { false }, { throw cancel })
        try {
            resolver.resolve(track.id)
            fail("Expected cancellation")
        } catch (e: CancellationException) {
            assertSame(cancel, e)
        }
    }

    @Test
    fun aProviderTimeoutBecomesAnActionableSourceError() = runBlocking {
        val resolver =
            PlaybackSourceResolver(
                { track },
                { false },
                {
                    withTimeout(1) {
                        delay(1000)
                        ResolvedPlaybackSource("unused")
                    }
                },
            )
        try {
            resolver.resolve(track.id)
            fail("Expected IOException")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("timed out"))
        }
    }

    @Test
    fun resolvedHeadersReachThePlaybackBoundary() = runBlocking {
        val source =
            ResolvedPlaybackSource(
                "https://r1.googlevideo.com/audio",
                mapOf("User-Agent" to "stream-agent"),
            )
        val resolver = PlaybackSourceResolver({ track }, { false }, { source })
        assertEquals(source, resolver.resolve(track.id))
    }
}
