package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.provider.ArtistCredit
import dev.aura.music.provider.CatalogueItem
import dev.aura.music.provider.CatalogueSongMetadata
import dev.aura.music.search.onlineCatalogueResults
import dev.aura.music.search.rankSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineCatalogueResultsTest {
    private val firstId = "aaaaaaaaaaa"
    private val secondId = "bbbbbbbbbbb"
    private val artist = ArtistCredit("artist-canonical", "Mira Vale")

    private fun song(
        id: String,
        title: String = "Afterglow",
        release: String? = "release-canonical",
        duration: Long = 240_000,
        credit: ArtistCredit = artist,
        watchId: String? = id,
        explicit: Boolean = false,
        isrc: String? = null,
        source: String? = null,
    ) = CatalogueItem(
        id, title, credit.name, null, "Songs",
        Track(id, title, credit.name, duration = duration, source = source, isrc = isrc),
        songMetadata = CatalogueSongMetadata(listOf(credit), release, watchId, null, explicit),
    )

    @Test fun confirmedDuplicatesShareAGroupAndKeepTheHighestRankedOriginalRow() {
        val first = song(firstId)
        val duplicate = song(secondId)
        val playlist = CatalogueItem(firstId, "Afterglow", "Playlist", null, "Playlists")
        val local = song("local-audio", source = "content://library/afterglow").copy(songMetadata = null)
        val online = listOf(duplicate, first, playlist)
        val ranked = rankSearch("Afterglow", listOf(local, duplicate, playlist, first))
        val presentation = onlineCatalogueResults(ranked, online)

        assertEquals(listOf(local, duplicate, playlist), presentation.items)
        assertSame(duplicate.track, presentation.items[1].track)
        assertEquals(listOf(setOf(firstId, secondId)), presentation.recordingGroups)
        assertEquals(listOf(local, duplicate, playlist, first), ranked)
    }

    @Test fun trustedWatchAndIsrcIdentityCanCorroborateDifferentCatalogueReleases() {
        val first = song(firstId, isrc = "GB-ABC-26-12345")
        val sameWatch = song(secondId, release = "another-release", watchId = firstId)
        val sameIsrc = song("ccccccccccc", release = "third-release", isrc = "GBABC2612345")
        for (duplicate in listOf(sameWatch, sameIsrc)) {
            val rows = listOf(first, duplicate)
            val result = onlineCatalogueResults(rows, rows)
            assertEquals(listOf(first), result.items)
            assertEquals(listOf(setOf(first.id, duplicate.id)), result.recordingGroups)
        }
    }

    @Test fun keepsDistinctEditionsAndTitleOnlyMatchesSeparate() {
        val first = song(firstId)
        val otherRows = listOf(
            song(secondId, title = "Afterglow (Live)"),
            song("ccccccccccc", title = "Afterglow (Acoustic)"),
            song("ddddddddddd", title = "Afterglow (Club Remix)"),
            song("eeeeeeeeeee", title = "Afterglow (Re-recorded)"),
            song("fffffffffff", release = "another-release"),
            song("ggggggggggg", release = null),
            song("hhhhhhhhhhh", duration = 0),
            song("iiiiiiiiiii", duration = 241_000),
            song("jjjjjjjjjjj", credit = artist.copy(id = "unrelated-artist")),
            song("kkkkkkkkkkk", credit = artist.copy(id = null)),
            song("lllllllllll", explicit = true),
        )
        val rows = listOf(first) + otherRows
        val result = onlineCatalogueResults(rows, rows)
        assertEquals(rows, result.items)
        assertTrue(result.recordingGroups.isEmpty())
    }

    @Test fun keepsAmbiguousBridgesAndRowsOutsideTheOnlineCatalogueSeparate() {
        val first = song(firstId, isrc = "GBABC2612345")
        val bridge = song(secondId)
        val differentRecording = song("ccccccccccc", isrc = "GBABC2612346")
        val target = listOf(first, bridge, differentRecording)
        assertEquals(target, onlineCatalogueResults(target, target).items)
        assertEquals(target, onlineCatalogueResults(target, emptyList()).items)

        val downloadedRow = bridge.copy(songMetadata = null)
        val deviceRows = listOf(first, downloadedRow)
        assertEquals(deviceRows, onlineCatalogueResults(deviceRows, listOf(first)).items)
    }
}
