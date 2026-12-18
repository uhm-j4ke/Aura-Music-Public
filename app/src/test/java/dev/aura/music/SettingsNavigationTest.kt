package dev.aura.music

import android.content.res.Configuration
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SettingsNavigationTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 656, screenHeight = 1024, density = Density.MEDIUM,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false),
        theme = "android:Theme.Material.NoActionBar.Fullscreen", appCompatEnabled = false,
        useDeviceResolution = true,
    )

    @Test fun everyDetailHasExactlyOnePlaceAndKeepsItsEntryPoint() {
        val pages = settingsSections + settingsChildren.values.flatten()
        assertEquals(SettingsPage.entries.size - 1, pages.size)
        assertEquals(SettingsPage.entries.toSet() - SettingsPage.Home, pages.toSet())
        for (entry in listOf(SettingsPage.Home, SettingsPage.Management, SettingsPage.Accounts, SettingsPage.Player)) {
            for (target in pages) {
                val path = settingsRailPath(entry, target)
                assertEquals(entry.name, path.first())
                assertEquals(target, SettingsPage.valueOf(path.last()).detail())
                assertEquals(path.distinct(), path)
            }
        }
        assertEquals(listOf("Home", "Appearance", "Dock"), settingsRailPath(SettingsPage.Home, SettingsPage.Dock))
        assertEquals(listOf("Accounts", "YouTube"), settingsRailPath(SettingsPage.Accounts, SettingsPage.YouTube))
        assertEquals(listOf("Management", "LowEnergy"), settingsRailPath(SettingsPage.Management, SettingsPage.LowEnergy))
    }

    @Test fun wrappedOptionsAndSwitchesHaveEqualTouchHeights() {
        for (scale in listOf(1f, 1.5f)) {
            var checked = false
            paparazzi.snapshot("group-heights-$scale") {
                val tree = LocalView.current as RootForTest
                CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(1f, scale)) {
                    Column(Modifier.width(286.dp).drawWithContent {
                        drawContent()
                        fun find(node: SemanticsNode, label: String): SemanticsNode? {
                            if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
                            return node.children.firstNotNullOfOrNull { find(it, label) }
                        }
                        fun height(label: String): Int {
                            val text = requireNotNull(find(tree.semanticsOwner.unmergedRootSemanticsNode, label))
                            val button = generateSequence(text) { it.parent }.first { SemanticsActions.OnClick in it.config }
                            assertTrue(label, button.size.height >= 48)
                            return button.size.height
                        }
                        assertEquals(height("Phone portrait"), height("Landscape and tablets"))
                        assertEquals(height("Match appearance"), height("Quick"))
                        assertEquals(height("Smooth"), height("Quick"))
                        checked = true
                    }) {
                        SettingsGroup {
                            SettingToggle("Phone portrait", false, icon = SettingsPage.Interface.icon) {}
                            SettingToggle("Landscape and tablets", true, icon = SettingsPage.Dock.icon) {}
                        }
                        SettingsOptions(listOf("Match appearance", "Springy", "Smooth", "Quick"), "Quick") {}
                    }
                }
            }
            assertTrue(checked)
        }
    }

    @Test fun settingsFitShortLandscapeAndPortraitTabletAtLargeText() {
        for ((w, h) in listOf(480 to 320, 600 to 960)) {
            val landscape = w > h
            paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig(
                screenWidth = minOf(w, h), screenHeight = maxOf(w, h), density = Density.MEDIUM,
                orientation = if (landscape) ScreenOrientation.LANDSCAPE else ScreenOrientation.PORTRAIT,
                softButtons = false))
            for ((page, control) in listOf(SettingsPage.Dock to "Layout", SettingsPage.Motion to "Motion style")) {
                var checked = false
                paparazzi.snapshot("settings-${page.name}-$w-$h") {
                    val root = LocalView.current as RootForTest
                    val config = Configuration(LocalConfiguration.current).apply {
                        screenWidthDp = w
                        screenHeightDp = h
                        smallestScreenWidthDp = minOf(w, h)
                        fontScale = 1.35f
                        orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
                    }
                    CompositionLocalProvider(LocalConfiguration provides config,
                        LocalDensity provides androidx.compose.ui.unit.Density(1f, config.fontScale)) {
                        Box(Modifier.fillMaxSize().drawWithContent {
                            drawContent()
                            fun find(node: SemanticsNode, label: String): SemanticsNode? {
                                if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
                                return node.children.firstNotNullOfOrNull { find(it, label) }
                            }
                            val tree = root.semanticsOwner.unmergedRootSemanticsNode
                            val nav = requireNotNull(find(tree, page.title)) { "Missing selected row" }
                            val detail = requireNotNull(find(tree, control)) { "Missing detail control" }
                            assertTrue("Expected both panes at $w x $h", !nav.boundsInRoot.isEmpty &&
                                !detail.boundsInRoot.isEmpty && nav.boundsInRoot.right < detail.boundsInRoot.left)
                            assertTrue("Selected row should be visible", generateSequence(nav) { it.parent }
                                .any { it.config.getOrNull(SemanticsProperties.Selected) == true })
                            checked = true
                        }) {
                            SettingsWindow(page, null, true, false, {}, appStyle = InterfaceStyle.Pulse) {
                                AppearanceSettings(it, mapOf("interfaceStyle" to "Pulse"), null, {}, {})
                            }
                        }
                    }
                }
                assertTrue(checked)
            }
        }
    }

    @Test fun selectDetailsTogglePillAndReturnThroughHierarchy() {
        val view = ComposeView(paparazzi.context)
        val initial = mapOf("interfaceStyle" to "Ember", DOCK_STYLE to "Standard", DOCK_LAYOUT_OVERRIDE to "Unified")
        var done = false
        view.setContent {
            val root = LocalView.current as RootForTest
            var stack by remember { mutableStateOf(arrayListOf("Home")) }
            var prefs by remember { mutableStateOf(initial) }
            val page = SettingsPage.valueOf(stack.last())
            val config = Configuration(LocalConfiguration.current).apply {
                screenWidthDp = 1024
                screenHeightDp = 656
                orientation = Configuration.ORIENTATION_LANDSCAPE
            }
            CompositionLocalProvider(LocalConfiguration provides config) {
                SettingsWindow(page, null, false, false, onBack = { stack = ArrayList(stack.dropLast(1)) },
                    previous = stack.getOrNull(stack.lastIndex - 1)?.let { SettingsPage.valueOf(it) },
                    depth = stack.size, appStyle = InterfaceStyle.Ember,
                    openPage = { stack = settingsRailPath(SettingsPage.Home, it) }) {
                    if (it == SettingsPage.Playback) PlaybackSettings(prefs) { _, _ -> }
                    else AppearanceSettings(it, prefs, null, { values -> prefs = prefs + values }, {})
                }
            }
            LaunchedEffect(Unit) {
                fun find(node: SemanticsNode, name: String): SemanticsNode? {
                    if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true ||
                        node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true) return node
                    return node.children.firstNotNullOfOrNull { find(it, name) }
                }
                fun point(name: String): Offset = requireNotNull(find(root.semanticsOwner.unmergedRootSemanticsNode, name)) {
                    "Missing $name on $stack"
                }.boundsInRoot.center
                suspend fun tap(name: String) {
                    val at = point(name)
                    val time = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
                        try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                    }
                    delay(300)
                }
                delay(500)
                assertTrue(point("Appearance").x < point("Data Saver").x)
                tap("Appearance")
                tap("Dock")
                assertEquals(listOf("Home", "Appearance", "Dock"), stack)
                assertTrue(point("Motion").x < point("Pill").x)
                val iconsPosition = point("Navigation icons")
                tap("Pill")
                assertEquals(initial + (PILL_PLAYER to "true"), prefs)
                assertEquals(DockLayout.Split, effectiveDockLayout(prefs, true))
                assertEquals(DockLayout.Split, effectiveDockLayout(prefs))
                assertEquals(DockStyle.Standard, DockStyle.from(prefs))
                assertEquals(iconsPosition, point("Navigation icons"))
                assertTrue(point("Vibrant dock blur").x > point("Dock").x)
                tap("Unified")
                assertEquals(iconsPosition, point("Navigation icons"))
                assertEquals(DockLayout.Unified, effectiveDockLayout(prefs, true))
                tap("Motion")
                assertEquals(listOf("Home", "Appearance", "Motion"), stack)
                assertTrue(point("Dock").x < point("Motion style").x)
                tap("Back")
                assertEquals(listOf("Home", "Appearance"), stack)
                tap("Back")
                assertEquals(listOf("Home"), stack)
                done = true
            }
        }
        paparazzi.gif(view, name = "settings-navigation", start = 0, end = 3800, fps = 10)
        assertTrue("Settings interaction finished", done)
    }

    @Test fun rotatingPlaybackSkipsTheDuplicateRootPaneButPreservesOtherRoutes() {
        val route = listOf("Home", "Playback")
        assertEquals(SettingsPage.Home, settingsParent(route, split = false))
        assertNull(settingsParent(route, split = true))
        assertNull(settingsParent(listOf("Player"), split = true))
        assertEquals(SettingsPage.Home, settingsParent(listOf("Home", "Appearance"), split = true))
        assertEquals(SettingsPage.Appearance, settingsParent(listOf("Home", "Appearance", "Dock"), split = true))
        assertEquals(SettingsPage.Management, settingsParent(listOf("Diagnostics", "LowEnergy"), split = true))
    }

    @Test fun notificationPromptDoesNotRepeatAfterRotationOrLeavingUltraPower() {
        assertTrue(shouldAskNotifications(33, false, emptyMap()))
        assertFalse(shouldAskNotifications(32, false, emptyMap()))
        assertFalse(shouldAskNotifications(34, true, emptyMap()))
        assertFalse(shouldAskNotifications(34, false, mapOf(NOTIFICATIONS_ASKED to "true")))
    }
}
