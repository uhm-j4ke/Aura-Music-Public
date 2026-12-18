package dev.aura.music

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.Track
import dev.aura.music.playback.*
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CustomControlsTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)
    private lateinit var root: RootForTest
    private lateinit var view: ComposeView

    private fun control(label: String): SemanticsNode {
        fun find(node: SemanticsNode): SemanticsNode? {
            if (node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true ||
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
            return node.children.firstNotNullOfOrNull { find(it) }
        }
        return requireNotNull(find(root.semanticsOwner.unmergedRootSemanticsNode)) { "Missing $label" }
    }

    private suspend fun touch(start: Offset, end: Offset = start, hold: Long = 80L) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, point: Offset) {
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
            try { view.dispatchTouchEvent(e) } finally { e.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, start)
        delay(hold)
        if (start != end) { send(MotionEvent.ACTION_MOVE, end); delay(80) }
        send(MotionEvent.ACTION_UP, end)
        delay(240)
    }

    private suspend fun tap(label: String) = touch(control(label).boundsInRoot.center)

    @Test fun floatingDockRestingPlayerAndNavigation() {
        view = ComposeView(paparazzi.context)
        val song = Track("prism", "Night Drive", "Aura", duration = 200000L)
        var skips = 0
        var previous = 0
        var opens = 0
        var playing by mutableStateOf(false)
        var tab by mutableStateOf("Home")
        var checked = false
        view.setContent {
            root = LocalView.current as RootForTest
            val look = appInterfaceLook(InterfaceStyle.Pulse, null, false, false)
            MaterialTheme {
                CompositionLocalProvider(LocalArtworkPreview provides { _, frame ->
                    Box(frame.background(Brush.linearGradient(listOf(Color(0xFFFF8DAA), Color(0xFF493584)))))
                }) {
                    Box(Modifier.fillMaxSize()) {
                        AppBackgroundSurface(look, AppBackground.Drift, null, false, false)
                        FloatingPlaybackDock(song, playing, 24000L, song.duration, tab, look, false,
                            { tab = it }, { opens++ }, { playing = !playing }, { skips++ },
                            Modifier.align(Alignment.BottomCenter), onPrevious = { previous++ }, layout = DockLayout.Floating)
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(400)
                val dp = view.resources.displayMetrics.density
                fun bounds(name: String) = control(name).boundsInRoot
                val album = bounds("Expand mini-player")
                assertEquals(64 * dp, album.width, 1f)
                assertEquals(album.height, album.width, 1f)
                assertEquals(16 * dp, album.left - bounds("Library").right, 2f)
                for (name in listOf("Home", "Search", "Library")) {
                    val target = bounds(name)
                    assertTrue(target.width >= 48 * dp - 1 && target.height >= 48 * dp - 1)
                    assertEquals(album.center.y, target.center.y, 1f)
                }
                touch(album.center, album.center - Offset(58 * dp, 0f))
                assertEquals(1, skips)
                touch(album.center, album.center + Offset(58 * dp, 0f))
                assertEquals(1, previous)
                tap("Expand mini-player")
                tap("Play")
                assertTrue(playing)
                tap("Pause")
                assertFalse(playing)
                tap("Show navigation")
                assertTrue(bounds("Library").bottom <= bounds("Search").top + 1)
                assertTrue(bounds("Search").bottom <= bounds("Home").top + 1)
                tap("Library")
                assertEquals("Library", tab)
                assertEquals(0, opens)
                val anchor = bounds("Show navigation").center
                touch(anchor, anchor - Offset(0f, 62 * dp), hold = 750)
                assertEquals("Search", tab)
                tap("Night Drive")
                assertEquals(1, opens)
                tap("Collapse mini-player")
                tap("Home")
                assertEquals("Home", tab)
                checked = true
            }
        }
        paparazzi.gif(view, name = "floating-dock", start = 0, end = 6700, fps = 10)
        assertTrue(checked)
    }

    @Test fun pillButtonsAndSwipeKeepPlayerClosed() {
        view = ComposeView(paparazzi.context)
        val song = Track("pill", "Radio", "Aura", duration = 200000L)
        var skips = 0
        var previous = 0
        var opens = 0
        var playing by mutableStateOf(false)
        var checked = false
        view.setContent {
            root = LocalView.current as RootForTest
            val fill = Color(0xFF21312B)
            val look = appInterfaceLook(InterfaceStyle.Classic, null, false, false).withBackground(fill)
            MaterialTheme {
                CompositionLocalProvider(LocalDockColours provides DockColours(fill), LocalInterfaceMotion provides false,
                    LocalArtworkPreview provides { _, frame ->
                        Box(frame.background(Brush.linearGradient(listOf(Color(0xFFEAE2CD), Color(0xFF799697), Color(0xFFAA7247)))))
                    }) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF0A1517))) {
                        FloatingPlaybackDock(song, playing, 24000L, song.duration, "Home", look, false,
                            {}, { opens++ }, { playing = !playing }, { skips++ }, Modifier.align(Alignment.BottomCenter),
                            onPrevious = { previous++ }, layout = DockLayout.Split, pill = true)
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(400)
                fun hitBox(label: String) = generateSequence(control(label)) { it.parent }
                    .first { SemanticsActions.OnClick in it.config }.boundsInRoot
                val play = hitBox("Play")
                assertTrue(runCatching { control("Next track") }.isFailure)
                val progress = control("Playback position").boundsInRoot
                assertEquals(play.height, play.width, 1f)
                assertTrue("Play must sit at the right edge", play.center.x > view.width * .84f)
                assertTrue("Title and wave have room", progress.width > view.width * .55f)
                assertTrue(progress.right <= play.left)
                assertTrue(play.width >= 48 * view.resources.displayMetrics.density)
                assertEquals(.12f, control("Playback position").config[SemanticsProperties.ProgressBarRangeInfo].current, .001f)
                tap("Play")
                assertTrue(playing)
                tap("Pause")
                assertFalse(playing)
                val start = Offset(view.width * .24f, play.center.y)
                val end = Offset(view.width * .60f, play.center.y)
                touch(end, start)
                assertEquals(1, skips)
                touch(start, end)
                assertEquals(1, previous)
                assertEquals(0, opens)
                touch(start)
                assertEquals(1, opens)
                checked = true
            }
        }
        paparazzi.gif(view, name = "pill-playback", start = 0, end = 2750, fps = 10)
        assertTrue(checked)
    }

    @Test fun dockSettingsKeepAllOptionsWhenGlassChanges() {
        for (pill in listOf(false, true)) {
            val prefs = mapOf("interfaceStyle" to "Spotify", PILL_PLAYER to pill.toString(),
                DOCK_COLOUR to "21312B", LIQUID_GLASS to pill.toString(), VIBRANT_DOCK_BLUR to "true")
            paparazzi.snapshot("dock-settings-$pill") {
                root = LocalView.current as RootForTest
                Box(Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    for (label in listOf("Layout", "Navigation icons", "Phone portrait", "Landscape and tablets", "Vibrant dock blur")) {
                        assertTrue(label, control(label).boundsInRoot.width > 0f)
                    }
                }) {
                    SettingsWindow(SettingsPage.Dock, null, false, false, {}, appStyle = InterfaceStyle.Spotify) {
                        AppearanceSettings(it, prefs, Track("pill", "Radio", "Aura"), {}, {})
                    }
                }
            }
        }
    }

    @Test fun changingDockLayoutLeavesThemeAndSavedChoiceIntact() {
        view = ComposeView(paparazzi.context)
        var checked = false
        val original = mapOf("interfaceStyle" to "Ember", "emberDockLayout" to "Split")
        view.setContent {
            root = LocalView.current as RootForTest
            var prefs by remember { mutableStateOf(original) }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column { AppearanceSettings(SettingsPage.Dock, prefs, null, { prefs = prefs + it }, {}) }
                }
            }
            LaunchedEffect(Unit) {
                delay(500)
                assertTrue(runCatching { control("Auto") }.isFailure)
                assertTrue(runCatching { control("Theme") }.isFailure)
                for (choice in listOf("Unified", "Split", "Floating")) {
                    tap(choice)
                    assertEquals(original + mapOf(DOCK_LAYOUT_OVERRIDE to choice, PILL_PLAYER to "false"), prefs)
                    assertEquals(DockLayout.valueOf(choice), effectiveDockLayout(prefs))
                }
                checked = true
            }
        }
        paparazzi.gif(view, name = "dock-layout", start = 0, end = 2700, fps = 10)
        assertTrue(checked)
    }

    @Test fun changingDockStyleKeepsTheLayoutAndTheme() {
        view = ComposeView(paparazzi.context)
        var checked = false
        val original = mapOf("interfaceStyle" to "Ember", "theme" to "Dark", "emberDockLayout" to "Split",
            DOCK_LAYOUT_OVERRIDE to "Unified", BUTTON_COLOUR to "97F9D8")
        view.setContent {
            root = LocalView.current as RootForTest
            var prefs by remember { mutableStateOf(original) }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column { AppearanceSettings(SettingsPage.Dock, prefs, null, { prefs = prefs + it }, {}) }
                }
            }
            LaunchedEffect(Unit) {
                delay(500)
                for (style in listOf(DockStyle.Rounded, DockStyle.Standard)) {
                    tap(style.name)
                    assertEquals(original + (DOCK_STYLE to style.name), prefs)
                    assertEquals(style, DockStyle.from(prefs))
                    assertEquals(DockLayout.Unified, effectiveDockLayout(prefs))
                    for (option in listOf(DockStyle.Standard, DockStyle.Rounded)) {
                        val selected = generateSequence(control(option.name)) { it.parent }
                            .firstNotNullOfOrNull { it.config.getOrNull(SemanticsProperties.Selected) }
                        assertEquals("Selected style after tapping $style", option == style, selected)
                    }
                }
                checked = true
            }
        }
        paparazzi.gif(view, name = "dock-style", start = 0, end = 2300, fps = 10)
        assertTrue("Both icon styles were tapped", checked)
    }

    @Test fun queueHeaderAndTrackMenusOnlyCaptureWhileOpen() {
        view = ComposeView(paparazzi.context)
        var checked = false
        view.setContent {
            root = LocalView.current as RootForTest
            val dock = DockColours(Color(0xFF281349), Color(0xFFACF1CC))
            val look = appInterfaceLook(InterfaceStyle.Classic, null, true, false)
            val window = requireNotNull(rememberGlassWindow(true, look))
            var generation by remember { mutableIntStateOf(0) }
            val rows = remember { listOf("Bloom", "Amber Skies", "Daybreak").mapIndexed { i, name ->
                QueueEntry("row-$i", Track("track-$i", name, "Nova Lane", duration = 180000L))
            } }
            MaterialTheme {
                CompositionLocalProvider(LocalGlassWindow provides window, LocalDockColours provides dock) {
                    Surface(Modifier.fillMaxSize().recordGlassWindow(window)) {
                        key(generation) {
                            UpcomingQueuePanel(null, rows, false, 0, {}, {}, {}, {}, { _, _ -> }, { _, _ -> },
                                onSavePlaylist = {}, onPriorityCopy = {})
                        }
                    }
                }
            }
            LaunchedEffect(window) {
                delay(500)
                for (label in listOf("Queue options", "Queue actions for Amber Skies")) {
                    assertEquals("Closed menus should not capture frames", 0, window.windows)
                    tap(label)
                    delay(300)
                    assertEquals("Only $label needs a glass surface", 1, window.windows)
                    generation++
                    delay(400)
                    assertEquals("Leaving the queue must release the capture", 0, window.windows)
                }
                checked = true
            }
        }
        paparazzi.gif(view, name = "174-queue-glass", start = 0, end = 3600, fps = 10)
        assertTrue("Both queue menus were checked", checked)
    }

    @Test fun moreMenuKeepsCustomColours() {
        view = ComposeView(paparazzi.context)
        val dock = DockColours(Color(0xFF281349), Color(0xFFACF1CC))
        var checked = false
        var painted = false
        view.setContent {
            root = LocalView.current as RootForTest
            var open by remember { mutableStateOf(false) }
            MaterialTheme {
                CompositionLocalProvider(LocalDockColours provides dock, LocalBrowseColour provides Color.White) {
                    val look = appInterfaceLook(InterfaceStyle.Classic, null, true, false).withBackground(dock.background)
                    assertEquals(dock.background, auraMenuSurface())
                    Column(Modifier.fillMaxSize()) {
                        Box {
                            TextButton({ open = true }) { Text("More") }
                            AuraPopup(open, { open = false }) {
                                assertEquals(dock.background, auraMenuSurface())
                                assertEquals(Color.White, auraMenuInk())
                                SideEffect { painted = true }
                                AuraMenuItem({ Text("Playlist sampler") }, { open = false })
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        FloatingPlaybackDock(null, false, 0, 0, "Home", look, false, {}, {}, {}, {})
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(300)
                tap("More")
                assertTrue(open)
                delay(300)
                open = false
                delay(400)
                checked = true
            }
        }
        paparazzi.gif(view, name = "173-dock-more", start = 0, end = 1800, fps = 8)
        assertTrue("Menu opened and closed", checked)
        assertTrue("Custom menu rendered", painted)
    }

    @Test fun dragSaveRecallAndApply() {
        view = ComposeView(paparazzi.context)
        var applied = ""
        var saved by mutableStateOf(emptyList<String>())
        view.setContent {
            root = LocalView.current as RootForTest
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    ColourControls("Dock buttons", "000000", saved, { saved = it }, { applied = it }, {})
                }
            }
            LaunchedEffect(Unit) {
                delay(300)
                val dial = control("Hue and saturation").boundsInRoot
                touch(dial.center, Offset(dial.right - 1f, dial.center.y))
                tap("Save colour")
                assertEquals(listOf("FF0000"), saved)
                tap("#141418")
                tap("#FF0000")
                tap("Apply")
            }
        }
        paparazzi.gif(view, name = "173-colour-wheel", start = 0, end = 2700, fps = 8)
        assertEquals("FF0000", applied)
    }

    @Test fun mixPanelsRetainBeatGrid() {
        view = ComposeView(paparazzi.context)
        var result: MixTransition? = null
        val song = Track("1", "Amber Skies", "Mira Cole", duration = 180000)
        view.setContent {
            root = LocalView.current as RootForTest
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    PairEditor(song, song.copy(id = "2", title = "Dawn"), MixTransition(), false,
                        { result = it }, {}, {}, detect = { MixTransition(bars = 4, tempoRatio = .97f, beatShiftMs = 40) })
                }
            }
            LaunchedEffect(Unit) {
                delay(300)
                tap("Match beats")
                tap("Rise")
                tap("Overlap and timing")
                control("Beat offset · ms")
                tap("Overlap and timing")
                tap("Volume")
                tap("Early")
                tap("Bass EQ")
                tap("Flat")
                tap("Effects")
                tap("High pass")
                tap("Save")
            }
        }
        paparazzi.gif(view, name = "173-mix-editor", start = 0, end = 4900, fps = 8)
        assertEquals(MixTransition(bars = 4, tempoRatio = .97f, beatShiftMs = 40,
            shape = FadeShape.Early, filter = MixFilter.HighPass), result)
    }
}
