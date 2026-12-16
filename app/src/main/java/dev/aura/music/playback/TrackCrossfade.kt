@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal const val CROSSFADE_SECONDS = "crossfadeSeconds"
internal val crossfadeChoices = listOf(0, 3, 6, 9)

internal fun crossfadeSeconds(preferences: Map<String, String>): Int =
    preferences[CROSSFADE_SECONDS]?.toIntOrNull()?.takeIf { it in crossfadeChoices } ?: 0

internal fun crossfadeGain(progress: Float): Float = sqrt(progress.coerceIn(0f, 1f))

internal fun canCrossfade(from: MediaItem, to: MediaItem, allowAlbum: Boolean = false): Boolean {
    val album = from.mediaMetadata.albumTitle?.toString()?.trim().orEmpty()
    val nextAlbum = to.mediaMetadata.albumTitle?.toString()?.trim().orEmpty()
    val track = from.mediaMetadata.extras?.getString("trackId")
    return from.mediaId != to.mediaId && (track == null || track != to.mediaMetadata.extras?.getString("trackId")) &&
        (allowAlbum || album.isEmpty() || !album.equals(nextAlbum, ignoreCase = true))
}

/** The service's MediaSession player retains the queue. A temporary output overlaps one adjacent
 * recording, then releases once the session player reaches that recording's audible position. */
