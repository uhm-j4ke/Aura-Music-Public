package dev.aura.music

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import dev.aura.music.data.Track
import dev.aura.music.ui.*
import org.junit.Rule
import org.junit.Test

private val track = Track("portrait", "Amber Skies", "Mira Cole")

class MusicVideoScreenshots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, appCompatEnabled = false)

    @Test fun allVideoPresets() {
        for (layout in PlayerLayout.available) paparazzi.snapshot("video-${layout.label.lowercase()}") {
            VideoScreenFixture(layout)
        }
    }
}

class MusicVideoLandscapeScreenshots {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 932, screenHeight = 432, density = Density.MEDIUM,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar.Fullscreen", appCompatEnabled = false,
    )

    @Test fun fullScreenLandscape() = paparazzi.snapshot("video-fullscreen-landscape") {
        VideoScreenFixture(PlayerLayout.Pulse, landscape = true)
    }

    @Test fun landscapePresetsAndHiddenControls() {
        for (layout in PlayerLayout.available.filterNot { it == PlayerLayout.Pulse }) {
            paparazzi.snapshot("video-landscape-${layout.label.lowercase()}") { VideoScreenFixture(layout, landscape = true) }
        }
        paparazzi.snapshot("video-landscape-hidden") {
            VideoScreenFixture(PlayerLayout.Pulse, landscape = true, controlsVisible = false)
        }
    }
}

@Composable
private fun VideoScreenFixture(layout: PlayerLayout, landscape: Boolean = false, controlsVisible: Boolean = true) {
    val controls = playerControlsStyle(layout, motion = false)
    val cover = playerLook(Color(0xFF5F3A70), listOf(Color(0xFF75549F), Color(0xFFBC664F)))
    val look = playerPresetLook(cover, layout, false, false, controls.classicShroud)
    MaterialTheme(colorScheme = when (layout) {
        PlayerLayout.Spotify -> spotifyColorScheme(cover)
        PlayerLayout.Ember -> emberColorScheme(cover)
        else -> browsingColorScheme(cover)
    }) {
        PlayerInterface(controls, if (landscape) Color.White else look.foreground) {
            val video = VideoPlayback(ready = true, playing = true, positionMs = 82_000L, durationMs = 235_000L)
            if (landscape) LandscapeVideoScreen(track, video, controlsVisible, fullscreen = true,
                settingsOpen = false, speed = 1f, onReveal = {}, onBack = {}, onMusic = {}, onFullscreen = {},
                onSettings = {}, onSpeed = {}, onToggle = {}, onSeek = {}, onSeeking = {},
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Box(Modifier.aspectRatio(16f / 9f)) { DemoVideoFrame() }
                }
            } else {
                Box(Modifier.fillMaxSize().background(look.background)) {
                    Box(Modifier.fillMaxSize().padding(top = musicVideoHeaderHeight)) {
                        PlayerMainScreen(PlayerViewState(track, playing = true, position = video.positionMs,
                            duration = video.durationMs, currentLyric = "The sky holds on to the light"),
                            look, PlayerActions(), motion = false, showHeader = false,
                            video = { PortraitVideoFrame(video.ready, {}) { DemoVideoFrame() } })
                    }
                    MusicVideoPlayerHeader(true, {}, {}, {}, {})
                }
            }
        }
    }
}

@Composable
private fun DemoVideoFrame() {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF17122E), Color(0xFF653C71), Color(0xFFE39A76))))
        drawCircle(Color(0xFFFFD9A3), size.minDimension * .15f, Offset(size.width * .67f, size.height * .47f))
        val silhouettes = listOf(
            Color(0xFF49304C) to listOf(.76f, .69f, .73f, .59f, .66f, .57f, .64f, .50f, .69f, .62f),
            Color(0xFF26243E) to listOf(.78f, .73f, .67f, .76f, .69f, .79f, .71f, .76f, .68f, .75f),
            Color(0xFF181F38) to listOf(.86f, .81f, .88f, .85f, .91f, .84f, .88f, .81f, .87f, .80f),
        )
        for ((color, points) in silhouettes) {
            val ridge = Path().apply {
                moveTo(0f, points.first() * size.height)
                points.forEachIndexed { index, point -> lineTo(size.width * index / points.lastIndex, size.height * point) }
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(ridge, color)
        }
    }
}
