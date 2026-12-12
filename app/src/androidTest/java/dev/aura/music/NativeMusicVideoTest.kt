package dev.aura.music

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.playback.ResolvedPlaybackSource
import dev.aura.music.provider.MusicVideoStreams
import dev.aura.music.ui.ImmersiveMusicVideo
import dev.aura.music.ui.NativeMusicVideo
import dev.aura.music.ui.NativeVideoController
import dev.aura.music.ui.NativeVideoMedia
import dev.aura.music.ui.VideoPlayback
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class NativeMusicVideoTest {
    @Test fun mergedLocalTrackStartsAtTheMusicTimestampAndSurvivesForcedLandscape() {
        val runner = InstrumentationRegistry.getInstrumentation()
        val context = runner.targetContext
        val dir = File(context.cacheDir, "native-video-test").apply { mkdirs() }
        fun source(name: String): ResolvedPlaybackSource {
            val file = File(dir, name)
            runner.context.assets.open("native-video/$name").use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            return ResolvedPlaybackSource(file.toURI().toString())
        }

        val streams = MusicVideoStreams(source("picture.mp4"), source("sound.m4a"))
        val controller = NativeVideoController()
        val snapshot = AtomicReference(VideoPlayback())
        val orientation = AtomicInteger(Configuration.ORIENTATION_UNDEFINED)
        val fullscreen = mutableStateOf(false)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { activity ->
                activity.onActivity {
                    it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    it.setContent {
                        val layoutOrientation = LocalConfiguration.current.orientation
                        SideEffect { orientation.set(layoutOrientation) }
                        if (fullscreen.value) ImmersiveMusicVideo(forceLandscape = true)
                        NativeMusicVideo(2_000L, autoplay = false, controller,
                            resolve = { NativeVideoMedia.source(context, streams) },
                            onPlayback = snapshot::set)
                    }
                }
                await("first native frame") {
                    val state = snapshot.get()
                    state.ready && !state.playing && state.positionMs in 1_950L..2_100L &&
                        orientation.get() == Configuration.ORIENTATION_PORTRAIT
                }
                val screen = runner.uiAutomation.takeScreenshot()
                assertNotNull(screen)
                val left = screen.getPixel(screen.width / 4, screen.height / 2)
                val right = screen.getPixel(screen.width * 3 / 4, screen.height / 2)
                assertTrue("Expected a red video frame", Color.red(left) > 160 && Color.green(left) < 80)
                assertTrue("Expected a green video frame", Color.green(right) > 160 && Color.red(right) < 80)
                screen.recycle()
                val player = AtomicReference<androidx.media3.common.Player>()
                runner.runOnMainSync {
                    player.set(controller.player)
                    assertNotNull(player.get())
                    fullscreen.value = true
                }
                await("fullscreen rotates the video to landscape") {
                    orientation.get() == Configuration.ORIENTATION_LANDSCAPE
                }
                runner.runOnMainSync {
                    assertSame(player.get(), controller.player)
                    assertTrue(controller.player!!.currentPosition in 1_950L..2_100L)
                    fullscreen.value = false
                }
                await("leaving fullscreen restores the previous orientation") {
                    orientation.get() == Configuration.ORIENTATION_PORTRAIT
                }
                runner.runOnMainSync { assertSame(player.get(), controller.player) }
                runner.runOnMainSync { controller.seek(4_000L) }
                await("video seek") { snapshot.get().positionMs in 3_750L..6_000L }
                runner.runOnMainSync { controller.play() }
                await("video play") { snapshot.get().playing }
                runner.runOnMainSync { controller.pause() }
                await("video pause") { !snapshot.get().playing }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun await(message: String, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 20_000
        while (!condition() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(80)
        assertTrue(message, condition())
    }
}
