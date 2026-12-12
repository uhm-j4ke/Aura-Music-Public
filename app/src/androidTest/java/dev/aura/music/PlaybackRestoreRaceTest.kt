@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.content.ComponentName
import android.os.SystemClock
import android.util.Log
import androidx.media3.session.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.*
import dev.aura.music.playback.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** A delayed database read must not resurrect a saved queue over a newer user selection. */
@RunWith(AndroidJUnit4::class)
class PlaybackRestoreRaceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private fun <T> main(block: () -> T): T {
        val value = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { value.set(runCatching(block)) }
        return value.get().getOrThrow()
    }

    @Test
    fun delayedRestoreCannotReplaceANewPlayingQueue() {
        val app = instrumentation.targetContext.applicationContext as AuraApp
        val graph = app.graph
        val original = graph.dao
        val size = 16000 * 2 * 30
        val audio = File(app.cacheDir, "restore-race.wav")
        audio.writeBytes(ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + size); put("WAVEfmt ".toByteArray())
            putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000)
            putShort(2); putShort(16); put("data".toByteArray()); putInt(size)
        }.array())
        val stale = Track("qa-restore-stale", "Saved queue fixture", "Synthetic PCM",
            duration = 30000, source = android.net.Uri.fromFile(audio).toString())
        val fresh = stale.copy(id = "qa-restore-fresh", title = "New user selection")
        runBlocking {
            original.putTracks(listOf(stale, fresh))
            graph.preferences.set("sleepUntil", "0")
            original.snapshot(Snapshot(json = """{"queue":[{"track":"qa-restore-stale","entry":"stale-entry"}],"index":0,"position":9000,"repeat":0,"shuffle":false}"""))
        }
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val returned = CompletableDeferred<Unit>()
        val delayed = object : LibraryDao by original {
            override suspend fun track(id: String): Track? {
                val track = original.track(id)
                if (id == stale.id && !entered.isCompleted) {
                    entered.complete(Unit)
                    withTimeout(90000) { release.await() }
                    returned.complete(Unit)
                }
                return track
            }
        }
        val field = graph.javaClass.getDeclaredField("dao").apply { isAccessible = true }
        var future: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
        try {
            field.set(graph, delayed)
            main {
                future = MediaController.Builder(app,
                    SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
            }
            val player = future!!.get(90, TimeUnit.SECONDS)
            runBlocking { withTimeout(90000) { entered.await() } }
            main {
                player.setMediaItem(fresh.mediaItem("fresh-entry"))
                player.prepare()
                player.play()
            }
            val deadline = SystemClock.elapsedRealtime() + 90000
            while (SystemClock.elapsedRealtime() < deadline && !main { player.isPlaying })
                SystemClock.sleep(100)
            main { assertTrue("New song did not start", player.isPlaying) }
            release.complete(Unit)
            runBlocking { withTimeout(90000) { returned.await() } }
            instrumentation.waitForIdleSync()
            main {
                assertEquals("Saved queue replaced the user's new selection", "fresh-entry",
                    player.currentMediaItem?.mediaId)
                assertEquals(1, player.mediaItemCount)
                assertTrue("Restoration interrupted playback", player.isPlaying)
            }
            main {
                player.pause()
                player.seekTo(7_000L)
            }
            runBlocking {
                withTimeout(10_000L) {
                    while (true) {
                        val json = original.snapshot()?.json?.let(::JSONObject)
                        if (json?.optLong("position") == 7_000L &&
                            json.optJSONArray("queue")?.optJSONObject(0)?.optString("entry") == "fresh-entry"
                        ) break
                        delay(100L)
                    }
                }
            }
            Log.i("AuraPlaybackQA", "PASS delayed restore preserves a newer playing selection")
        } finally {
            release.complete(Unit)
            main {
                future?.let {
                    if (it.isDone && !it.isCancelled) runCatching {
                        it.get().apply { pause(); stop(); clearMediaItems() }
                    }
                    MediaController.releaseFuture(it)
                }
            }
            field.set(graph, original)
        }
    }
}
