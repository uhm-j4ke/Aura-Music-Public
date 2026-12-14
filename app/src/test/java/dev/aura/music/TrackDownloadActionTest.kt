package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.offline.OfflineFileIndex
import dev.aura.music.offline.OfflineState
import dev.aura.music.offline.SmartDownloadIndex
import dev.aura.music.ui.TrackDownloadAction
import dev.aura.music.ui.missingDownloads
import dev.aura.music.ui.trackDownloadAction
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TrackDownloadActionTest {
    @get:Rule val temp = TemporaryFolder()
    private val song = Track("song", "Song", "Artist")
    private val direct = song.copy(id = "direct", source = "https://example.org/song", downloadAllowed = true)
    private val local = song.copy(id = "local", source = "content://audio/1")

    @Test fun onlySavedRecordingsOfferRemoveAndLocalFilesAreNeverQueued() {
        for (track in listOf(song, direct)) {
            assertEquals(TrackDownloadAction.Download, trackDownloadAction(track, null))
            assertEquals(TrackDownloadAction.Remove, trackDownloadAction(track, "Downloaded"))
            assertEquals("Remove download", trackDownloadAction(track, "Downloaded")?.label)
            assertNull(trackDownloadAction(track, "Removing"))
        }
        assertNull(trackDownloadAction(local, null))
        assertNull(trackDownloadAction(direct.copy(downloadAllowed = false), null))
    }

    @Test fun pendingPausedAndFailedJobsDoNotOfferASecondDownload() {
        for (status in listOf("Preparing", "Waiting for network", "Downloading", "Paused in Low energy")) {
            assertEquals(TrackDownloadAction.Cancel, trackDownloadAction(song, status))
        }
        assertEquals(TrackDownloadAction.Resume, trackDownloadAction(song, "Paused"))
        for (status in listOf("Failed", "File missing")) {
            assertEquals(TrackDownloadAction.Retry, trackDownloadAction(song, status))
        }
    }

    @Test fun collectionActionsSkipSavedActiveAndDuplicateTracks() {
        val tracks = listOf(song, local, direct, direct)
        for (status in listOf("Downloaded", "Paused", "Downloading", "Removing")) {
            val jobs = listOf(OfflineState(song.id, "Downloaded", automatic = true), OfflineState(direct.id, status))
            assertTrue(missingDownloads(tracks, jobs).isEmpty())
        }
        val saved = listOf(OfflineState(song.id, "Downloaded"))
        assertEquals(listOf(direct), missingDownloads(tracks, saved))
        assertEquals(listOf(direct), missingDownloads(tracks, saved + OfflineState(direct.id, "File missing")))
    }

    @Test fun removalSurvivesRestartWithoutTouchingOtherDownloadsOrAllowingStaleSmartClaims() {
        val root = temp.newFolder()
        val files = OfflineFileIndex(root)
        val smartRoot = temp.newFolder()
        val smart = SmartDownloadIndex(smartRoot)
        for (id in listOf("first", "second")) {
            files.prepare(id, 140, 3).writeBytes(byteArrayOf(1, 2, 3))
            files.complete(id)
            files.artwork(id).writeText("cover")
            repeat(3) { smart.listened(id, it.toLong()) }
            assertTrue(smart.claim(id))
        }
        val scheduled = smart.get("first")
        smart.userRemoved("first")
        files.remove("first")
        assertFalse(smart.claim("first", scheduled))
        val reopened = OfflineFileIndex(root)
        assertNull(reopened.completed("first"))
        assertFalse(reopened.artwork("first").exists())
        assertArrayEquals(byteArrayOf(1, 2, 3), reopened.completed("second")!!.readBytes())
        assertEquals("cover", reopened.artwork("second").readText())
        val index = SmartDownloadIndex(smartRoot)
        assertTrue(index.get("first").dormant)
        assertEquals(0, index.get("first").listens)
        assertTrue(index.automatic("second"))
    }
}
