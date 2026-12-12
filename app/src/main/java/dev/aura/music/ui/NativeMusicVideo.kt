package dev.aura.music.ui

import android.content.Context
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import dev.aura.music.playback.ResolvedPlaybackSource
import dev.aura.music.playback.musicVideoStartPosition
import dev.aura.music.provider.MusicVideoStreams
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import java.io.IOException

internal data class VideoPlayback(
    val ready: Boolean = false,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val error: Boolean = false,
    val playbackRequested: Boolean = playing,
)

internal class NativeVideoController {
    var player: Player? = null
    fun play() {
        val current = player ?: return
        if (current.playbackState == Player.STATE_ENDED) current.seekTo(0L)
        current.play()
    }
    fun pause() { player?.pause() }
    fun seek(ms: Long) { player?.seekTo(ms.coerceAtLeast(0)) }
}

@OptIn(UnstableApi::class)
internal object NativeVideoMedia {
    private val http = OkHttpClient.Builder().followRedirects(false).build()

    fun source(context: Context, streams: MusicVideoStreams): MediaSource {
        fun progressive(source: ResolvedPlaybackSource, durationMs: Long? = null): MediaSource {
            val upstream = OkHttpDataSource.Factory(http).setDefaultRequestProperties(source.requestHeaders)
            val item = MediaItem.Builder().setUri(source.uri)
                .setMediaMetadata(MediaMetadata.Builder().setDurationMs(durationMs).build()).build()
            return ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context, upstream))
                .createMediaSource(item)
        }

        val picture = progressive(streams.picture, streams.durationMs)
        return streams.soundtrack?.let { MergingMediaSource(picture, progressive(it)) } ?: picture
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun NativeMusicVideo(
    positionMs: Long,
    autoplay: Boolean,
    controller: NativeVideoController,
    resolve: suspend () -> MediaSource,
    onPlayback: (VideoPlayback) -> Unit,
    progressVisible: Boolean = true,
    speed: Float = 1f,
    repeatOne: Boolean = false,
    content: @Composable (@Composable () -> Unit) -> Unit = { surface -> surface() },
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val report by rememberUpdatedState(onPlayback)
    val requestSource by rememberUpdatedState(resolve)
    val player = remember(controller) {
        val videoLoadControl = DefaultLoadControl.Builder().setBufferDurationsMs(
            15_000,
            28_000,
            600,
            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
        ).setTargetBufferBytes(24 * 1024 * 1024).build()
        ExoPlayer.Builder(context.applicationContext).setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setLoadControl(videoLoadControl).build().apply {
            // The regular MediaSession is paused before this player is composed.
            // Keep the video soundtrack silent until the decoder has displayed a frame.
            volume = 0f
        }
    }
    var firstFrame by remember(player) { mutableStateOf(false) }
    var failed by remember(player) { mutableStateOf(false) }
    var aspectRatio by remember(player) { mutableStateOf(16f / 9f) }
    var keepScreenOn by remember(player) { mutableStateOf(false) }
    fun snapshot() = VideoPlayback(
        ready = firstFrame,
        playing = firstFrame && player.isPlaying,
        buffering = player.playbackState == Player.STATE_BUFFERING,
        positionMs = player.currentPosition.coerceAtLeast(0),
        durationMs = player.duration.coerceAtLeast(0),
        error = failed,
        playbackRequested = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
    )

    content {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            AndroidView(
                modifier = Modifier.aspectRatio(aspectRatio),
                factory = { TextureView(it).apply { player.setVideoTextureView(this) } },
                update = { it.keepScreenOn = keepScreenOn },
                onReset = null,
                onRelease = { if (controller.player === player) player.clearVideoTextureView(it) },
            )
        }
    }
    LaunchedEffect(player, speed, repeatOne) {
        player.setPlaybackSpeed(speed)
        player.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    DisposableEffect(player, lifecycle) {
        controller.player = player
        val playerListener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrame = true
                player.volume = 1f
                report(snapshot())
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    aspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                }
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                failed = true
                report(snapshot())
            }

            override fun onEvents(player: Player, events: Player.Events) {
                keepScreenOn = player.isPlaying
                report(snapshot())
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) player.pause()
        }
        player.addListener(playerListener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(playerListener)
            controller.player = null
            player.release()
        }
    }

    LaunchedEffect(player, lifecycle) {
        var sourceReady = false
        var playOnFirstOpen = autoplay
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!sourceReady) try {
                val source = withTimeoutOrNull(22_000L) { requestSource() } ?: throw IOException("Video lookup timed out.")
                player.setMediaSource(source, musicVideoStartPosition(positionMs, source.mediaItem.mediaMetadata.durationMs))
                player.playWhenReady = playOnFirstOpen
                playOnFirstOpen = false
                player.prepare()
                sourceReady = true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed = true
                report(snapshot())
                return@repeatOnLifecycle
            }
            val rendered = withTimeoutOrNull(15_000L) { snapshotFlow { firstFrame || failed }.first { it } }
            if (rendered == null) {
                player.pause()
                failed = true
                report(snapshot())
            }
        }
    }
    LaunchedEffect(player, lifecycle, progressVisible) {
        if (!progressVisible) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            report(snapshot())
            snapshotFlow { keepScreenOn && firstFrame && !failed }.collectLatest { ticking ->
                while (ticking && isActive) {
                    delay(400L)
                    report(snapshot())
                }
            }
        }
    }
}
