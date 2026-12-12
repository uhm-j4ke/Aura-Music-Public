@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.content.*
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.Player
import androidx.media3.session.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Track
import dev.aura.music.playback.mediaItem
import java.io.File
import java.nio.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Disposable fixture for adb gesture review. Never run against the user's phone/library. */
@RunWith(AndroidJUnit4::class)
class PlaybackGestureFixtureTest {
    @Test
    fun seedIsolatedEmulatorQueueForHandleDragReview() {
        assertTrue(
            "Emulator fixture only",
            Build.FINGERPRINT.contains("generic") || Build.MODEL.contains("Android SDK"),
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as AuraApp
        val audio = File(app.cacheDir, "gesture-fixture.wav")
        val size = 16000 * 2 * 10
        audio.writeBytes(
            ByteBuffer.allocate(44 + size)
                .order(ByteOrder.LITTLE_ENDIAN)
                .apply {
                    put("RIFF".toByteArray())
                    putInt(36 + size)
                    put("WAVEfmt ".toByteArray())
                    putInt(16)
                    putShort(1)
                    putShort(1)
                    putInt(16000)
                    putInt(32000)
                    putShort(2)
                    putShort(16)
                    put("data".toByteArray())
                    putInt(size)
                }
                .array()
        )
        val tracks =
            (1..45).map {
                Track(
                    "qa-gesture-$it",
                    "QA queued ${it.toString().padStart(2, '0')}",
                    "Gesture fixture",
                    duration = 10000,
                    source = android.net.Uri.fromFile(audio).toString(),
                )
            }
        runBlocking {
            app.graph.dao.putTracks(tracks)
            app.graph.preferences.set("sleepUntil", "0")
        }
        var future: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
        instrumentation.runOnMainSync {
            future =
                MediaController.Builder(
                        app,
                        SessionToken(
                            app,
                            ComponentName(app, dev.aura.music.playback.PlaybackService::class.java),
                        ),
                    )
                    .buildAsync()
        }
        val controller = future!!.get(90, TimeUnit.SECONDS)
        instrumentation.runOnMainSync {
            controller.pause()
            controller.stop()
            controller.shuffleModeEnabled = false
            controller.repeatMode = Player.REPEAT_MODE_OFF
            controller.setMediaItems(tracks.map { it.mediaItem() }, 0, 0)
        }
        val deadline = SystemClock.elapsedRealtime() + 30000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (runBlocking { app.graph.dao.snapshot()?.json?.contains("qa-gesture-45") == true })
                break
            SystemClock.sleep(200)
        }
        assertTrue(
            runBlocking { app.graph.dao.snapshot()?.json?.contains("qa-gesture-45") == true }
        )
        instrumentation.runOnMainSync {
            app.startActivity(
                Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
        SystemClock.sleep(1500)
        instrumentation.runOnMainSync { MediaController.releaseFuture(future!!) }
    }
}
