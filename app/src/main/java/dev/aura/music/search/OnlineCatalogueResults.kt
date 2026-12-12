package dev.aura.music.search

import dev.aura.music.provider.CatalogueItem
import dev.aura.music.provider.isYoutubeVideoId
import dev.aura.music.provider.musicRecordingTitle
import java.util.Locale
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_ATV
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV

internal data class OnlineCatalogueResults(
    val items: List<CatalogueItem>,
    val recordingGroups: List<Set<String>>,
)

private data class RecordingSignature(
    val title: String,
    val artistIds: Set<String>,
    val durationMs: Long,
    val explicit: Boolean,
)

private val isrcPattern = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")
private val catalogueMusicTypes = setOf(null, MUSIC_VIDEO_TYPE_ATV, MUSIC_VIDEO_TYPE_OMV)

private fun CatalogueItem.recordingSignature(): RecordingSignature? {
    val song = track ?: return null
    val details = songMetadata ?: return null
    if (kind != "Songs" || song.source != null || id != song.id || !isYoutubeVideoId(id) ||
        details.videoType !in catalogueMusicTypes || song.duration <= 0 || details.artists.isEmpty()
    ) return null
    val artistIds = details.artists.map { it.id?.takeIf(String::isNotBlank) ?: return null }.toSet()
    val title = musicRecordingTitle(song.title).takeIf(String::isNotBlank) ?: return null
    return RecordingSignature(title, artistIds, song.duration, details.explicit)
}

private fun CatalogueItem.isrc() = track?.isrc?.replace("-", "")?.uppercase(Locale.ROOT)
    ?.takeIf(isrcPattern::matches)

private fun CatalogueItem.sharesCatalogueIdentity(other: CatalogueItem): Boolean {
    if (id == other.id) return true
    val isrc = isrc()
    val otherIsrc = other.isrc()
    if (isrc != null && otherIsrc != null) return isrc == otherIsrc
    val metadata = checkNotNull(songMetadata)
    val otherMetadata = checkNotNull(other.songMetadata)
    return (metadata.watchId != null && metadata.watchId == otherMetadata.watchId) ||
        (metadata.albumId != null && metadata.albumId == otherMetadata.albumId)
}

/** Group only mutually corroborated provider rows. The retained row keeps its own Track. */
internal fun onlineCatalogueResults(
    ranked: List<CatalogueItem>,
    providerResults: List<CatalogueItem>,
): OnlineCatalogueResults {
    val buckets = providerResults.distinctBy { it.kind to it.id }
        .mapNotNull { item -> item.recordingSignature()?.let { it to item } }
        .groupBy({ it.first }, { it.second })
    val groups = buckets.values.filter { it.size > 1 }.flatMap { bucket ->
        val neighbours = bucket.associateWith { item -> bucket.filter(item::sharesCatalogueIdentity) }
        // An ambiguous bridge must not merge listings with incompatible identity evidence.
        neighbours.values.filter { group -> group.size > 1 && group.all { neighbours[it] == group } }
            .distinct().map { group -> group.mapTo(linkedSetOf()) { it.id } }
    }
    val groupById = groups.flatMap { group -> group.map { it to group } }.toMap()
    val shown = mutableSetOf<Set<String>>()
    val rows = ranked.filter { item ->
        val group = groupById[item.id]
        item.kind != "Songs" || item.track?.source != null || group == null || shown.add(group)
    }
    return OnlineCatalogueResults(rows, groups)
}
