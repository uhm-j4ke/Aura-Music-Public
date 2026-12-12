package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.Entry
import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ManagementAndPowerTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5, appCompatEnabled = false)

    @Test fun outlinePreferencesArePositiveAndIndependentForEveryAppearance() {
        for (appearance in InterfaceStyle.available) {
            val key = songOutlineKey(appearance)
            assertTrue(songOutlinePreference(mapOf(key to "true"), appearance))
            assertFalse(songOutlinePreference(mapOf(key to "false"), appearance))
            val saved = portableLibrarySettings(mapOf(key to "true"))
            assertEquals(mapOf(key to "true"), saved)
            InterfaceStyle.available.filter { it != appearance }.forEach { other ->
                assertEquals(songOutlinePreference(emptyMap(), other), songOutlinePreference(saved, other))
            }
        }
        assertFalse(ultraLowPowerEnabled(emptyMap()))
        assertFalse(ultraLowPowerEnabled(mapOf(ULTRA_LOW_POWER to "false")))
        assertTrue(ultraLowPowerEnabled(mapOf(ULTRA_LOW_POWER to "true")))
    }

    @Test fun libraryIncludesOnlyFullyDownloadedPlaylistsAndKeepsTheirOrderAndRepeats() {
        val amber = Track("amber", "Amber Skies", "Mira Vale")
        val blue = Track("blue", "Blue Hour", "Mira Vale")
        val catalogue = Track("online", "Starlight", "Mira Vale")
        val playlists = listOf(Playlist("complete", "A complete mix"), Playlist("partial", "Only one song"),
            Playlist("unmatched", "Needs review"), Playlist("empty", "Empty"), Playlist("missing", "File without metadata"))
        fun entry(list: String, position: Int, song: Track?) =
            Entry("$list-$position", list, position, song?.id, song?.title.orEmpty(), song?.artist.orEmpty())
        val entries = listOf(entry("complete", 2, amber), entry("complete", 1, blue), entry("complete", 0, amber),
            entry("partial", 0, amber), entry("partial", 1, catalogue), entry("unmatched", 0, null),
            entry("missing", 0, Track("removed-metadata", "Gone", "Mira Vale")))
        val actual = downloadedPowerPlaylists(playlists, entries, listOf(amber, blue, catalogue),
            setOf("amber", "blue", "removed-metadata"))
        assertEquals(listOf("complete"), actual.map { it.playlist.id })
        assertEquals(listOf("amber", "blue", "amber"), actual.single().tracks.map { it.id })
    }

    @Test fun managementFollowsEachAppearanceAndPowerSwitchShowsItsState() {
        for (appearance in InterfaceStyle.available) paparazzi.snapshot("management-${appearance.name.lowercase()}") {
            SettingsWindow(SettingsPage.Management, artwork = null, light = appearance == InterfaceStyle.Classic ||
                appearance == InterfaceStyle.Pulse, motion = false, onBack = {}, appStyle = appearance,
                neutralControls = appearance == InterfaceStyle.Spotify, background = AppBackground.Solid) {
                ManagementSettings(appearance == InterfaceStyle.Ember || appearance == InterfaceStyle.Pulse, {}, {}, {})
            }
        }
    }

    @Test fun ultraLibraryHasOnlyDownloadsAndManagementWithoutABrowsingDock() {
        val a = Track("amber", "Amber Skies", "Mira Vale")
        val p = DownloadedPlaylist(Playlist("night", "Night Windows"), listOf(a))
        paparazzi.snapshot("power-library") {
            val look = emberLook(null, false)
            MaterialTheme(colorScheme = emberColorScheme(look)) {
                CompositionLocalProvider(LocalContentColor provides look.foreground, LocalUltraPower provides true) {
                    Box(Modifier.fillMaxSize().background(look.background)) {
                        UltraPowerLibrary(listOf(p), 1, null, null, emptyList(), {}, {}, {}, {})
                    }
                }
            }
        }
    }

    @Test fun disablingOutlinesSkipsTheCoverBlurAndStillDrawsSongRows() {
        var artworkReads = 0
        paparazzi.snapshot("disabled-song-outline") {
            MaterialTheme {
                CompositionLocalProvider(LocalSongOutlinePreference provides false,
                    LocalSoftenedArtworkPreview provides { artworkReads++; null }) {
                    Column(Modifier.fillMaxWidth().padding(12.dp).background(Color.White)) {
                        SongTile("artwork:amber", Modifier, selected = false) { Text("Afterglow") }
                        SongTile("artwork:amber", Modifier, selected = true) { Text("Amber Skies") }
                    }
                }
            }
        }
        assertEquals(0, artworkReads)
    }
}
