package dev.aura.music

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Uses its own database; never overwrites the installed application's library. */
@RunWith(AndroidJUnit4::class)
class LibraryPersistenceTest {
    @Test fun listeningHistoryPreservesCurrentLikeAndLatestTimestamp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        try {
            val dao = db.library()
            val song = Track("history-song", "Song", "Artist")
            dao.setLiked(song, true)
            dao.recordPlayedAt(song.id, 3000)
            dao.recordPlayedAt(song.id, 1000)
            assertEquals(SavedTrack(song.id, liked = true, playedAt = 3000), dao.savedTrack(song.id))
            assertEquals(listOf(song.id), dao.playlistEntries(LIKED_PLAYLIST_ID).map { it.trackId })
            dao.setLiked(song, false)
            dao.recordPlayedAt(song.id, 4000)
            assertEquals(SavedTrack(song.id, liked = false, playedAt = 4000), dao.savedTrack(song.id))
        } finally {
            db.close()
        }
    }

    @Test fun importedEntriesKeepTheirOrderAndCanBeRetriedWithoutReplacingTheLibrary() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        try {
            val dao = db.library()
            val existing = Playlist(title = "Existing library playlist")
            dao.playlist(existing)
            val imported = Playlist(title = "Imported playlist")
            val pending = listOf("Repeat", "Middle", "Repeat").mapIndexed { index, title ->
                Entry(playlistId = imported.id, position = index, title = title, artist = "Artist")
            }
            dao.saveImportedPlaylist(imported, pending)
            assertEquals(existing, dao.findPlaylist(existing.id))
            assertEquals(pending, dao.playlistEntries(imported.id))

            val first = pending.first()
            assertEquals(1, dao.updateImportMatch(first.id, "Pending", null, "Needs Review", .8))
            dao.reorder(imported.id, dao.playlistEntries(imported.id).reversed())
            val reversed = dao.playlistEntries(imported.id)
            val last = reversed.last()
            assertEquals(first.id, last.id)
            assertEquals(1, dao.updateImportMatch(last.id, last.status, "matched-track", "Matched", 1.0))
            assertEquals(0, dao.updateImportMatch(last.id, "Pending", null, "Failed", 0.0))
            assertEquals(2, dao.playlistEntries(imported.id).last().position)
            assertEquals("matched-track", dao.playlistEntries(imported.id).last().trackId)
        } finally {
            db.close()
        }
    }

    @Test fun queuePlaylistKeepsOrderDuplicatesAndExistingTrackDetails() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        try {
            val dao = db.library()
            val existing = Track("current", "Current song", "Artist", source = "content://audio/1")
            val snapshot = existing.copy(source = null)
            val upcoming = Track("next", "Next song", "Artist")
            val playlist = Playlist(title = "Saved queue")
            dao.putTracks(listOf(existing))
            assertTrue(dao.savePlaylistWithTracks(playlist, listOf(snapshot, upcoming, snapshot),
                preserveExistingTracks = true))
            val entries = dao.playlistEntries(playlist.id)
            assertEquals(listOf("current", "next", "current"), entries.map { it.trackId })
            assertEquals(listOf(0, 1, 2), entries.map { it.position })
            assertEquals(3, entries.distinctBy { it.id }.size)
            assertEquals(existing, dao.track(existing.id))
            assertEquals(upcoming, dao.track(upcoming.id))
        } finally {
            db.close()
        }
    }
    @Test fun savedProviderPlaylistKeepsAllEntriesAndRejectsDuplicatesAtomically() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDb::class.java).build()
        try {
            val dao = db.library()
            val p = Playlist(id = cataloguePlaylistId("VLPL-test"), title = "Long provider playlist",
                sourceLink = "https://music.youtube.com/playlist?list=PL-test", attribution = "Creator")
            val songs = (0..2399).map { Track("track-${it%1000}", "Song ${it%1000}", "Artist") }
            assertTrue(dao.savePlaylistWithTracks(p, songs))
            assertFalse(dao.savePlaylistWithTracks(p, songs.take(3)))
            val stored = dao.playlistEntries(p.id)
            assertEquals(2400, stored.size)
            assertEquals(2399, stored.last().position)
            assertEquals(songs.map { it.id }, stored.map { it.trackId })
            assertEquals("Creator", dao.findPlaylist(p.id)!!.attribution)
            assertEquals(cataloguePlaylistId("PL-test"), p.id)
            assertNotNull(dao.track(songs.last().id))
        } finally { db.close() }
    }
    @Test fun concurrentSearchAddsStayUniqueOrderedAndLikedSongsKeepTheirSemantics() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(context,LibraryDb::class.java).build()
        try {
            val dao=db.library();val playlist=Playlist(id="picker",title="Picker")
            dao.playlist(playlist);dao.ensureLikedPlaylist()
            val songs=(1..10).map{Track("picker-$it","Song $it","Artist")}
            kotlinx.coroutines.coroutineScope {
                (songs+songs).map { track -> async(kotlinx.coroutines.Dispatchers.IO) {
                    dao.addSongToPlaylist(playlist,track)
                }}.forEach{it.await()}
            }
            val entries=dao.playlistEntries(playlist.id)
            assertEquals(10,entries.size)
            assertEquals((0..9).toList(),entries.map{it.position})
            assertEquals(10,entries.map{it.trackId}.distinct().size)
            assertTrue(dao.addSongToPlaylist(Playlist(id=LIKED_PLAYLIST_ID,title="Liked Songs"),songs.first()))
            assertTrue(dao.savedTrack(songs.first().id)!!.liked)
            assertFalse(dao.addSongToPlaylist(Playlist(id=LIKED_PLAYLIST_ID,title="Liked Songs"),songs.first()))
        } finally {db.close()}
    }

}
