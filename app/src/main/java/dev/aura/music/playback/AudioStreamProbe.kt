package dev.aura.music.playback

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*

class AudioStreamProbe(private val http: Call.Factory? = null) {
    internal suspend fun verifyStream(candidate: StreamCandidate, failedReadOffset: Long?) {
        verify(candidate)
        val contentLength = candidate.source.contentLength
        val failedOffset = failedReadOffset?.let { recoveryProbeOffset(it, contentLength) }
        if (failedOffset != null) {
            verify(candidate, failedOffset)
        } else if (contentLength != null && contentLength > 1_000_000L) {
            // ArchiveTune checks beyond the opening bytes before trusting a long stream.
            verify(candidate, contentLength - 1, length = 1)
        }
    }

    suspend fun verify(candidate: StreamCandidate, offset: Long = 0, length: Long = -1) =
        suspendCancellableCoroutine<Unit> { continuation ->
            val end = offset + boundedAudioLength(offset, length, candidate.source.contentLength) - 1
            val request =
                Request.Builder()
                    .url(candidate.source.uri)
                    .apply {
                        candidate.source.requestHeaders.forEach { (name, value) ->
                            header(name, value)
                        }
                    }
                    .header(
                        "Range",
                        "bytes=$offset-$end",
                    )
                    .header("Accept-Encoding", "identity")
                    .build()
            val call = (http ?: PlaybackHttpClient.instance).newCall(request)
            call.timeout().timeout(15, TimeUnit.SECONDS)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching {
                            response.use {
                                ResolvedPlaybackSource.youtube(
                                    it.request.url.toString(),
                                    emptyMap(),
                                )
                                if (it.code != 200 && it.code != 206)
                                    throw RejectedAudioStream(it.code, offset)
                                validateAudioProbe(it.code, it.header("Content-Type"), it.header("Content-Range"),
                                    candidate.source.contentLength, offset)
                                if (it.body.byteStream().read() == -1)
                                    throw IOException("Audio server returned an empty stream.")
                                Unit
                            }
                        }
                        if (continuation.isActive) continuation.resumeWith(result)
                    }
                }
            )
        }
}

private val audioRange = Regex("bytes (\\d+)-(\\d+)/(\\d+)", RegexOption.IGNORE_CASE)

internal fun validateAudioProbe(code: Int, contentType: String?, range: String?, expectedLength: Long?, offset: Long = 0) {
    val type = contentType.orEmpty().substringBefore(';').trim().lowercase()
    if (type.startsWith("text/") || type.endsWith("/json") || type.endsWith("+json"))
        throw IOException("Audio server returned a page instead of audio.")
    if (code != 206 && offset == 0L) return
    val bounds = range?.let(audioRange::matchEntire)
    val first = bounds?.groupValues?.get(1)?.toLongOrNull()
    val end = bounds?.groupValues?.get(2)?.toLongOrNull()
    val total = bounds?.groupValues?.get(3)?.toLongOrNull()
    if (code != 206 || first != offset || end == null || total == null || end < offset || end >= total ||
        (expectedLength != null && expectedLength != total))
        throw IOException("Audio server returned an invalid range.")
}

internal fun recoveryProbeOffset(rejected: Long, contentLength: Long?): Long? {
    if (rejected <= 0) return null
    return minOf(rejected, contentLength?.minus(1) ?: (Long.MAX_VALUE - AUDIO_RANGE_BYTES)).takeIf { it > 0 }
}
