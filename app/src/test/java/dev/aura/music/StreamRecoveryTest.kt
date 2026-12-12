package dev.aura.music

import dev.aura.music.playback.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.*
import org.junit.Test
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiException
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiFailureKind

class StreamRecoveryTest {
    private fun candidate(format: Int = 251, expiry: Long = 300000) =
        StreamCandidate(ResolvedPlaybackSource("https://r1.googlevideo.com/audio"), format, expiry)

    private fun fixtureCall(request: Request, respond: (Request) -> Response): Call = object : Call {
        private var executed = false
        private var cancelled = false

        override fun request() = request
        override fun timeout() = Timeout.NONE
        override fun isExecuted() = executed
        override fun isCanceled() = cancelled
        override fun cancel() { cancelled = true }
        override fun clone() = fixtureCall(request, respond)

        override fun execute(): Response {
            executed = true
            return respond(request)
        }

        override fun enqueue(responseCallback: Callback) {
            responseCallback.onResponse(this, execute())
        }
    }

    @Test
    fun aRejectedUrlRefreshesOnceThenUsesAnotherFormat() = runBlocking {
        var refreshed = 0
        var probes = 0
        val exclusions = mutableListOf<Set<Int>>()
        val result =
            StreamRecovery(
                    { excluded ->
                        exclusions += excluded
                        candidate(if (251 in excluded) 140 else 251)
                    },
                    {
                        probes++
                        if (it.formatId == 251) throw RejectedAudioStream(403)
                    },
                    { refreshed++ },
                )
                .verified()
        assertEquals(140, result.formatId)
        assertEquals(1, refreshed)
        assertEquals(3, probes)
        assertEquals(listOf(emptySet<Int>(), emptySet<Int>(), setOf(251)), exclusions)
    }

    @Test
    fun freshSessionCanRepairTheSameFormatWithoutSwitching() = runBlocking {
        var refreshed = false
        val result =
            StreamRecovery(
                    { candidate() },
                    { if (!refreshed) throw RejectedAudioStream(403) },
                    { refreshed = true },
                )
                .verified()
        assertEquals(251, result.formatId)
    }

    @Test
    fun repeated403CannotLoopOrReportAnUnverifiedSuccess() = runBlocking {
        var probes = 0
        try {
            StreamRecovery(
                    { candidate() },
                    {
                        probes++
                        throw RejectedAudioStream(403)
                    },
                    {},
                )
                .verified()
            fail()
        } catch (expected: RejectedAudioStream) {
            assertEquals(403, expected.status)
        }
        assertEquals(3, probes)
    }

    @Test
    fun rateLimitsDoNotTriggerAccountRefreshOrFormatRetries() = runBlocking {
        var probes = 0
        try {
            StreamRecovery(
                    { candidate() },
                    {
                        probes++
                        throw RejectedAudioStream(429)
                    },
                    { throw AssertionError() },
                )
                .verified()
            fail()
        } catch (expected: RejectedAudioStream) {
            assertEquals(429, expected.status)
        }
        assertEquals(1, probes)
    }

    @Test
    fun cancellationDoesNotRestartAStoppedSong() = runBlocking {
        try {
            StreamRecovery(
                    { candidate() },
                    { throw CancellationException("stopped") },
                    { throw AssertionError() },
                )
                .verified()
            fail()
        } catch (expected: CancellationException) {
            assertEquals("stopped", expected.message)
        }
    }

    @Test
    fun verifiedCacheIsBoundToAccountAndExpiry() {
        var time = 0L
        val cache = VerifiedStreamCache { time }
        cache.put("song", "account-a", candidate())
        assertNotNull(cache.get("song", "account-a"))
        assertNull(cache.get("song", "account-b"))
        time = 250000
        assertNull(cache.get("song", "account-a"))
    }

    @Test
    fun rejectionInvalidatesAllAccountVariantsOfTheRecording() {
        val cache = VerifiedStreamCache { 0L }
        cache.put("song", "a", candidate())
        cache.put("song", "b", candidate())
        cache.put("other", "a", candidate())
        cache.remove("song")
        assertNull(cache.get("song", "a"))
        assertNull(cache.get("song", "b"))
        assertNotNull(cache.get("other", "a"))
    }

    @Test
    fun media3CannotMultiplyAnExhaustedResolverRetryBudget() {
        val wrapped = java.io.IOException("loader", RejectedAudioStream(403))
        assertTrue(streamRejectionMustSurface(wrapped))
        assertEquals(AudioDeliveryFailure(403), audioDeliveryFailure(wrapped))
        assertNull(audioDeliveryFailure(YoutubeiException(YoutubeiFailureKind.HTTP, "Player API rejected", 403)))
        assertFalse(streamRejectionMustSurface(java.io.IOException("ordinary network loss")))
    }

    @Test
    fun trailingNoFormatDoesNotHideAnExhaustedOpeningRange403() = runBlocking {
        val recovery = StreamRecovery(
            { excluded ->
                if (251 in excluded) throw YoutubeiException(YoutubeiFailureKind.NO_FORMAT, "No other format")
                candidate()
            },
            { throw RejectedAudioStream(403) },
            {},
        )
        try {
            recovery.verified()
            fail("Expected the exhausted audio rejection")
        } catch (failure: RejectedAudioStream) {
            assertEquals(403, failure.status)
        }
    }

