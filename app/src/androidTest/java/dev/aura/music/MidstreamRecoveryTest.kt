@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.*
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Track
import dev.aura.music.playback.*
import dev.aura.music.provider.MusicProvider
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okio.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Controlled CDN faults exercise the real decoder/cache/service without Google credentials. */
@RunWith(AndroidJUnit4::class)
class MidstreamRecoveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun <T> main(block: () -> T): T {
        val value = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { value.set(runCatching(block)) }
        return value.get().getOrThrow()
    }

    private fun await(label: String, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 90000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(predicate)) return
            SystemClock.sleep(100)
        }
        fail("Timed out: $label")
    }

    private fun wav(rate: Int, channels: Int): ByteArray {
        val size = rate * channels * 2 * 24
        return ByteBuffer.allocate(44 + size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .apply {
                put("RIFF".toByteArray())
                putInt(36 + size)
                put("WAVEfmt ".toByteArray())
                putInt(16)
                putShort(1)
                putShort(channels.toShort())
                putInt(rate)
                putInt(rate * channels * 2)
                putShort((channels * 2).toShort())
                putShort(16)
                put("data".toByteArray())
                putInt(size)
                // Low-amplitude PCM fixture. Different formats have different rate/channel layouts.
                while (hasRemaining()) putShort(500)
            }
            .array()
    }

    private class Phase(val pauseOnRefresh: Boolean) {
        val gate = CountDownLatch(1)
        val refreshStarted = CompletableDeferred<Unit>()
        val releaseRefresh = CompletableDeferred<Unit>()
        val refreshes = CopyOnWriteArrayList<Pair<Int?, Boolean>>()
        val requests = CopyOnWriteArrayList<Triple<Int, Long, Int>>()
        @Volatile var format = 251
        @Volatile var generation = 0
    }

    @Test
    fun late403RefreshesThenChangesFormatWithoutLosingPositionQueueOrPause() {
        val app = instrumentation.targetContext.applicationContext as AuraApp
        val graph = app.graph
        val original = graph.provider
        val phases = ConcurrentHashMap<String, Phase>()
        val opus = wav(16000, 1)
        val alternate = wav(22050, 2)
        val fake =
            object : MusicProvider by original {
                override suspend fun home() = emptyList<dev.aura.music.provider.Shelf>()

                override suspend fun lyrics(track: Track): String? = null

                override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
                override suspend fun resolve(track: Track): ResolvedPlaybackSource {
                    val phase = phases.getValue(track.id)
                    Log.i("AuraPlaybackQA", "Resolving fixture format=${phase.format} generation=${phase.generation}")
                    val bytes = if (phase.format == 251) opus else alternate
                    return ResolvedPlaybackSource.youtube(
                        "https://qa.googlevideo.com/${track.id}/${phase.format}?generation=${phase.generation}",
                        emptyMap(),
                        bytes.size.toLong(),
                        phase.format,
                    )
                }

                override suspend fun refreshPlayback(
                    track: Track,
                    rejectedFormatId: Int?,
                    excludeRejected: Boolean,
                    failedReadOffset: Long?,
                    forDownload: Boolean,
                ): Boolean {
                    val phase = phases.getValue(track.id)
                    if (phase.refreshes.isEmpty()) check(failedReadOffset != null && failedReadOffset > 0)
                    Log.i("AuraPlaybackQA", "Refresh fixture rejected=$rejectedFormatId exclude=$excludeRejected")
                    phase.refreshes += rejectedFormatId to excludeRejected
                    if (phase.pauseOnRefresh && !excludeRejected) {
                        phase.refreshStarted.complete(Unit)
                        withTimeout(30000) { phase.releaseRefresh.await() }
                    }
                    phase.generation++
                    if (excludeRejected) phase.format = 140
                    return true
                }
            }
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    val id = request.url.pathSegments[0]
                    val format = request.url.pathSegments[1].toInt()
                    val phase = phases.getValue(id)
                    val data = if (format == 251) opus else alternate
                    val range =
                        Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.header("Range").orEmpty())
                            ?: throw IOException("Unbounded playback request")
                    val start = range.groupValues[1].toLong()
                    val end = minOf(range.groupValues[2].toLong(), data.lastIndex.toLong())
                    check(end - start + 1 <= AUDIO_RANGE_BYTES)
                    // A resumed request may overlap the boundary by a few cached bytes. Keep
                    // rejecting the refreshed format so this fixture really exercises fallback.
                    val rejected = format == 251 &&
                        (phase.generation > 0 || start >= AUDIO_RANGE_BYTES)
                    phase.requests += Triple(format, start, if (rejected) 403 else 206)
                    val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    if (rejected)
                        builder
                            .code(403)
                            .message("Controlled later-range rejection")
                            .body(ResponseBody.create(null, ByteArray(0)))
                            .build()
                    else {
                        val raw = Buffer().write(data, start.toInt(), (end - start + 1).toInt())
                        val body =
                            object : ResponseBody() {
                                private var served = 0L
                                private val stream =
                                    object : ForwardingSource(raw) {
                                            override fun read(sink: Buffer, byteCount: Long): Long {
                                                if (
                                                    format == 251 &&
                                                        start + served >= 280000 &&
                                                        phase.gate.count > 0
                                                ) {
                                                    try {
                                                        if (!phase.gate.await(45, TimeUnit.SECONDS))
                                                            throw IOException(
                                                                "Fixture audio gate timed out"
                                                            )
                                                    } catch (interrupted: InterruptedException) {
                                                        throw IOException(interrupted)
                                                    }
                                                }
                                                val count = super.read(sink, minOf(byteCount, 8192))
                                                if (count > 0) served += count
                                                return count
                                            }
                                        }
                                        .buffer()

                                override fun contentType() = "audio/wav".toMediaType()

                                override fun contentLength() = end - start + 1

                                override fun source() = stream
                            }
                        builder
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Range", "bytes $start-$end/${data.size}")
                            .header("Content-Type", "audio/wav")
                            .body(body)
                            .build()
                    }
                }
                .build()
        val providerField =
            graph.javaClass.getDeclaredField("provider").apply { isAccessible = true }
        val offline = main { graph.offline }
        // Each run must reach the gated network, rather than reuse a previous fixture's prefix.
        offline.streamCache.keys.filter { it.startsWith("qa-mid-") }.forEach {
            offline.streamCache.removeResource(it)
        }
        val httpField = offline.javaClass.getDeclaredField("http").apply { isAccessible = true }
        val originalHttp = httpField.get(offline)
        val store = ViewModelStore()
        var vm: MainViewModel? = null
        try {
            providerField.set(graph, fake)
            httpField.set(offline, OkHttpDataSource.Factory(client))
            main {
                vm =
                    ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[
                        MainViewModel::class.java]
            }
            val model = vm!!
            await("controller") { model.controller != null }
            for (pauseDuring in listOf(false, true)) {
                val id = if (pauseDuring) "qa-mid-pause" else "qa-mid-auto"
                val phase = Phase(pauseDuring)
                phases[id] = phase
                main {
                    model.controller!!.apply {
                        pause()
                        stop()
                        clearMediaItems()
                        shuffleModeEnabled = false
                        repeatMode = Player.REPEAT_MODE_OFF
                    }
                    model.play(
                        Track(id, "Controlled mid-stream test", "Synthetic PCM", duration = 24000)
                    )
                }
                await("actual audio before the injected fault") {
                    model.controller!!.isPlaying && model.controller!!.currentPosition >= 6000
                }
                val position = main { model.controller!!.currentPosition }
                val entry = main { model.controller!!.currentMediaItem!!.mediaId }
                Log.i(
                    "AuraPlaybackQA",
                    "Injecting later-range 403 after playback position=$position, pauseOnRefresh=$pauseDuring",
                )
                phase.gate.countDown()
                if (pauseDuring) {
                    runBlocking { withTimeout(90000) { phase.refreshStarted.await() } }
                    main { model.controller!!.pause() }
                    phase.releaseRefresh.complete(Unit)
                }
                try { await("alternate-format recovery") {
                    phase.refreshes.size == 2 &&
                        phase.format == 140 &&
                        model.controller!!.playerError == null &&
                        model.controller!!.playbackState == Player.STATE_READY &&
                        (pauseDuring || model.controller!!.isPlaying)
                } } catch (failure: AssertionError) {
                    main { Log.e("AuraPlaybackQA", "Recovery state: refreshes=${phase.refreshes} format=${phase.format} requests=${phase.requests} state=${model.controller!!.playbackState} error=${model.controller!!.playerError} position=${model.controller!!.currentPosition}") }
                    throw failure
                }
                main {
                    assertEquals(entry, model.controller!!.currentMediaItem!!.mediaId)
                    assertEquals(1, model.queue.size)
                    assertTrue(
                        "Recovery restarted the song",
                        model.controller!!.currentPosition >= position - 500,
                    )
                    assertEquals(!pauseDuring, model.controller!!.playWhenReady)
                }
                assertEquals(listOf(false, true), phase.refreshes.map { it.second })
                assertEquals(listOf(251, 251), phase.refreshes.map { it.first })
                assertTrue(phase.requests.count { it.first == 251 && it.third == 403 } >= 2)
                assertTrue(
                    phase.requests.any { it.first == 140 && it.second == 0L && it.third == 206 }
                )
                assertTrue(offline.streamCache.keys.contains("$id:itag:140"))
                assertTrue(offline.streamCache.getCachedSpans("$id:itag:251").isEmpty())
                Log.i(
                    "AuraPlaybackQA",
                    "PASS mid-stream refresh + format fallback; entry, position and pause intent preserved",
                )
            }
        } finally {
            phases.values.forEach {
                it.gate.countDown()
                it.releaseRefresh.complete(Unit)
            }
            main {
                vm?.controller?.apply {
                    pause()
                    stop()
                    clearMediaItems()
                }
                store.clear()
            }
            providerField.set(graph, original)
            httpField.set(offline, originalHttp)
        }
    }
}
