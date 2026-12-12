package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.AuraScreenTransition
import kotlinx.coroutines.delay
import org.junit.Rule
import org.junit.Test

class AuraArtworkTransitionTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun sharesTheCoverInBothDirections() {
        val view = ComposeView(paparazzi.context)
        view.setContent {
            var route by remember { mutableStateOf("browsing") }
            LaunchedEffect(Unit) {
                delay(300)
                route = "player"
                delay(600)
                route = "browsing"
            }
            AuraScreenTransition(route, motion = true, artworkKey = "cover") { screen, cover ->
                val isPlayer = screen == "player"
                Box(Modifier.fillMaxSize().background(if (isPlayer) Color(0xFF48292D) else Color(0xFF18241D))) {
                    val placement = if (isPlayer) Modifier.align(Alignment.TopCenter).padding(top = 90.dp).size(272.dp)
                    else Modifier.align(Alignment.BottomStart).padding(start = 26.dp, bottom = 80.dp).size(48.dp)
                    Box(placement.then(cover).background(Color(0xFFCC9765)))
                }
            }
        }
        paparazzi.gif(view, name = "118-connected-cover", start = 0, end = 1600, fps = 15)
    }
}
