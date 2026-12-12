package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class EmberAppearanceTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5,
        theme = "android:Theme.Material.NoActionBar.Fullscreen", appCompatEnabled = false)

    private val tracks = listOf(
        Track("amber", "Afterglow", "Mira Vale", artwork = "ember:amber"),
        Track("violet", "Night Windows", "Mira Vale", artwork = "ember:violet"),
        Track("teal", "Driftline", "Karo", artwork = "ember:teal"),
    )
    private val look = emberLook(playerLook(Color(0xFFB7583A)), light = false)

    @Test fun emberBackgroundsAreIndependentAndSurviveBackup() {
        val prefs = playerLayoutPreset(PlayerLayout.Ember) + mapOf("interfaceStyle" to "Ember", "fullCoverBackground" to "true")
        assertEquals(AppBackground.Solid, appBackground(prefs))
        assertEquals(PlayerBackground.Solid, PlayerBackground.selected(prefs))
        assertFalse(playerUsesLightTheme(prefs))
        val changed = prefs + appBackgroundSettings(InterfaceStyle.Ember, AppBackground.ArtworkBlur) +
            PlayerBackground.Blur.settings(PlayerLayout.Ember)
        assertEquals(AppBackground.ArtworkBlur, appBackground(changed))
        assertEquals(PlayerBackground.Blur, PlayerBackground.selected(changed))
        assertTrue(playerBackdropMode(changed).blurredCover)
        assertTrue(playerBackdropMode(changed, landscape = true).solid)
        assertEquals(PlayerBackground.FullCover, PlayerBackground.selected(changed + playerLayoutPreset(PlayerLayout.Classic)))
        assertEquals(changed, portableLibrarySettings(changed))
    }

    @Test fun emberAccentHasReadableTextInBothThemes() {
        for (light in listOf(false, true)) {
            val scheme = emberColorScheme(emberLook(null, light))
            val background = scheme.primary.luminance()
            val text = scheme.onPrimary.luminance()
            assertTrue((maxOf(background, text) + .05f) / (minOf(background, text) + .05f) >= 4.5f)
        }
    }

    @Test fun homeAndLibraryUseEmberLayouts() {
        paparazzi.snapshot("home") { EmberFixture {
            AppBackgroundSurface(look, AppBackground.Solid, tracks.first().artwork, false, false)
            HomeContent(tracks, emptyList(), "All", false, null,
                playlists = listOf(Playlist("sunset", "Sunset Drives", artwork = "ember:amber")), personalMix = tracks)
        } }
        paparazzi.snapshot("library") { EmberFixture {
            AppBackgroundSurface(look, AppBackground.Solid, tracks.first().artwork, false, false)
            LibraryCollection(listOf(
                LibraryCard(OFFLINE_BACKUP_ID, "Offline Backup", "12 songs", null),
                LibraryCard("sunset", "Sunset Drives", "8 songs", "ember:amber"),
                LibraryCard("night", "Night Windows", "6 songs", "ember:violet"),
            ), "Playlists", "", onSection = {}, onQuery = {}, onOpen = {}, onAdd = {}, onDownloads = {},
                onSmartPlaylists = {}, accountName = "Mira", playlistView = SpotifyPlaylistView.List)
        } }
    }

    @Test fun playerInBothBackgroundModes() {
        for (background in listOf(PlayerBackground.Solid, PlayerBackground.Blur)) {
            paparazzi.snapshot("player-${background.name.lowercase()}") { EmberFixture {
                val prefs = playerLayoutPreset(PlayerLayout.Ember) + background.settings(PlayerLayout.Ember)
                val mode = playerBackdropMode(prefs)
                PlayerInterface(playerControlsStyle(prefs, false), look.foreground) {
                    EmberPlayerBackdrop(look, tracks.first().artwork, mode, false)
                    PlayerMainScreen(PlayerViewState(tracks.first(), playing = true, liked = true, shuffle = true,
                        position = 102_000L, duration = 236_000L), look, PlayerActions(), motion = false)
                }
            } }
        }
    }

    @Composable
    private fun EmberFixture(content: @Composable () -> Unit) {
        MaterialTheme(colorScheme = emberColorScheme(look)) {
            CompositionLocalProvider(LocalEmberInterface provides true, LocalContentColor provides look.foreground,
                LocalArtworkPreview provides { art, modifier ->
                    val color = when (art) {
                        "ember:violet" -> Color(0xFF815A85)
                        "ember:teal" -> Color(0xFF4B7976)
                        else -> Color(0xFFFF7938)
                    }
                    Box(modifier.background(Brush.linearGradient(listOf(color, Color(0xFF33242C), color))))
                }) { Box(Modifier.fillMaxSize()) { content() } }
        }
    }
}
