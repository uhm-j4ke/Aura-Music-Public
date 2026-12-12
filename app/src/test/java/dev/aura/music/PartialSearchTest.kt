package dev.aura.music

import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.offline.OfflineState
import dev.aura.music.offline.completedDownloadTrackIds
import dev.aura.music.search.*
import dev.aura.music.provider.CatalogueItem
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Test

class PartialSearchTest {
    @Test fun removesOnlyTheSelectedRecentSearchAndKeepsStorageBounded() {
        val before = "Amber Skies\nSlow Motion\nAmber Skies"
        val removed = removeRecentSearch(before, "Amber Skies")
        assertEquals(listOf("Slow Motion"), recentSearches(removed))
        assertEquals(emptyList<String>(), recentSearches(""))
        val after = addRecentSearch((1..12).joinToString("\n"), "  Evening\nMix  ")
        assertEquals(listOf("Evening Mix") + (1..7).map { it.toString() }, recentSearches(after))
    }

    @Test fun deviceSearchMatchesSavedPlaylistsAndPlayableLocalMetadataOnly() {
        val tracks = listOf(
            Track("downloaded", "Night Walk", "Artist"),
            Track("document", "Walk Home", "Artist", album = "Night", source = "content://audio/1"),
            Track("file", "Something Else", "Night Walkers", source = "file:///local.mp3"),
            Track("partial", "Night Walk", "Artist"),
            Track("direct", "Night Walk", "Artist", source = "https://example.com/track"),
            Track("catalogue", "Night Walk", "Artist"),
        )
        val playlists = listOf(Playlist(id = "playlist", title = "Night Walk"))
        val states = listOf(OfflineState("downloaded", "Downloaded"), OfflineState("partial", "Downloading"))
        val results = searchOnDevice("nig wal", tracks, playlists, completedDownloadTrackIds(states))
        assertEquals(setOf("downloaded", "document", "file", "playlist"), results.map { it.id }.toSet())
        assertEquals("Playlists", results.first { it.id == "playlist" }.kind)
        assertTrue(searchOnDevice("...", tracks, playlists, completedDownloadTrackIds(states)).isEmpty())
        assertFalse(searchOnDevice("nig wal", tracks, playlists, emptySet()).any { it.id == "downloaded" })
    }
    @Test fun unfinishedWordsAccentsAndArtistTitleOrderMatch() {
        assertTrue(prefixMatch("oli exp","Expectations Olivia Rodrigo"))
        assertTrue(prefixMatch("beyon","Beyoncé"))
        assertTrue(prefixMatch("tay swi","Taylor Swift"))
        assertFalse(prefixMatch("ol ol","Olivia"))
    }
    @Test fun realCompletionExpandsPartialQueryAndPreservesMixedKinds() = runBlocking {
        val calls=mutableListOf<String>()
        val result=partialCatalogueSearch("tay swi","Blend",fetch={q,kind->
            calls+=q;assertEquals("Blend",kind)
            if(q=="taylor swift")listOf(CatalogueItem("artist","Taylor Swift","Artist",null,"Artists"),
                CatalogueItem("album","Album","Taylor Swift",null,"Albums")) else emptyList()
        },suggestions={listOf("taylor swift","unrelated")})
        assertEquals(setOf("Artists","Albums"),result.map{it.kind}.toSet())
        assertEquals(listOf("tay swi","taylor swift"),calls)
    }

    @Test fun cancelledSearchDoesNotContinueThroughSuggestionsOrCompletion() = runBlocking {
        var extraCalls=0
        val task=async {
            partialCatalogueSearch("tay","Blend",fetch={_,_->kotlinx.coroutines.delay(10000);extraCalls++;emptyList()},
                suggestions={kotlinx.coroutines.delay(10000);listOf("taylor swift")})
        }
        kotlinx.coroutines.delay(30);task.cancel();task.join()
        assertTrue(task.isCancelled);assertEquals(0,extraCalls)
    }

    @Test fun directOnlySearchReturnsCatalogueResultsWithoutStartingSpeculativeRequests() = runBlocking {
        val item = CatalogueItem("artist", "Taylor Swift", "Artist", null, "Artists")
        val calls = mutableListOf<Pair<String, String>>()
        var shown = emptyList<CatalogueItem>()
        val result = partialCatalogueSearch(
            "tay swi", "Artists",
            fetch = { query, kind ->
                calls += query to kind
                listOf(item)
            },
            suggestions = { error("Direct-only search must skip suggestion requests") },
            onDirect = { shown = it },
            onSuggestions = { error("Direct-only search has no suggestions to publish") },
            expandQuery = false,
        )
        assertEquals(listOf("tay swi" to "Artists"), calls)
        assertEquals(listOf(item), result)
        assertEquals(result, shown)
    }
    @Test fun suggestionFailureDoesNotEraseGoodResultsOrCrossFilters() = runBlocking {
        val album=CatalogueItem("album","Expectations","Olivia",null,"Albums")
        val result=partialCatalogueSearch("exp","Albums",fetch={_,kind->assertEquals("Albums",kind);listOf(album)},
            suggestions={throw java.io.IOException("fixture unavailable")})
        assertEquals(listOf(album),result)
    }

    @Test fun directMatchesArriveBeforeSlowSuggestionsAndCompletion() = runBlocking {
        val direct = CatalogueItem("direct", "Taylor Swift", "Artist", null, "Artists")
        val extra = CatalogueItem("extra", "Taylor Swift Live", "Album", null, "Albums")
        val firstUpdate = CompletableDeferred<List<CatalogueItem>>()
        val allowSuggestions = CompletableDeferred<Unit>()
        val finished = async {
            partialCatalogueSearch("tay swi", "Blend",
                fetch = { query, _ -> if (query == "tay swi") listOf(direct) else listOf(extra) },
                suggestions = { allowSuggestions.await(); listOf("taylor swift") },
                onDirect = { firstUpdate.complete(it) },
            )
        }
        assertEquals(listOf(direct), firstUpdate.await())
        assertFalse(finished.isCompleted)
        allowSuggestions.complete(Unit)
        assertEquals(listOf(direct, extra), finished.await())
    }

    @Test fun rankingKeepsTiesInOrderAndDeduplicatesByKindAndIdentity() {
        val exact = CatalogueItem("a", "Beyoncé", "", null, "Artists")
        val prefix = CatalogueItem("a", "Beyoncé Live", "", null, "Albums")
        val match = CatalogueItem("b", "Live", "Beyoncé", null, "Albums")
        val likeMatch = match.copy(id = "c")
        val unrelated = CatalogueItem("d", "Other", "", null, "Songs")
        assertEquals(listOf(exact, prefix, match, likeMatch, unrelated),
            rankSearch("beyonce", listOf(unrelated, match, prefix, likeMatch, exact, match.copy(title = "Beyoncé"))))
    }
}
