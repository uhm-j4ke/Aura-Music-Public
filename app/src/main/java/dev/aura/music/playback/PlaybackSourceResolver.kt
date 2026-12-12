package dev.aura.music.playback

import dev.aura.music.data.Track
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Adapts provider/database failures to the IOException contract required by a Media3 DataSource.
 */
class PlaybackSourceResolver(
    private val findTrack: suspend (String) -> Track?,
    private val isDownloaded: (String) -> Boolean,
    private val resolveOnline: suspend (Track) -> ResolvedPlaybackSource,
    private val downloadedSource: (String) -> ResolvedPlaybackSource? = { null },
    private val resolveQueueEntry: suspend (Track, String) -> ResolvedPlaybackSource = { track, _ -> resolveOnline(track) },
) {
    suspend fun resolve(id: String, entryId: String? = null): ResolvedPlaybackSource {
        try {
            val track =
                findTrack(id) ?: throw IOException("Track is missing from the local library.")
            downloadedSource(id)?.let { return it }
            if (isDownloaded(id)) {
                return ResolvedPlaybackSource(
                    track.source
                        ?: throw IOException("The downloaded track has no saved source metadata.")
                )
            }
            return (if (entryId == null) resolveOnline(track) else resolveQueueEntry(track, entryId)).also {
                if (it.uri.isBlank())
                    throw IOException("The provider returned an empty audio source.")
            }
        } catch (e: TimeoutCancellationException) {
            throw IOException("Audio source request timed out. Please retry.", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Audio source unavailable: ${e.message ?: e.javaClass.simpleName}", e)
        }
    }
}
