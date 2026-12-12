package dev.aura.music

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.*
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LibraryBackupPersistenceTest {
    @Test fun reimportIsIdempotentAndReplaceKeepsAudioReferences() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        val destination = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        try {
            val sourceDao = source.library()
            val song = Track("abc123XYZ_0", "Song", "Artist")
            val local = Track("file-id", "Local song", "Artist", source = "content://private/file")
            val playlist = Playlist("night", "Night")
            sourceDao.savePlaylistWithTracks(playlist, listOf(song, local, song))
            sourceDao.setLiked(song, true)
            sourceDao.setLiked(local, true)
            val backup = source.captureLibraryBackup(mapOf("theme" to "Light", "accountToken" to "excluded"))
            val bytes = ByteArrayOutputStream().also(backup::writeTo).toByteArray()
            assertFalse(bytes.decodeToString().contains("content://private"))
            val restored = readLibraryBackup(bytes.inputStream())

            val dest = destination.library()
            val existing = Playlist("existing", "Existing")
            val keepAudio = local.copy(id = "saved-device-audio", title = "Another local song")
            dest.savePlaylistWithTracks(existing, listOf(keepAudio))
            repeat(2) { destination.restoreLibrary(restored, merge = true) }
            assertEquals(listOf(song.id, null, song.id), dest.playlistEntries(playlist.id).map { it.trackId })
            assertEquals(MISSING_LOCAL_STATUS, dest.playlistEntries(playlist.id)[1].status)
            assertEquals(1, dest.playlistEntries(LOCAL_LIKES_ID).size)
            assertNotNull(dest.findPlaylist(existing.id))
            assertEquals(listOf(song.id), dest.likedRecords().map { it.trackId })

            dest.putTracks(listOf(local.copy(source = "content://new-device/file")))
            destination.restoreLibrary(restored, merge = false)
            assertNull(dest.findPlaylist(existing.id))
            assertNotNull(dest.track(keepAudio.id))
            assertEquals(listOf(song.id, local.id, song.id), dest.playlistEntries(playlist.id).map { it.trackId })
            assertEquals(setOf(song.id, local.id), dest.likedRecords().map { it.trackId }.toSet())
        } finally {
            source.close()
            destination.close()
        }
    }
}