internal class TrackCrossfade(
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
    private val createOutput: (MixTransition?, Long) -> ExoPlayer,
) : Player.Listener {
    private class Overlap(val from: String, val to: String, val output: ExoPlayer, val originalGain: Float) {
        var started = false
        var sync = false
        var handoffAt = 0L
        var rampAt = 0L
        var expectedSeek = false
    }

    private var settings: Map<String, String> = emptyMap()
    private var flow: FlowLink? = null
    private var mixSource: String? = null
    private var playlistMix = PlaylistMix()
    private var globalMs = 0L
    private var suspended = true
    private var loop: Job? = null
    private var overlap: Overlap? = null
    private var skippedPair: Pair<String, String>? = null

    init { player.addListener(this) }

    fun configure(preferences: Map<String, String>) {
        settings = preferences
        refreshMix()
    }

    private fun refreshMix() {
        val disabled = mixingSuspended(settings)
        val global = crossfadeSeconds(settings) * 1000L
        val extras = player.currentMediaItem?.mediaMetadata?.extras
        flow = FlowLink.read(extras?.getString(FLOW_LINK))
        val id = extras?.getString(MIX_PLAYLIST)
        val raw = id?.let { settings[playlistMixKey(it)] }
        if (raw == mixSource && global == globalMs && suspended == disabled) return
        suspended = disabled
        globalMs = global
        mixSource = raw
        playlistMix = PlaylistMix.read(raw)
        stopOverlap()
        loop?.cancel()
        loop = null
        updateLoop()
    }

    private fun transition(from: MediaItem, to: MediaItem?): MixTransition? {
        if (to == null || (flow == null && !playlistMix.enabled)) return null
        val a = from.mediaMetadata.extras ?: return null
        val b = to.mediaMetadata.extras ?: return null
        if (a.getString(MIX_PLAYLIST) != b.getString(MIX_PLAYLIST)) return null
        val next = b.getString(MIX_ENTRY) ?: return null
        // Dragging another item into a pair must not reuse its original tempo or fade.
        flow?.let { link -> return link.value.takeIf { link.next == next } }
        return playlistMix.transition(a.getString(MIX_ENTRY) ?: return null, next)
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val active = overlap
        if (active != null && (!player.playWhenReady || player.playerError != null ||
                player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE ||
                (active.handoffAt == 0L && (!player.isPlaying || nextItem()?.mediaId != active.to))))
            stopOverlap()
        updateLoop()
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) return
        val active = overlap ?: return
        if (active.expectedSeek && reason == Player.DISCONTINUITY_REASON_SEEK && newPosition.mediaItem?.mediaId == active.to) {
            active.expectedSeek = false
        } else {
            skippedPair = active.from to active.to
            stopOverlap()
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        skippedPair = null
        refreshMix()
        val active = overlap ?: return
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || active.to != mediaItem?.mediaId || !active.output.isPlaying) {
            stopOverlap()
            return
        }
        active.handoffAt = SystemClock.elapsedRealtime()
        if (active.output.playbackParameters.speed != 1f) active.output.setPlaybackSpeed(1f)
        player.volume = 0f
        active.output.volume = active.originalGain
        scope.launch {
            if (overlap !== active || player.currentMediaItem?.mediaId != active.to || !player.playWhenReady) return@launch
            val duration = active.output.duration
            val position = active.output.currentPosition
            if (kotlin.math.abs(player.currentPosition - position) > 100) {
                active.expectedSeek = true
                player.seekTo(if (duration > 0) position.coerceAtMost(duration - 1) else position)
            }
        }
    }

    private fun nextItem(): MediaItem? =
        player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let(player::getMediaItemAt)

    private fun updateLoop() {
        val needed = !suspended && (globalMs > 0 || playlistMix.enabled || flow != null || overlap != null) && player.playWhenReady && (player.isPlaying || (overlap?.handoffAt ?: 0L) > 0)
        if (!needed) {
            loop?.cancel()
            loop = null
        } else if (loop?.isActive != true) loop = scope.launch {
            while (isActive && (globalMs > 0 || playlistMix.enabled || flow != null || overlap != null)) delay(update())
        }
    }

    private fun update(): Long {
        val active = overlap
        if (active != null && active.handoffAt > 0) return handoff(active)
        if (!player.isPlaying || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            stopOverlap()
            return 500
        }
        val from = player.currentMediaItem ?: return 500
        val to = nextItem()
        val duration = player.duration
        val remaining = duration - player.currentPosition
        val mix = transition(from, to)
        val fadeMs = mix?.durationMs(duration, to?.mediaMetadata?.durationMs ?: 0L) ?: globalMs
        val manual = mix != null && (flow?.manual ?: playlistMix.custom(
            from.mediaMetadata.extras?.getString(MIX_ENTRY).orEmpty(), to?.mediaMetadata?.extras?.getString(MIX_ENTRY).orEmpty()))
        if (fadeMs == 0L || to == null || !canCrossfade(from, to, manual) || player.repeatMode == Player.REPEAT_MODE_ONE ||
            player.playbackParameters.speed != 1f || duration < fadeMs * 2 ||
            (to.mediaMetadata.durationMs?.let { it in 1..(fadeMs * 2) } == true)) {
            stopOverlap()
            return 1000
        }
        val pair = from.mediaId to to.mediaId
        if (skippedPair == pair) return 500
        if (remaining > fadeMs + PREPARE_MS) return (remaining - fadeMs - PREPARE_MS).coerceAtMost(3000)
        val deck = active ?: if (remaining >= MIN_OVERLAP_MS) {
            try {
                startPreparing(from, to, mix, fadeMs)
            } catch (_: IllegalStateException) {
                skippedPair = pair
                stopOverlap()
                return 500
            }
        } else return 100
        if (deck.output.playerError != null) {
            skippedPair = pair
            stopOverlap()
        } else if (remaining <= fadeMs && (deck.started || deck.output.playbackState == Player.STATE_READY)) {
            if (!deck.started) {
                deck.started = true
                // If the deck missed its cue, keep the normal fade instead of holding
                // two rhythms out of phase for the entire overlap.
                deck.sync = mix?.matched == true && fadeMs - remaining <= 75L && fadeMs == mix.durationMs(0, 0)
                if (!deck.sync && deck.output.playbackParameters.speed != 1f) deck.output.setPlaybackSpeed(1f)
                deck.output.play()
            }
            if (deck.output.isPlaying) {
                val progress = (deck.output.currentPosition.toFloat() / (deck.output.currentPosition + remaining).coerceAtLeast(1L))
                if (deck.sync && mix != null) {
                    // Media3's default Sonic processor preserves pitch. Only change the temporary deck.
                    val speed = mix.speedAt(1f - remaining.toFloat() / fadeMs)
                    val current = deck.output.playbackParameters.speed
                    if (kotlin.math.abs(speed - current) > .003f || (speed == 1f && current != 1f))
                        deck.output.setPlaybackSpeed(speed)
                }
                val fraction = mix?.blend(progress) ?: progress
                deck.output.volume = deck.originalGain * crossfadeGain(fraction)
                player.volume = deck.originalGain * crossfadeGain(1f - fraction)
            }
        }
        if (!deck.started && mix?.matched == true && remaining > fadeMs)
            return (remaining - fadeMs).coerceIn(5L, 35L)
        return 35
    }

    private fun startPreparing(from: MediaItem, to: MediaItem, mix: MixTransition?, fadeMs: Long): Overlap {
        val output = createOutput(mix, fadeMs)
        val deck = Overlap(from.mediaId, to.mediaId, output, player.volume)
        overlap = deck
        output.volume = 0f
        if (mix?.matched == true) output.setPlaybackSpeed(mix.tempoRatio)
        output.setMediaItem(to)
        output.prepare()
        return deck
    }

    private fun handoff(active: Overlap): Long {
        val now = SystemClock.elapsedRealtime()
        if (!active.output.isPlaying || now - active.handoffAt > 2500) {
            stopOverlap()
        } else if (player.isPlaying && !active.expectedSeek) {
            if (active.rampAt == 0L) active.rampAt = now
            val progress = ((now - active.rampAt) / 120f).coerceIn(0f, 1f)
            player.volume = active.originalGain * progress
            active.output.volume = active.originalGain * (1f - progress)
            if (progress == 1f) stopOverlap()
        }
        return 25
    }

    private fun stopOverlap() {
        val active = overlap ?: return
        overlap = null
        player.volume = active.originalGain
        active.output.release()
    }

    fun release() {
        player.removeListener(this)
        loop?.cancel()
        stopOverlap()
    }

    private companion object {
        const val PREPARE_MS = 2000L
        const val MIN_OVERLAP_MS = 800L
    }
}
