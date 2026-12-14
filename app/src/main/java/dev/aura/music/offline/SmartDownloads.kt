@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music.offline

import androidx.media3.exoplayer.offline.Download
import dev.aura.music.Graph
import dev.aura.music.data.Track
import java.io.IOException
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class SmartDownloadBlockedException(val reason: Int) : IOException(
    when (reason) {
        SMART_DISABLED -> "Smart downloads are off."
        SMART_LOW_ENERGY -> "Smart downloads are paused in Low energy."
        else -> "Waiting for automatic-download storage."
    }
)
internal data class SmartDownloadStatus(
    val enabled:Boolean=false,val usedBytes:Long=0,val limitBytes:Long=1024L*1024*1024,
    val automaticIds:Set<String> = emptySet(),val message:String?=null,
)

/** One application-owned policy coordinator. Media3 still owns every transfer. */
internal class SmartDownloads(private val graph:Graph,private val offline:OfflineStore,
    internal val index:SmartDownloadIndex) {
    val status=MutableStateFlow(SmartDownloadStatus())
    @Volatile private var settings=SmartDownloadSettings()
    private val preferencesReady = CompletableDeferred<Unit>()
    private val budget=Mutex()
    private var dirty=false
    private var worker:Job?=null
    private val powerRestricted get() = graph.ultraLowPower.value != false
    internal val automaticDownloadsAllowed get() = !powerRestricted && settings.pauseReason == null
    private val observedStates=mutableMapOf<String,Int>()
    fun start() {
        graph.scope.launch {
            graph.preferences.values.collect {prefs->
                val previous = settings
                val next = SmartDownloadSettings.from(prefs)
                if (next != previous) settings = next
                if (previous.pauseReason != next.pauseReason) {
                    worker?.cancel()
                    worker = null
                    if (next.pauseReason != null) status.value = status.value.copy(enabled = false)
                }
                val first = preferencesReady.complete(Unit)
                if (first || next != previous) schedule()
            }
        }
        graph.scope.launch {graph.activePlaybackId.collect {id->
            if (powerRestricted) return@collect
            if (id != null && index.automatic(id)) {
                protect { withContext(Dispatchers.IO) { index.touch(id, System.currentTimeMillis()) } }
            }
            if (automaticDownloadsAllowed) schedule()
        }}
    }
    fun setPowerRestricted(restricted: Boolean) {
        if (restricted) {
            worker?.cancel()
            worker = null
            dirty = false
            status.value = status.value.copy(enabled = false)
        } else schedule()
    }

    fun listened(id:String) {
        if (!automaticDownloadsAllowed) return
        graph.scope.launch {
            protect {
                val track=graph.dao.track(id) ?: return@protect
                if (track.source != null || !automaticDownloadsAllowed) return@protect
                withContext(Dispatchers.IO){index.listened(id,System.currentTimeMillis())}
                schedule()
            }
        }
    }
    fun changed(download:Download) {
        if (powerRestricted) return
        val previous=observedStates.put(download.request.id,download.state)
        if(previous==download.state)return
        graph.scope.launch {
            protect {if(index.automatic(download.request.id))withContext(Dispatchers.IO) {
                when(download.state) {
                    Download.STATE_COMPLETED -> index.release(download.request.id)
                    Download.STATE_FAILED -> if(download.stopReason==0)
                        index.failed(download.request.id,System.currentTimeMillis()+60*60*1000L)
                    Download.STATE_STOPPED -> index.release(download.request.id)
                }
            }}
            schedule()
        }
    }
    fun removed(id:String) {observedStates.remove(id);schedule()}
    fun schedule() {
        if (powerRestricted || !preferencesReady.isCompleted) return
        dirty=true
        if(worker?.isActive==true)return
        worker=graph.scope.launch {
            do {
                dirty=false;delay(150)
                try {reconcile()}
                catch(cancel:CancellationException){throw cancel}
                catch(_:Exception){status.value=status.value.copy(message="Smart downloads will retry when the app is available.")}
            } while(dirty)
        }
    }
    private suspend fun jobs():List<Download> = withContext(Dispatchers.IO) {
        buildList {offline.manager.downloadIndex.getDownloads().use {cursor->while(cursor.moveToNext())add(cursor.download)}}
    }
    private suspend fun items(downloads:List<Download>):List<SmartBudgetItem> = withContext(Dispatchers.IO) {
        val byId=downloads.associateBy{it.request.id}
        index.all().filter{it.ownership==DownloadOwnership.Automatic}.map {record->
            val job=byId[record.id]
            SmartBudgetItem(record.id,offline.files.diskBytes(record.id),record.reserved,record.lastPlayed,true,
                job?.state in listOf(Download.STATE_COMPLETED,Download.STATE_FAILED,Download.STATE_STOPPED) || job==null)
        }
    }
    private suspend fun pause(id: String, reason: Int) = withContext(Dispatchers.Main.immediate) {
        if (!index.automatic(id)) return@withContext
        val job = offline.manager.currentDownloads.firstOrNull { it.request.id == id } ?: return@withContext
        val canPause = if (reason == SMART_STORAGE) automaticDownloadsAllowed &&
            (job.stopReason == 0 || job.stopReason in SMART_POLICY_STOP_REASONS)
        else settings.pauseReasonForJob(job.isActiveTransfer(), job.stopReason) == reason
        if (canPause) offline.manager.setStopReason(id, reason)
    }
    suspend fun begin(id: String) {
        if (!index.automatic(id)) return
        preferencesReady.await()
        if (!index.automatic(id)) return
        val reason = settings.pauseReason ?: return
        pause(id, reason)
        if (index.automatic(id) && settings.pauseReason != null) throw SmartDownloadBlockedException(reason)
    }
    suspend fun reserve(id:String,audioBytes:Long) {
        begin(id)
        if(!index.automatic(id))return
        val track=graph.dao.track(id)
        // Cover downloads are bounded at4MiB. Reserve them before audio so parallel jobs cannot overbook.
        val coverBytes=withContext(Dispatchers.IO) {
            val cover=offline.files.artwork(id)
            if(cover.isFile)cover.length() else if(track?.artwork?.startsWith("https://")==true ||
                offline.files.originalArtwork(id)?.startsWith("https://")==true)4L*1024*1024 else 0L
        }
        val wanted=audioBytes+4096L+coverBytes
        withContext(Dispatchers.IO){index.wanted(id,wanted)}
        reserveCost(id,wanted)
    }
    private suspend fun reserveCost(id:String,wanted:Long) = budget.withLock {
        repeat(3) {
            begin(id)
            if(!index.automatic(id))return@withLock
            val plan=planSmartSpace(id,wanted,items(jobs()),settings.limitBytes,graph.activePlaybackId.value)
            if(!plan.fits){pause(id,SMART_STORAGE);throw SmartDownloadBlockedException(SMART_STORAGE)}
            if(plan.evict.isEmpty()) {
                withContext(Dispatchers.IO){index.reserve(id,wanted)}
                return@withLock
            }
            for(victim in plan.evict)evict(victim)
        }
        pause(id,SMART_STORAGE);throw SmartDownloadBlockedException(SMART_STORAGE)
    }
    private suspend fun evict(id:String) {
        val track=graph.dao.track(id)
        val original=withContext(Dispatchers.IO){offline.files.originalArtwork(id)}
        if(track?.artwork?.startsWith("file:")==true && index.automatic(id))
            graph.dao.putTracks(listOf(track.copy(artwork=original)))
        val sent=withContext(Dispatchers.Main.immediate) {
            if(!index.automatic(id) || graph.activePlaybackId.value==id)false
            else {
                index.evicted(id)
                offline.manager.removeDownload(id)
                true
            }
        }
        if(!sent)return
        withTimeout(15000) {
            while(withContext(Dispatchers.IO) {
                offline.manager.downloadIndex.getDownload(id)!=null || offline.files.diskBytes(id)>0
            })delay(100)
        }
    }
    private suspend fun reconcile() {
        var downloads=jobs()
        // A pre-existing request without explicit automatic ownership is always manual.
        withContext(Dispatchers.IO) {downloads.filter{!index.automatic(it.request.id)}.forEach {
            if(index.get(it.request.id).ownership==DownloadOwnership.None && index.get(it.request.id).listens>0)index.promote(it.request.id)
        }}
        val automatic=downloads.filter{index.automatic(it.request.id)}
        if (settings.pauseReason != null) {
            automatic.forEach { job ->
                settings.pauseReasonForJob(job.isActiveTransfer(), job.stopReason)?.let { pause(job.request.id, it) }
            }
        } else {
            val all=items(downloads)
            if(all.sumOf{maxOf(it.bytes,it.reserved)}>settings.limitBytes) {
                automatic.filter{it.state in listOf(Download.STATE_DOWNLOADING,Download.STATE_QUEUED)}
                    .forEach{pause(it.request.id,SMART_STORAGE)}
                budget.withLock {
                    val plan=planSmartSpace("",0,items(jobs()),settings.limitBytes,graph.activePlaybackId.value)
                    if(plan.fits)plan.evict.forEach{evict(it)}
                }
            }
            downloads=jobs()
            for(job in downloads.filter{index.automatic(it.request.id) &&
                it.stopReason in SMART_POLICY_STOP_REASONS}) {
                val record=index.get(job.request.id)
                try {
                    if(record.wanted>0)reserveCost(record.id,record.wanted)
                    if (automaticDownloadsAllowed && index.automatic(record.id) &&
                        offline.manager.currentDownloads.any { it.request.id == record.id && it.stopReason in SMART_POLICY_STOP_REASONS }
                    ) offline.manager.setStopReason(record.id, 0)
                } catch(_:SmartDownloadBlockedException){/* Waiting for a changed cap/pin, not a failed download. */}
            }
            val byId=downloads.associateBy{it.request.id}
            val now=System.currentTimeMillis()
            val eligible=index.all().filter{it.ownership!=DownloadOwnership.Manual && !it.dormant &&
                it.listens>=settings.listens && it.retryAt<=now}.sortedByDescending{it.lastPlayed}
            for(record in eligible) {
                val existing=byId[record.id]
                if(existing!=null) {
                    if(index.automatic(record.id) && existing.state==Download.STATE_FAILED && existing.stopReason==0)
                        offline.retry(record.id)
                    continue
                }
                val track=graph.dao.track(record.id) ?: continue
                if(track.source!=null)continue
                if (automaticDownloadsAllowed && index.claim(record.id, record)) offline.queueAutomatic(track)
            }
        }
        val current=items(jobs())
        status.value=SmartDownloadStatus(automaticDownloadsAllowed,current.sumOf{it.bytes},settings.limitBytes,
            index.all().filter{it.ownership==DownloadOwnership.Automatic}.map{it.id}.toSet(),
            when {
                settings.pauseReason == SMART_LOW_ENERGY -> "Smart downloads are paused in Low energy."
                current.any { it.id == graph.activePlaybackId.value && it.bytes > settings.limitBytes } ->
                    "The playing download is protected until playback changes."
                else -> null
            })
    }
    fun clearAutomatic() {
        if (powerRestricted) return
        graph.scope.launch {
            protect {budget.withLock {index.all().filter{it.ownership==DownloadOwnership.Automatic}.forEach {evict(it.id)}}}
            schedule()
        }
    }
    private suspend fun protect(block:suspend ()->Unit) {
        try {block()}
        catch(cancel:CancellationException){throw cancel}
        catch(_:Exception) {status.value=status.value.copy(message="Smart downloads could not update storage. Check free space and try again.")}
    }
}

private fun Download.isActiveTransfer() =
    state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING
