package dev.aura.music

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MenuSheetTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 412, screenHeight = 884, density = Density.MEDIUM, softButtons = false),
        theme = "android:Theme.Material.NoActionBar.Fullscreen", appCompatEnabled = false, useDeviceResolution = true,
    )

    private val green = Color(0xFF0B2516)
    private val orange = Color(0xFFFF9546)

    @Test fun glassMenus() = menus(true)
    @Test fun solidMenus() = menus(false)

    @Test fun shortGlassSongActions() = shortSongActions(true)
    @Test fun shortSolidSongActions() = shortSongActions(false)

    private fun shortSongActions(glass: Boolean) {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig(screenWidth = 740, screenHeight = 360,
            orientation = ScreenOrientation.LANDSCAPE, density = Density.MEDIUM, softButtons = false))
        val view = ComposeView(paparazzi.context)
        var viewport = Rect.Zero
        var last = Rect.Zero
        var clicked = 0
        var checked = false
        view.setContent {
            val main = rememberGlassWindow(glass, appInterfaceLook(InterfaceStyle.Ember, null, false, false))
            MaterialTheme(colorScheme = darkColorScheme(surface = green, primary = orange)) {
                CompositionLocalProvider(LocalGlassWindow provides main, LocalDockColours provides DockColours(green, orange)) {
                    Box(Modifier.fillMaxSize().recordGlassWindow(main).background(Color(0xff4472af)))
                    TrackActionSheet({}) {
                        val scroll = rememberScrollState()
                        val dialog = LocalView.current
                        val panel = LocalGlassWindow.current
                        Column(Modifier.fillMaxWidth().onGloballyPositioned { viewport = it.boundsInRoot() }
                            .verticalScroll(scroll).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                            Text("Whatever It Takes", style = MaterialTheme.typography.titleLarge)
                            repeat(10) { MenuAction(Icons.AutoMirrored.Rounded.QueueMusic, "Song action ${it + 1}") {} }
                            Box(Modifier.fillMaxWidth().onGloballyPositioned { last = it.boundsInRoot() }) {
                                MenuAction(Icons.Rounded.RemoveCircleOutline, "Remove from playlist") { clicked++ }
                            }
                        }
                        LaunchedEffect(scroll) {
                            delay(1000)
                            assertTrue("Expected a short viewport: $viewport", viewport.height in 100f..360f)
                            assertTrue("Last action must start offscreen: $last", last.isEmpty && scroll.canScrollForward)
                            val initialPanel = panel?.position?.value?.coordinates?.boundsInRoot()
                            assertEquals(glass, initialPanel != null)
                            scroll.animateScrollTo(scroll.maxValue, tween(350))
                            delay(300)
                            assertFalse(scroll.canScrollForward)
                            assertTrue("Last action clipped: $last at $viewport",
                                last.height >= 48f && last.top >= viewport.top && last.bottom <= viewport.bottom)
                            if (glass) {
                                val bounds = requireNotNull(panel?.position?.value?.coordinates).boundsInRoot()
                                assertEquals("Only sheet content should scroll", initialPanel, bounds)
                                assertTrue("The glass must cover the last action", bounds.bottom >= last.bottom)
                            }
                            // The sheet is a separate Android window. Dispatch to its own Compose view.
                            val point = last.center
                            val down = SystemClock.uptimeMillis()
                            for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                                try { dialog.dispatchTouchEvent(event) } finally { event.recycle() }
                            }
                            delay(300)
                            assertEquals("Tap the last action exactly once", 1, clicked)
                            checked = true
                        }
                    }
                }
            }
        }
        paparazzi.gif(view, name = if (glass) "short-sheet-glass" else "short-sheet-solid", start = 0, end = 2700, fps = 12)
        assertTrue("Short-sheet interaction completed", checked)
    }

    private fun menus(glass: Boolean) {
        val view = ComposeView(paparazzi.context)
        var checked = false
        var top = -1f
        var bottom = -1f
        var frame: DockFrostSource? = null
        view.setContent {
            val look = appInterfaceLook(InterfaceStyle.Ember, null, false, false)
            val main = rememberGlassWindow(glass, look)
            var page by remember { mutableIntStateOf(0) }
            MaterialTheme(colorScheme = darkColorScheme(surface = green, surfaceContainerLow = green, primary = orange)) {
                CompositionLocalProvider(LocalGlassWindow provides main, LocalDockColours provides DockColours(green, orange),
                    LocalBrowseColour provides green, LocalEmberInterface provides true) {
                    Column(Modifier.fillMaxSize().recordGlassWindow(main).background(Color(0xFF103022))) {
                        repeat(12) { i ->
                            Row(Modifier.fillMaxWidth().height(74.dp).padding(10.dp)) {
                                Box(Modifier.size(54.dp).background(if (i % 2 == 0) orange else Color(0xff61c9bd)))
                                Text("Song ${i + 1}", Modifier.padding(14.dp), color = Color.White)
                            }
                        }
                    }
                    when (page) {
                        0 -> TrackActionSheet({}) {
                            frame = LocalGlassWindow.current
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                                Text("Whatever It Takes", Modifier.onGloballyPositioned { top = it.boundsInRoot().top },
                                    style = MaterialTheme.typography.titleLarge)
                                ChoiceRow(3) {
                                    for (label in listOf("Play", "Queue", "Play next"))
                                        BrowseButton(label, {}, Modifier.weight(1f), compact = true)
                                }
                                repeat(7) { MenuAction(Icons.AutoMirrored.Rounded.QueueMusic, "Song action ${it + 1}") {} }
                                Text("Share artwork", Modifier.onGloballyPositioned { bottom = it.boundsInRoot().bottom }.padding(vertical = 20.dp))
                            }
                        }
                        1 -> PlayerOptionsContainer("Player options", green, Color.White, {}) {
                            frame = LocalGlassWindow.current
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp)) {
                                Text("High Hopes", Modifier.onGloballyPositioned { top = it.boundsInRoot().top },
                                    style = MaterialTheme.typography.headlineMedium)
                                repeat(8) { PlayerDetailAction(Icons.Rounded.Favorite, "Player action ${it + 1}") {} }
                                Text("Player appearance", Modifier.onGloballyPositioned { bottom = it.boundsInRoot().bottom })
                            }
                        }
                        2 -> HomeLayoutEditor(InterfaceStyle.Ember, HomeLayout(), emptyList(), {}, {})
                    }
                }
            }
            LaunchedEffect(main) {
                for (index in 0..2) {
                    delay(1100)
                    assertEquals(if (glass) 1 else 0, main?.windows ?: 0)
                    if (index < 2) {
                        assertTrue("Header position $top", top > 120f)
                        assertTrue("Last action clipped or missing at $bottom", bottom in 790f..884f)
                        if (glass) {
                            val panel = requireNotNull(frame?.position?.value?.coordinates).boundsInRoot()
                            assertEquals("Glass must follow the handle", top - 48f, panel.top, 32f)
                            assertTrue("Glass ends before the last action", panel.bottom >= bottom)
                        }
                    }
                    top = -1f
                    bottom = -1f
                    page++
                }
                delay(350)
                assertEquals(0, main?.windows ?: 0)
                checked = true
            }
        }
        paparazzi.gif(view, name = if (glass) "sheet-glass" else "sheet-solid", start = 0, end = 4000, fps = 12)
        assertTrue(checked)
    }
}
