package dev.aura.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.ComposeView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.analytics.Listen
import dev.aura.music.analytics.ListeningTrack
import dev.aura.music.analytics.ListeningWeek
import dev.aura.music.analytics.summarizeListening
import dev.aura.music.ui.LocalInterfaceMotion
import dev.aura.music.ui.WeeklyRecap
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.delay
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

class RecapVerticalSwipeTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun swipingUpMovesToTheNextStory() {
        val view = ComposeView(paparazzi.context)
        val zone = ZoneId.of("UTC")
        val week = ListeningWeek(LocalDate.of(2026, 11, 23))
        val track = ListeningTrack("sample", "Afterglow", "Mira Vale", "Night Windows", null)
        val summary = summarizeListening(listOf(Listen("listen", track, week.start(zone), 167_000)), zone)
        var initial = Color.TRANSPARENT
        var final = Color.TRANSPARENT
        var beforeSwipe = emptyList<Int>()
        var paused = emptyList<Int>()
        var stillPaused = emptyList<Int>()
        view.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInterfaceMotion provides true) {
                    WeeklyRecap(summary, week, emptyMap(), yearsLoading = false, canLoadYears = false,
                        onLoadYears = {}, onClose = {})
                }
                LaunchedEffect(Unit) {
                    delay(290)
                    initial = storyCorner(view)
                    beforeSwipe = storyBands(view)
                    val down = SystemClock.uptimeMillis()
                    fun event(action: Int, y: Float) {
                        val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, view.width * .51f, view.height * y, 0)
                        try { view.dispatchTouchEvent(e) } finally { e.recycle() }
                    }
                    event(MotionEvent.ACTION_DOWN, .79f)
                    delay(60)
                    event(MotionEvent.ACTION_MOVE, .58f)
                    delay(65)
                    event(MotionEvent.ACTION_MOVE, .42f)
                    delay(100)
                    paused = storyBands(view)
                    delay(180)
                    stillPaused = storyBands(view)
                    event(MotionEvent.ACTION_MOVE, .29f)
                    delay(65)
                    event(MotionEvent.ACTION_MOVE, .15f)
                    delay(35)
                    event(MotionEvent.ACTION_UP, .15f)
                    delay(650)
                    final = storyCorner(view)
                }
            }
        }
        paparazzi.gif(view, start = 0, end = 1900, fps = 15)
        assertTrue("Overview is violet", Color.blue(initial) > Color.red(initial))
        assertTrue("A held swipe blends away from the initial palette", paused.isNotEmpty() && paused != beforeSwipe)
        assertTrue("The backdrop has no hard colour edge at the page crossing", paused.zipWithNext().all { (a, b) ->
            maxOf(abs(Color.red(a) - Color.red(b)), abs(Color.green(a) - Color.green(b)),
                abs(Color.blue(a) - Color.blue(b))) < 20
        })
        assertEquals("Holding the swipe holds the background bloom and colour blend", paused, stillPaused)
        assertTrue("Upward swipe reaches the berry On Repeat card", Color.red(final) > Color.blue(final))
    }

    private fun storyCorner(view: ComposeView): Int {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        return bmp.getPixel(3, 3).also { bmp.recycle() }
    }

    private fun storyBands(view: ComposeView): List<Int> {
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        return (16..94 step 2).map { bmp.getPixel(3, view.height * it / 100) }
            .also { bmp.recycle() }
    }
}
