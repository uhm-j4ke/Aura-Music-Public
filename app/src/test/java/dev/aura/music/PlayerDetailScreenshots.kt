package dev.aura.music

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.*
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.Track
import dev.aura.music.importing.LyricLine
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class PlayerDetailScreenshots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    private val tracks = listOf(
        Track("amber", "Amber Skies", "Mira Cole", artwork = "fixture:amber"),
        Track("bloom", "Everything in Bloom", "Nova Lane", artwork = "fixture:bloom"),
        Track("dawn", "Before Dawn", "The North Coast", artwork = "fixture:dawn"),
    )
    private val covers = mapOf(
        "fixture:amber" to Color(0xFFE08F77), "fixture:bloom" to Color(0xFF887EE3), "fixture:dawn" to Color(0xFF4A90CA),
    )

    @Test fun queuesMatchEachPlayer() {
        for (layout in PlayerLayout.available) paparazzi.snapshot("queue-${layout.label.lowercase()}") {
            PlayerDetailFixture(layout) {
                UpcomingQueuePanel(QueueEntry("current", tracks.first()),
                    tracks.drop(1).map { QueueEntry(it.id, it) }, true, 0, {}, {}, {}, {}, { _, _ -> }, { _, _ -> },
                    priorityIds = setOf("bloom"), onSavePlaylist = {})
            }
        }
    }

    @Test fun lyricsMatchEachPlayer() {
        val lines = listOf(
            LyricLine(0L, "Let down the light"),
            LyricLine(3000L, "And watch the colour come alive"),
            LyricLine(8000L, "The city falls into a hush"),
            LyricLine(12000L, "A little light we get to keep"),
            LyricLine(20000L, "There is a rhythm in the quiet"),
        )
        for (layout in PlayerLayout.available) paparazzi.snapshot("lyrics-${layout.label.lowercase()}") {
            PlayerDetailFixture(layout) { ink ->
                LyricsPanel(lines, 3350, "LRCLIB", ink, true, false)
            }
        }
    }

    @Test fun pulseRedistributesButtonsWithoutShiftingTheirBaseline() {
        val bounds = mutableMapOf<Int, Rect>()
        var proved = false
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                var playing by remember { mutableStateOf(true) }
                MaterialTheme {
                    CompositionLocalProvider(LocalInterfaceMotion provides true) {
                        Box(Modifier.fillMaxSize().background(Color(0xFFF4EAF9)), contentAlignment = Alignment.Center) {
                            PlayerTransportRow(Modifier.width(340.dp), 84.dp, 53.dp, 112.dp, playing, 72.dp) { side, center ->
                                repeat(5) { i ->
                                    Box(Modifier.size(if (i == 2) center else side, 48.dp)
                                        .onGloballyPositioned { bounds[i] = it.boundsInRoot() }
                                        .background(if (i == 2) PulsePlum else PulsePeriwinkle))
                                }
                            }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    delay(220)
                    val expanded = bounds.toMap()
                    playing = false
                    delay(540)
                    val collapsed = bounds.toMap()
                    assertTrue(collapsed.getValue(2).width < expanded.getValue(2).width)
                    assertTrue(collapsed.getValue(1).center.x > expanded.getValue(1).center.x)
                    assertTrue(collapsed.getValue(3).center.x < expanded.getValue(3).center.x)
                    for (i in 0..4) assertTrue(abs(collapsed.getValue(i).center.y - expanded.getValue(i).center.y) < 1f)
                    for (row in listOf(expanded, collapsed)) for (i in 0..3)
                        assertTrue(row.getValue(i + 1).left - row.getValue(i).right >= 4f)
                    proved = true
                }
            }
        }
        paparazzi.gif(view, name = "pulse-transport-spacing", start = 0, end = 1100, fps = 20)
        assertTrue(proved)
    }

    @Test fun transportWidthBudgetLeavesGapsInNarrowWindows() {
        for (width in listOf(242.dp, 264.dp, 272.dp, 350.dp, 530.dp)) {
            val measured = playerTransportWidths(width, 53.dp, 112.dp)
            val free = width - measured.side * 4 - measured.center
            assertTrue(free >= if (width >= 264.dp) 24.dp else 12.dp)
            assertTrue(measured.center >= 48.dp)
        }
    }

    @Test fun pulseSeekTrackOnlyDrawsStaticColourAheadOfPlayhead() {
        val width = 240
        val height = 24
        val image = ImageBitmap(width, height)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
            drawPulseWave(value = 0.6f, phase = 0.25f, ink = Color.Black)
        }
        val pixels = IntArray(width * height)
        image.readPixels(pixels)
        assertTrue(pixels.withIndex().any { (index, pixel) ->
            index % width > 154 && Color(pixel).alpha > 0.5f
        })
        assertTrue(pixels.withIndex().any { (index, pixel) ->
            index % width in 10..130 && Color(pixel).alpha > 0.8f
        })
        assertTrue(pixels.withIndex().none { (index, pixel) ->
            val colour = Color(pixel)
            index % width in 10..130 && colour.alpha > 0.3f && colour.green > 0.4f
        })
    }

    @Composable private fun PlayerDetailFixture(layout: PlayerLayout, content: @Composable (Color) -> Unit) {
        val look = playerPresetLook(playerLook(Color(0xFFE4C8E7)), layout, full = false,
            light = layout != PlayerLayout.Spotify && layout != PlayerLayout.Ember)
        val colorScheme = when (layout) {
            PlayerLayout.Spotify -> spotifyColorScheme(look)
            PlayerLayout.Ember -> emberColorScheme(look)
            else -> browsingColorScheme(look)
        }
        MaterialTheme(colorScheme = colorScheme) {
            PlayerInterface(playerControlsStyle(layout, motion = false), look.foreground) {
                CompositionLocalProvider(
                    LocalArtworkPreview provides { url, modifier -> Box(modifier.background(covers[url] ?: Color.Gray)) },
                    LocalSoftenedArtworkPreview provides { url ->
                        covers[url]?.let { color -> Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
                            .apply { eraseColor(color.toArgb()) } }
                    },
                ) {
                    Box(Modifier.fillMaxSize().background(look.background).padding(20.dp)) { content(look.foreground) }
                }
            }
        }
    }
}
