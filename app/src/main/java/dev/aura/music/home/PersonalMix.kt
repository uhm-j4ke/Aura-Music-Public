package dev.aura.music.home

import dev.aura.music.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.ln

internal data class PersonalMixState(val tracks:List<Track> = emptyList(),val loading:Boolean=false,val recommended:Int=0)

internal const val MIX_FEEDBACK = "mixFeedback:"
internal const val MIX_EXCLUDED_PLAYLIST = "mixExcludedPlaylist:"

internal enum class MixFeedback(val label: String) {
    More("More like this"), Less("Less like this"), Hidden("Hide from Your Mix");

    companion object {
        fun from(value: String?) = entries.firstOrNull { it.name == value }
    }
}

internal fun mixExcludedTracks(entries: List<Entry>, prefs: Map<String, String>): Set<String> = entries
    .asSequence().filter { prefs[MIX_EXCLUDED_PLAYLIST + it.playlistId] == "true" }
    .mapNotNull { it.trackId }.toSet()

internal fun mixTrackAllowed(track: Track, settings: Map<String, String>, excluded: Set<String>) =
    track.id !in excluded && MixFeedback.from(settings[MIX_FEEDBACK + track.id]) != MixFeedback.Hidden

internal fun personalSeeds(tracks:List<Track>,saved:List<SavedTrack>,prefs:Map<String,String>,now:Long):List<Track> {
    val byId=tracks.associateBy{it.id}
    val known = saved.associateBy { it.trackId }
    val explicit = tracks.filter { prefs[MIX_FEEDBACK + it.id] == MixFeedback.More.name && it.id !in known }
        .map { SavedTrack(it.id) }
    return (saved + explicit).filter {
        val feedback = MixFeedback.from(prefs[MIX_FEEDBACK + it.trackId])
        feedback != MixFeedback.Hidden && (it.liked || it.playedAt > 0 || feedback == MixFeedback.More)
    }.sortedWith(compareBy<SavedTrack> {
        when (MixFeedback.from(prefs[MIX_FEEDBACK + it.trackId])) {
            MixFeedback.More -> 0
            MixFeedback.Less -> 2
            else -> 1
        }
    }.thenByDescending {s->
        val plays=(prefs["listenCount:${s.trackId}"]?.toLongOrNull() ?: 0L).coerceIn(0,1000000)
        val days=((now-s.playedAt).coerceAtLeast(0)/86400000.0)
        (if(s.liked)20.0 else 0.0)+ln(plays+1.0)*8.0+(if(s.playedAt>0)8.0/(1.0+days) else 0.0)
    }.thenByDescending{it.playedAt}.thenBy{it.trackId}).mapNotNull{byId[it.trackId]}.distinctBy{it.id}
}

/** Familiar favourites interleave with genuine radio results; identities/artwork are never substituted. */
internal fun blendPersonalMix(seeds:List<Track>,related:List<Track>):List<Track> {
    val candidates=mutableListOf<Track>()
    val known=seeds.take(35);val ids=seeds.mapTo(hashSetOf()){it.id};val discovery=related.filter{it.id !in ids}.take(30)
    var a=0;var b=0
    while(a<known.size || b<discovery.size) {
        repeat(2){if(a<known.size)candidates+=known[a++]}
        if(b<discovery.size)candidates+=discovery[b++]
    }
    val remaining=candidates.distinctBy{it.id}.toMutableList();val result=mutableListOf<Track>()
    while(remaining.isNotEmpty() && result.size<50) {
        val repeated=result.takeLast(2).takeIf{it.size==2 && it[0].artist.equals(it[1].artist,true)}?.first()?.artist
        val next=if(repeated==null)0 else remaining.indexOfFirst{!it.artist.equals(repeated,true)}.coerceAtLeast(0)
        result+=remaining.removeAt(next)
    }
    return result
}

/** Home-only, cached personalization. It never edits a running queue until the user presses Play. */
internal class PersonalMixController(private val scope:CoroutineScope,
    private val tracks:()->List<Track>,private val saved:()->List<SavedTrack>,private val prefs:()->Map<String,String>,
    private val related:suspend(Track)->List<Track>,private val persist:suspend(List<Track>)->Unit,
    private val clock:()->Long=System::currentTimeMillis, private val playlistEntries: () -> List<Entry> = { emptyList() },
    private val followedReleases: suspend (List<FollowedArtist>) -> List<Track> = { emptyList() }) {
    val state=MutableStateFlow(PersonalMixState())
    private var preparedAt=0L;private var key:String?=null;private var revision=0L;private var job:Job?=null
    private val cache=linkedMapOf<String,Pair<Long,List<Track>>>()
    fun cancelPreparation() {
        if (job?.isActive != true) return
        revision++
        job?.cancel()
        key = null
        state.value = state.value.copy(loading = false)
    }

    fun prepare(force:Boolean=false) {
        val snapshot=saved();val settings=prefs()
        if (dev.aura.music.ultraLowPowerEnabled(settings)) return
        val excluded = mixExcludedTracks(playlistEntries(), settings)
        val feedback = settings.filterKeys { it.startsWith(MIX_FEEDBACK) && settings[it].orEmpty().isNotBlank() }
        val seeds=personalSeeds(tracks(),snapshot,settings,clock()).filter { it.id !in excluded }
        val follows = if (settings[MIX_FOLLOWED_RELEASES] == "true" && settings["offlineOnly"] != "true")
            followedArtists(settings[FOLLOWED_ARTISTS]) else emptyList()
        val signature=seeds.take(35).joinToString("|"){t->val s=snapshot.find{it.trackId==t.id};"${t.id}:${s?.liked}:${s?.playedAt}:${settings["listenCount:${t.id}"]}"} +
            excluded.sorted().joinToString(prefix = "#") + feedback.toSortedMap() + follows.joinToString { it.id }
        if(!force && signature==key && clock()-preparedAt<15*60*1000)return
        key=signature;preparedAt=clock();val version=++revision;job?.cancel()
        val seed=seeds.firstOrNull{it.source==null && settings[MIX_FEEDBACK + it.id] != MixFeedback.Less.name}
        state.value=PersonalMixState(blendPersonalMix(seeds,emptyList()),seed!=null || follows.isNotEmpty())
        if(seed==null && follows.isEmpty())return
        job=scope.launch {
            val newReleases = async {
                if (follows.isEmpty()) emptyList()
                else try {
                    withTimeoutOrNull(12_000) { followedReleases(follows) }.orEmpty()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val relatedSongs=if(seed==null) emptyList() else try {
                val cached=cache[seed.id]?.takeIf{!force}?.takeIf{clock()-it.first<15*60*1000}
                cached?.second ?: withTimeoutOrNull(12000){related(seed)}.orEmpty().distinctBy{it.id}.take(40).also {
                    if(cache.size>=12)cache.remove(cache.keys.first())
                    cache[seed.id]=clock() to it
                }
            } catch(cancel:CancellationException){throw cancel} catch(_:Exception){emptyList()}
            val recommendations = (newReleases.await() + relatedSongs).distinctBy { it.id }
            if(version!=revision)return@launch
            try {persist(recommendations)}catch(cancel:CancellationException){throw cancel}catch(_:Exception){/* Known saved tracks remain usable. */}
            if(version!=revision)return@launch
            val allowed = recommendations.filter { mixTrackAllowed(it, settings, excluded) }
                .sortedBy { settings[MIX_FEEDBACK + it.id] == MixFeedback.Less.name }
            val mixed=blendPersonalMix(seeds,allowed)
            state.value=PersonalMixState(mixed,false,mixed.count{t->seeds.none{it.id==t.id}})
        }
    }
}
