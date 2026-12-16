package dev.aura.music

import android.app.Application
import androidx.room.Room
import dev.aura.music.data.*
import dev.aura.music.offline.OfflineStore
import dev.aura.music.provider.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.*

class AuraApp : Application() {
    lateinit var graph: Graph

    override fun onCreate() {
        super.onCreate()
        graph = Graph(this)
        registerActivityLifecycleCallbacks(
            object : android.app.Application.ActivityLifecycleCallbacks {
                private var started = 0

                override fun onActivityStarted(a: android.app.Activity) {
                    started++
                }

                override fun onActivityStopped(a: android.app.Activity) {
                    started--
                    if (started == 0)
                        graph.scope.launch {
                            moe.rukamori.archivetune.utils.potoken.BotGuardTokenGenerator
                                .onAppBackgrounded()
                        }
                }

                override fun onActivityCreated(a: android.app.Activity, s: android.os.Bundle?) {}

                override fun onActivityResumed(a: android.app.Activity) {}

                override fun onActivityPaused(a: android.app.Activity) {}

                override fun onActivitySaveInstanceState(
                    a: android.app.Activity,
                    s: android.os.Bundle,
                ) {}

                override fun onActivityDestroyed(a: android.app.Activity) {}
            }
        )
    }
}

class Graph(val app: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val db = Room.databaseBuilder(app, LibraryDb::class.java, "aura.db").build()
    val dao = db.library()
    val preferences = Preferences(app)
    // Power mode and appearance must describe the same initial frame, including after service restarts.
    internal val loadedPreferences: StateFlow<Map<String, String>?> =
        preferences.values.stateIn(scope, SharingStarted.Eagerly, null)
    internal val ultraLowPower: StateFlow<Boolean?> = loadedPreferences
        .map { it?.let(::ultraLowPowerEnabled) }
        .stateIn(scope, SharingStarted.Eagerly, null)
    internal val listeningHistory by lazy { dev.aura.music.analytics.ListeningStore(app, scope) }
    val diagnostics =
        dev.aura.music.diagnostics.PlaybackDiagnostics(
            java.io.File(app.noBackupFilesDir, "diagnostics/playback.jsonl"),
            BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE,
            enabled = { ultraLowPower.value == false },
        )
    val youtube = dev.aura.music.auth.YouTubeSession(app, diagnostics)
    private val youtubePlayback = YouTubePlaybackResolver(app, youtube, diagnostics) {
        preferences.get(dev.aura.music.playback.EXPERIMENTAL_PLAYBACK_FIRST) == "true"
    }
    internal val audioQuality = dev.aura.music.playback.AudioQualityPreferences(app, preferences)
    internal val audius by lazy { dev.aura.music.provider.AudiusSource() }
    internal val musicVideos by lazy { dev.aura.music.provider.MusicVideos(app) }
    internal suspend fun resolveMusicVideo(videoId: String, dataSaver: Boolean) =
        youtubePlayback.resolveMusicVideo(videoId, dataSaver)
    val provider: MusicProvider = ArchiveTuneProvider(youtube, youtubePlayback, audioQuality::quality)
    val lyrics =
        dev.aura.music.lyrics.LyricsRepository(
            java.io.File(app.cacheDir, "lyrics"),
            dev.aura.music.lyrics.LrcLibClient(),
            provider::lyrics,
        )
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 20)
    internal val playbackRecoveryOffer = MutableStateFlow<dev.aura.music.playback.PlaybackRecoveryOffer?>(null)
    internal val playbackRecoveryDecisions = MutableSharedFlow<dev.aura.music.playback.PlaybackRecoveryDecision>(extraBufferCapacity = 1)
    val activePlaybackId=MutableStateFlow<String?>(null)
    val offline by lazy { OfflineStore(this) }
    private val checkpoints = Channel<Snapshot>(Channel.CONFLATED)
    private var latestCheckpoint: Snapshot? = null

    init {
        scope.launch { youtube.account.collect { youtubePlayback.invalidate() } }
        scope.launch {
            for (checkpoint in checkpoints) {
                try {
                    dao.snapshot(checkpoint)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    android.util.Log.w("AuraPlayback", "Could not save playback position.")
                }
            }
        }
    }

    // The main-looper writer outlives a service instance. A restarted service can
    // restore the newest queued state while Room is still committing it.
    internal fun savePlaybackCheckpoint(checkpoint: Snapshot) {
        latestCheckpoint = checkpoint
        checkpoints.trySend(checkpoint)
    }

    internal suspend fun restorePlaybackCheckpoint(): Snapshot? =
        latestCheckpoint ?: dao.snapshot().let { latestCheckpoint ?: it }

    internal fun keepPlaybackQueueEntries(entries: Set<String>) {
        audioQuality.onQueueChanged(entries)
        youtubePlayback.keepQueueEntries(entries)
    }

    suspend fun refreshPlayback(
        id: String,
        rejectedFormatId: Int? = null,
        excludeRejected: Boolean = false,
        failedReadOffset: Long? = null,
        switchEngineForEntry: String? = null,
    ): Boolean {
        val track = dao.track(id) ?: return false
        val refreshed = if (switchEngineForEntry != null) {
            if (track.source != null || offline.completed(id) || rejectedFormatId == null || failedReadOffset == null) return false
            youtubePlayback.switchToBackup(id, switchEngineForEntry, rejectedFormatId, failedReadOffset)
        } else provider.refreshPlayback(track, rejectedFormatId, excludeRejected, failedReadOffset)
        if (refreshed && rejectedFormatId != null) {
            // A cached prefix can mask a rejected resumed read behind buffered decoder data.
            // Refresh the failed format from its header; explicit downloads are separate.
            offline.streamCache.removeResource(dev.aura.music.playback.playbackFormatCacheKey(id, rejectedFormatId, false))
            offline.streamCache.removeResource(dev.aura.music.playback.playbackFormatCacheKey(id, rejectedFormatId, true))
        }
        return refreshed
    }

    fun message(text: String) {
        messages.tryEmit(text)
    }
}
