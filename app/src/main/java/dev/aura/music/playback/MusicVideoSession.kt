package dev.aura.music.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player

/** The video clock and the audio queue entry outlive changes to the player layout. */
internal class MusicVideoSession(
    val entryId: String,
    val trackId: String,
    val videoId: String,
    position: Long,
    val resumeAudio: Boolean,
) {
    var audioQuiescent by mutableStateOf(false)
    var positionMs = position.coerceAtLeast(0L)
    var videoStarted = false
    var playOnLoad = true
    var videoPlaybackRequested: Boolean? = null
    var captureVideoClock: (() -> Unit)? = null

    fun restoreAudio(player: Player, keepVideoPosition: Boolean) {
        if (player.currentMediaItem?.mediaId != entryId || player.playWhenReady) return
        if (keepVideoPosition && videoStarted) {
            val audioDuration = player.duration
            val target = positionMs.coerceAtLeast(0L)
            player.seekTo(if (audioDuration > 0) target.coerceAtMost(audioDuration - 1) else target)
        }
        val shouldPlay = if (keepVideoPosition) videoPlaybackRequested ?: resumeAudio else resumeAudio
        if (shouldPlay) {
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }
}

internal fun musicVideoStartPosition(positionMs: Long, durationMs: Long?): Long {
    val position = positionMs.coerceAtLeast(0L)
    // If an alternate edit is shorter, leave enough video to render its final frames.
    return if (durationMs != null && durationMs > 0L && position >= durationMs) {
        (durationMs - 500L).coerceAtLeast(0L)
    } else position
}
