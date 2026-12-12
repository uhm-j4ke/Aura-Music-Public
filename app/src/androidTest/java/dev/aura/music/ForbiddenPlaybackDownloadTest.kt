@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.Lifecycle
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Track
import dev.aura.music.playback.PlaybackRecoveryDecision
import dev.aura.music.playback.PlaybackRecoveryAction
import dev.aura.music.playback.RejectedAudioStream
import dev.aura.music.playback.ResolvedPlaybackSource
import dev.aura.music.provider.MusicProvider
import dev.aura.music.provider.Shelf
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ForbiddenPlaybackDownloadTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun onlyConsentDownloadsAndOnlyTheStillSelectedRecordingResumes() {
        val app = instrumentation.targetContext.applicationContext as AuraApp
        val graph = app.graph
        val store = ViewModelStore()
        val offline = main { graph.offline }
        val prefs = runBlocking { graph.preferences.values.first() }
        val originalProvider = graph.provider
        val providerField = graph.javaClass.getDeclaredField("provider").apply { isAccessible = true }
        val httpField = offline.javaClass.getDeclaredField("http").apply { isAccessible = true }
        val originalHttp = httpField.get(offline)
        val originalCatalogue = offline.catalogueClient
        val originalRequirements = main { offline.manager.requirements }
        val prefix = "fixture-${UUID.randomUUID()}"
        val blocked = Track("$prefix-blocked", "403 fixture", "Aura QA")
        val delayed = Track("$prefix-delayed", "Delayed delivery", "Aura QA")
        val other = Track("$prefix-other", "Next recording", "Aura QA")
        val bytes = wave()
        val downloads = AtomicInteger()
        val allowBlockedDownload = AtomicBoolean(false)
        val releaseDelayed = CountDownLatch(1)
        val hasStartedDelayed = CountDownLatch(1)
        val provider = object : MusicProvider by originalProvider {
            override suspend fun home() = emptyList<Shelf>()
            override suspend fun lyrics(track: Track): String? = null
            override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
            override suspend fun resolve(track: Track): ResolvedPlaybackSource {
                if (track.id == blocked.id && !allowBlockedDownload.get()) throw RejectedAudioStream(403)
                return ResolvedPlaybackSource.youtube("https://qa.googlevideo.com/${track.id}", emptyMap(), bytes.size.toLong(), 140)
            }
            override suspend fun resolveForDownload(track: Track) = resolve(track)
            override suspend fun refreshPlayback(
                track: Track, rejectedFormatId: Int?, excludeRejected: Boolean, failedReadOffset: Long?,
                forDownload: Boolean,
            ) = false
        }
        val streaming = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.pathSegments.first() == other.id) rangedAudio(request, bytes)
            else Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(403).message("Fixture stream forbidden").body(ResponseBody.create(null, ByteArray(0))).build()
        }.build()
        val downloading = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            downloads.incrementAndGet()
            if (request.url.pathSegments.first() == delayed.id) {
                hasStartedDelayed.countDown()
                check(releaseDelayed.await(35, TimeUnit.SECONDS))
            }
            rangedAudio(request, bytes)
        }.build()
        var model: MainViewModel? = null
        var activity: ActivityScenario<MainActivity>? = null
        try {
            runBlocking { graph.preferences.setAll(mapOf(ULTRA_LOW_POWER to "false", "wifiOnly" to "false")) }
            await("normal mode and downloads indexed") { graph.ultraLowPower.value == false && offline.manager.isInitialized }
            providerField.set(graph, provider)
            httpField.set(offline, OkHttpDataSource.Factory(streaming))
            offline.catalogueClient = downloading
            activity = ActivityScenario.launch(MainActivity::class.java)
            main {
                offline.manager.requirements = Requirements(0)
                model = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]
            }
            val vm = checkNotNull(model)
            await("controller") { vm.controller != null }
            main { vm.controller!!.apply { stop(); clearMediaItems() }; vm.playQueue(listOf(blocked, other), 0) }
            await("terminal 403 offers a download") { graph.playbackRecoveryOffer.value?.download?.id == blocked.id }
            main {
                val offer = checkNotNull(graph.playbackRecoveryOffer.value)
                graph.playbackRecoveryDecisions.tryEmit(PlaybackRecoveryDecision(offer, PlaybackRecoveryAction.Dismiss))
            }
            await("offer dismissed") { graph.playbackRecoveryOffer.value == null }
            assertEquals(0, downloads.get())
            assertNull(offline.manager.downloadIndex.getDownload(blocked.id))

            main { vm.toggle() }
            await("retry shows another offer") { graph.playbackRecoveryOffer.value?.download?.id == blocked.id }
            val originalQueue = main { vm.queue.map { it.id } }
            main {
                allowBlockedDownload.set(true)
                graph.playbackRecoveryDecisions.tryEmit(PlaybackRecoveryDecision(graph.playbackRecoveryOffer.value!!, PlaybackRecoveryAction.Download))
            }
            await("same recording plays from a complete download") {
                offline.files.completed(blocked.id) != null && vm.current?.id == blocked.id && vm.playing
            }
            assertEquals(originalQueue, main { vm.queue.map { it.id } })

            main { vm.playQueue(listOf(delayed, other), 0) }
            await("second 403 offer") { graph.playbackRecoveryOffer.value?.download?.id == delayed.id }
            main {
                graph.playbackRecoveryDecisions.tryEmit(PlaybackRecoveryDecision(graph.playbackRecoveryOffer.value!!, PlaybackRecoveryAction.Download))
            }
            assertTrue(hasStartedDelayed.await(30, TimeUnit.SECONDS))
            main { vm.next(); vm.controller!!.apply { prepare(); play() } }
            await("different recording selected") { vm.current?.id == other.id && vm.playing }
            releaseDelayed.countDown()
            await("abandoned selection still finishes saving") { offline.files.completed(delayed.id) != null }
            assertEquals(other.id, main { vm.current?.id })

            runBlocking { graph.preferences.set(ULTRA_LOW_POWER, "true") }
            activity.moveToState(Lifecycle.State.CREATED)
            main { vm.setUiActive(false) }
            await("low power pauses downloads without interrupting background audio") {
                graph.ultraLowPower.value == true && offline.manager.downloadsPaused && vm.playing && vm.current?.id == other.id
            }
        } finally {
            releaseDelayed.countDown()
            main { model?.controller?.apply { pause(); stop(); clearMediaItems() }; store.clear() }
            activity?.close()
            runBlocking { graph.preferences.setAll(mapOf(ULTRA_LOW_POWER to (prefs[ULTRA_LOW_POWER] ?: "false"),
                "wifiOnly" to (prefs["wifiOnly"] ?: "true"))) }
            main { offline.manager.requirements = originalRequirements }
            providerField.set(graph, originalProvider)
            httpField.set(offline, originalHttp)
            offline.catalogueClient = originalCatalogue
        }
    }

    private fun <T> main(block: () -> T): T {
        val outcome = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { outcome.set(runCatching(block)) }
        return outcome.get().getOrThrow()
    }

    private fun await(label: String, ready: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 60_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(ready)) return
            SystemClock.sleep(90)
        }
        fail("Timed out: $label")
    }

    private fun wave(): ByteArray {
        val count = 16_000 * 2 * 16
        return ByteBuffer.allocate(44 + count).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(count + 36); put("WAVEfmt ".toByteArray()); putInt(16)
            putShort(1); putShort(1); putInt(16000); putInt(32000); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(count)
            while (hasRemaining()) putShort(0)
        }.array()
    }

    private fun rangedAudio(request: Request, bytes: ByteArray): Response {
        val range = Regex("bytes=(\\d+)-(\\d*)").matchEntire(request.header("Range").orEmpty())
        val start = range?.groupValues?.get(1)?.toInt() ?: 0
        val end = (range?.groupValues?.get(2)?.toIntOrNull() ?: bytes.lastIndex).coerceAtMost(bytes.lastIndex)
        return Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (range == null) 200 else 206)
            .message("Synthetic audio").header("Content-Type", "audio/wav")
            .header("Content-Range", "bytes $start-$end/${bytes.size}")
            .body(ResponseBody.create(null, bytes.copyOfRange(start, end + 1))).build()
    }
}
