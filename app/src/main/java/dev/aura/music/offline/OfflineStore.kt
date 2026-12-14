@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music.offline

import android.app.Notification
import android.content.Intent
import android.net.Uri
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.offline.*
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.media3.exoplayer.scheduler.Scheduler
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import dev.aura.music.*
import dev.aura.music.data.Track
import dev.aura.music.playback.PlaybackHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import dev.aura.music.playback.ResolvedPlaybackSource
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class OfflineState(
    val id: String,
    val status: String,
    val percent: Float = 0f,
    val bytes: Long = 0,
    val error: String? = null,
    val automatic:Boolean=false,
)

internal fun completedDownloadTrackIds(downloads: List<OfflineState>): Set<String> =
    downloads.asSequence().filter { it.status == "Downloaded" }.map { it.id }.toSet()

class OfflineStore(private val graph: Graph) {
    private val context = graph.app
    private val transferRequests = SupervisorJob(graph.scope.coroutineContext[Job])
    private val transferScope = CoroutineScope(graph.scope.coroutineContext + transferRequests)
    private val playbackDownloadCompletions = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private val powerRestricted get() = graph.ultraLowPower.value != false
    private val database = StandaloneDatabaseProvider(context)
    val streamCache =
        SimpleCache(
            File(context.cacheDir, "stream_audio"),
            LeastRecentlyUsedCacheEvictor(
                runBlocking(Dispatchers.IO) {
                    (graph.preferences.get("cacheLimit", "256").toLongOrNull() ?: 256L).coerceIn(
                        100L,
                        2048L,
                    ) * 1024 * 1024
                }
            ),
            database,
        )
    val downloadCache =
        SimpleCache(File(context.filesDir, "download_audio"), NoOpCacheEvictor(), database)
    val files = OfflineFileIndex(File(context.filesDir, "catalogue_downloads"))
    val http =
        OkHttpDataSource.Factory(PlaybackHttpClient.instance)
            .setDefaultRequestProperties(
                mapOf("User-Agent" to "Aura/${dev.aura.music.BuildConfig.VERSION_NAME}")
            )

    val upstream = DefaultDataSource.Factory(context, androidx.media3.datasource.DataSource.Factory { dev.aura.music.playback.BoundedAudioDataSource(http.createDataSource()) })
    private val directDownloader = DefaultDownloaderFactory(CacheDataSource.Factory()
        .setCache(downloadCache).setUpstreamDataSourceFactory(http), Executors.newFixedThreadPool(3))
    internal val smartIndex=SmartDownloadIndex(File(context.filesDir,"smart_downloads"))
    @Volatile private var smartController:SmartDownloads?=null
    internal val smart:SmartDownloads get()=checkNotNull(smartController)
    @Volatile internal var catalogueClient = PlaybackHttpClient.instance
    val manager = DownloadManager(context, DefaultDownloadIndex(database), DownloaderFactory { request ->
        val delegate = if (request.uri.scheme != "aura-download") directDownloader.createDownloader(request)
        else CatalogueDownloader(request.id, files, catalogueClient,
            resolve = { graph.provider.resolveForDownload(graph.dao.track(request.id)
                ?: throw java.io.IOException("Downloaded track metadata is missing.")) },
            refresh = { format, exclude -> graph.dao.track(request.id)?.let {
                graph.provider.refreshPlayback(it, format, exclude, forDownload = true)
            } ?: false },
            finished = {
                // The audio file is durable at this point. Cover artwork may still need a network request.
                playbackDownloadCompletions[request.id]?.complete(true)
                saveArtwork(request.id)
            },
            beforeStart={ smartPermit(request.id,null) },
            beforeTransfer={ smartPermit(request.id,it) })
        object : Downloader by delegate {
            override fun download(progressListener: Downloader.ProgressListener?) {
                // Media3 can recreate its service before the persisted preference is loaded.
                // Wait here before opening a source. Pausing Media3 interrupts this wait.
                runBlocking { graph.ultraLowPower.first { it == false } }
                delegate.download(progressListener)
            }
        }
    })
    val states = MutableStateFlow<List<OfflineState>>(emptyList())
    val artworks = MutableStateFlow<Map<String,String>>(emptyMap())
    private val transfersActive = MutableStateFlow(false)
    private var publishJob:Job?=null
    private var needsPublish=false

