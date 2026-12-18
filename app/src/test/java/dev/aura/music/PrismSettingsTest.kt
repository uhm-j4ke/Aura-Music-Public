package dev.aura.music

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.*
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PrismSettingsTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun wallpaperChoicesReplaceOnlyTheAppColourAndReturnToStyle() {
        val original = mapOf("interfaceStyle" to InterfaceStyle.Pulse.label, "playerLayout" to PlayerLayout.Spotify.label,
            BROWSE_COLOUR to "493F60", BUTTON_COLOUR to "FFCC22", DOCK_COLOUR to "221133",
            "spotifyLiveBlur" to "true", appBackgroundKey(InterfaceStyle.Ember) to AppBackground.ArtworkBlur.name)
        val wallpapers = listOf(AppBackground.Drift, AppBackground.Halo, AppBackground.Aurora, AppBackground.Flare)
        var finished = false
        val view = ComposeView(paparazzi.context)
        view.setContent {
            val root = LocalView.current as RootForTest
            var prefs by remember { mutableStateOf(original) }
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                        AppearanceSettings(SettingsPage.Background, prefs, null, { prefs = prefs + it }, {})
                    }
                }
            }
            LaunchedEffect(Unit) {
                fun button(label: String): SemanticsNode {
                    fun find(node: SemanticsNode): SemanticsNode? {
                        if (node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == label } == true) return node
                        return node.children.firstNotNullOfOrNull { find(it) }
                    }
                    val text = requireNotNull(find(root.semanticsOwner.unmergedRootSemanticsNode)) { "Missing $label" }
                    return generateSequence(text) { it.parent }.first { SemanticsActions.OnClick in it.config }
                }
                delay(300)
                val choices = wallpapers + listOf(AppBackground.Black, AppBackground.ArtworkBlur, AppBackground.Solid)
                for (mode in choices) {
                    val tile = button(mode.label)
                    assertTrue(mode.label, tile.boundsInRoot.height >= 48f * view.resources.displayMetrics.density)
                    assertTrue(mode.label, tile.config[SemanticsActions.OnClick].action?.invoke() == true)
                    delay(180)
                    assertEquals(mode, appBackground(prefs))
                    assertEquals("", prefs[BROWSE_COLOUR])
                    assertEquals(original - BROWSE_COLOUR, prefs.filterKeys { it in original && it != BROWSE_COLOUR })
                    for (other in choices) {
                        assertEquals(other.label, other == mode, button(other.label).config[SemanticsProperties.Selected])
                    }
                }
                finished = true
            }
        }
        paparazzi.gif(view, name = "prism-choices", start = 0, end = 2300, fps = 10)
        assertTrue(finished)
    }
}
