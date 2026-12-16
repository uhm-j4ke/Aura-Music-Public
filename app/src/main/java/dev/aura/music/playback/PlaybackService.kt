@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.common.util.BitmapLoader
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.*
import dev.aura.music.*
import dev.aura.music.analytics.LISTENING_HISTORY
import dev.aura.music.analytics.ListenRecorder
import dev.aura.music.analytics.ListeningTrack
import dev.aura.music.data.*
import dev.aura.music.offline.canDownload
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import org.json.*

fun Track.mediaItem(
    entryId: String = UUID.randomUUID().toString(),
    playlistId: String? = null,
    playlistEntry: String? = null,
    flow: String? = null,
): MediaItem =
    MediaItem.Builder()
        .setMediaId(entryId)
        .setUri(Uri.parse("aura-track:///").buildUpon().appendPath(id).appendQueryParameter("entry", entryId).build())
        .setCustomCacheKey(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setDurationMs(duration.takeIf { it > 0 })
                .setArtworkUri(artwork?.let(Uri::parse))
                .setExtras(android.os.Bundle().apply {
                    putString("trackId", id)
                    if (playlistId != null && playlistEntry != null) {
                        putString(MIX_PLAYLIST, playlistId)
                        putString(MIX_ENTRY, playlistEntry)
                        if (flow != null) putString(FLOW_LINK, flow)
                    }
                })
                .build()
        )
        .build()

/** Share stream resolution and cache rules between playback and the short editor preview. */
internal class AudioDecks(private val graph: Graph) {
    private val offline = graph.offline
    private val sourceResolver =
            PlaybackSourceResolver(graph.dao::track, offline::completed, graph.provider::resolve, offline::localSource,
                graph.provider::resolveForPlayback)
    private val resolving =
            ResolvingDataSource.Factory(offline.playbackFactory()) { spec ->
                if (spec.uri.scheme != "aura-track") spec
                else {
                    val id =
                        spec.uri.lastPathSegment
                            ?: throw java.io.IOException("Missing track identifier.")
                    val source = runBlocking(Dispatchers.IO) { sourceResolver.resolve(id, spec.uri.getQueryParameter("entry")) }
                    val length = source.contentLength?.minus(spec.position)?.takeIf { it > 0 }
                    spec
                        .withUri(Uri.parse(source.uri))
                        .buildUpon()
                        .setKey(playbackCacheKey(id, source))
                        .setLength(
                            if (spec.length == C.LENGTH_UNSET.toLong() && length != null) length
                            else spec.length
                        )
                        .setHttpRequestHeaders(spec.httpRequestHeaders + source.requestHeaders)
                        .build()
                }
            }
    fun audioPlayer(ownsSession: Boolean, mix: MixTransition? = null, duration: Long = 0L) =
            ExoPlayer.Builder(graph.app, if (mix?.hasEffects == true) MixRenderers(graph.app, mix, duration)
                else androidx.media3.exoplayer.DefaultRenderersFactory(graph.app))
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving).setLoadErrorHandlingPolicy(StreamLoadErrorPolicy()))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), ownsSession)
            .setHandleAudioBecomingNoisy(ownsSession)
            .setWakeMode(if (ownsSession) C.WAKE_MODE_LOCAL else C.WAKE_MODE_NONE)
            .build()
}

