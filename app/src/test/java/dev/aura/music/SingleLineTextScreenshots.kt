package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.LocalInterfaceMotion
import dev.aura.music.ui.SingleLineLabel
import dev.aura.music.ui.SongTitle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SingleLineTextScreenshots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(
        screenWidth = 420, screenHeight = 320, softButtons = false,
    ), theme = "android:Theme.Material.NoActionBar.Fullscreen")

    @Test fun narrowTitlesAndLabelsShareOneLineAtLargeText() {
        val heights = mutableMapOf<String, Int>()
        paparazzi.snapshot("large-single-line-text") {
            val density = LocalDensity.current
            MaterialTheme(colorScheme = lightColorScheme()) {
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f),
                    LocalInterfaceMotion provides false) {
                    Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp)) {
                        SongTitle("Short", Modifier.width(120.dp).onSizeChanged { heights["short"] = it.height }, fontSize = 15.sp)
                        SongTitle("A live recording\nwith a very long title",
                            Modifier.width(120.dp).onSizeChanged { heights["song"] = it.height }, fontSize = 15.sp)
                        SingleLineLabel("Library appearance settings",
                            Modifier.width(120.dp).onSizeChanged { heights["label"] = it.height }, fontSize = 15.sp)
                    }
                }
            }
        }
        assertTrue(heights.getValue("short") > 0)
        assertEquals(heights.getValue("short"), heights.getValue("song"))
        assertEquals(heights.getValue("short"), heights.getValue("label"))
    }

    @Test fun onlyTheOverflowingSongTitleScrolls() {
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    CompositionLocalProvider(LocalInterfaceMotion provides true) {
                        Column(Modifier.fillMaxSize().background(Color.White).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            SongTitle("Short title", Modifier.width(110.dp), fontSize = 17.sp)
                            SongTitle("Opening line · Final verse", Modifier.width(110.dp), fontSize = 17.sp)
                        }
                    }
                }
            }
        }
        paparazzi.gif(view, name = "song-title-marquee", start = 0, end = 4100, fps = 10)
    }
}
