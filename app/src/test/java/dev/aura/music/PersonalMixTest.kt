package dev.aura.music

import dev.aura.music.data.*
import dev.aura.music.home.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class PersonalMixTest {
    @Test fun explicitFeedbackBoostsUnplayedSongsAndPlaylistExclusionMatchesEntries() {
        val tracks = listOf("neutral", "more", "less", "hide").map { Track(it, it, "Artist") }
        val saved = listOf(SavedTrack("neutral", liked = true), SavedTrack("less", liked = true), SavedTrack("hide", liked = true))
        val prefs = mapOf(
            MIX_FEEDBACK + "more" to MixFeedback.More.name,
            MIX_FEEDBACK + "less" to MixFeedback.Less.name,
            MIX_FEEDBACK + "hide" to MixFeedback.Hidden.name,
            MIX_EXCLUDED_PLAYLIST + "mix" to "true",
            "listenCount:less" to "1000000",
        )
        assertEquals(listOf("more", "neutral", "less"), personalSeeds(tracks, saved, prefs, 10000).map { it.id })
        val excluded = mixExcludedTracks(listOf(Entry(playlistId = "mix", position = 0, trackId = "neutral",
            title = "Neutral", artist = "Artist")), prefs)
        assertFalse(mixTrackAllowed(tracks.first(), prefs, excluded))
        assertFalse(mixTrackAllowed(tracks.last(), prefs, excluded))
    }

    @Test fun likesFrequencyAndRecencyPersonaliseTheSeedOrder() {
        val songs=(1..3).map{Track("$it","Song $it","Artist $it")}
        val saved=listOf(SavedTrack("1",playedAt=100000),SavedTrack("2",liked=true,playedAt=1),SavedTrack("3",playedAt=1))
        val ranked=personalSeeds(songs,saved,mapOf("listenCount:1" to "bad","listenCount:3" to "100"),100000)
        assertEquals(listOf("3","2","1"),ranked.map{it.id})
        assertTrue(personalSeeds(songs,emptyList(),emptyMap(),100000).isEmpty())
    }
    @Test fun mixUsesActualRecordingsDeduplicatesAndInterleavesRelatedMusic() {
        val known=(1..4).map{Track("$it","Known $it","Artist A",artwork="cover:$it")}
        val related=listOf(known.first(),Track("new","Related","Artist B",artwork="provider:cover"))
        val mixed=blendPersonalMix(known,related)
        assertEquals(5,mixed.size);assertEquals("new",mixed[2].id)
        assertEquals("provider:cover",mixed[2].artwork);assertEquals(known.first(),mixed.first())
        assertEquals(mixed.size,mixed.distinctBy{it.id}.size)
    }
    @Test fun changingTasteRejectsStaleRecommendationsAndUnchangedTasteUsesCache() = runBlocking {
        val a=Track("a","A","Artist A");val b=Track("b","B","Artist B")
        var saved=listOf(SavedTrack("a",liked=true));val gate=CompletableDeferred<Unit>();val began=CompletableDeferred<Unit>()
        val calls=mutableListOf<String>();val stored=mutableListOf<String>()
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Unconfined)
        val controller=PersonalMixController(scope,{listOf(a,b)},{saved},{emptyMap()},related={seed->
            calls+=seed.id
            if(seed.id=="a")withContext(NonCancellable){began.complete(Unit);gate.await()}
            listOf(Track("related-${seed.id}","Related","Source artist"))
        },persist={stored+=it.map{t->t.id}},clock={100000})
        try {
            controller.prepare();began.await()
            saved=listOf(SavedTrack("b",liked=true));controller.prepare()
            yield();assertEquals("b",controller.state.value.tracks.first().id)
            controller.prepare();assertEquals(1,calls.count{it=="b"})
            gate.complete(Unit);yield()
            assertEquals("b",controller.state.value.tracks.first().id)
            assertFalse(controller.state.value.tracks.any{it.id=="related-a"})
            assertFalse("stale response must not be persisted",stored.contains("related-a"))
        } finally {gate.complete(Unit);scope.cancel()}
    }
}
