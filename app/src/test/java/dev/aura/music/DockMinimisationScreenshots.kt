package dev.aura.music

import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import dev.aura.music.data.Track
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DockMinimisationScreenshots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun tapResetsIdleTimerAndCollapsedCoverReopensMiniPlayer() = verifyDock(wide = false)
    @Test fun landscapeCoverFloatsAboveBottomNavigation() = verifyDock(wide = true)

    private fun verifyDock(wide: Boolean) {
        if (wide) paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(orientation = ScreenOrientation.LANDSCAPE))
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
        }
        var expanded = false
        var toggleFromDock: (() -> Unit)? = null
        var coverBounds = Rect.Zero
        var navigationBounds = Rect.Zero
        var navigationMounts = 0
        var dockHeight = 0
        var checked = false
        val view = ComposeView(paparazzi.context)
        val track = Track("dock-preview", "Amber Skies", "Mira Cole", artwork = "fixture:art")
        view.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalArtworkPreview provides { _, modifier ->
                    Box(modifier.background(Color(0xFFA05B43)).onGloballyPositioned { coverBounds = it.boundsInRoot() })
                },
            ) {
                MaterialTheme {
                    Box(Modifier.fillMaxSize().background(Color(0xFF201D27))) {
                        DockMinimisation(track, Modifier.align(Alignment.BottomCenter).onSizeChanged { dockHeight = it.height },
                            Color(0xFF403547), motion = true, countdownEnabled = true,
                            navigationHeight = 64.dp, sideNavigation = false,
                            onNavigate = {}, onOpen = {}, onToggle = {}, onPrevious = {}, onNext = {},
                            expanded = { cover, _, _, toggle, _, _ ->
                                DisposableEffect(Unit) {
                                    expanded = true
                                    toggleFromDock = toggle
                                    onDispose { expanded = false }
                                }
                                Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(Modifier.fillMaxWidth()) {
                                        Box(Modifier.matchParentSize().then(LocalDockSurfaceTransition.current)
                                            .background(Color(0xFF403547)))
                                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Artwork(track.artwork, 44.dp, cover)
                                            Text(track.title, Modifier.padding(start = 12.dp), color = Color.White)
                                        }
                                    }
                                    Spacer(Modifier.height(64.dp))
                                }
                            },
                            navigationSurface = {
                                Box(Modifier.fillMaxSize().uniqueGlass(Color.White, 32.dp))
                            },
                            navigation = { navigate ->
                                DisposableEffect(Unit) {
                                    navigationMounts++
                                    onDispose {}
                                }
                                UniqueNavigation("Home", navigate,
                                    Modifier.onGloballyPositioned { navigationBounds = it.boundsInRoot() })
                            },
                        )
                    }
                }
                val gap = with(LocalDensity.current) { 8.dp.roundToPx().toFloat() }
                LaunchedEffect(Unit) {
                    delay(9_000)
                    assertTrue("Expanded before the initial ten seconds", expanded)
                    val initialNavigation = navigationBounds
                    checkNotNull(toggleFromDock)()
                    delay(2_000)
                    assertTrue("A dock control tap restarts the idle timer", expanded)
                    delay(10_000)
                    assertFalse("The full mini-player disappears once the new idle period ends", expanded)
                    val coverCenter = coverBounds.center
                    assertTrue("The cover is still visible", !coverBounds.isEmpty)
                    assertEquals("The cover is centred above the navigation", navigationBounds.center.x, coverCenter.x, 2f)
                    assertEquals("The cover floats eight dp above navigation", gap, navigationBounds.top - coverBounds.bottom, 2f)
                    assertEquals("Navigation stays in place on minimising", initialNavigation, navigationBounds)
                    assertTrue("Bottom clearance includes the cover and navigation", dockHeight >= navigationBounds.bottom - coverBounds.top)
                    val time = android.os.SystemClock.uptimeMillis()
                    listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
                        val event = MotionEvent.obtain(time, time, action, coverCenter.x, coverCenter.y, 0)
                        try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                    }
                    delay(1_000)
                    assertTrue("Tapping the cover reopens the mini-player", expanded)
                    assertEquals("Navigation stays in place on reopening", initialNavigation, navigationBounds)
                    assertEquals("The same navigation controls stay mounted", 1, navigationMounts)
                    checked = true
                }
            }
        }
        paparazzi.gif(view, name = if (wide) "109-dock-idle-landscape" else "108-dock-idle-and-reopen",
            start = 0, end = 23000, fps = 8)
        assertTrue("The full minimise and reopen sequence ran", checked)
    }
}
