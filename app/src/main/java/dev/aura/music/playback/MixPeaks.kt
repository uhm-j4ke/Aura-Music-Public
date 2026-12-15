package dev.aura.music.playback

import android.media.*
import android.net.Uri
import dev.aura.music.Graph
import dev.aura.music.data.Track
import java.nio.ByteOrder
import kotlin.math.abs
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only decode a local start or end window. Streaming and unknown formats use gain envelopes. */
internal suspend fun mixPeaks(graph: Graph, track: Track, tail: Boolean): FloatArray? {
    return try {
        decodePeaks(graph, track, tail)
    } catch (failure: Exception) {
        currentCoroutineContext().ensureActive()
        null
    }
}

private suspend fun decodePeaks(graph: Graph, track: Track, tail: Boolean): FloatArray? {
    val uri = (track.source ?: graph.offline.localSource(track.id)?.uri)?.let(Uri::parse) ?: return null
    if (uri.scheme !in listOf("file", "content")) return null
    val extractor = MediaExtractor()
    var decoder: MediaCodec? = null
    try {
        extractor.setDataSource(graph.app, uri, null)
        val index = (0 until extractor.trackCount).firstOrNull {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        } ?: return null
        val format = extractor.getTrackFormat(index)
        val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION)
            else track.duration * 1000L
        if (tail && length <= 0) return null
        val window = (32000L + PREVIEW_MARGIN_MS) * 1000L
        val start = if (tail) (length - window).coerceAtLeast(0L) else 0L
        extractor.selectTrack(index)
        if (start > 0) extractor.seekTo(start, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
        decoder = codec
        codec.configure(format, null, null, 0)
        codec.start()
        val peaks = FloatArray((window / 100000L).toInt())
        val info = MediaCodec.BufferInfo()
        var ended = false
        var stalls = 0
        val deadline = android.os.SystemClock.elapsedRealtime() + 8000
        while (stalls < 100 && android.os.SystemClock.elapsedRealtime() < deadline) {
            currentCoroutineContext().ensureActive()
            val input = if (ended) -1 else codec.dequeueInputBuffer(2000)
            if (input >= 0) {
                val time = extractor.sampleTime
                val count = if (time < 0 || time >= start + window) -1
                    else extractor.readSampleData(codec.getInputBuffer(input) ?: break, 0)
                ended = count < 0
                codec.queueInputBuffer(input, 0, count.coerceAtLeast(0), time.coerceAtLeast(0),
                    if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                if (!ended) extractor.advance()
            }
            val out = codec.dequeueOutputBuffer(info, 3000)
            if (out < 0) { stalls++; continue }
            stalls = 0
            val slot = ((if (tail) length - info.presentationTimeUs else info.presentationTimeUs) / 100000L).toInt()
            if (slot in peaks.indices) {
                val data = codec.getOutputBuffer(out)?.order(ByteOrder.nativeOrder())?.asShortBuffer()
                if (data != null) {
                    var max = 0
                    while (data.hasRemaining()) max = maxOf(max, abs(data.get().toInt()))
                    peaks[slot] = maxOf(peaks[slot], max / 32768f)
                }
            }
            codec.releaseOutputBuffer(out, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return peaks.takeIf { it.any { peak -> peak > 0f } }
    } finally {
        runCatching { decoder?.release() }
        extractor.release()
    }
}
