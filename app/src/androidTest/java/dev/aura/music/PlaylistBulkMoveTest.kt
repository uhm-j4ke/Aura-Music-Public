package dev.aura.music

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Entry
import dev.aura.music.data.LIKED_PLAYLIST_ID
import dev.aura.music.data.LibraryDb
import dev.aura.music.data.Playlist
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaylistBulkMoveTest {
    @Test fun moveKeepsRepeatedOccurrencesAndUpdatesBothPlaylistsTogether() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val database = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        try {
            val library = database.library()
            library.playlist(Playlist("original", "Original"))
            library.playlist(Playlist("destination", "Destination"))
            library.ensureLikedPlaylist()
            library.entries(listOf(
                Entry("repeat-one", "original", 0, title = "Repeat", artist = "Artist"),
                Entry("keep", "original", 1, title = "Keep", artist = "Artist"),
                Entry("repeat-two", "original", 2, title = "Repeat", artist = "Artist"),
                Entry("existing", "destination", 0, title = "Existing", artist = "Artist"),
            ))
            val chosen = linkedSetOf("repeat-two", "repeat-one", "unrelated")
            assertEquals(0, library.moveSelectedEntries("original", chosen, LIKED_PLAYLIST_ID, false))
            assertEquals(2, library.moveSelectedEntries("original", chosen, "destination", false))
            assertEquals(listOf("keep" to 0), library.playlistEntries("original").map { it.id to it.position })
            assertEquals(listOf("existing" to 0, "repeat-one" to 1, "repeat-two" to 2),
                library.playlistEntries("destination").map { it.id to it.position })
            assertEquals(1, library.moveSelectedEntries("destination", setOf("repeat-two"), null, true))
            assertEquals(listOf("repeat-two", "existing", "repeat-one"),
                library.playlistEntries("destination").map { it.id })
        } finally {
            database.close()
        }
    }
}
