@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music.playback

import androidx.media3.common.Player
import dev.aura.music.data.Track
import dev.aura.music.data.SavedTrack
import kotlinx.coroutines.*

/** Pure selection never replaces manual entries or queues a repeated recording. */
internal fun infiniteCandidates(related:List<Track>,personal:List<Track>,excluded:Set<String>,limit:Int=8):List<Track> =
    buildList {
        for(i in 0 until maxOf(related.size,personal.size)) {
            related.getOrNull(i)?.let(::add)
            if(i%3==0) personal.getOrNull(i/3)?.let(::add)
        }
        addAll(personal)
    }.asSequence().filter{it.source==null && it.id !in excluded}
        .distinctBy{it.id}.take(limit).toList()

/** Old history has no counter: every comparator branch must still return Long. */
internal fun rankedListeningHistory(saved:List<SavedTrack>,prefs:Map<String,String>):List<SavedTrack> =
    saved.filter{it.playedAt>0 || it.liked}.sortedWith(
        compareByDescending<SavedTrack>{prefs["listenCount:${it.trackId}"]?.toLongOrNull() ?: 0L}
            .thenByDescending{it.playedAt})

/** Service-owned, bounded look-ahead. Every suspended operation is followed by an identity/revision check. */
internal class InfinitePlayback(
    private val player:Player,private val scope:CoroutineScope,
    private val revision:()->Long,
    private val load:suspend (String)->List<Track>,
    private val persist:suspend (List<Track>)->Unit,
    private val append:(Track)->Unit,
    private val message:(String)->Unit,
    private val clock:()->Long={android.os.SystemClock.elapsedRealtime()},
) {
    private var enabled=false
    private var job:Job?=null
    private var retryAt=0L
    private var lastFailure=false
    fun enable(value:Boolean) {
        if(enabled==value)return
        enabled=value;retryAt=0;lastFailure=false
        if(!value){job?.cancel();job=null}
    }
    fun tick() {
        if(!enabled || job?.isActive==true || clock()<retryAt || !player.playWhenReady ||
            player.playerError!=null || player.repeatMode!=Player.REPEAT_MODE_OFF)return
        val item=player.currentMediaItem ?: return
        val id=item.mediaMetadata.extras?.getString("trackId") ?: return
        val order=playbackOrderIndices(player)
        if(order.size-order.indexOf(player.currentMediaItemIndex)-1>2)return
        val expectedRevision=revision()
        val entry=item.mediaId
        fun valid()=enabled && player.playWhenReady && player.repeatMode==Player.REPEAT_MODE_OFF &&
            player.playerError==null && player.currentMediaItem?.mediaId==entry && revision()==expectedRevision
        retryAt=clock()+12000
        job=scope.launch {
            var stage="loading"
            try {
                val candidates=withTimeout(30000){load(id)}
                if(!valid())return@launch
                val excluded=(0 until player.mediaItemCount).mapNotNull{
                    player.getMediaItemAt(it).mediaMetadata.extras?.getString("trackId")}.toSet()
                val additions=infiniteCandidates(candidates,emptyList(),excluded)
                if(additions.isEmpty())throw IllegalStateException("No new recommendations")
                stage="persisting"
                persist(additions)
                if(!valid())return@launch
                val ended=player.playbackState==Player.STATE_ENDED
                stage="appending"
                additions.forEach(append)
                if(ended && player.playWhenReady && player.currentMediaItem?.mediaId==entry) {
                    if(player.hasNextMediaItem())player.seekToNextMediaItem()
                    player.prepare()
                }
                lastFailure=false
            } catch(timeout:TimeoutCancellationException) {
                retryAt=clock()+60000
                if(enabled && !lastFailure)message("Infinite playback timed out. Your queue is unchanged; retrying when connected.")
                lastFailure=true
            } catch(cancel:CancellationException) {throw cancel}
            catch(error:Exception) {
                // Code locations only: messages/causes can contain private media URLs.
                val locations=error.stackTrace.filter{it.className.startsWith("dev.aura.music")}
                    .take(3).joinToString {"${it.className}.${it.methodName}:${it.lineNumber}"}
                android.util.Log.d("AuraInfinite","$stage ${error.javaClass.name} at $locations")
                retryAt=clock()+60000
                if(enabled && !lastFailure)message("Infinite playback could not load recommendations. Your queue is unchanged; retrying when connected.")
                lastFailure=true
            }
        }
    }
}
