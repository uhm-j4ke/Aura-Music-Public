package dev.aura.music

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.HtmlReportWriter
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import dev.aura.music.data.Track
import dev.aura.music.ui.*
import java.io.File
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class S23ScrollTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 720, screenHeight = 1544, xdpi = 280, ydpi = 280,
            density = Density.create(280), softButtons = false),
        theme = "android:Theme.Material.NoActionBar.Fullscreen",
        appCompatEnabled = false, useDeviceResolution = true,
        snapshotHandler = HtmlReportWriter(rootDirectory = File("build/reports/paparazzi/s23-scroll"),
            maxPercentDifference = .01),
    )

    // Each animation gets its own Paparazzi playback clock.
    @Test fun pulse() = scrollBothDirections(InterfaceStyle.Pulse)
    @Test fun classic() = scrollBothDirections(InterfaceStyle.Classic)
    @Test fun spotify() = scrollBothDirections(InterfaceStyle.Spotify)
    @Test fun ember() = scrollBothDirections(InterfaceStyle.Ember)

    private fun scrollBothDirections(style: InterfaceStyle) {
        val view = ComposeView(paparazzi.context)
        val state = LazyListState(10, 35) // 20 dp of the first 72 dp row obscured.
        val light = usesLightTheme(mapOf("interfaceStyle" to style.label))
        val look = appInterfaceLook(style, null, light, false)
        val samples = mutableListOf<Pair<Int, Int>>()
        val track = Track("song", "Amber Skies", "Mira Cole")
        view.setContent {
            val density = LocalDensity.current
            val clearance = 160.dp
            val scheme = when (style) {
                InterfaceStyle.Spotify -> spotifyColorScheme(look)
                InterfaceStyle.Pulse -> pulseColorScheme(look)
                InterfaceStyle.Ember -> emberColorScheme(look)
                else -> browsingColorScheme(look)
            }
            MaterialTheme(colorScheme = scheme) {
                CompositionLocalProvider(
                    LocalContentColor provides look.foreground,
                    LocalNavigationActive provides true,
                    LocalInterfaceMotion provides true,
                    LocalStaggeredEntrances provides false,
                    LocalScrollStaggeredEntrances provides true,
                    LocalClassicInterface provides (style == InterfaceStyle.Classic),
                    LocalPulseInterface provides (style == InterfaceStyle.Pulse),
                    LocalSpotifyStyle provides (style == InterfaceStyle.Spotify),
                    LocalEmberInterface provides (style == InterfaceStyle.Ember),
                    LocalExpressiveInterface provides (style == InterfaceStyle.Pulse || style == InterfaceStyle.Spotify),
                    LocalUniqueInterface provides (style == InterfaceStyle.Pulse || style == InterfaceStyle.Spotify),
                    LocalArtworkPreview provides { _, modifier -> Box(modifier.background(scheme.primary)) },
                ) {
                    Box(Modifier.fillMaxSize().background(look.background)) {
                        SongEntrances("scroll", isScrolling = { state.isScrollInProgress },
                            bottomOcclusion = clearance, atBeginning = { false }) {
                            LazyColumn(Modifier.fillMaxSize(), state = state) {
                                items(40, key = { it }) { i ->
                                    SongEntranceItem(i) {
                                        Row(Modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
                                            // A solid marker inside the same animated layer permits colour sampling.
                                            Box(Modifier.width(26.dp).fillMaxHeight().background(look.foreground))
                                            CompositionLocalProvider(LocalScrollStaggeredEntrances provides false) {
                                                SongRow(track.copy(id = "$i", title = "Song $i • Amber Skies"),
                                                    modifier = Modifier.padding(horizontal = 8.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(clearance)
                            .background(look.background), contentAlignment = Alignment.BottomCenter) {
                            FloatingPlaybackDock(track, false, 61000, 180000, "Library", look, false,
                                {}, {}, {}, {}, Modifier.padding(bottom = 14.dp))
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                fun sample() {
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(bitmap))
                    val dockTop = view.height - with(density) { clearance.roundToPx() }
                    fun contrast(y: Int): Int {
                        val channel = android.graphics.Color.green(bitmap.getPixel(34, y))
                        return if (light) 255 - channel else channel
                    }
                    samples += contrast(7) to contrast(dockTop - 7)
                    bitmap.recycle()
                }
                val distance = with(density) { 104.dp.toPx() }
                delay(400)
                sample()
                state.animateScrollBy(distance, tween(320, easing = LinearEasing))
                delay(400)
                sample()
                state.animateScrollBy(-distance, tween(320, easing = LinearEasing))
                delay(400)
                sample()
            }
        }
        paparazzi.gif(view, name = style.name, start = 0, end = 2350, fps = 12)
        assertEquals("${style.label} completed both scrolls", 3, samples.size)
        assertTrue("${style.label} top edge faded: $samples", samples[0].first > samples[1].first + 4)
        assertTrue("${style.label} bottom edge revealed: $samples", samples[1].second > samples[0].second + 4)
        assertEquals("${style.label} reverse scroll restored both edges", samples[0], samples[2])
    }
}