    init {
        smartController=SmartDownloads(graph,this,smartIndex)
        manager.maxParallelDownloads = 2
        manager.addListener(
            object : DownloadManager.Listener {
                override fun onDownloadChanged(
                    m: DownloadManager,
                    d: Download,
                    exception: Exception?,
                ) {
                    smart.changed(d)
                    if (d.state == Download.STATE_FAILED && d.stopReason==0) {
                        runCatching { files.setError(d.request.id, exception?.message?.replace(Regex("https?://\\S+"), "[source]")
                            ?: "Download interrupted. Check your connection and retry.") }
                        if(!smartIndex.automatic(d.request.id))graph.message("Download failed — ${files.error(d.request.id)}")
                    }
                    updateTransferActivity(m)
                    publish()
                }

                override fun onDownloadRemoved(m: DownloadManager, d: Download) {
                    smart.removed(d.request.id)
                    updateTransferActivity(m)
                    publish()
                }

                override fun onInitialized(m: DownloadManager) {
                    updateTransferActivity(m)
                    publish()
                    smart.schedule()
                }
                override fun onWaitingForRequirementsChanged(m:DownloadManager,waiting:Boolean) {publish()}
            }
        )
        smart.start()
        graph.scope.launch {
            var pausedForPower = false
            graph.ultraLowPower.filterNotNull().collect { restricted ->
                smart.setPowerRestricted(restricted)
                if (restricted) {
                    pausedForPower = true
                    transferRequests.cancelChildren()
                    manager.pauseDownloads()
                    PlatformScheduler(context, DOWNLOAD_SCHEDULER_JOB).cancel()
                    publish()
                } else if (pausedForPower) {
                    pausedForPower = false
                    if (!manager.isInitialized || manager.currentDownloads.any { it.state == Download.STATE_QUEUED ||
                            it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_RESTARTING }) {
                        DownloadService.sendResumeDownloads(context, AuraDownloadService::class.java, false)
                    } else manager.resumeDownloads()
                }
            }
        }
        graph.scope.launch {
            graph.preferences.values.collect { p ->
                manager.requirements =
                    Requirements(
                        if (p["wifiOnly"] != "false") Requirements.NETWORK_UNMETERED
                        else Requirements.NETWORK
                    )
                manager.maxParallelDownloads =
                    (p["concurrentDownloads"]?.toIntOrNull() ?: 2).coerceIn(1, 4)
            }
        }
        graph.scope.launch {
            combine(states.subscriptionCount, transfersActive, graph.ultraLowPower) { observers, active, low ->
                observers > 0 && active && low == false
            }
                .distinctUntilChanged()
                .collectLatest { showProgress ->
                    if (!showProgress) return@collectLatest
                    while (isActive) {
                        publish()
                        delay(1_000)
                    }
                }
        }
    }

    private fun updateTransferActivity(manager: DownloadManager) {
        transfersActive.value = manager.currentDownloads.any { it.state == Download.STATE_DOWNLOADING }
    }

    /** Coalesce bursts, retain the last state change, and avoid polling completed files in background. */
    private fun publish() {
        needsPublish=true
        if(publishJob?.isActive==true)return
        publishJob=graph.scope.launch {
            do {
                needsPublish=false
                delay(80)
                val waiting=manager.isWaitingForRequirements
                val (list,covers)=withContext(Dispatchers.IO) {
                    val list=mutableListOf<OfflineState>();val covers=mutableMapOf<String,String>()
                    manager.downloadIndex.getDownloads().use { cursor -> while(cursor.moveToNext()) {
                        val d=cursor.download
                        val complete=files.completed(d.request.id)
                        if(complete!=null && files.artwork(d.request.id).isFile)
                            files.originalArtwork(d.request.id)?.let {original ->
                                covers[dev.aura.music.artwork.artworkAtSize(original,640)!!]=Uri.fromFile(files.artwork(d.request.id)).toString()
                            }
                        val status=when(d.state) {
                            Download.STATE_COMPLETED -> if (complete != null || hasCompleteDirectDownload(d)) "Downloaded" else "File missing"
                            Download.STATE_FAILED -> "Failed"
                            Download.STATE_DOWNLOADING -> "Downloading"
                            Download.STATE_STOPPED -> when (d.stopReason) {
                                SMART_DISABLED -> "Smart downloads off"
                                SMART_STORAGE -> "Waiting for smart storage"
                                SMART_LOW_ENERGY -> "Paused in Low energy"
                                else -> "Paused"
                            }
                            Download.STATE_QUEUED -> if(waiting)"Waiting for network" else "Preparing"
                            Download.STATE_REMOVING -> "Removing"
                            else -> "Preparing"
                        }
                        list+=OfflineState(d.request.id,status,d.percentDownloaded.coerceAtLeast(0f),d.bytesDownloaded,
                            if(d.state==Download.STATE_FAILED)files.error(d.request.id) ?: "Download failed. Retry when connected." else null,smartIndex.automatic(d.request.id))
                    } }
                    list to covers
                }
                states.value=list;artworks.value=covers
            } while(needsPublish)
        }
    }

