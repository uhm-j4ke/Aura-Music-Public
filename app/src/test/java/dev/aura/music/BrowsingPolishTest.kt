package dev.aura.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import dev.aura.music.data.LIKED_PLAYLIST_ID
import dev.aura.music.data.Playlist
import dev.aura.music.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowsingPolishTest {
    @Test fun pinsStayAboveOtherPlaylistsWhenSorting() {
        val playlists = listOf(Playlist("z", "Zed"), Playlist("amber", "Amber"), Playlist(LIKED_PLAYLIST_ID, "Liked Songs"))
        val cards = libraryCards(playlists, emptyList(), emptyList(), emptyList(), libraryPins("z\n"))
        assertEquals(listOf(OFFLINE_BACKUP_ID, LIKED_PLAYLIST_ID, "z", "amber"),
            sortLibraryCards(cards, LibrarySort.Recent).map { it.id })
        assertEquals(listOf(LIKED_PLAYLIST_ID, OFFLINE_BACKUP_ID, "z", "amber"),
            sortLibraryCards(cards, LibrarySort.Title).map { it.id })
        assertEquals(listOf("z", OFFLINE_BACKUP_ID, LIKED_PLAYLIST_ID, "amber"),
            sortLibraryCards(cards, LibrarySort.ReverseTitle).map { it.id })
    }

    @Test fun mutedArtistTextStaysReadableOnBrightAndDarkArtwork() {
        val artwork = listOf(Color.White, Color.Black, Color.Red, Color.Yellow, Color.Blue, Color.Green)
        for (light in listOf(false, true)) {
            val ink = if (light) Color.Black else Color.White
            val neutral = if (light) Color(0xFFF0F0ED) else Color(0xFF262729)
            for (strength in listOf(.35f, .68f, .75f)) {
                for (sample in artwork) {
                    val fill = songTileTone(sample, neutral, light, strength)
                    val text = ink.copy(alpha = .80f).compositeOver(fill)
                    val contrast = (maxOf(fill.luminance(), text.luminance()) + .05f) /
                        (minOf(fill.luminance(), text.luminance()) + .05f)
                    assertTrue("Artist text contrast was $contrast", contrast >= 4.5f)
                }
            }
        }
    }

    @Test fun everyAppStyleKeepsTheIndependentlyChosenPlayerAndReducedMotion() {
        for (style in InterfaceStyle.available) {
            for (preset in PlayerLayout.available) {
                val prefs = mapOf("interfaceStyle" to style.label, "reducedMotion" to "true") + playerLayoutPreset(preset)
                val controls = playerControlsStyle(prefs)
                assertEquals(style, InterfaceStyle.from(prefs["interfaceStyle"]))
                assertEquals(preset, controls.layout)
                assertEquals(false, controls.randomShapes)
                assertEquals(false, controls.motion)
            }
        }
    }
}
