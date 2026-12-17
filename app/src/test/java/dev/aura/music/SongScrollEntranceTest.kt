package dev.aura.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.HtmlReportWriter
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.*
import java.io.File
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SongScrollEntranceTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5,
        // Compare rendered input states directly instead of matching every frame to a recording.
        snapshotHandler = HtmlReportWriter(rootDirectory = File("build/reports/paparazzi/scroll-motion"),
            maxPercentDifference = .01),
    )

    @Test fun songsExpandBehindTheDockBeforeTheyClearIt() {
        val dock = 82.dp
        val bottom = 411f - scrollRevealOcclusion(dock, wide = true).value
        val top = 411f - dock.value
        fun reveal(y: Float) = scrollSongReveal(unobscuredSongHeight(y, y + 56f, bottom), 56)
        assertEquals(0f, reveal(bottom), 0f)
        assertEquals(.5f, reveal(bottom - 25.2f), .01f)
        assertEquals(1f, reveal(top), 0f)
        assertEquals(0.dp, scrollRevealOcclusion(0.dp, true))
        assertEquals(132.dp, scrollRevealOcclusion(160.dp, false))
    }

    @Test fun openingIsBoundedAndTheScrollSwitchEnablesScrollMotion() {
        assertEquals(0f, scrollSongReveal(0f, 80), 0f)
        assertTrue(scrollSongReveal(24f, 80) < scrollSongReveal(48f, 80))
        assertEquals(1f, scrollSongReveal(80f, 80), 0f)
        assertEquals(30f, unobscuredSongHeight(540f, 620f, 570f), 0f)
        assertEquals(0f, unobscuredSongHeight(580f, 660f, 570f), 0f)
        assertTrue(songStaggerDelay(180f, 60, 22) > songStaggerDelay(60f, 60, 22))
        assertEquals(88, songStaggerDelay(620f, 60, 22))
        assertEquals(88, songStaggerDelay(160_000f, 60, 22))
        assertTrue(songOpeningWindow(100, 170))
        assertFalse(songOpeningWindow(100, 1_000))
        assertFalse(scrollStaggerEnabled(emptyMap()))
        assertFalse(scrollStaggerEnabled(mapOf(SCROLL_STAGGERED_ENTRANCES to "false")))
        assertTrue(scrollStaggerEnabled(mapOf(SCROLL_STAGGERED_ENTRANCES to "true")))
    }

    @Test fun aLateRowHoldsItsRevealAndReversesWithTheList() {
        val view = ComposeView(paparazzi.context)
        val state = LazyListState(20)
        var partial = 0
        var held = 0
        var deeper = 0
        var reversed = 0
        view.setContent {
            val density = LocalDensity.current
            val sampleY = with(density) { 209.dp.roundToPx() }
            MaterialTheme {
                CompositionLocalProvider(
                    LocalInterfaceMotion provides true,
                    LocalStaggeredEntrances provides true,
                    LocalScrollStaggeredEntrances provides true,
                    LocalMotionStyle provides MotionStyle.Springy,
                ) {
                    BoxWithConstraints(Modifier.fillMaxSize().background(Color.White)) {
                        SongEntrances("test-playlist", isScrolling = { state.isScrollInProgress },
                            bottomOcclusion = maxHeight - 216.dp) {
                            LazyColumn(Modifier.fillMaxWidth().height(272.dp), state = state) {
                                items((0 until 50).toList(), key = { it }) { row ->
                                    SongEntranceItem(row) {
                                        Box(Modifier.fillMaxWidth().height(72.dp).background(Color(0xffc72046)))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(140)
                state.scrollToItem(20, with(density) { 32.dp.roundToPx() })
                delay(130)
                partial = channelAt(view, sampleY)
                delay(180)
                held = channelAt(view, sampleY)
                state.scrollToItem(20, with(density) { 62.dp.roundToPx() })
                delay(130)
                deeper = channelAt(view, sampleY)
                state.scrollToItem(20, with(density) { 32.dp.roundToPx() })
                delay(130)
                reversed = channelAt(view, sampleY)
            }
        }
        paparazzi.gif(view, start = 0, end = 940, fps = 20)
        assertTrue("A barely visible row is lighter than the same row revealed farther: $partial, $deeper",
            partial > deeper + 4)
        assertEquals("A held list keeps the same transition frame", partial, held)
        assertEquals("Returning to the same offset reproduces the frame", partial, reversed)
    }

    @Test fun fastScrollingDoesNotQueueALateEntranceWhenScrollMotionIsOff() {
        val view = ComposeView(paparazzi.context)
        val state = LazyListState()
        val samples = mutableListOf<Int>()
        view.setContent {
            val sampleY = with(LocalDensity.current) { 108.dp.roundToPx() }
            MaterialTheme {
                CompositionLocalProvider(LocalInterfaceMotion provides true, LocalStaggeredEntrances provides true,
                    LocalScrollStaggeredEntrances provides false) {
                    SongEntrances("long-playlist", isScrolling = { state.isScrollInProgress }) {
                        LazyColumn(Modifier.fillMaxWidth().height(216.dp), state = state) {
                            items((0 until 80).toList(), key = { it }) { row ->
                                SongEntranceItem(row) {
                                    Box(Modifier.fillMaxWidth().height(72.dp).background(Color(0xffc72046)))
                                }
                            }
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(170)
                state.scrollToItem(50)
                repeat(12) {
                    delay(50)
                    samples.add(channelAt(view, sampleY))
                }
            }
        }
        paparazzi.gif(view, start = 0, end = 1_400, fps = 25)
        assertEquals(12, samples.size)
        assertEquals("Newly visible rows are fully visible on the first sampled frame and stay there", setOf(32), samples.toSet())
    }

    @Test fun pulseButtonsPopAgainWhenTheSectionChanges() {
        val view = ComposeView(paparazzi.context)
        var before = 0
        var entering = 0
        var after = 0
        view.setContent {
            val sampleY = with(LocalDensity.current) { 63.dp.roundToPx() }
            var section by remember { mutableStateOf("Home") }
            MaterialTheme {
                CompositionLocalProvider(
                    LocalPulseInterface provides true,
                    LocalInterfaceMotion provides true,
                    LocalStaggeredEntrances provides false,
                    LocalMotionStyle provides MotionStyle.Springy,
                ) {
                    Box(Modifier.fillMaxSize().background(Color.White).padding(top = 34.dp)) {
                        PulseSectionButtons(section) {
                            BrowseButton("Open section", {}, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(500)
                before = channelAt(view, sampleY, xFactor = .27f)
                section = "Library"
                repeat(9) {
                    delay(30)
                    entering = maxOf(entering, channelAt(view, sampleY, xFactor = .27f))
                }
                delay(320)
                after = channelAt(view, sampleY, xFactor = .27f)
            }
        }
        paparazzi.gif(view, start = 0, end = 1220, fps = 25)
        assertTrue("The button is visibly faded while entering: $before, $entering", entering > before + 12)
        assertEquals("The button settles at the original position and colour", before, after)
    }

    private fun channelAt(view: ComposeView, y: Int, xFactor: Float = .5f): Int {
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(image))
        return AndroidColor.green(image.getPixel((view.width * xFactor).toInt(), y)).also { image.recycle() }
    }
}
