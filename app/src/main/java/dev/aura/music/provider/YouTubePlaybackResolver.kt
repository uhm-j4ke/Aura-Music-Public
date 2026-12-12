package dev.aura.music.provider

import android.content.Context
import android.net.ConnectivityManager
import dev.aura.music.auth.YouTubeSession
import dev.aura.music.diagnostics.*
import dev.aura.music.playback.*
import java.io.IOException
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.withLock
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.morideobfuscator.youtubei.*
import okhttp3.Dns

class YouTubePlaybackResolver(
    context: Context,
    private val account: YouTubeSession,
    private val log: PlaybackDiagnostics,
    private val experimentalFirst: suspend () -> Boolean = { false },
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val activeNetwork: Long get() = connectivity?.activeNetwork?.networkHandle ?: 0
    private val resolver =
        YoutubeiResolver(
            context.applicationContext,
            diagnostics = { stage ->
                when {
                    stage.startsWith("Player id ") ->
                        log.record(
                            PlaybackEvent.PLAYER_SCRIPT,
                            playerId = stage.removePrefix("Player id "),
                        )
                    stage == "Worker Primary prepare-session started" ->
                        log.record(PlaybackEvent.RUNTIME_STARTED)
                    stage.startsWith("Worker Primary prepare-session complete ") ->
                        log.record(PlaybackEvent.SESSION_READY)
                    stage == "Worker Primary resolve-stream started" ->
                        log.record(PlaybackEvent.STREAM_REQUESTED)
                }
            },
        ) {
            YoutubeiNetworkConfiguration(null, null, null, Dns.SYSTEM)
        }

    private var lastAccountFingerprint: String? = null
    private val mutex = kotlinx.coroutines.sync.Mutex()
    private val cache = VerifiedStreamCache()
    private val experimentalCache = VerifiedStreamCache()
    private val probe = AudioStreamProbe()
    private val engineOrder = PlaybackEngineOrder()
    private val experimental = ExperimentalStreamEngine(probe::verifyStream) {
        it is YoutubeiException && it.kind == YoutubeiFailureKind.NO_FORMAT
    }

    fun keepQueueEntries(entries: Set<String>) {
        engineOrder.keepQueueEntries(entries)
        experimental.keepQueueEntries(entries)
    }
    private val rejectedPlaybackFormats = RejectedStreamFormats()
    private val rejectedDownloadFormats = RejectedStreamFormats()
    private val pendingReadChecks = LinkedHashMap<String, Long>()

    suspend fun invalidate() {
        mutex.lock()
        try {
            cache.clear()
            experimentalCache.clear()
            engineOrder.clear()
            experimental.clear()
            rejectedPlaybackFormats.clear()
            rejectedDownloadFormats.clear()
            pendingReadChecks.clear()
            resolver.invalidateSessions()
            lastAccountFingerprint = null
        } finally {
            mutex.unlock()
        }
    }

    suspend fun invalidateTrack(
        mediaId: String,
        rejectedFormatId: Int? = null,
        excludeRejected: Boolean = false,
        failedReadOffset: Long? = null,
        forDownload: Boolean = false,
    ) = mutex.withLock {
        invalidateTrackLocked(mediaId, rejectedFormatId, excludeRejected, failedReadOffset, forDownload)
    }

    internal suspend fun switchToBackup(mediaId: String, entryId: String, rejectedFormatId: Int, failedReadOffset: Long): Boolean =
        mutex.withLock {
            val fingerprint = YouTube.currentPlaybackAuthState().streamCacheFingerprint
            val route = engineOrder.route(entryId, mediaId, fingerprint) ?: return@withLock false
            if (route.usedBackup) return@withLock false
            invalidateTrackLocked(mediaId, rejectedFormatId, false, failedReadOffset, false)
            if (fingerprint != YouTube.currentPlaybackAuthState().streamCacheFingerprint) return@withLock false
            val switched = engineOrder.switchToBackup(entryId, mediaId, fingerprint)
            if (switched) log.record(PlaybackEvent.ENGINE_FALLBACK, mediaId)
            switched
        }

    private suspend fun invalidateTrackLocked(
        mediaId: String, rejectedFormatId: Int?, excludeRejected: Boolean, failedReadOffset: Long?, forDownload: Boolean,
    ) {
        val rejectedFormats = if (forDownload) rejectedDownloadFormats else rejectedPlaybackFormats
        if (excludeRejected)
            (rejectedFormatId ?: cache.lastFormat(mediaId, forDownload)
                ?: experimentalCache.lastFormat(mediaId, false).takeUnless { forDownload })?.let {
                rejectedFormats.reject(mediaId, it)
            }
        cache.remove(mediaId, forDownload)
        if (!forDownload) {
            experimentalCache.remove(mediaId)
            experimental.release(mediaId)
        }
        if (!forDownload && failedReadOffset != null && failedReadOffset > 0) {
            pendingReadChecks.remove(mediaId)
            pendingReadChecks[mediaId] = failedReadOffset
            if (pendingReadChecks.size > 8) pendingReadChecks.remove(pendingReadChecks.keys.first())
        }
        account.invalidatePlaybackTokens()
        resolver.invalidateSessions(clearPlayerCache = true)
    }

    suspend fun resolve(
        mediaId: String,
        quality: YoutubeiAudioQuality = YoutubeiAudioQuality.HIGH,
        forDownload: Boolean = false,
        entryId: String? = null,
    ): ResolvedPlaybackSource {
        mutex.lock()
        try {
            if (forDownload) return resolveWithEngine(mediaId, quality, true, null, PlaybackEngine.ArchiveTune)

            val accountRevision = account.accountRevision
            val fingerprint = YouTube.currentPlaybackAuthState().streamCacheFingerprint
            val bound = engineOrder.route(entryId, mediaId, fingerprint)
            val first = bound ?: PlaybackEngineOrder.Route(
                if (experimentalFirst()) PlaybackEngine.Experimental else PlaybackEngine.ArchiveTune,
            )
            val (source, route) = openWithPlaybackOrder(
                first,
                canSwitch = { bound == null && accountRevision == account.accountRevision },
                reportSwitch = { log.record(PlaybackEvent.ENGINE_FALLBACK, mediaId) },
            ) { engine ->
                resolveWithEngine(mediaId, quality, false, entryId, engine)
            }
            if (accountRevision != account.accountRevision) throw IOException("The YouTube account changed. Retry the song.")
            engineOrder.bind(entryId, mediaId, YouTube.currentPlaybackAuthState().streamCacheFingerprint, route)
            return source
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            log.record(PlaybackEvent.RESOLVE_FAILED, mediaId, PlaybackFailure.TIMEOUT)
            throw timeout
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: RejectedAudioStream) {
            log.record(PlaybackEvent.RESOLVE_FAILED, mediaId, PlaybackFailure.HTTP, failure.status)
            throw failure
        } catch (failure: YoutubeiException) {
            val category = runCatching {
                PlaybackFailure.valueOf(failure.kind.name)
            }
                .getOrDefault(PlaybackFailure.INTERNAL)
            log.record(PlaybackEvent.RESOLVE_FAILED, mediaId, category, failure.httpStatus)
            throw IOException(
                "YouTube playback failed (${failure.kind.name}${failure.httpStatus?.let { ", HTTP $it" }.orEmpty()}). Export diagnostics from Settings → Management if this repeats.",
                failure,
            )
        } catch (failure: Exception) {
            log.record(PlaybackEvent.RESOLVE_FAILED, mediaId, PlaybackFailure.INTERNAL)
            throw failure
        } finally {
            mutex.unlock()
        }
    }

    /** Video and its own soundtrack use the shared source resolver, outside the audio queue bindings. */
    internal suspend fun resolveMusicVideo(videoId: String, dataSaver: Boolean): MusicVideoStreams = mutex.withLock {
        require(isYoutubeVideoId(videoId))
        val auth = account.playbackAuth(videoId)
        val request = YoutubeiStreamRequest(
            mediaId = videoId,
            quality = if (dataSaver) YoutubeiAudioQuality.LOW else YoutubeiAudioQuality.HIGH,
            networkMetered = false,
            authFingerprint = auth.streamCacheFingerprint,
            cookie = auth.cookie,
            visitorData = auth.visitorData,
            dataSyncId = auth.dataSyncId,
            sessionPoToken = auth.poTokenGvsSession,
            videoPoToken = auth.poTokenGvs?.takeIf { auth.poTokenGvsVideoId == videoId },
            language = YouTube.locale.hl,
            location = YouTube.locale.gl,
            timezone = TimeZone.getDefault().id,
        )
        val network = activeNetwork
        val video = resolver.resolve(request.copy(videoMaxHeight = if (dataSaver) 360 else 720),
            YoutubeiResolutionPriority.FOREGROUND)
        if (video.mimeType !in setOf("video/mp4", "video/webm")) throw IOException("Missing video track.")
        val audio = if (video.hasAudio) null else {
            val soundtrack = video.soundtrack ?: resolver.resolve(request, YoutubeiResolutionPriority.FOREGROUND)
            if (!soundtrack.mimeType.startsWith("audio/")) throw IOException("Missing soundtrack.")
            soundtrack
        }
        currentCoroutineContext().ensureActive()
        if (network != activeNetwork || YouTube.currentPlaybackAuthState().streamCacheFingerprint != auth.streamCacheFingerprint) {
            throw IOException("Connection or account changed while opening the video.")
        }
        fun YoutubeiResolvedStream.source() = ResolvedPlaybackSource.youtube(url, requestHeaders)
        MusicVideoStreams(video.source(), audio?.source(), video.durationSeconds?.toLong()?.times(1_000L))
    }

    private suspend fun resolveWithEngine(
        mediaId: String,
        quality: YoutubeiAudioQuality,
        forDownload: Boolean,
        entryId: String?,
        engine: PlaybackEngine,
    ): ResolvedPlaybackSource {
        val useExperimental = engine == PlaybackEngine.Experimental
        val selectedCache = if (useExperimental) experimentalCache else cache
        val fingerprint = YouTube.currentPlaybackAuthState().streamCacheFingerprint
        val network = activeNetwork
        val rejectedRead = if (forDownload) null else pendingReadChecks[mediaId]
        val rejectedFormats = if (forDownload) rejectedDownloadFormats else rejectedPlaybackFormats
        val pinned = if (useExperimental) experimental.boundFormat(entryId, mediaId, fingerprint) else null
        selectedCache.get(mediaId, fingerprint, quality, network, forDownload)
            ?.takeIf { rejectedRead == null && (pinned == null || pinned == it.formatId) }?.let {
                if (useExperimental) experimental.bind(entryId, mediaId, fingerprint, it.formatId)
                log.record(PlaybackEvent.STREAM_CACHE_HIT, mediaId, formatId = it.formatId)
                return it.source
            }
        log.record(PlaybackEvent.RESOLVE_STARTED, mediaId, connected = account.account.value.connected)
        if (useExperimental) log.record(PlaybackEvent.EXPERIMENTAL_ENGINE, mediaId)
        var auth = account.playbackAuth(mediaId)
        log.record(if (auth.poTokenPlayer != null) PlaybackEvent.TOKEN_READY else PlaybackEvent.TOKEN_UNAVAILABLE, mediaId)
        if (lastAccountFingerprint != auth.streamCacheFingerprint) {
            cache.clear()
            experimentalCache.clear()
            resolver.invalidateSessions()
            lastAccountFingerprint = auth.streamCacheFingerprint
        }

        suspend fun openCandidate(pinnedFormat: Int?, excludedFormats: Set<Int>): StreamCandidate {
            val stream = resolver.resolve(
                YoutubeiStreamRequest(
                    mediaId = mediaId,
                    quality = quality,
                    networkMetered = false,
                    authFingerprint = auth.streamCacheFingerprint,
                    pinnedItag = pinnedFormat,
                    excludedItags = excludedFormats,
                    cookie = auth.cookie,
                    visitorData = auth.visitorData,
                    dataSyncId = auth.dataSyncId,
                    sessionPoToken = auth.poTokenGvsSession,
                    videoPoToken = auth.poTokenGvs?.takeIf { auth.poTokenGvsVideoId == mediaId },
                    language = YouTube.locale.hl,
                    location = YouTube.locale.gl,
                    timezone = TimeZone.getDefault().id,
                ),
                YoutubeiResolutionPriority.FOREGROUND,
            )
            return StreamCandidate(
                ResolvedPlaybackSource.youtube(stream.url, stream.requestHeaders, stream.contentLength,
                    stream.formatId, stream.alternateAudioRoute), stream.formatId, stream.expiresAtMs,
            )
        }

        suspend fun refreshSession(attempt: Int) {
            log.record(PlaybackEvent.STREAM_RETRY, mediaId, attempt = attempt)
            account.invalidatePlaybackTokens()
            resolver.invalidateSessions(clearPlayerCache = true)
            val fresh = account.playbackAuth(mediaId)
            if (fresh.streamCacheFingerprint != auth.streamCacheFingerprint) {
                throw IOException("The YouTube account changed. Retry the song.")
            }
            auth = fresh
        }

        fun reportRejection(candidate: StreamCandidate, failure: RejectedAudioStream, attempt: Int) {
            log.record(
                PlaybackEvent.STREAM_REJECTED, mediaId, PlaybackFailure.HTTP, failure.status,
                formatId = candidate.formatId, attempt = attempt, rangeStart = failure.byteOffset,
                alternateAudioRoute = candidate.source.alternateAudioRoute,
            )
        }

        val excluded = rejectedFormats.get(mediaId)
        val candidate = if (useExperimental) {
            experimental.resolve(pinned, rejectedRead, excluded, ::openCandidate, ::refreshSession, ::reportRejection)
        } else {
            StreamRecovery(
                resolve = { openCandidate(null, it) },
                verify = { if (forDownload) probe.verify(it) else probe.verifyStream(it, rejectedRead) },
                refresh = { refreshSession(1) },
                rejected = ::reportRejection,
            ).verified(excluded)
        }
        currentCoroutineContext().ensureActive()
        if (YouTube.currentPlaybackAuthState().streamCacheFingerprint != auth.streamCacheFingerprint) {
            resolver.invalidateSessions()
            throw IOException("The YouTube account changed. Retry the song.")
        }
        if (network != activeNetwork && useExperimental) throw IOException("The network changed. Retry the song.")
        if (network == activeNetwork) {
            if (rejectedRead != null) pendingReadChecks.remove(mediaId)
            selectedCache.put(mediaId, auth.streamCacheFingerprint, candidate, quality, network, forDownload)
            if (useExperimental) experimental.bind(entryId, mediaId, auth.streamCacheFingerprint, candidate.formatId)
        }
        log.record(PlaybackEvent.STREAM_READY, mediaId, formatId = candidate.formatId,
            alternateAudioRoute = candidate.source.alternateAudioRoute)
        return candidate.source
    }
}
