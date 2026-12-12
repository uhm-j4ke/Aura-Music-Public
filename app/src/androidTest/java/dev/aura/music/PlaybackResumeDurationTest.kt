@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.content.ComponentName
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Snapshot
import dev.aura.music.data.Track
import dev.aura.music.playback.PlaybackService
import dev.aura.music.playback.displayedPlaybackDuration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackResumeDurationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun <T> main(block: () -> T): T {
        val value = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { value.set(runCatching(block)) }
        return value.get().getOrThrow()
    }

    @Test fun restoredPausedProgressUsesTheSavedDurationBeforePreparing() {
        val app = instrumentation.targetContext.applicationContext as AuraApp
        val graph = app.graph
        val original = runBlocking { graph.dao.snapshot() }
        val track = Track("qa-progress-saved", "Resume progress fixture", "Test artist")
        val seed = Snapshot(json = """{"queue":[{"track":"qa-progress-saved","entry":"saved-progress"}],"index":0,"position":120000,"duration":240000,"repeat":0,"shuffle":false}""")
        runBlocking { graph.dao.putTracks(listOf(track)) }
        val controllerFuture = main {
            graph.savePlaybackCheckpoint(seed)
            MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        }
        try {
            val player = controllerFuture.get(60, TimeUnit.SECONDS)
            val until = SystemClock.elapsedRealtime() + 20_000L
            while (SystemClock.elapsedRealtime() < until && main { player.currentMediaItem?.mediaId != "saved-progress" }) {
                SystemClock.sleep(50)
            }
            main {
                assertEquals("saved-progress", player.currentMediaItem?.mediaId)
                assertEquals(Player.STATE_IDLE, player.playbackState)
                assertFalse(player.isPlaying)
                assertEquals(120_000L, player.currentPosition)
                assertEquals(240_000L, displayedPlaybackDuration(player.duration, player.currentMediaItem?.mediaMetadata?.durationMs))
            }
        } finally {
            main {
                if (controllerFuture.isDone && !controllerFuture.isCancelled) {
                    runCatching { controllerFuture.get().clearMediaItems() }
                }
                MediaController.releaseFuture(controllerFuture)
                if (original != null) graph.savePlaybackCheckpoint(original)
            }
        }
    }

}
