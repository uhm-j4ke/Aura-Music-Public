@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.*
import dev.aura.music.playback.*
import org.junit.Assert.*
import org.junit.Test

class BoundedAudioDataSourceTest {
    private class RangeServer(val data: ByteArray) : DataSource {
        val requests = mutableListOf<Pair<Long, Long>>()
        var at = 0
        var end = 0

        override fun open(spec: DataSpec): Long {
            check(spec.length in 1..AUDIO_RANGE_BYTES) {
                "Synthetic CDN rejects unbounded requests"
            }
            requests += spec.position to spec.length
            at = spec.position.toInt()
            end = minOf(data.size, at + spec.length.toInt())
            return (end - at).toLong()
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (at == end) return C.RESULT_END_OF_INPUT
            val n = minOf(length, end - at)
            data.copyInto(buffer, offset, at, at + n)
            at += n
            return n
        }

        override fun getUri(): Uri = Uri.parse("https://r1.googlevideo.com/audio")

        override fun getResponseHeaders() =
            mapOf("Content-Range" to listOf("bytes 0-${end-1}/${data.size}"))

        override fun addTransferListener(listener: TransferListener) {}

        override fun close() {}
    }

    @Test
    fun aFileContinuesAcrossEveryRangeWithoutTruncation() {
        val data = ByteArray((AUDIO_RANGE_BYTES * 3 + 37).toInt()) { (it % 251).toByte() }
        val server = RangeServer(data)
        val source = BoundedAudioDataSource(server)
        assertEquals(
            data.size.toLong(),
            source.open(DataSpec.Builder().setUri("https://r1.googlevideo.com/audio").build()),
        )
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(16000)
        while (true) {
            val count = source.read(buffer, 0, buffer.size)
            if (count == C.RESULT_END_OF_INPUT) break
            bytes.write(buffer, 0, count)
        }
        assertArrayEquals(data, bytes.toByteArray())
        assertEquals(4, server.requests.size)
        assertEquals(
            listOf(0L, AUDIO_RANGE_BYTES, AUDIO_RANGE_BYTES * 2, AUDIO_RANGE_BYTES * 3),
            server.requests.map { it.first },
        )
        source.close()
    }

    @Test
    fun seeksAndExplicitLengthsArePreserved() {
        val data = ByteArray(10000) { (it % 251).toByte() }
        val server = RangeServer(data)
        val source = BoundedAudioDataSource(server)
        assertEquals(
            113L,
            source.open(
                DataSpec.Builder()
                    .setUri("https://r1.googlevideo.com/audio")
                    .setPosition(1234)
                    .setLength(113)
                    .build()
            ),
        )
        val result = ByteArray(113)
        assertEquals(113, source.read(result, 0, 113))
        assertArrayEquals(data.copyOfRange(1234, 1347), result)
        assertEquals(C.RESULT_END_OF_INPUT, source.read(result, 0, 113))
        source.close()
    }
}