    @Test
    fun anOpeningProbeRejectsWebPagesAndRangesForDifferentAudio() {
        validateAudioProbe(206, "audio/webm", "bytes 0-31/1600", 1600)
        validateAudioProbe(200, "application/octet-stream", null, null)
        for ((type, range) in listOf(
            "text/html" to "bytes 0-31/1600",
            "application/problem+json" to "bytes 0-31/1600",
            "audio/mp4" to "bytes 11-31/1600",
            "audio/mp4" to "bytes 0-31/1550",
            "audio/mp4" to null,
        )) assertThrows(java.io.IOException::class.java) { validateAudioProbe(206, type, range, 1600) }
    }

    @Test
    fun aFormatRejectedDuringPlaybackIsExcludedBeforeTheNextProbe() = runBlocking {
        val choices = mutableListOf<Set<Int>>()
        val result =
            StreamRecovery(
                    { excluded ->
                        choices += excluded
                        candidate(if (251 in excluded) 140 else 251)
                    },
                    {},
                    {},
                )
                .verified(setOf(251))
        assertEquals(listOf(setOf(251)), choices)
        assertEquals(140, result.formatId)
    }

    @Test
    fun anOpeningSuccessCannotHideAFailedResumeRange() = runBlocking {
        val offset = 1_293_980L
        val total = 3_000_000L
        val requests = mutableListOf<Triple<Int, Long, Long>>()
        val http = Call.Factory { request ->
            fixtureCall(request) {
                val format = it.url.encodedPath.substringAfterLast('/').toInt()
                val range = it.header("Range")!!.removePrefix("bytes=")
                val start = range.substringBefore('-').toLong()
                requests += Triple(format, start, range.substringAfter('-').toLong())
                val denied = format == 251 && start != 0L
                Response.Builder().request(it).protocol(Protocol.HTTP_1_1)
                    .code(if (denied) 403 else 206).message(if (denied) "Forbidden" else "Partial Content")
                    .header("Content-Type", "audio/mp4").header("Content-Range", "bytes $range/$total")
                    .body(byteArrayOf(1).toResponseBody()).build()
            }
        }
        val probe = AudioStreamProbe(http)
        val resolved = StreamRecovery(
            resolve = { excluded ->
                val format = if (251 in excluded) 140 else 251
                StreamCandidate(
                    ResolvedPlaybackSource.youtube("https://r1.googlevideo.com/$format", emptyMap(), total, format),
                    format, Long.MAX_VALUE,
                )
            },
            verify = { candidate -> probe.verifyStream(candidate, offset) },
            refresh = {},
        ).verified()
        assertEquals(140, resolved.formatId)
        val attempts = listOf(251 to 0L, 251 to offset, 251 to 0L, 251 to offset, 140 to 0L, 140 to offset)
        assertEquals(attempts.map { (format, start) -> Triple(format, start, start + AUDIO_RANGE_BYTES - 1) }, requests)
    }

    @Test
    fun aResumeProbeRequiresAnActualMatchingPartialResponse() {
        validateAudioProbe(206, "audio/mp4", "bytes 1000-1031/5000", 5000, offset = 1000)
        assertThrows(java.io.IOException::class.java) {
            validateAudioProbe(200, "audio/mp4", null, 5000, offset = 1000)
        }
        assertThrows(java.io.IOException::class.java) {
            validateAudioProbe(206, "audio/mp4", "bytes 0-31/5000", 5000, offset = 1000)
        }
        assertEquals(499L, recoveryProbeOffset(1000, 500))
        assertNull(recoveryProbeOffset(1000, 1))
    }

    @Test
    fun aFreshLongStreamWithOnlyAPermittedIntroIsRejectedBeforePlayback() = runBlocking {
        val total = 1_195_562L
        val ranges = mutableListOf<String>()
        val http = Call.Factory { request ->
            fixtureCall(request) {
                val range = requireNotNull(it.header("Range"))
                ranges += range
                val opening = ranges.size == 1
                Response.Builder().request(it).protocol(Protocol.HTTP_1_1)
                    .code(if (opening) 206 else 403).message(if (opening) "Partial Content" else "Forbidden")
                    .header("Content-Type", "audio/webm")
                    .header("Content-Range", "bytes 0-${AUDIO_RANGE_BYTES - 1}/$total")
                    .body(byteArrayOf(1).toResponseBody()).build()
            }
        }
        val stream = candidate().let { it.copy(source = it.source.copy(contentLength = total)) }
        try {
            AudioStreamProbe(http).verifyStream(stream, failedReadOffset = null)
            fail("The opening audio should not be enough to accept a long stream")
        } catch (failure: RejectedAudioStream) {
            assertEquals(403, failure.status)
            assertEquals(total - 1L, failure.byteOffset)
        }
        assertEquals(listOf("bytes=0-${AUDIO_RANGE_BYTES - 1}", "bytes=${total - 1}-${total - 1}"), ranges)
    }

    @Test
    fun aPlaybackFailureLeavesTheSeparateDownloadSourceAvailable() {
        val cache = VerifiedStreamCache { 0L }
        val playback = candidate(251)
        val download = candidate(140)
        cache.put("song", "account", playback)
        assertNull(cache.get("song", "account", forDownload = true))
        cache.put("song", "account", download, forDownload = true)
        cache.remove("song", forDownload = false)
        assertNull(cache.get("song", "account"))
        assertEquals(download, cache.get("song", "account", forDownload = true))
    }

    @Test
    fun verifiedStreamCannotBeReusedOnADifferentNetwork() {
        val cache = VerifiedStreamCache { 0L }
        val stream = candidate()
        cache.put("song", "account", stream, network = 117)
        assertEquals(stream, cache.get("song", "account", network = 117))
        assertNull(cache.get("song", "account", network = 118))
    }

}
