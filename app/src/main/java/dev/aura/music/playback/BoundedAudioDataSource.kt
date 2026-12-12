@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.*
import java.io.EOFException

const val AUDIO_RANGE_BYTES = 512 * 1024L

internal fun boundedAudioLength(position: Long, requested: Long, total: Long?): Long =
    minOf(
        AUDIO_RANGE_BYTES,
        requested.takeIf { it >= 0 } ?: Long.MAX_VALUE,
        total?.let { (it - position).coerceAtLeast(0) } ?: Long.MAX_VALUE,
    )

internal fun contentRangeTotal(value: String?): Long? =
    value?.substringAfterLast('/')?.toLongOrNull()?.takeIf { it > 0 }

/** Present a continuous file to extractors while issuing finite, identity-encoded CDN ranges. */
class BoundedAudioDataSource(private val upstream: DataSource) : DataSource {
    private var original: DataSpec? = null
    private var bounded = false
    private var opened = false
    private var readTotal = 0L
    private var remaining = C.LENGTH_UNSET.toLong()
    private var chunkRemaining = 0L

    override fun addTransferListener(listener: TransferListener) =
        upstream.addTransferListener(listener)

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun open(spec: DataSpec): Long {
        check(original == null)
        original = spec
        readTotal = 0
        val host = spec.uri.host.orEmpty()
        bounded =
            spec.uri.scheme == "https" &&
                (host == "googlevideo.com" || host.endsWith(".googlevideo.com"))
        if (!bounded) {
            opened = true
            return upstream.open(spec)
        }
        remaining = spec.length
        openChunk()
        return remaining
    }

    private fun openChunk() {
        val spec = checkNotNull(original)
        val length = minOf(AUDIO_RANGE_BYTES, remaining.takeIf { it >= 0 } ?: Long.MAX_VALUE)
        val chunk =
            spec
                .subrange(readTotal, length)
                .buildUpon()
                .setHttpRequestHeaders(spec.httpRequestHeaders + ("Accept-Encoding" to "identity"))
                .setFlags(spec.flags and DataSpec.FLAG_ALLOW_GZIP.inv())
                .build()
        opened = true
        upstream.open(chunk)
        val headers = upstream.responseHeaders
        val total =
            contentRangeTotal(
                headers.entries
                    .firstOrNull { it.key.equals("Content-Range", true) }
                    ?.value
                    ?.firstOrNull()
            )
        if (remaining < 0 && total != null)
            remaining = (total - spec.position - readTotal).coerceAtLeast(0)
        chunkRemaining = minOf(length, remaining.takeIf { it >= 0 } ?: length)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!bounded) return upstream.read(buffer, offset, length)
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        if (chunkRemaining == 0L) {
            closeUpstream()
            openChunk()
        }
        val count = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
        if (count == C.RESULT_END_OF_INPUT) {
            if (remaining > 0) throw EOFException("Audio range ended early")
            return count
        }
        readTotal += count
        chunkRemaining -= count
        if (remaining >= 0) remaining -= count
        return count
    }

    private fun closeUpstream() {
        if (opened) {
            opened = false
            upstream.close()
        }
    }

    override fun close() {
        original = null
        readTotal = 0
        remaining = C.LENGTH_UNSET.toLong()
        chunkRemaining = 0
        closeUpstream()
    }
}