    fun completed(id: String): Boolean {
        if (files.completed(id) != null) return true
        val d = manager.downloadIndex.getDownload(id) ?: return false
        return hasCompleteDirectDownload(d)
    }

    private fun hasCompleteDirectDownload(d: Download): Boolean {
        if (d.state != Download.STATE_COMPLETED || d.request.uri.scheme == "aura-download") return false
        val length=if(d.contentLength>0)d.contentLength else d.bytesDownloaded
        return length > 0 && downloadCache.isCached(d.request.customCacheKey ?: d.request.id, 0, length)
    }

    fun localSource(id: String): ResolvedPlaybackSource? = files.completed(id)?.let {
        ResolvedPlaybackSource(Uri.fromFile(it).toString(), contentLength = it.length())
    }

    fun playbackFactory(): DataSource.Factory {
        val streaming =
            CacheDataSource.Factory()
                .setCache(streamCache)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val cached = CacheDataSource.Factory()
            .setCache(downloadCache)
            .setCacheWriteDataSinkFactory(null)
            .setUpstreamDataSourceFactory(streaming)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return DataSource.Factory { LocalAudioDataSource(DefaultDataSource.Factory(context), cached) }
    }

    fun download(track: Track) = queueDownloads(listOf(track),single=true)
    fun downloadAll(tracks: List<Track>) = queueDownloads(tracks,single=false)
    private fun queueDownloads(tracks:List<Track>,single:Boolean) {
        if (powerRestricted) return
        transferScope.launch {
            try {
                val eligible = tracks.filter(::canDownload).distinctBy { it.id }
                // The menu may have been opened before Media3 published its most recent state.
                // Only claim missing files. Never restart a removal or promote an existing Smart download.
                val pending = withContext(Dispatchers.IO) {
                    eligible.filter { track ->
                        val job = manager.downloadIndex.getDownload(track.id)
                        when (job?.state) {
                            null, Download.STATE_FAILED -> files.completed(track.id) == null
                            Download.STATE_COMPLETED -> files.completed(track.id) == null && !hasCompleteDirectDownload(job)
                            else -> false
                        }
                    }.onEach { smartIndex.promote(it.id) }
                }
                if (pending.isEmpty()) {
                    graph.message(if (eligible.isEmpty()) "Download unavailable for this source." else "No new downloads needed.")
                    return@launch
                }
                smart.schedule()
                publish()
                graph.dao.putTracks(pending)
                for(track in pending) {
                    submitManualDownload(track)
                    yield()
                }
                graph.message(if(single)"Download queued: ${pending.first().title}" else "${pending.size} downloads queued. Check Downloads for progress.")
            } catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){graph.message("Downloads could not be queued. Check storage and retry.")}
        }
    }

    private suspend fun submitManualDownload(track: Track) {
        val catalogue = track.source == null
        withContext(Dispatchers.IO) {
            files.setError(track.id, null)
            if (catalogue) files.setOriginalArtwork(track.id, track.artwork)
        }
        ensureActiveTransfer()
        val uri = if (catalogue) Uri.Builder().scheme("aura-download").authority("catalogue").appendPath(track.id).build()
            else Uri.parse(track.source)
        val request = DownloadRequest.Builder(track.id, uri).setCustomCacheKey(track.id).setData(track.title.toByteArray()).build()
        DownloadService.sendAddDownload(context, AuraDownloadService::class.java, request, false)
    }

    private fun ensureActiveTransfer() {
        if (powerRestricted) throw CancellationException("Downloads paused in Ultra low power")
    }

    internal suspend fun downloadForPlayback(track: Track): Boolean = withContext(Dispatchers.Main.immediate) {
        if (!canDownload(track)) return@withContext false
        ensureActiveTransfer()
        if (withContext(Dispatchers.IO) { completed(track.id) }) return@withContext true
        val result = CompletableDeferred<Boolean>()
        playbackDownloadCompletions[track.id] = result
        val listener = object : DownloadManager.Listener {
            override fun onDownloadChanged(manager: DownloadManager, download: Download, finalException: Exception?) {
                if (download.request.id != track.id) return
                when (download.state) {
                    Download.STATE_COMPLETED -> result.complete(true)
                    Download.STATE_FAILED, Download.STATE_STOPPED -> result.complete(false)
                }
            }
            override fun onDownloadRemoved(manager: DownloadManager, download: Download) {
                if (download.request.id == track.id) result.complete(false)
            }
        }
        manager.addListener(listener)
        try {
            val active = withContext(Dispatchers.IO) {
                smartIndex.promote(track.id)
                manager.downloadIndex.getDownload(track.id)?.state
            }
            ensureActiveTransfer()
            if (active == Download.STATE_COMPLETED && withContext(Dispatchers.IO) { completed(track.id) })
                return@withContext true
            if (active != Download.STATE_QUEUED && active != Download.STATE_DOWNLOADING) {
                if (track.source == null) withContext(Dispatchers.IO) {
                    graph.provider.refreshPlayback(track, rejectedFormatId = null, excludeRejected = false, forDownload = true)
                }
                submitManualDownload(track)
            }
            smart.schedule()
            result.await() && withContext(Dispatchers.IO) { completed(track.id) }
        } finally {
            manager.removeListener(listener)
            playbackDownloadCompletions.remove(track.id, result)
        }
    }

    private suspend fun smartPermit(id:String,bytes:Long?) {
        if(!smartIndex.automatic(id))return
        val controller=withTimeout(5000) {while(smartController==null)delay(5);checkNotNull(smartController)}
        if(bytes==null)controller.begin(id) else controller.reserve(id,bytes)
    }

    internal suspend fun queueAutomatic(track:Track) {
        if (!smart.automaticDownloadsAllowed || !smartIndex.automatic(track.id) || track.source != null) return
        graph.dao.putTracks(listOf(track))
        withContext(Dispatchers.IO){files.setError(track.id,null);files.setOriginalArtwork(track.id,track.artwork)}
        val uri=Uri.Builder().scheme("aura-download").authority("catalogue").appendPath(track.id).build()
        val request=DownloadRequest.Builder(track.id,uri).setCustomCacheKey(track.id)
            .setData(track.title.toByteArray()).build()
        if (!smart.automaticDownloadsAllowed || !smartIndex.automatic(track.id)) return
        DownloadService.sendAddDownload(context,AuraDownloadService::class.java,request,true)
    }

    internal fun keep(id:String) {
        if (powerRestricted) return
        transferScope.launch {
            try {
            withContext(Dispatchers.IO){smartIndex.promote(id)}
            val job=manager.downloadIndex.getDownload(id)
            if (job?.stopReason in SMART_POLICY_STOP_REASONS) manager.setStopReason(id, 0)
            smart.schedule();publish();graph.message("Kept as a manual download.")
            } catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){graph.message("Could not protect this download. Check free space and retry.")}
        }
    }

    private suspend fun saveArtwork(id: String) = withContext(Dispatchers.IO) {
        if (powerRestricted || (smartIndex.automatic(id) && !smart.automaticDownloadsAllowed)) return@withContext
        val track=graph.dao.track(id) ?: return@withContext
        val original=files.originalArtwork(id)
        val cover=files.artwork(id)
        if (!cover.isFile && original?.startsWith("https://") == true) runCatching {
            val url=dev.aura.music.artwork.artworkAtSize(original,640)!!
            PlaybackHttpClient.instance.newBuilder().callTimeout(10,java.util.concurrent.TimeUnit.SECONDS).build().newCall(okhttp3.Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use
                val bytes=response.body?.byteStream()?.use { input ->
                    val output=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
                    while (output.size() <= 4*1024*1024) {
                        val n=input.read(buffer); if (n<0) break; output.write(buffer,0,n)
                    }
                    output.toByteArray()
                } ?: return@use
                if (bytes.isNotEmpty() && bytes.size <= 4*1024*1024) {
                    val temp=File(cover.parentFile,"cover.part");temp.writeBytes(bytes)
                    java.nio.file.Files.move(temp.toPath(),cover.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE)
                }
            }
        }
        if (cover.isFile) graph.dao.putTracks(listOf(track.copy(artwork=Uri.fromFile(cover).toString())))
    }

    fun pause(id: String) =
        DownloadService.sendSetStopReason(context, AuraDownloadService::class.java, id, 1, false)

    fun resume(id: String) {
        if (powerRestricted) return
        if(smartIndex.automatic(id)) {smart.schedule();if(!smart.automaticDownloadsAllowed)return}
        DownloadService.sendSetStopReason(context,AuraDownloadService::class.java,id,0,false)
    }

    fun remove(id: String) {
        if (powerRestricted) return
        transferScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    smartIndex.userRemoved(id)
                    val track = graph.dao.track(id)
                    if (track != null && track.artwork == Uri.fromFile(files.artwork(id)).toString()) {
                        graph.dao.putTracks(listOf(track.copy(artwork = files.originalArtwork(id))))
                    }
                }
                DownloadService.sendRemoveDownload(context, AuraDownloadService::class.java, id, false)
            } catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){graph.message("Could not remove this download. Check storage and retry.")}
        }
    }

    fun retry(id: String) {
        if (powerRestricted) return
        transferScope.launch {
            try {
                if(smartIndex.automatic(id)) {
                    withContext(Dispatchers.IO){smartIndex.restart(id)}
                    if(!smart.automaticDownloadsAllowed){smart.schedule();return@launch}
                }
                manager.downloadIndex.getDownload(id)?.let {
                    DownloadService.sendAddDownload(context,AuraDownloadService::class.java,it.request,false)
                }
            } catch(cancel:CancellationException){throw cancel}
            catch(_:Exception){graph.message("Could not retry this download. Check storage and connection.")}
        }
    }

    suspend fun clearStreaming() =
        withContext(Dispatchers.IO) {
            streamCache.keys.toList().forEach { streamCache.removeResource(it) }
        }
}

