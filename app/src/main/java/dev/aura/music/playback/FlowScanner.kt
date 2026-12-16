@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music.playback

import android.media.*
import android.net.ConnectivityManager
import android.net.Uri
import android.os.SystemClock
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import dev.aura.music.Graph
import dev.aura.music.data.Track
import java.io.File
import java.io.IOException
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import okhttp3.Request

internal fun Graph.unmeteredFlowNetwork(): Boolean {
    val cm = app.getSystemService(ConnectivityManager::class.java) ?: return false
    return ultraLowPower.value == false && cm.activeNetwork != null && !cm.isActiveNetworkMetered
}

/** A small random-access window for the platform extractor. Never stage a complete
 * download or populate the user's offline library. Refuse servers ignoring seeks. */
private class SampleSource(
    val job: Job, private var length: Long, val load: SampleSource.(Long, Int) -> ByteArray,
) : MediaDataSource() {
    private val blocks = HashMap<Long, ByteArray>()
    private val deadline = SystemClock.elapsedRealtime() + 24000L
    @Synchronized override fun getSize() = length
    fun learnSize(total: Long?) { if (length < 0 && total != null && total > 0) length = total }
    override fun close() = Unit
    @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (size == 0) return 0
        if (position < 0 || (length >= 0 && position >= length)) return -1
        val page = 128 * 1024
        val start = position / page * page
        val bytes = blocks.getOrPut(start) {
            if (!job.isActive || blocks.size >= 12 || SystemClock.elapsedRealtime() > deadline)
                throw IOException("Flow sample limit reached")
            val n = if (length < 0) page else minOf(page.toLong(), length - start).toInt()
            load(this, start, n).also { if (it.size < n) length = start + it.size }
        }
        val from = (position - start).toInt()
        val count = minOf(bytes.size - from, size)
        if (count <= 0) return -1
        bytes.copyInto(buffer, offset, from, from + count)
        return count
    }
}

private suspend fun Graph.sampleSource(track: Track, online: Boolean): SampleSource? {
    val job = currentCoroutineContext().job
    if (offline.completed(track.id)) {
        val saved = offline.manager.downloadIndex.getDownload(track.id) ?: return null
        val source = CacheDataSource.Factory().setCache(offline.downloadCache).setCacheWriteDataSinkFactory(null)
        val length = saved.contentLength.takeIf { it > 0 } ?: saved.bytesDownloaded
        return SampleSource(job, length) { position, count ->
            val input = source.createDataSource()
            try {
                input.open(DataSpec.Builder().setUri(saved.request.uri).setKey(saved.request.customCacheKey ?: track.id)
                    .setPosition(position).setLength(count.toLong()).build())
                val bytes = ByteArray(count)
                var at = 0
                while (at < count) {
                    val n = input.read(bytes, at, count - at)
                    if (n <= 0) break
                    at += n
                }
                bytes.copyOf(at)
            } finally { input.close() }
        }
    }
    if (!online || !unmeteredFlowNetwork()) return null
    val stream = withTimeoutOrNull(18000L) { provider.resolve(track) } ?: return null
    if (!stream.uri.startsWith("https://")) return null
    return SampleSource(job, stream.contentLength ?: -1) { position, count ->
        if (!unmeteredFlowNetwork()) throw IOException("Network changed")
        val request = Request.Builder().url(stream.uri).apply {
            stream.requestHeaders.forEach { (key, value) -> header(key, value) }
        }.header("Range", "bytes=$position-${position + count - 1}")
            .header("Accept-Encoding", "identity").build()
        val call = PlaybackHttpClient.instance.newCall(request)
        call.timeout().timeout(6, TimeUnit.SECONDS)
        call.execute().use { response ->
            if (response.code != 206 && (position != 0L || response.code != 200)) throw IOException("No sample")
            validateAudioProbe(response.code, response.header("Content-Type"), response.header("Content-Range"),
                stream.contentLength, position)
            learnSize(contentRangeTotal(response.header("Content-Range")))
            val bytes = ByteArray(count)
            var at = 0
            val input = response.body.byteStream()
            while (at < count && job.isActive) {
                val n = input.read(bytes, at, count - at)
                if (n <= 0) break
                at += n
            }
            bytes.copyOf(at)
        }
    }
}

