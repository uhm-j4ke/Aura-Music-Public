@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music.playback

import androidx.media3.common.Player
import dev.aura.music.Graph
import dev.aura.music.data.Track
import kotlinx.coroutines.*

internal const val PREVIEW_MARGIN_MS = 4000L
internal fun previewProgress(elapsed: Long, overlap: Long) =
    ((elapsed + PREVIEW_MARGIN_MS).toFloat() / (overlap + 2 * PREVIEW_MARGIN_MS)).coerceIn(0f, 1f)

/** A bounded, disposable preview. Neither the user's queue nor its saved positions are edited. */
internal suspend fun playMixSample(
    graph: Graph, from: Track, to: Track, value: MixTransition, draw: (Float) -> Unit,
) = coroutineScope {
    val decks = AudioDecks(graph)
    val player = decks.audioPlayer(true)
    val mix = TrackCrossfade(player, this) { transition, duration -> decks.audioPlayer(false, transition, duration) }
    try {
        val id = "preview"
        player.setMediaItems(listOf(from.mediaItem(playlistId = id, playlistEntry = "a"),
            to.mediaItem(playlistId = id, playlistEntry = "b")))
        mix.configure(mapOf(playlistMixKey(id) to PlaylistMix(enabled = true).edit("a", "b", value).encode()))
        // Resolve the real stream duration before seeking. Catalogue durations can differ
        // from the playable recording by more than the entire overlap.
        player.prepare()
        val prepareBy = android.os.SystemClock.elapsedRealtime() + 20000L
        while (player.playbackState != Player.STATE_READY) {
            player.playerError?.let { throw it }
            check(player.playbackState != Player.STATE_ENDED && android.os.SystemClock.elapsedRealtime() < prepareBy)
            delay(50)
        }
        val length = player.duration.takeIf { it > 0L } ?: from.duration
        val overlap = value.durationMs(length, to.duration)
        player.seekTo((length - overlap - PREVIEW_MARGIN_MS).coerceAtLeast(0))
        player.play()
        val deadline = android.os.SystemClock.elapsedRealtime() + overlap + 30000L
        while (true) {
            player.playerError?.let { throw it }
            if (!player.playWhenReady || player.playbackState == Player.STATE_ENDED) break
            if (android.os.SystemClock.elapsedRealtime() > deadline) error("Preview timed out")
            val incoming = player.currentMediaItemIndex == 1
            val elapsed = if (incoming) player.currentPosition else player.currentPosition - length + overlap
            draw(previewProgress(elapsed, overlap))
            if (incoming && elapsed >= overlap + PREVIEW_MARGIN_MS) break
            delay(50)
        }
    } finally {
        mix.release()
        player.release()
    }
}
