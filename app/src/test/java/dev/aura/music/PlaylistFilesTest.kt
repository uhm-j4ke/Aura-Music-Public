package dev.aura.music

import dev.aura.music.importing.ImportRules
import dev.aura.music.importing.PlaylistFiles
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class PlaylistFilesTest {
    private val export = """
        {"playlists":[{"name":"Late Night", "items":[
          {"track":{"trackName":"First song","artistName":"First artist","albumName":"An album"}},
          {"track":{"trackName":"Second song","artistName":"Second artist"}},
          {"track":{"trackName":"First song","artistName":"First artist","albumName":"An album"}},
          {"track":null,"episode":{"episodeName":"A podcast"}}
        ]},{"name":"Morning", "items":[{"track":{"trackName":"Sunrise","artistName":"Another artist"}}]}]}
    """.trimIndent()

    @Test fun exportJsonShowsEachPlaylistAndKeepsRepeatedTracksInOrder() {
        val preview = PlaylistFiles.read(export.byteInputStream(), "Playlist1.json")
        assertEquals(listOf("Late Night", "Morning"), preview.map { it.name })
        assertEquals(listOf("First song", "Second song", "First song"), preview[0].recordings.map { it.title })
        assertEquals(preview[0].recordings[0], preview[0].recordings[2])
        assertEquals(1, preview[0].skipped)
        assertEquals(1, preview[1].recordings.size)
    }

    @Test fun accountArchiveReadsPlaylistFilesAndIgnoresOtherAccountData() {
        val bytes = archive(mapOf("Account Data/Profile.json" to "unrelated text", "Account Data/Playlist2.json" to export))
        val preview = PlaylistFiles.read(bytes.inputStream(), "spotify-data.zip")
        assertEquals(listOf("Late Night", "Morning"), preview.map { it.name })
    }

    @Test fun fileReadingCanBeCancelledAndDoesNotReturnAPreview() {
        val bytes = archive(mapOf("Playlist1.json" to export))
        var reads = 0
        assertThrows(CancellationException::class.java) {
            PlaylistFiles.read(bytes.inputStream(), "spotify-data.zip") {
                if (++reads > 1) throw CancellationException()
            }
        }
    }

    @Test fun recognizedLinksWorkFromAndroidShareTextWithoutLookingUpTracks() {
        val id = "37i9dQZF1DXcBWIGoYBM5M"
        assertTrue(PlaylistFiles.containsSpotifyLink("Productivity playlist: https://open.spotify.com/playlist/$id?si=123"))
        assertTrue(PlaylistFiles.containsSpotifyLink("spotify:playlist:$id"))
        assertTrue(PlaylistFiles.containsSpotifyLink("https://spotify.link/shared"))
        assertFalse(PlaylistFiles.containsSpotifyLink("https://open.spotify.com.evil.test/playlist/$id"))
        assertFalse(PlaylistFiles.containsSpotifyLink("https://open.spotify.com/track/$id"))
    }

    @Test fun csvAndPastedListsKeepMetadataAndDoNotNeedAnAccount() {
        val csv = "Track Name,Artist Name(s),Album Name,Duration (ms),ISRC\nSong,Artist,Album,123000,GB1234567890"
        val parsed = PlaylistFiles.read(csv.byteInputStream(), "My playlist.csv").single()
        assertEquals("My playlist", parsed.name)
        assertEquals(123000L, parsed.recordings.single().duration)
        assertEquals("GB1234567890", parsed.recordings.single().isrc)
        assertEquals("Song, One", ImportRules.trackList("Song, One — Artist").single().title)
    }

    private fun archive(files: Map<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