fun canDownload(track: Track): Boolean = track.source == null ||
    (track.downloadAllowed && track.source.startsWith("https://"))

/** Finished catalogue audio stays local; reading it never writes a second streaming-cache copy. */
private class LocalAudioDataSource(private val local: DataSource.Factory, private val online: DataSource.Factory) : DataSource {
    private var current: DataSource? = null
    private val listeners=mutableListOf<TransferListener>()
    override fun addTransferListener(listener: TransferListener) { listeners+=listener }
    override fun open(spec: DataSpec): Long {
        val source=(if (spec.uri.scheme in listOf("file","content")) local else online).createDataSource()
        current=source; listeners.forEach(source::addTransferListener); return source.open(spec)
    }
    override fun read(buffer: ByteArray,offset: Int,length: Int)=checkNotNull(current).read(buffer,offset,length)
    override fun getUri()=current?.uri
    override fun getResponseHeaders()=current?.responseHeaders ?: emptyMap()
    override fun close() { current?.close(); current=null }
}

private const val DOWNLOAD_SCHEDULER_JOB = 203

class AuraDownloadService :
    DownloadService(202, 1000, "aura_downloads", dev.aura.music.R.string.download_channel_name, 0) {
    override fun getDownloadManager() = (application as AuraApp).graph.offline.manager

    private val graph get() = (application as AuraApp).graph

    override fun onCreate() {
        super.onCreate()
        if (graph.ultraLowPower.value == true) graph.offline.manager.pauseDownloads()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val command = if (graph.ultraLowPower.value == true) {
            // Keep Media3's foreground-service bookkeeping and idle shutdown intact.
            (intent?.let(::Intent) ?: Intent()).setAction(ACTION_PAUSE_DOWNLOADS)
        } else intent
        return super.onStartCommand(command, flags, startId)
    }

    override fun getScheduler(): Scheduler {
        val platform = PlatformScheduler(this, DOWNLOAD_SCHEDULER_JOB)
        return object : Scheduler by platform {
            override fun schedule(requirements: Requirements, servicePackage: String, serviceAction: String): Boolean =
                graph.ultraLowPower.value == false && platform.schedule(requirements, servicePackage, serviceAction)
        }
    }

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int,
    ): Notification =
        DownloadNotificationHelper(this, "aura_downloads")
            .buildProgressNotification(
                this,
                android.R.drawable.stat_sys_download,
                null,
                "Saving music for offline listening",
                downloads,
                notMetRequirements,
            )
}