/** One foreground request at a time. Keep only measurements, keyed without URLs or account details on disk. */
internal suspend fun Graph.flowFeatures(track: Track, online: Boolean): FlowFeatures? = withContext(Dispatchers.IO) {
    try {
        val local = offline.localSource(track.id)?.uri ?: track.source?.takeIf {
            it.startsWith("file:") || it.startsWith("content:")
        }
        val id = listOf(track.id, track.duration, local, track.title).joinToString("\u0000")
        val hash = MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val cache = File(app.cacheDir, "flow-v1/$hash")
        if (cache.isFile && System.currentTimeMillis() - cache.lastModified() in 0..604800000L) {
            runCatching { Json.decodeFromString<FlowFeatures>(cache.readText()) }.getOrNull()?.let { return@withContext it }
        }
        val extractor = MediaExtractor()
        val features = try {
            if (local != null) extractor.setDataSource(app, Uri.parse(local), null)
            else extractor.setDataSource(sampleSource(track, online) ?: return@withContext null)
            val index = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext null
            val format = extractor.getTrackFormat(index)
            val length = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1000L
                else track.duration
            extractor.selectTrack(index)
            val head = extractor.decodeFlowWindow(format, 0)
            val tail = when {
                length <= 0 -> null
                length <= 16000 -> head
                else -> runCatching { extractor.decodeFlowWindow(format, length - 16000) }.getOrNull()
            }
            ensureActive()
            analyseWindows(head, tail, length)
        } finally { extractor.release() }
        if (features != null) runCatching {
            cache.parentFile?.mkdirs()
            cache.writeText(Json.encodeToString(features))
        }
        features
    } catch (e: Exception) {
        ensureActive()
        null
    }
}

private suspend fun MediaExtractor.decodeFlowWindow(format: MediaFormat, start: Long): AudioWindow? {
    if (start > 0) {
        seekTo(start * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        if (sampleTime < 0 || sampleTime < (start - 2000) * 1000) return null
    }
    val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME) ?: return null)
    try {
        codec.configure(format, null, null, 0)
        codec.start()
        val info = MediaCodec.BufferInfo()
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var ended = false
        var count = 0
        var partial = 0f
        var samples = 0
        var first = -1L
        val output = FloatArray(16 * 8200)
        val deadline = SystemClock.elapsedRealtime() + 18000
        while (SystemClock.elapsedRealtime() < deadline && count < output.size) {
            currentCoroutineContext().ensureActive()
            val input = if (ended) -1 else codec.dequeueInputBuffer(2000)
            if (input >= 0) {
                val t = sampleTime
                val n = if (t < 0 || t >= (start + 16000) * 1000) -1
                    else readSampleData(codec.getInputBuffer(input) ?: break, 0)
                ended = n < 0
                codec.queueInputBuffer(input, 0, n.coerceAtLeast(0), t.coerceAtLeast(0),
                    if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                if (!ended) advance()
            }
            val out = codec.dequeueOutputBuffer(info, 3000)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val decoded = codec.outputFormat
                rate = decoded.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = decoded.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                if (decoded.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    decoded.getInteger(MediaFormat.KEY_PCM_ENCODING) != AudioFormat.ENCODING_PCM_16BIT) return null
            }
            if (out < 0) continue
            val data = codec.getOutputBuffer(out)?.order(ByteOrder.nativeOrder())?.asShortBuffer()
            if (data != null && info.size > 0 && info.presentationTimeUs / 1000 >= start) {
                if (first < 0) first = info.presentationTimeUs / 1000
                val stride = (rate / 4096).coerceAtLeast(1) * channels
                while (data.hasRemaining() && count < output.size) {
                    partial += data.get()
                    if (++samples == stride) {
                        output[count++] = partial / (stride * 32768f)
                        partial = 0f
                        samples = 0
                    }
                }
            }
            codec.releaseOutputBuffer(out, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        if (first < 0 || (start > 0 && count < rate.toDouble() / (rate / 4096).coerceAtLeast(1) * 12)) return null
        return AudioWindow(output.copyOf(count), rate.toDouble() / (rate / 4096).coerceAtLeast(1), first)
    } finally { codec.release() }
}
