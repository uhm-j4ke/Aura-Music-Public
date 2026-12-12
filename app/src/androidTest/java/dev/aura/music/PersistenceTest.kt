package dev.aura.music

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    @Test
    fun preservesDuplicateEntriesOrderAndUnresolvedTracksAcrossReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        var db = Room.databaseBuilder(context, LibraryDb::class.java, name).build()
        val p = Playlist(title = "Test")
        val t = Track("one", "Song", "Artist")
        db.library().playlist(p)
        db.library().putTracks(listOf(t))
        db.library()
            .entries(
                listOf(
                    Entry(
                        playlistId = p.id,
                        position = 0,
                        trackId = t.id,
                        title = t.title,
                        artist = t.artist,
                        status = "Matched",
                    ),
                    Entry(
                        playlistId = p.id,
                        position = 1,
                        trackId = t.id,
                        title = t.title,
                        artist = t.artist,
                        status = "Matched",
                    ),
                    Entry(
                        playlistId = p.id,
                        position = 2,
                        title = "Missing",
                        artist = "Artist",
                        status = "Needs Review",
                    ),
                )
            )
        db.close()
        db = Room.databaseBuilder(context, LibraryDb::class.java, name).build()
        val entries = db.library().playlistEntries(p.id)
        assertEquals(3, entries.size)
        assertEquals(listOf(0, 1, 2), entries.map { it.position })
        assertEquals(entries[0].trackId, entries[1].trackId)
        assertNotEquals(entries[0].id, entries[1].id)
        assertNull(entries[2].trackId)
        db.close()
        context.deleteDatabase(name)
    }
}
