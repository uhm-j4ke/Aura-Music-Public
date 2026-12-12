package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import dev.aura.music.data.Track
import dev.aura.music.ui.*
import org.junit.Rule
import org.junit.Test

class PlayerPresetScreenshots {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(screenWidth = 1544, screenHeight = 3600, xdpi = 280, ydpi = 280,
            density = Density.create(280), softButtons = false, orientation = ScreenOrientation.LANDSCAPE),
        theme = "android:Theme.Material.NoActionBar.Fullscreen",
        appCompatEnabled = false,
        useDeviceResolution = true,
    )

    @Test fun playing() = comparePresets("playing", playing = true, active = false)
    @Test fun paused() = comparePresets("paused", playing = false, active = false)
    @Test fun activeControls() = comparePresets("active", playing = true, active = true)

    private fun comparePresets(name: String, playing: Boolean, active: Boolean) {
        val presets = listOf(
            PlayerLayout.Classic to ClassicShroud.White,
            PlayerLayout.Classic to ClassicShroud.Black,
            PlayerLayout.Expressive to ClassicShroud.White,
            PlayerLayout.Unique to ClassicShroud.White,
            PlayerLayout.Spotify to ClassicShroud.White,
        )
        paparazzi.snapshot(name) {
            Row(Modifier.fillMaxSize()) {
                for ((layout, shroud) in presets) {
                    val controls = playerControlsStyle(layout, motion = false, shroud = shroud)
                    val look = playerPresetLook(playerLook(Color(0xFF342C43)), layout, full = false, classicShroud = shroud)
                    val state = PlayerViewState(Track("sample", "Amber Skies", "Mira Cole"), playing,
                        position = 92_000, duration = 245_000, liked = active, shuffle = active,
                        repeat = if (active) 1 else 0, sleepUntil = if (active) 1 else 0)
                    val appStyle = when (layout) {
                        PlayerLayout.Classic -> InterfaceStyle.Expressive
                        PlayerLayout.Expressive -> InterfaceStyle.Spotify
                        PlayerLayout.Unique, PlayerLayout.Pulse, PlayerLayout.Spotify, PlayerLayout.Ember -> InterfaceStyle.Classic
                    }
                    MaterialTheme(
                        colorScheme = if (layout == PlayerLayout.Spotify) spotifyColorScheme(look) else browsingColorScheme(look),
                        typography = if (layout == PlayerLayout.Spotify || layout == PlayerLayout.Unique) uniqueTypography() else Typography(),
                    ) {
                        CompositionLocalProvider(
                            LocalClassicInterface provides (appStyle == InterfaceStyle.Classic),
                            LocalExpressiveInterface provides (appStyle != InterfaceStyle.Classic),
                            LocalUniqueInterface provides (appStyle == InterfaceStyle.Spotify),
                            LocalSpotifyStyle provides (appStyle == InterfaceStyle.Spotify),
                        ) {
                            PlayerInterface(controls, look.foreground) {
                                Box(Modifier.fillMaxHeight().weight(1f).background(look.background)) {
                                    PlayerMainScreen(state, look, PlayerActions(), motion = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
