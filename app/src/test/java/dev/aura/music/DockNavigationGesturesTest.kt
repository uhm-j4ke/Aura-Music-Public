package dev.aura.music

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.LayoutDirection
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.UniqueNavigation
import dev.aura.music.ui.LocalDockColours
import dev.aura.music.ui.DockColours
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class DockNavigationGesturesTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun tapHoldDragReleaseAndCancel() = verifyGestures(LayoutDirection.Ltr, motion = true)

    @Test fun nearestTabFollowsRtlWithReducedMotion() = verifyGestures(LayoutDirection.Rtl, motion = false)

    @Test fun darkDockWithWhiteSelection() = verifyGestures(LayoutDirection.Ltr, motion = true, custom = true)

    private fun verifyGestures(direction: LayoutDirection, motion: Boolean, custom: Boolean = false) {
        var bounds = Rect.Zero
        var downTime = 0L
        var checked = false
        val visited = mutableListOf<String>()
        val view = ComposeView(paparazzi.context)
        fun touch(action: Int, fraction: Float) {
            val now = SystemClock.uptimeMillis()
            if (action == MotionEvent.ACTION_DOWN) downTime = now
            val fromLeft = if (direction == LayoutDirection.Ltr) fraction else 1f - fraction
            val event = MotionEvent.obtain(downTime, now, action, bounds.left + bounds.width * fromLeft, bounds.center.y, 0)
            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
        }
        view.setContent {
            val hold = LocalViewConfiguration.current.longPressTimeoutMillis + 150
            var selected by remember { mutableStateOf("Home") }
            MaterialTheme {
                CompositionLocalProvider(LocalContentColor provides Color.White, LocalLayoutDirection provides direction,
                    LocalDockColours provides if (custom) DockColours(Color(0xFF161D20), Color.White) else DockColours()) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF161D20)), contentAlignment = Alignment.BottomCenter) {
                        UniqueNavigation(
                            selected, { destination -> visited += destination; selected = destination },
                            Modifier.onGloballyPositioned { bounds = it.boundsInRoot() }, motion,
                        )
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(200)
                assertTrue("Navigation has a measured touch area", !bounds.isEmpty)
                touch(MotionEvent.ACTION_DOWN, .5f)
                delay(90)
                touch(MotionEvent.ACTION_UP, .5f)
                delay(400)
                assertEquals(listOf("Search"), visited)

                touch(MotionEvent.ACTION_DOWN, .5f)
                delay(hold)
                assertEquals("Holding doesn't navigate", listOf("Search"), visited)
                touch(MotionEvent.ACTION_MOVE, .68f)
                delay(180)
                touch(MotionEvent.ACTION_MOVE, .78f)
                delay(160)
                assertEquals("Dragging previews the destination until lift", listOf("Search"), visited)
                touch(MotionEvent.ACTION_UP, .78f)
                delay(400)
                assertEquals(listOf("Search", "Library"), visited)

                touch(MotionEvent.ACTION_DOWN, .78f)
                delay(hold)
                touch(MotionEvent.ACTION_MOVE, .18f)
                delay(100)
                touch(MotionEvent.ACTION_CANCEL, .18f)
                delay(400)
                assertEquals("A cancelled drag stays on the selected tab", listOf("Search", "Library"), visited)

                touch(MotionEvent.ACTION_DOWN, .18f)
                delay(hold)
                touch(MotionEvent.ACTION_UP, .18f)
                delay(400)
                assertEquals("A stationary hold navigates once on lift", listOf("Search", "Library", "Home"), visited)
                checked = true
            }
        }
        paparazzi.gif(view, name = if (custom) "173-dock-drag-custom" else if (motion) "113-dock-drag" else "114-dock-drag-rtl", start = 0, end = 5000, fps = 10)
        assertTrue("Completed all dock gestures", checked)
    }
}
