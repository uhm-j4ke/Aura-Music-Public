package dev.aura.music

import dev.aura.music.data.*
import dev.aura.music.importing.ImportRules
import dev.aura.music.playback.AudioQualitySetting
import dev.aura.music.playback.CROSSFADE_SECONDS
import dev.aura.music.playback.DATA_SAVER
import dev.aura.music.playback.MixTransition
import dev.aura.music.playback.PlaylistMix
import dev.aura.music.playback.playlistMixKey
import dev.aura.music.ui.OFFLINE_BACKUP_ID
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
        val written = bytes.decodeToString()
        assertFalse(written.contains("content://"))
        assertFalse(written.contains("accountToken"))
        assertFalse(written.contains("token=private"))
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

    @Test fun backupRetainsPowerAndQualityChoicesWithoutDeviceOnlyFlags() {
        val settings = mapOf(
            LOW_ENERGY_USAGE to "true", LOW_ENERGY_VIDEO to "false", LOW_ENERGY_STREAMING to "true",
            LOW_ENERGY_CROSSFADE to "false", LOW_ENERGY_PROGRESS to "true", LOW_ENERGY_SEARCH to "true",
            LOW_ENERGY_VISUALS to "false", LOW_ENERGY_SMART_DOWNLOADS to "true", LOW_ENERGY_DISCOVERY to "false",
            DATA_SAVER to "true", CROSSFADE_SECONDS to "6",
            AudioQualitySetting.Wifi.key to "HIGHEST", AudioQualitySetting.Mobile.key to "LOW",
            AudioQualitySetting.Download.key to "HIGH",
        )
        val backup = LibraryBackup(playlists = listOf(playlist), entries = emptyList(), tracks = emptyList(),
            likes = emptyList(), settings = settings + (ULTRA_LOW_POWER to "true"))
        assertEquals(settings, readLibraryBackup(backup.exportBytes().inputStream()).settings)
        assertTrue(portableLibrarySettings(mapOf(DATA_SAVER to "yes", LOW_ENERGY_SEARCH to "enabled",
            AudioQualitySetting.Download.key to "MAX", CROSSFADE_SECONDS to "999")).isEmpty())
    }

    @Test fun unresolvedLocalRowsRetainTagsForRetryAfterImportingTheAudio() {
        val track = Track("local-original", "Moon", "Artist", "Live", 123_000)
        val row = first.copy(trackId = track.id, title = track.title, artist = track.artist, status = "Matched")
        val missing = row.restoredRow(BackupTrack(track, true), null)
        assertNull(missing.trackId)
        assertEquals(MISSING_LOCAL_STATUS, missing.status)
        assertEquals(track.album, missing.album)
        assertEquals(track.duration, missing.duration)
        val right = track.copy(id = "different-id", source = "content://device/right")
        val other = right.copy(id = "other", album = "Studio", source = "content://device/other")
        val matches = LocalTrackMatches(listOf(right, other))
        assertEquals(right, matches.find(missing.title, missing.artist, missing.album, missing.duration))
        assertEquals(missing, missing.restoredRow(null, null))
        assertEquals("Matched", row.restoredRow(BackupTrack(track, true), right.id).status)
    }

    @Test fun restoreRejectsVirtualPlaylistIdsThatCollideWithBuiltInRows() {
        for (id in listOf(LIKED_PLAYLIST_ID, OFFLINE_BACKUP_ID)) {
            val backup = LibraryBackup(playlists = listOf(playlist.copy(id = id)), entries = emptyList(),
                tracks = emptyList(), likes = emptyList(), settings = emptyMap())
            assertThrows(IllegalArgumentException::class.java) {
                readLibraryBackup(backup.exportBytes().inputStream())
            }
        }
    }

    @Test fun playlistMixRestoresRepeatedRecordingsAndFiltersUnrelatedEntries() {
        val mix = PlaylistMix(enabled = true, default = MixTransition(4))
            .edit(first.id, repeat.id, MixTransition(8))
            .edit(first.id, "deleted", MixTransition(3))
        val key = playlistMixKey(playlist.id)
        val backup = LibraryBackup(playlists = listOf(playlist), entries = listOf(first, repeat),
            tracks = listOf(BackupTrack(song, false)), likes = emptyList(),
            settings = mapOf(key to mix.encode(), playlistMixKey("unrelated") to mix.encode()))
        val restored = readLibraryBackup(backup.exportBytes().inputStream())
        assertEquals(setOf(key), restored.settings.keys)
        assertEquals(mix.edit(first.id, "deleted", null), PlaylistMix.read(restored.settings[key]))
        val existing = PlaylistMix(enabled = false, default = MixTransition(3))
            .edit(first.id, repeat.id, MixTransition(2))
        val merged = restored.mergeSettings(mapOf(key to existing.encode()))
        assertEquals(existing, PlaylistMix.read(merged[key]))
        val noEdits = PlaylistMix(enabled = false, default = MixTransition(6))
        val added = PlaylistMix.read(restored.mergeSettings(mapOf(key to noEdits.encode()))[key])
        assertEquals(noEdits.edit(first.id, repeat.id, MixTransition(8)), added)
        val invalid = backup.copy(settings = mapOf(key to mix.copy(default = MixTransition(99)).encode()))
        assertTrue(readLibraryBackup(invalid.exportBytes().inputStream()).settings.isEmpty())
        val malformed = backup.copy(settings = mapOf(key to "broken"))
        assertTrue(readLibraryBackup(malformed.exportBytes().inputStream()).settings.isEmpty())
    }
}