class PlaybackService : MediaSessionService() {
    private lateinit var graph: Graph
    private lateinit var player: ExoPlayer
    private lateinit var queueEditor: PlaybackQueue
    private lateinit var crossfade: TrackCrossfade
    private var session: MediaSession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var lastSave = ""
    private var lastCheckpoint: PlaybackCheckpoint? = null
    private var publishedPriority = emptyList<String>()
    private var sleepUntil = 0L
    private var sleepTimer: Job? = null
    private var positionCheckpoints: Job? = null
    private var playbackFeatures: Job? = null
    private var restoringCheckpoint = true
    private var checkpointRequested = false
    private val recoveryBudget = PlaybackRecoveryBudget()
    private var stablePlaybackJob: Job? = null
    private var timelineRevision = 0L
    private var checkpointQueueRevision = -1L
    private var checkpointQueue = JSONArray()
    private lateinit var infinite:InfinitePlayback
    private var infiniteEnabled = false
    private var countedEntry:String?=null
    private val qualified=dev.aura.music.offline.QualifiedListenTracker()
    private var smartEnabled=false
    private var wasEnded=false
    private var endedEntry:String?=null
    private val listenRecorder = ListenRecorder()
    private var historyEnabled = false
    private var listenCountJob: Job? = null
    private var historyGeneration = 0L
    private var recoveryAttempt = 0L
    private var offeredFailure: PlaybackException? = null
    private var downloadResumeEntry: String? = null
    private var downloadResumeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        graph = (application as AuraApp).graph
        val factory = AudioDecks(graph)
        player = factory.audioPlayer(ownsSession = true)
        crossfade = TrackCrossfade(player, scope) { mix, duration -> factory.audioPlayer(false, mix, duration) }
        val intent =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        queueEditor = PlaybackQueue(player)
        infinite=InfinitePlayback(player,scope,{timelineRevision},load={id ->
            val current=graph.dao.track(id) ?: return@InfinitePlayback emptyList()
            val related=graph.provider.related(current)
            val prefs=graph.preferences.values.first()
            val history=rankedListeningHistory(graph.dao.saved().first(),prefs)
            val personal=history.firstOrNull{it.trackId!=id}?.let{graph.dao.track(it.trackId)}
            val personalRadio=if(personal?.source==null && personal!=null)
                runCatching{graph.provider.related(personal)}.getOrDefault(emptyList()) else emptyList()
            infiniteCandidates(related,personalRadio,emptySet(),16)
        },persist={graph.dao.putTracks(it)},append={queueEditor.append(it.mediaItem())},message=graph::message)
        session =
            MediaSession.Builder(this, player)
                .setSessionActivity(intent)
                .setBitmapLoader(notificationArtwork())
                .setCallback(
                    object : MediaSession.Callback {
                        override fun onConnect(
                            session: MediaSession,
                            controller: MediaSession.ControllerInfo,
                        ): MediaSession.ConnectionResult {
                            val commands =
                                MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            if (
                                controller.uid == applicationInfo.uid &&
                                    controller.packageName == packageName
                            ) {
                                commands.add(QueueCommands.command(QueueCommands.APPEND))
                                commands.add(QueueCommands.command(QueueCommands.SHUFFLE))
                                commands.add(QueueCommands.command(QueueCommands.MOVE))
                                commands.add(QueueCommands.command(QueueCommands.NEXT))
                            }
                            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                                .setAvailableSessionCommands(commands.build())
                                .build()
                        }

                        override fun onCustomCommand(
                            session: MediaSession,
                            controller: MediaSession.ControllerInfo,
                            command: SessionCommand,
                            args: android.os.Bundle,
                        ): com.google.common.util.concurrent.ListenableFuture<SessionResult> {
                            if (
                                controller.uid != applicationInfo.uid ||
                                    controller.packageName != packageName
                            )
                                return com.google.common.util.concurrent.Futures.immediateFuture(
                                    SessionResult(SessionError.ERROR_PERMISSION_DENIED)
                                )
                            val accepted = runCatching {
                                when (command.customAction) {
                                    QueueCommands.APPEND -> args.getBundle("item")?.let {
                                        queueEditor.append(MediaItem.fromBundle(it))
                                    } ?: false
                                    QueueCommands.SHUFFLE -> queueEditor.toggleShuffle()
                                    QueueCommands.MOVE ->
                                        if (args.containsKey("target"))
                                            queueEditor.place(
                                                args.getString("id").orEmpty(),
                                                args.getString("target").orEmpty(),
                                                args.getBoolean("after"),
                                            )
                                        else
                                            queueEditor.move(
                                                args.getString("id").orEmpty(),
                                                args.getInt("delta"),
                                            )
                                    QueueCommands.NEXT ->
                                        args.getBundle("item")?.let {
                                            queueEditor.addNext(MediaItem.fromBundle(it), args.getInt("priorityIndex"))
                                        } ?: false
                                    else -> false
                                }
                            }
                                .getOrDefault(false)
                            if (accepted) publishPriority()
                            return com.google.common.util.concurrent.Futures.immediateFuture(
                                SessionResult(
                                    if (accepted) SessionResult.RESULT_SUCCESS
                                    else SessionError.ERROR_BAD_VALUE
                                )
                            )
                        }

                        override fun onSetMediaItems(
                            session: MediaSession,
                            controller: MediaSession.ControllerInfo,
                            mediaItems: List<MediaItem>,
                            startIndex: Int,
                            startPositionMs: Long,
                        ): com.google.common.util.concurrent.ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                            if (controller.uid != applicationInfo.uid || controller.packageName != packageName)
                                return super.onSetMediaItems(session, controller, mediaItems, startIndex, startPositionMs)
                            val items = queueEditor.withPendingPriority(mediaItems, startIndex)
                            return super.onSetMediaItems(session, controller, items, startIndex, startPositionMs)
                        }
                    }
                )
                .build()
        player.addListener(
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    val offer = graph.playbackRecoveryOffer.value
                    if (offer != null && !stillFailed(offer.entryId, offeredFailure)) clearRecoveryOffer()
                    if (events.containsAny(
                            Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                            Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_REPEAT_MODE_CHANGED,
                            Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED,
                            Player.EVENT_IS_PLAYING_CHANGED,
                        )
                    ) requestCheckpoint()
                    if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) updatePositionCheckpoints()
                    if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) && player.playWhenReady &&
                        sleepUntil in 1..System.currentTimeMillis()
                    ) expireSleepTimer(sleepUntil)
                    updatePlaybackFeatures()
                }

                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    timelineRevision++
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) {
                        graph.keepPlaybackQueueEntries(buildSet {
                            repeat(player.mediaItemCount) { add(player.getMediaItemAt(it).mediaId) }
                        })
                    }
                    queueEditor.timelineChanged()
                    publishPriority()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    if (downloadResumeEntry != mediaItem?.mediaId) downloadResumeJob?.cancel()
                    captureListen(reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
                    graph.activePlaybackId.value=mediaItem?.mediaMetadata?.extras?.getString("trackId")
                    if(reason==Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)qualified.reset()
                    qualifiedTick()
                    recoveryBudget.reset()
                    if(player.isPlaying) recordListen()
                    stablePlaybackJob?.cancel()
                    queueEditor.currentChanged(
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED &&
                            player.shuffleModeEnabled
                    )
                    publishPriority()
                }

                override fun onShuffleModeEnabledChanged(enabled: Boolean) {
                    if (enabled) queueEditor.startShuffleCycle()
                }

                override fun onPlayerError(error: PlaybackException) {
                    clearRecoveryOffer()
                    val item = player.currentMediaItem
                    val id = item?.mediaMetadata?.extras?.getString("trackId")
                    val delivery = audioDeliveryFailure(error)
                    val status = delivery?.status
                    val read = delivery?.read
                    graph.scope.launch(Dispatchers.IO) {
                        graph.diagnostics.record(
                            dev.aura.music.diagnostics.PlaybackEvent.PLAYER_ERROR,
                            id,
                            httpStatus = status,
                            playerCode = error.errorCode,
                            formatId = playbackFormatFromKey(read?.key),
                            rangeStart = delivery?.offset,
                            rangeLength = read?.length,
                        )
                    }
                    // The resolver already exhausted its own budget when an audio probe fails.
                    val recovery = if (read != null) item?.let { recoveryBudget.next(it.mediaId, status) } else null
                    val rejectedFormat = playbackFormatFromKey(read?.key)
                    val tryBackup = recovery == null && read != null && read.position > 0L &&
                        rejectedFormat != null && status in setOf(403, 410)
                    if (item != null && id != null && (recovery != null || tryBackup)) {
                        if (recovery != null) {
                            graph.message(
                                if (recovery.excludeRejectedFormat) "Trying another audio format…"
                                else "Refreshing the audio stream…"
                            )
                            graph.scope.launch(Dispatchers.IO) {
                                graph.diagnostics.record(dev.aura.music.diagnostics.PlaybackEvent.STREAM_RETRY, id,
                                    attempt = recovery.attempt - 1, formatId = rejectedFormat)
                            }
                        }
                        scope.launch {
                            try {
                                val refreshed =
                                    withContext(Dispatchers.IO) {
                                        graph.refreshPlayback(
                                            id,
                                            rejectedFormat,
                                            recovery?.excludeRejectedFormat == true,
                                            failedReadOffset = read?.position,
                                            switchEngineForEntry = item.mediaId.takeIf { tryBackup },
                                        )
                                    }
                                // Prepare retains the media position and the latest playWhenReady,
                                // including a user pause.
                                if (
                                    refreshed &&
                                        player.currentMediaItem?.mediaId == item.mediaId &&
                                        player.playerError === error
                                ) {
                                    if (tryBackup) graph.message("Trying the backup playback engine…")
                                    player.prepare()
                                } else if (!refreshed && stillFailed(item.mediaId, error))
                                    offerRecovery(item.mediaId, id, status, error)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                if (stillFailed(item.mediaId, error)) offerRecovery(item.mediaId, id, status, error)
                            }
                        }
                        return
                    }
                    if (item != null && id != null) offerRecovery(item.mediaId, id, status, error)
                    else graph.message("Playback failed. Try again from the player.")
                }

                override fun onPlaybackStateChanged(state:Int) {
                    wasEnded=state==Player.STATE_ENDED
                    if(wasEnded)endedEntry=player.currentMediaItem?.mediaId
                    qualifiedTick()
                }
                override fun onPositionDiscontinuity(oldPosition:Player.PositionInfo,newPosition:Player.PositionInfo,reason:Int) {
                    if(wasEnded && newPosition.positionMs<=1000)qualified.reset()
                    qualifiedTick()
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    captureListen(isPlaying && endedEntry != null && endedEntry == player.currentMediaItem?.mediaId &&
                        player.currentPosition <= 1000)
                    if(isPlaying && endedEntry!=null) {
                        if(endedEntry==player.currentMediaItem?.mediaId && player.currentPosition<=1000)qualified.reset()
                        endedEntry=null
                    }
                    qualifiedTick()
                    stablePlaybackJob?.cancel()
                    if (!isPlaying) return
                    queueEditor.startedPlaying()
                    publishPriority()
                    val entry = player.currentMediaItem?.mediaId
                    stablePlaybackJob = scope.launch {
                        delay(30000)
                        if (player.isPlaying && player.currentMediaItem?.mediaId == entry)
                            recoveryBudget.reset()
                    }
                    recordListen()
                }
            }
        )
        scope.launch {
            graph.playbackRecoveryDecisions.collect(::applyRecoveryDecision)
        }
        scope.launch {
            graph.preferences.values.collect {
                val ultra = ultraLowPowerEnabled(it)
                crossfade.configure(it)
                val history = !ultra && it[LISTENING_HISTORY] != "false"
                if (history != historyEnabled) {
                    listenRecorder.reset()
                    historyEnabled = history
                    captureListen()
                }
                updateSleepTimer(it["sleepUntil"]?.toLongOrNull() ?: 0L)
                if (ultra) {
                    listenCountJob?.cancel()
                    downloadResumeJob?.cancel()
                }
                infiniteEnabled = !ultra && it["infinitePlayback"] == "true"
                infinite.enable(infiniteEnabled)
                val next = !ultra && !lowEnergyOptionEnabled(it, LOW_ENERGY_SMART_DOWNLOADS) &&
                    it["smartDownloads"] == "true"
                if(next!=smartEnabled){qualified.reset();smartEnabled=next;qualifiedTick()}
                updatePlaybackFeatures()
            }
        }
        val restoreRevision = timelineRevision
        scope.launch {
            val snapshot = try {
                graph.restorePlaybackCheckpoint()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                android.util.Log.w("AuraPlayback", "Could not restore playback position.")
                null
            }
            if (player.mediaItemCount == 0 && timelineRevision == restoreRevision && snapshot != null)
                runCatching {
                    val j = JSONObject(snapshot.json)
                    val a = j.getJSONArray("queue")
                    val savedEntry = a.optJSONObject(j.optInt("index"))?.optString("entry")
                    val savedDuration = j.optLong("duration")
                    val items = mutableListOf<MediaItem>()
                    for (i in 0 until a.length()) {
                        if (player.mediaItemCount != 0 || timelineRevision != restoreRevision)
                            return@runCatching
                        val q = a.getJSONObject(i)
                        graph.dao.track(q.getString("track"))?.let {
                            val id = q.getString("entry")
                            val track = if (savedDuration > 0 && id == savedEntry) it.copy(duration = savedDuration) else it
                            items += track.mediaItem(id, q.optString(MIX_PLAYLIST).ifEmpty { null },
                                q.optString(MIX_ENTRY).ifEmpty { null }, q.optString(FLOW_LINK).ifEmpty { null })
                        }
                    }
                    // Room reads above suspend. A new selection can arrive while they run.
                    if (items.isNotEmpty() && player.mediaItemCount == 0 &&
                        timelineRevision == restoreRevision) {
                        val savedPriority = j.optJSONArray("priority")
                        queueEditor.restorePriority(
                            List(savedPriority?.length() ?: 0) { savedPriority!!.optString(it) },
                            items,
                        )
                        val restoredIndex = items.indexOfFirst { it.mediaId == savedEntry }
                        player.setMediaItems(
                            items,
                            if (restoredIndex >= 0) restoredIndex else j.optInt("index").coerceIn(0, items.lastIndex),
                            if (restoredIndex >= 0) j.optLong("position").coerceAtLeast(0) else 0L,
                        )
                        player.repeatMode = j.optInt("repeat")
                        player.shuffleModeEnabled = j.optBoolean("shuffle")
                    }
                }
            restoringCheckpoint = false
            if (checkpointRequested) save()
        }
    }

    private fun stillFailed(entry: String, error: PlaybackException?): Boolean =
        error != null && player.currentMediaItem?.mediaId == entry && player.playerError === error

    private fun notificationArtwork(): BitmapLoader {
        val normal = CacheBitmapLoader(DataSourceBitmapLoader(this))
        return object : BitmapLoader by normal {
            override fun loadBitmapFromMetadata(metadata: MediaMetadata) =
                if (graph.ultraLowPower.value == false) normal.loadBitmapFromMetadata(metadata) else null
        }
    }

    private fun clearRecoveryOffer() {
        offeredFailure = null
        graph.playbackRecoveryOffer.value = null
    }

    private fun offerRecovery(entry: String, trackId: String, status: Int?, error: PlaybackException) {
        if (downloadResumeJob?.isActive == true && downloadResumeEntry == entry) return
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        scope.launch {
            val download = if (status == 403 && graph.ultraLowPower.value == false) try {
                withContext(Dispatchers.IO) {
                    graph.dao.track(trackId)?.takeIf { canDownload(it) && !graph.offline.completed(it.id) }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) { null } else null
            if (!stillFailed(entry, error)) return@launch
            offeredFailure = error
            graph.playbackRecoveryOffer.value = PlaybackRecoveryOffer(
                ++recoveryAttempt, entry, title, playbackRecoveryReason(error, status),
                download.takeIf { graph.ultraLowPower.value == false }, player.hasNextMediaItem(),
            )
        }
    }

    private fun applyRecoveryDecision(decision: PlaybackRecoveryDecision) {
        val offer = graph.playbackRecoveryOffer.value ?: return
        if (decision.offer !== offer) return
        val failure = offeredFailure
        clearRecoveryOffer()
        if (!stillFailed(offer.entryId, failure)) return
        val track = when (decision.action) {
            PlaybackRecoveryAction.Dismiss -> return
            PlaybackRecoveryAction.Retry -> {
                recoveryBudget.reset()
                val delivery = failure?.let(::audioDeliveryFailure)
                val changedFormat = generateSequence(failure?.cause) { it.cause }
                    .filterIsInstance<ExperimentalFormatChanged>().firstOrNull()?.formatId
                val trackId = player.currentMediaItem?.mediaMetadata?.extras?.getString("trackId")
                scope.launch {
                    if (trackId != null && (changedFormat != null || delivery?.status in setOf(401, 403, 410))) {
                        try {
                            withContext(Dispatchers.IO) {
                                graph.refreshPlayback(trackId, changedFormat ?: playbackFormatFromKey(delivery?.read?.key),
                                    failedReadOffset = delivery?.offset)
                            }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) { /* Retrying the existing source can still recover. */ }
                    }
                    if (stillFailed(offer.entryId, failure)) {
                        player.prepare()
                        player.play()
                    }
                }
                return
            }
            PlaybackRecoveryAction.Skip -> {
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
                return
            }
            PlaybackRecoveryAction.Download -> {
                if (graph.ultraLowPower.value != false) return
                offer.download ?: return
            }
        }
        downloadResumeJob?.cancel()
        downloadResumeEntry = offer.entryId
        val hadPlaybackRequested = player.playWhenReady
        val deadline = sleepUntil
        downloadResumeJob = scope.launch {
            graph.message("Downloading ${track.title}. Playback will resume when it’s ready.")
            val downloaded = try {
                graph.offline.downloadForPlayback(track)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                false
            }
            if (!stillFailed(offer.entryId, failure) || graph.ultraLowPower.value != false) return@launch
            if (!downloaded) {
                offeredFailure = failure
                graph.playbackRecoveryOffer.value = offer.copy(
                    reason = "The download could not finish. Check Library → Downloads.",
                    canSkip = player.hasNextMediaItem(),
                )
                return@launch
            }
            if ((hadPlaybackRequested && !player.playWhenReady) || deadline in 1..System.currentTimeMillis()) return@launch
            player.prepare()
            player.play()
        }
    }

    private fun updateSleepTimer(deadline: Long) {
        if (sleepUntil == deadline) return
        sleepUntil = deadline
        sleepTimer?.cancel()
        if (deadline <= 0) return
        sleepTimer = scope.launch {
            var remaining = deadline - System.currentTimeMillis()
            while (remaining > 0) {
                delay(remaining.coerceAtMost(60_000L))
                remaining = deadline - System.currentTimeMillis()
            }
            expireSleepTimer(deadline)
        }
    }

    private fun expireSleepTimer(deadline: Long) {
        if (sleepUntil != deadline) return
        sleepUntil = 0
        player.pause()
        scope.launch { graph.preferences.clearExpiredSleepTimer(deadline) }
    }

    private fun updatePositionCheckpoints() {
        positionCheckpoints?.cancel()
        if (!player.isPlaying) return
        positionCheckpoints = scope.launch {
            while (isActive) {
                delay(PLAYBACK_CHECKPOINT_INTERVAL_MS)
                captureListen()
                requestCheckpoint()
            }
        }
    }

    private fun updatePlaybackFeatures() {
        if (!needsInfinitePolling() && !(smartEnabled && player.isPlaying)) {
            playbackFeatures?.cancel()
            playbackFeatures = null
            return
        }
        if (playbackFeatures?.isActive == true) return
        playbackFeatures = scope.launch {
            while (isActive) {
                delay(1_000)
                val pollInfinite = needsInfinitePolling()
                val pollSmart = smartEnabled && player.isPlaying
                if (!pollInfinite && !pollSmart) break
                if (pollInfinite) infinite.tick()
                if (pollSmart) qualifiedTick()
            }
        }
    }

    private fun needsInfinitePolling(): Boolean {
        if (!infiniteEnabled || !player.playWhenReady || player.currentMediaItem == null ||
            player.playerError != null || player.repeatMode != Player.REPEAT_MODE_OFF
        ) return false
        val timeline = player.currentTimeline
        val current = player.currentMediaItemIndex
        return current in 0 until timeline.windowCount && withinInfiniteLookAhead(current) { index ->
            timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        }
    }

    private fun publishPriority() {
        val pending = queueEditor.priorityIds()
        if (pending == publishedPriority) return
        session?.setSessionExtras(android.os.Bundle().apply {
            putStringArrayList(QueueCommands.PRIORITY_ENTRIES, ArrayList(pending))
        })
        publishedPriority = pending
        requestCheckpoint()
    }

    private fun qualifiedTick() {
        if(!smartEnabled)return
        val item=player.currentMediaItem
        val trackId=item?.mediaMetadata?.extras?.getString("trackId")
        qualified.advance(item?.mediaId,trackId,player.duration,android.os.SystemClock.elapsedRealtime(),player.isPlaying)
            ?.let{graph.offline.smart.listened(it)}
    }

    private fun recordListen() {
        if (graph.ultraLowPower.value != false) return
        val item=player.currentMediaItem ?: return
        val id=item.mediaMetadata.extras?.getString("trackId") ?: return
        if(countedEntry==item.mediaId)return
        countedEntry=item.mediaId
        listenCountJob = scope.launch {
            graph.preferences.countListen(id)
            if (graph.ultraLowPower.value != false) return@launch
            graph.dao.recordPlayedAt(id, System.currentTimeMillis())
        }
    }

    private fun captureListen(newCycle: Boolean = false, stopping: Boolean = false) {
        if (!historyEnabled || graph.ultraLowPower.value != false) return
        val store = graph.listeningHistory
        if (historyGeneration != store.generation) {
            listenRecorder.reset()
            historyGeneration = store.generation
        }
        val item = player.currentMediaItem
        val track = item?.mediaMetadata?.let { metadata ->
            metadata.extras?.getString("trackId")?.let { id ->
                ListeningTrack(id, metadata.title?.toString().orEmpty(), metadata.artist?.toString().orEmpty(),
                    metadata.albumTitle?.toString().orEmpty(), metadata.artworkUri?.toString())
            }
        }
        listenRecorder.update(item?.mediaId, track, !stopping && player.isPlaying, android.os.SystemClock.elapsedRealtime(),
            System.currentTimeMillis(), newCycle)?.let(store::record)
    }

    private data class PlaybackCheckpoint(
        val revision: Long, val index: Int, val position: Long, val duration: Long, val repeat: Int, val shuffle: Boolean,
        val priority: List<String>,
    )

    private fun requestCheckpoint() {
        checkpointRequested = true
        if (!restoringCheckpoint) save()
    }

    private fun save() {
        val checkpoint = PlaybackCheckpoint(
            timelineRevision, player.currentMediaItemIndex, player.currentPosition,
            displayedPlaybackDuration(player.duration, player.currentMediaItem?.mediaMetadata?.durationMs),
            player.repeatMode, player.shuffleModeEnabled,
            queueEditor.priorityIds(),
        )
        if (checkpoint == lastCheckpoint) return
        if (checkpointQueueRevision != timelineRevision) {
            val entries = JSONArray()
            for (i in 0 until player.mediaItemCount) {
                val item = player.getMediaItemAt(i)
                entries.put(JSONObject()
                    .put("entry", item.mediaId)
                    .put("track", item.mediaMetadata.extras?.getString("trackId"))
                    .put(MIX_PLAYLIST, item.mediaMetadata.extras?.getString(MIX_PLAYLIST))
                    .put(MIX_ENTRY, item.mediaMetadata.extras?.getString(MIX_ENTRY))
                    .put(FLOW_LINK, item.mediaMetadata.extras?.getString(FLOW_LINK)))
            }
            checkpointQueue = entries
            checkpointQueueRevision = timelineRevision
        }
        val json =
            JSONObject()
                .put("queue", checkpointQueue)
                .put("index", checkpoint.index)
                .put("position", checkpoint.position)
                .put("duration", checkpoint.duration)
                .put("repeat", checkpoint.repeat)
                .put("shuffle", checkpoint.shuffle)
                .put("priority", JSONArray(checkpoint.priority))
                .toString()
        if (json != lastSave) {
            graph.savePlaybackCheckpoint(Snapshot(json = json))
            lastSave = json
        }
        lastCheckpoint = checkpoint
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady && downloadResumeJob?.isActive != true) stopSelf()
    }

    override fun onDestroy() {
        clearRecoveryOffer()
        crossfade.release()
        graph.keepPlaybackQueueEntries(emptySet())
        captureListen(stopping = true)
        if (checkpointRequested) save()
        scope.cancel()
        graph.activePlaybackId.value=null
        session?.release()
        player.release()
        super.onDestroy()
    }
}

internal const val PLAYBACK_CHECKPOINT_INTERVAL_MS = 15_000L

/** InfinitePlayback only considers a request with at most two playable entries ahead. */
internal fun withinInfiniteLookAhead(current: Int, next: (Int) -> Int): Boolean {
    var index = current
    repeat(3) {
        index = next(index)
        if (index == C.INDEX_UNSET) return true
    }
    return false
}

internal fun displayedPlaybackDuration(decodedDuration: Long, checkpointOrMetadata: Long?): Long =
    decodedDuration.takeIf { it > 0 } ?: checkpointOrMetadata?.coerceAtLeast(0) ?: 0L
