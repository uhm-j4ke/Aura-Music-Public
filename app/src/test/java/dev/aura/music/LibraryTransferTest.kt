package dev.aura.music

import dev.aura.music.data.*
import dev.aura.music.importing.ImportRules
import dev.aura.music.ui.LocalGrouping
import dev.aura.music.ui.localAudioGroups
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class LibraryTransferTest {
    private val song = Track("abc123XYZ_0", "Example song", "Artist")
    private val playlist = Playlist("road-trip", "Road trip")
    private val first = Entry("first", playlist.id, 0, song.id, song.title, song.artist)
    private val repeat = first.copy(id = "later", position = 2)
    private val second = first.copy(id = "other", position = 1, trackId = "xyz789ABC_1")

    @Test fun backupValidationDropsCredentialsAndDeviceUris() {
        val local = Track("device-track", "Local song", "Local artist", source = "content://device/music")
        val raw = LibraryBackup(
            playlists = listOf(playlist.copy(sourceLink = "https://example.test/session?token=private")),
            entries = listOf(first, repeat),
            likes = listOf(song.id, local.id),
            tracks = listOf(BackupTrack(song.copy(artwork = "https://i.ytimg.com/image?token=private"), false),
                BackupTrack(local, true)),
            settings = mapOf("theme" to "Dark", "accountToken" to "private", "musicFolderUri" to "content://device",
                LIBRARY_PIN_SETTING to "road-trip\nmissing"),
        )
        val bytes = ByteArrayOutputStream().also(raw::writeTo).toByteArray()
        val read = readLibraryBackup(bytes.inputStream())
        assertEquals(listOf(first, repeat), read.entries)
        assertEquals(raw.likes, read.likes)
        assertEquals(mapOf("theme" to "Dark", LIBRARY_PIN_SETTING to playlist.id), read.settings)
        assertTrue(read.tracks.all { it.track.source == null && it.track.artwork == null })
        assertNull(read.playlists.single().sourceLink)
        assertThrows(IllegalArgumentException::class.java) {
            val invalid = raw.copy(entries = listOf(first.copy(playlistId = "missing")))
            readLibraryBackup(ByteArrayOutputStream().also(invalid::writeTo).toByteArray().inputStream())
        }
    }

    @Test fun exportReimportsOrderedRepeatsAndQuotedMetadata() {
        val embedded = song.copy(title = "One, \"two\"", artist = "New\nArtist", album = "Album", duration = 12345)
        val rows = listOf(repeat, first)
        val result = ByteArrayOutputStream()
        writePlaylistCsv(rows, mapOf(song.id to embedded), result)
        val imported = ImportRules.trackList(result.toString(Charsets.UTF_8))
        assertEquals(2, imported.size)
        assertTrue(imported.all {
            it.title == embedded.title && it.artist == embedded.artist && it.album == embedded.album && it.duration == embedded.duration
        })
    }

    @Test fun csvGuardsSpreadsheetFormulasAndRestoresTheOriginalMetadata() {
        val track = song.copy(title = "=Title", artist = "'Artist")
        val output = ByteArrayOutputStream()
        writePlaylistCsv(listOf(first), mapOf(song.id to track), output)
        val exported = output.toString(Charsets.UTF_8)
        assertTrue(exported.contains("\"'=Title\",\"''Artist\""))
        val imported = ImportRules.trackList(exported).single()
        assertEquals(track.title, imported.title)
        assertEquals(track.artist, imported.artist)
    }

    @Test fun duplicateReviewKeepsFirstRecordingAndDragUsesEntryIdentity() {
        val ordered = listOf(first, second, repeat)
        assertEquals(listOf(repeat.id), duplicatePlaylistEntries(ordered).map { it.id })
        assertEquals(listOf(repeat.id, first.id, second.id),
            placePlaylistEntry(ordered, repeat.id, first.id, false).map { it.id })
        assertEquals(ordered, placePlaylistEntry(ordered, repeat.id, "removed", false))
    }

    @Test fun matchesUniqueLocalRecordingAndGroupsByFolderAndTags() {
        val local = song.copy(id = "local-a", album = "Evening", source = "content://provider/music/a", duration = 120_000)
        val another = local.copy(id = "local-b", source = "content://provider/music/b")
        assertEquals(local, LocalTrackMatches(listOf(song, local)).find(local.title, local.artist, local.album, 119_000))
        assertNull(LocalTrackMatches(listOf(local, another)).find(local.title, local.artist, local.album, 119_000))
        assertEquals(local, LocalTrackMatches(listOf(local, another)).find(local.title, local.artist, local.album, 119_000, local.id))
        assertEquals(mapOf("Evening" to listOf(local)), localAudioGroups(listOf(local), LocalGrouping.Albums, emptyMap()))
        assertEquals(mapOf("Music/Evening" to listOf(local)),
            localAudioGroups(listOf(local), LocalGrouping.Folders, mapOf(local.id to "Music/Evening")))
    }
}
