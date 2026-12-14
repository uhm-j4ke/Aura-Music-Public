package dev.aura.music.home

import dev.aura.music.data.Track
import dev.aura.music.data.isOnDevice
import java.util.Locale

internal data class ArtistMix(val artist: String, val favourites: List<Track>) {
    val seed get() = favourites.firstOrNull { it.source == null }
}

/** Group only eligible listening history. Vary the lead recording daily without reshuffling on recomposition. */
internal fun artistMixes(
    ranked: List<Track>, prefs: Map<String, String>, excluded: Set<String>,
    downloaded: Set<String>, day: Long,
): List<ArtistMix> {
    val offline = prefs["offlineOnly"] == "true"
    return ranked.asSequence().filter { song ->
        song.artist.isNotBlank() && mixTrackAllowed(song, prefs, excluded) &&
            prefs[MIX_FEEDBACK + song.id] != MixFeedback.Less.name &&
            (!offline || song.isOnDevice(downloaded))
    }.distinctBy { it.id }.take(150).groupBy { it.artist.trim().lowercase(Locale.ROOT) }
        .values.filter { it.size > 1 || (!offline && it.first().source == null) }
        .sortedByDescending { it.size }.take(6).map { tracks ->
            val offset = Math.floorMod(day, tracks.size.toLong()).toInt()
            ArtistMix(tracks.first().artist.trim(), tracks.drop(offset) + tracks.take(offset))
        }
}

internal fun artistMixQueue(
    mix: ArtistMix, related: List<Track>, prefs: Map<String, String>, excluded: Set<String>,
): List<Track> {
    val extras = if (prefs["offlineOnly"] == "true") emptyList() else related.filter {
        mixTrackAllowed(it, prefs, excluded) && prefs[MIX_FEEDBACK + it.id] != MixFeedback.Less.name
    }
    return blendPersonalMix(mix.favourites, extras).take(30)
}
