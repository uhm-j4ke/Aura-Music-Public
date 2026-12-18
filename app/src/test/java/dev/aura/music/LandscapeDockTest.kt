package dev.aura.music

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import dev.aura.music.data.Track
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LandscapeDockTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 956, screenHeight = 440, density = Density.MEDIUM,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar.Fullscreen", appCompatEnabled = false,
        useDeviceResolution = true,
    )

    private lateinit var root: RootForTest
    private lateinit var view: ComposeView
    private val song = Track("sun", "Amber Skies", "Mira Cole", duration = 180000L, artwork = "fixture:art")

    private fun find(node: SemanticsNode, matches: (SemanticsNode) -> Boolean): SemanticsNode? =
        if (matches(node)) node else node.children.firstNotNullOfOrNull { find(it, matches) }

    private fun control(name: String): SemanticsNode = requireNotNull(
        find(root.semanticsOwner.unmergedRootSemanticsNode) {
            it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true
        }
    ) { "Missing $name" }

    private fun tap(point: Offset) {
        val time = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
        }
    }

    @Composable
    private fun Fixture(rtl: Boolean, content: @Composable BoxScope.() -> Unit) {
        root = LocalView.current as RootForTest
        val owner = remember {
            object : LifecycleOwner {
                override val lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
            }
        }
        val current = LocalWindowInfo.current
        val focused = remember(current) { object : WindowInfo by current { override val isWindowFocused = true } }
        CompositionLocalProvider(
            LocalLifecycleOwner provides owner, LocalWindowInfo provides focused,
            LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
            LocalLandscapeBrowse provides true,
            LocalDockColours provides DockColours(Color(0xFF281349), Color(0xFFACF1CC)),
            LocalArtworkPreview provides { _, modifier -> Box(modifier.background(Color(0xFFFF915A))) },
        ) {
            MaterialTheme { Box(Modifier.fillMaxSize().background(Color(0xFFF8F1FF)), content = content) }
        }
    }

    @Test fun independentStylesKeepThemeControls() {
        for (wide in listOf(false, true)) {
            if (!wide) paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig(
                screenWidth = 412, screenHeight = 884, density = Density.MEDIUM, softButtons = false))
            else paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig(
                screenWidth = 440, screenHeight = 956, density = Density.MEDIUM,
                orientation = ScreenOrientation.LANDSCAPE, softButtons = false))
            for (theme in InterfaceStyle.available) for (style in listOf(DockStyle.Rounded, DockStyle.Standard))
                for ((layout, pill) in DockLayout.entries.map { it to false } + (DockLayout.Split to true))
                    for (active in listOf(false, true)) {
                    val name = "$theme-$style-$layout-" + (if (pill) "pill-" else "") + (if (wide) "wide" else "phone") + (if (active) "-playing" else "-idle")
                    val themed = theme == InterfaceStyle.Pulse || theme == InterfaceStyle.Spotify
                    val rounded = style.rounded(theme)
                    var inspected = false
                    paparazzi.snapshot(name) {
                        Fixture(false) {
                            val colours = if (layout == DockLayout.Split) LocalDockColours.current else DockColours()
                            val look = appInterfaceLook(theme, null, false, false).withBackground(colours.background)
                            CompositionLocalProvider(
                                LocalLandscapeBrowse provides wide,
                                LocalPulseInterface provides (theme == InterfaceStyle.Pulse),
                                LocalSpotifyStyle provides (theme == InterfaceStyle.Spotify),
                                LocalEmberInterface provides (theme == InterfaceStyle.Ember),
                                LocalClassicInterface provides (theme == InterfaceStyle.Classic),
                                LocalUniqueInterface provides themed, LocalExpressiveInterface provides themed,
                                LocalDockColours provides colours,
                            ) {
                                Box(Modifier.fillMaxSize().background(look.background).drawWithContent {
                                    drawContent()
                                    val home = control("Home").boundsInRoot
                                    val floating = layout == DockLayout.Floating
                                    assertEquals(name, if (rounded || floating) 48f else 50f, home.height, 1f)
                                    assertTrue(control("Library").boundsInRoot.left > home.right)
                                    fun has(label: String) = find(root.semanticsOwner.unmergedRootSemanticsNode) {
                                        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(label) == true
                                    } != null
                                    assertEquals(name, active && themed && !wide && !pill && !floating, has("Previous track"))
                                    assertEquals(name, active && !floating, has("Pause"))
                                    assertEquals(name, active && floating, has("Expand mini-player"))
                                    if (active && floating) {
                                        val cover = control("Expand mini-player")
                                        assertEquals(name, 64f, cover.boundsInRoot.height, 1f)
                                        assertEquals(name, home.center.y, cover.boundsInRoot.center.y, 1f)
                                        val actions = cover.config[SemanticsActions.CustomActions].map { it.label }
                                        assertTrue(name, actions.containsAll(listOf("Previous track", "Next track", "Pause", "Open player")))
                                    }
                                    if (active && pill) {
                                        assertFalse(name, has("Next track"))
                                        assertTrue(name, has("Playback position"))
                                        assertFalse(name, find(root.semanticsOwner.unmergedRootSemanticsNode) {
                                            it.config.getOrNull(SemanticsProperties.Text)?.any { label -> label.text == song.artist } == true
                                        } != null)
                                    }
                                    inspected = true
                                }) {
                                    FloatingPlaybackDock(if (active) song else null, active, 59000L, song.duration, "Search",
                                        look, false, {}, {}, {}, {}, Modifier.align(Alignment.BottomCenter),
                                        layout = layout, rounded = rounded, pill = pill)
                                }
                            }
                        }
                    }
                    assertTrue(name, inspected)
                }
        }
    }

    @Test fun floatingPlayerCountsOnlyIdleTimeOutsideTheMenu() {
        var checked = false
        var toggles = 0
        view = ComposeView(paparazzi.context)
        view.setContent {
            Fixture(false) {
                val look = appInterfaceLook(InterfaceStyle.Pulse, null, false, false)
                FloatingPlaybackDock(song, true, 59000L, song.duration, "Home", look, false,
                    {}, {}, { toggles++ }, {}, Modifier.align(Alignment.BottomCenter),
                    minimise = true, layout = DockLayout.Floating)
                LaunchedEffect(Unit) {
                    delay(500)
                    tap(control("Expand mini-player").boundsInRoot.center)
                    delay(2000)
                    tap(control("Pause").boundsInRoot.center)
                    delay(9000)
                    assertEquals(1, toggles)
                    tap(control("Show navigation").boundsInRoot.center)
                    delay(11000)
                    tap(control("Library").boundsInRoot.center)
                    delay(9000)
                    assertTrue(control("Collapse mini-player").boundsInRoot.width > 0)
                    delay(1700)
                    assertTrue(control("Expand mini-player").boundsInRoot.width > 0)
                    checked = true
                }
            }
        }
        paparazzi.gif(view, name = "floating-idle", start = 0, end = 35000, fps = 4)
        assertTrue(checked)
    }

    @Test fun controlsResetIdleThenArtworkRestoresPlayer() = dockRoundTrip(false, DockLayout.Unified)
    @Test fun unifiedDockCentresArtworkInRtl() = dockRoundTrip(true, DockLayout.Unified)
    @Test fun splitDockCentresArtworkInLtr() = dockRoundTrip(false, DockLayout.Split)
    @Test fun splitDockCentresArtworkInRtl() = dockRoundTrip(true, DockLayout.Split)

    @Test fun pillControlsAndCentredCover() = dockRoundTrip(false, DockLayout.Split, pill = true)

    private fun dockRoundTrip(rtl: Boolean, layout: DockLayout, pill: Boolean = false) {
        var toggles = 0
        var opens = 0
        var progress = false
        var checked = false
        var cover = Rect.Zero
        var bounds = Rect.Zero
        view = ComposeView(paparazzi.context)
        view.setContent {
            Fixture(rtl) {
                val look = appInterfaceLook(InterfaceStyle.Classic, null, false, false)
                LandscapeDock(song, true, 60000L, song.duration, "Home", look, true,
                    navigate = {}, open = { opens++ }, toggle = { toggles++ }, next = {}, previous = {},
                    modifier = Modifier.align(Alignment.BottomCenter).onGloballyPositioned { bounds = it.boundsInRoot() },
                    artwork = Modifier.onGloballyPositioned { cover = it.boundsInRoot() },
                    minimise = true, countdown = true, search = null, progressVisible = { progress = it }, layout = layout, pill = pill)
                LaunchedEffect(Unit) {
                    delay(1500)
                    val expanded = control("Search").boundsInRoot.center.x
                    assertTrue(progress)
                    assertTrue(if (rtl) expanded > bounds.center.x else expanded < bounds.center.x)
                    tap(control("Pause").boundsInRoot.center)
                    delay(9000)
                    assertEquals(1, toggles)
                    assertTrue("Touch starts a new ten second countdown", progress)
                    delay(2400)
                    assertFalse("Compact dock stops progress polling", progress)
                    // Measure actual outer edges, including the 12dp nav inset and 8dp artwork inset.
                    // The icon strip alone is deliberately off centre. This fixture uses 1px per dp.
                    val home = control("Home").boundsInRoot
                    val library = control("Library").boundsInRoot
                    val left = if (rtl) cover.left - 8f else home.left - 12f
                    val right = if (rtl) home.right + 12f else cover.right + 8f
                    val space = if (rtl) library.left - 12f - (cover.right + 8f)
                        else cover.left - 8f - (library.right + 12f)
                    assertEquals("Collapsed dock including artwork", bounds.center.x, (left + right) / 2, 2f)
                    assertEquals("Gap between tabs and cover", if (layout == DockLayout.Split) 8f else 0f, space, 2f)
                    assertTrue(left >= bounds.left && right <= bounds.right)
                    assertTrue(control("Mini-player, ${song.title}").boundsInRoot.contains(cover.center))
                    tap(cover.center)
                    delay(1100)
                    assertTrue(progress)
                    assertEquals("Expansion should stay in browsing", 0, opens)
                    assertEquals(expanded, control("Search").boundsInRoot.center.x, 2f)
                    tap(cover.center)
                    delay(400)
                    assertEquals(1, opens)
                    checked = true
                }
            }
        }
        val suffix = (if (pill) "-pill" else "") + (if (layout == DockLayout.Split) "-split" else "") + (if (rtl) "-rtl" else "")
        paparazzi.gif(view, name = "landscape-compact-reopen$suffix", start = 0, end = 15400, fps = 6)
        assertTrue("The complete timer and reopen sequence ran", checked)
    }

    @Test fun narrowRtlSearchCanTypeClearAndOpenFilter() {
        var query by mutableStateOf("")
        var tab by mutableStateOf("Home")
        var checked = false
        var bounds = Rect.Zero
        view = ComposeView(paparazzi.context)
        view.setContent {
            Fixture(true) {
                val look = appInterfaceLook(InterfaceStyle.Pulse, null, false, false)
                CompositionLocalProvider(LocalUniqueInterface provides true, LocalPulseInterface provides true) {
                    LandscapeDock(song, false, 60000L, song.duration, tab, look, true,
                        navigate = { tab = it }, open = {}, toggle = {}, next = {}, previous = {},
                        modifier = Modifier.align(Alignment.BottomCenter).width(480.dp)
                            .onGloballyPositioned { bounds = it.boundsInRoot() },
                        artwork = Modifier, minimise = false, countdown = true,
                        search = if (tab == "Search") DockSearch(query, "Songs", { query = it }, {}) else null,
                        progressVisible = null)
                }
                LaunchedEffect(Unit) {
                    delay(400)
                    assertTrue(control("Home").boundsInRoot.center.x > control("Library").boundsInRoot.center.x)
                    tap(control("Search").boundsInRoot.center)
                    delay(600)
                    assertEquals("Search", tab)
                    val field = requireNotNull(find(root.semanticsOwner.unmergedRootSemanticsNode) {
                        SemanticsActions.SetText in it.config
                    })
                    assertTrue(field.config[SemanticsActions.SetText].action!!.invoke(AnnotatedString("Amber")))
                    delay(400)
                    assertEquals("Amber", query)
                    for (name in listOf("Home", "Library", "Search music", "Clear search", "Search in Songs", "Play")) {
                        val area = control(name).boundsInRoot
                        assertTrue("$name fits the narrow dock", !area.isEmpty && bounds.contains(area.center))
                    }
                    tap(control("Clear search").boundsInRoot.center)
                    delay(400)
                    assertEquals("", query)
                    tap(control("Search in Songs").boundsInRoot.center)
                    delay(600)
                    checked = true
                }
            }
        }
        paparazzi.gif(view, name = "landscape-rtl-filter", start = 0, end = 3000, fps = 16)
        assertTrue("Search and filter sequence ran", checked)
    }

    @Test fun sideTabsKeepTheirSelectionAndOpenDownloads() {
        var section by mutableStateOf("Playlists")
        var simple by mutableStateOf(false)
        var downloads = 0
        var checked = false
        val cards = List(8) { LibraryCard("id$it", "Playlist ${it + 1}", "12 songs", song.artwork) }
        fun tab(name: String) = find(root.semanticsOwner.unmergedRootSemanticsNode) { node ->
            node.config.getOrNull(SemanticsProperties.Role) == Role.Tab &&
                find(node) { it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == name } == true } != null
        }
        fun verify(selected: String) {
            val labels = listOfNotNull("Playlists", "Local audio", "Downloads".takeUnless { simple })
            for (name in labels) {
                val node = requireNotNull(tab(name)) { "Missing $name" }
                assertEquals(name == selected, node.config[SemanticsProperties.Selected])
                assertTrue(node.boundsInRoot.height >= 48f && node.boundsInRoot.width >= 48f)
            }
        }
        view = ComposeView(paparazzi.context)
        view.setContent {
            Fixture(false) {
                CompositionLocalProvider(LocalSimpleInterface provides simple, LocalDockClearance provides 84.dp) {
                    Box(Modifier.align(Alignment.TopCenter).width(if (simple) 480.dp else 956.dp)) {
                        LibraryCollection(cards, section, "", onSection = { section = it }, onQuery = {},
                            onOpen = {}, onAdd = {}, onDownloads = { downloads++ },
                            localContent = { item { Text("On device") } })
                    }
                }
                LaunchedEffect(Unit) {
                    delay(400)
                    verify("Playlists")
                    tap(requireNotNull(tab("Local audio")).boundsInRoot.center)
                    delay(350)
                    verify("Local audio")
                    tap(requireNotNull(tab("Downloads")).boundsInRoot.center)
                    delay(300)
                    assertEquals(1, downloads)
                    simple = true
                    delay(400)
                    verify("Local audio")
                    assertNull(tab("Downloads"))
                    tap(requireNotNull(tab("Playlists")).boundsInRoot.center)
                    delay(350)
                    verify("Playlists")
                    checked = true
                }
            }
        }
        paparazzi.gif(view, name = "landscape-side-tabs", start = 0, end = 2400, fps = 10)
        assertTrue("All Library tab checks ran", checked)
    }
}
