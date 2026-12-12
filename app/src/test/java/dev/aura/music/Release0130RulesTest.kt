package dev.aura.music

import dev.aura.music.analytics.*
import dev.aura.music.data.*
import dev.aura.music.home.*
import dev.aura.music.provider.ArtistProfile
import dev.aura.music.provider.ArtistShelf
import dev.aura.music.provider.CatalogueItem
import dev.aura.music.ui.*
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Release0130RulesTest {
    private val a = Track("a", "Half Light", "Mira Vale", "Night Windows")
    private val b = Track("b", "Sky Blue", "Nova Lane", "Indigo Bloom")
    private val c = Track("c", "Afterglow", "Mira Vale", "Night Windows", source = "content://aura/afterglow")
    private val days = 86_400_000L

    @Test fun blackAndBlurAreMutuallyExclusiveAndKeepPlayerPreferences() {
        val original = mapOf("interfaceStyle" to "Pulse", "playerLayout" to "Spotify",
            "spotifyLiveBlur" to "true", appBackgroundKey(InterfaceStyle.Pulse) to AppBackground.ArtworkBlur.name)
        val black = original + appBackgroundSettings(InterfaceStyle.Pulse, AppBackground.Black)
        assertEquals(AppBackground.Black, appBackground(black))
        assertEquals(AppBackground.Black, appBackground(black, InterfaceStyle.Classic))
        assertEquals(PlayerBackground.LiveBlur, PlayerBackground.selected(black))
        val blur = black + appBackgroundSettings(InterfaceStyle.Pulse, AppBackground.ArtworkBlur)
        assertEquals(AppBackground.ArtworkBlur, appBackground(blur))
        assertEquals("false", blur[SOLID_BLACK_BACKGROUND])
        val spotify = appBackgroundKey(InterfaceStyle.Spotify) to legacySpotifyAppBackground(blur["spotifyLiveBlur"]).name
        val full = blur + spotify + PlayerBackground.FullCover.settings()
        assertEquals(PlayerBackground.FullCover, PlayerBackground.selected(full))
        assertEquals(AppBackground.ArtworkBlur, appBackground(full, InterfaceStyle.Spotify))
        assertFalse(playerBackdropMode(full, landscape = true).fullCover)
        val colours = full + PlayerBackground.Colours.settings()
        assertEquals(PlayerBackground.Colours, PlayerBackground.selected(colours))
        assertFalse(playerBackdropMode(colours).spotifyLiveBlur)
    }

    @Test fun smartPlaylistsRespectSourceTimeRepeatCountsAndOfflineAvailability() {
        val now = 100 * days
        val rows = listOf(SavedTrack(a.id, true, 40 * days), SavedTrack(b.id, true, 92 * days))
        val prefs = mapOf("listenCount:a" to "2", "listenCount:b" to "8", "listenCount:c" to "malformed")
        val tracks = listOf(a, b, c, Track("catalogue-only", "Not saved", "Someone"))
        val liked = SmartPlaylist("rule", "Older favourites", SmartSource.Liked, SmartRule.Month)
        fun results(rule: SmartPlaylist, settings: Map<String, String> = prefs) =
            smartPlaylistTracks(rule, tracks, rows, emptyList(), setOf(a.id), settings, now).map(Track::id)
        assertEquals(listOf(a.id), results(liked))
        assertEquals(listOf(a.id), results(liked.copy(source = SmartSource.Downloads, rule = SmartRule.Repeats)))
        assertEquals(listOf(b.id, a.id), results(liked.copy(rule = SmartRule.Repeats)))
        assertEquals(listOf(a.id), results(liked.copy(rule = SmartRule.Repeats), prefs + ("offlineOnly" to "true")))
        assertEquals(listOf(c.id), results(liked.copy(source = SmartSource.Library, rule = SmartRule.Unplayed)))
    }

    @Test fun playlistPreviewIsBoundedAndUsesOnlySongsFromThatPlaylist() {
        val longer = (1..20).map { a.copy(id = "item-$it") }
        val saved = mapOf(b.id to SavedTrack(b.id, liked = true))
        val favourites = playlistPreviewTracks(listOf(a, b, b, c), saved, emptyMap(), PlaylistPreviewMode.Favourites, null)
        assertEquals(listOf(b), favourites)
        assertEquals(listOf(a, c), playlistPreviewTracks(listOf(a, b, c), saved,
            emptyMap(), PlaylistPreviewMode.Artist, "mira vale"))
        assertEquals(listOf(c, b, a), playlistPreviewTracks(listOf(a, b, c), saved,
            mapOf("listenCount:a" to "5", "listenCount:b" to "1"), PlaylistPreviewMode.LessPlayed, null))
        val sample = playlistPreviewTracks(longer, saved, emptyMap(), PlaylistPreviewMode.ABitOfEverything, null)
        assertEquals(8, sample.distinct().size)
        assertEquals(longer.first(), sample.first())
        assertEquals(longer.last(), sample.last())
    }

    @Test fun trendsUseRecordedFirstListenAndCompareMatchingWeekdays() {
        val today = LocalDate.of(2026, 12, 2)
        val zone = ZoneId.of("Europe/London")
        fun listen(track: Track, daysAgo: Long) = Listen("${track.id}-$daysAgo",
            ListeningTrack(track.id, track.title, track.artist, track.album, null),
            today.minusDays(daysAgo).atStartOfDay(zone).toInstant().toEpochMilli(), 60_000)
        val history = listOf(listen(a, 0), listen(b, 7), listen(a, 8), listen(c, 4), listen(a, 50))
        val trends = listeningTrends(history, today, zone)
        assertEquals(60_000L, trends.thisWeekMillis)
        assertEquals(120_000L, trends.previousWeekMillis)
        assertEquals("Mira Vale" to today.minusDays(50), trends.artistFirstPlays.last())
        assertEquals(RevisitedAlbum("Night Windows", "Mira Vale", 4), trends.revisitedAlbums.first())
        val selectedWeek = ListeningWeek(today.minusDays(9))
        val recap = summarizeListening(history, zone)
        assertTrue(recapShareStats(recap, selectedWeek, emptyMap()).none { it.label == "Listening age" })
        assertTrue(recapShareStats(recap, selectedWeek, mapOf(a.id to 2015)).any { it.label == "Listening age" })
    }

    @Test fun followedReleasesInfluenceYourMixOnlyWhileEnabled() = runBlocking {
        var prefs = mapOf(FOLLOWED_ARTISTS to """[{"id":"artist-id","name":"Mira","photo":null}]""")
        var requests = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = PersonalMixController(scope, { emptyList() }, { emptyList() }, { prefs },
            related = { emptyList() }, persist = {}, followedReleases = { follows ->
                assertEquals(listOf("artist-id"), follows.map { it.id })
                requests++
                listOf(a)
            },
        )
        try {
            controller.prepare()
            assertEquals(0, requests)
            prefs += MIX_FOLLOWED_RELEASES to "true"
            controller.prepare()
            assertEquals(listOf(a), withTimeout(1000) { controller.state.first { !it.loading } }.tracks)
            assertEquals(1, requests)
            prefs += "offlineOnly" to "true"
            controller.prepare()
            assertEquals(emptyList<Track>(), controller.state.value.tracks)
            assertEquals(1, requests)
        } finally {
            scope.cancel()
        }
    }

    @Test fun releaseFeedKeepsProviderIdsAndOmitsOldAndGuestReleases() {
        fun release(id: String, year: Int?, kind: String) =
            CatalogueItem(id, id, "", null, "Albums", releaseYear = year, releaseKind = kind)
        val profile = ArtistProfile("artist-id", "Mira", null, null, null, listOf(
            ArtistShelf("Albums", listOf(release("archive", 2005, "Album"), release("current", 2026, "Album"),
                release("future", 2027, "Album"), release("undated", null, "Album"))),
            ArtistShelf("Singles", listOf(release("current", 2026, "Album"), release("single", 2025, "Single"))),
            ArtistShelf("Appears on", listOf(release("compilation", 2026, "Album"))),
        ))
        assertEquals(listOf("current", "single", "undated"), recentArtistReleases(profile, 2026).map { it.id })
    }
}
