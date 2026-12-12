package dev.aura.music.provider

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import dev.aura.music.data.Track
import dev.aura.music.playback.ResolvedPlaybackSource
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.models.SongItem
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

internal fun isYoutubeVideoId(id: String): Boolean = id.matches(Regex("[A-Za-z0-9_-]{11}"))

internal fun Track.hasCatalogueVideoIdentity() =
    source == null && isYoutubeVideoId(id) && artist.isNotBlank()

internal data class MusicVideoStreams(
    val picture: ResolvedPlaybackSource,
    val soundtrack: ResolvedPlaybackSource?,
    val durationMs: Long? = null,
)

internal data class MusicVideoCandidate(
    val id: String,
    val title: String,
    val artists: List<ArtistCredit>,
    val type: String?,
    val durationMs: Long = 0L,
    val albumId: String? = null,
)

private val deliverySuffix = Regex(
    """(?:\s*[\[(]\s*(?:official(?: music)? video|music video|official audio)\s*[\])]|(?:\s*[-–—|:]\s*|\s+)(?:official(?: music)? video|music video|official audio))\s*$""",
    RegexOption.IGNORE_CASE,
)
private val excludedVideoLabel = Regex(
    """\b(?:lyrics? video|video lyrics?|official lyrics?|animated lyrics?|lyrics? version|visuali[sz](?:er|ation)|official audio|audio only|audio version|audio upload|static image|video con letra|video letra|audio oficial)\b""",
)
private val alternateUploadLabel = Regex(
    """(?:[\[(\-–—|:]\s*(?:lyrics?|letra|audio)\s*(?:$|[\])\-–—|:])|\s+(?:lyrics|audio)\s*$)""",
    RegexOption.IGNORE_CASE,
)
private val officialVideoLabel = Regex("""\bofficial(?: music)? video\b""")
private val artistTitleSeparator = Regex("""\s+[-–—|:]\s+""")
private val nonWord = Regex("[^\\p{L}\\p{N}]+")
private val iframeSource = Regex("""<iframe\b[^>]*?\ssrc\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
private fun musicVideoKey(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).replace(nonWord, " ").trim()

internal fun musicRecordingTitle(title: String): String = musicVideoKey(title.replace(deliverySuffix, ""))

private fun isAlternateUpload(title: String): Boolean =
    excludedVideoLabel.containsMatchIn(musicVideoKey(title)) || alternateUploadLabel.containsMatchIn(title)

private fun matchesRecordingTitle(candidate: String, requested: String, artistNames: Set<String>): Boolean {
    if (musicRecordingTitle(candidate) == requested) return true
    val separator = artistTitleSeparator.find(candidate) ?: return false
    return musicVideoKey(candidate.substring(0, separator.range.first)) in artistNames &&
        musicRecordingTitle(candidate.substring(separator.range.last + 1)) == requested
}

private fun List<ArtistCredit>.canonicalIds(): Set<String>? =
    if (isEmpty() || any { it.id.isNullOrBlank() }) null else mapNotNull { it.id }.toSet()

internal fun matchingMusicVideos(
    track: Track,
    candidates: List<MusicVideoCandidate>,
    recordingIds: Set<String> = setOf(track.id),
    source: CatalogueSongMetadata? = null,
    durationMs: Long = track.duration,
): List<String> {
    val title = musicRecordingTitle(track.title)
    val credited = source?.artists.orEmpty().ifEmpty {
        track.artist.split(", ").map { ArtistCredit(null, it) }
    }
    val artistNames = credited.map { musicVideoKey(it.name) }.filter(String::isNotBlank).toSet()
    if (title.isEmpty() || artistNames.isEmpty()) return emptyList()
    val artistIds = credited.canonicalIds()
    val knownCredits = credited.filter { !it.id.isNullOrBlank() }.groupBy { musicVideoKey(it.name) }

    return candidates.mapNotNull { candidate ->
        if (candidate.type != MUSIC_VIDEO_TYPE_OMV || !isYoutubeVideoId(candidate.id) ||
            isAlternateUpload(candidate.title) ||
            !matchesRecordingTitle(candidate.title, title, artistNames)
        ) return@mapNotNull null

        val candidateIds = candidate.artists.canonicalIds()
        val canonicalCredits = artistIds != null && candidateIds != null && artistIds == candidateIds
        val conflictingCredits = artistIds != null && candidateIds != null && !canonicalCredits
        val conflictingNamedCredit = candidate.artists.any { credit ->
            !credit.id.isNullOrBlank() &&
                knownCredits[musicVideoKey(credit.name)]?.none { it.id == credit.id } == true
        }
        if (conflictingCredits || conflictingNamedCredit) return@mapNotNull null
        val sameNames = artistNames == candidate.artists.map { musicVideoKey(it.name) }.toSet()
        val sameAlbum = source?.albumId != null && source.albumId == candidate.albumId
        val delta = if (durationMs > 0 && candidate.durationMs > 0) abs(durationMs - candidate.durationMs) else Long.MAX_VALUE
        val confidence = when {
            candidate.id in recordingIds && (canonicalCredits || sameNames || candidate.artists.isEmpty()) -> 0
            canonicalCredits && sameAlbum && delta <= 15_000 -> 1
            canonicalCredits && delta <= 6_000 -> 2
            sameNames && sameAlbum && delta <= 5_000 -> 3
            sameNames && delta <= 2_000 -> 4
            else -> return@mapNotNull null
        }
        Triple(candidate.id, confidence, officialVideoLabel.containsMatchIn(musicVideoKey(candidate.title)))
    }.sortedWith(compareBy({ it.second }, { !it.third }, { it.first }))
        .map { it.first }.distinct()
}

/** Accept the provider's exact embed identity, never the returned HTML itself. */
internal fun verifiesMusicVideoEmbed(id: String, metadata: String): Boolean = runCatching {
    val json = Json.parseToJsonElement(metadata).jsonObject
    if (json["type"]?.jsonPrimitive?.contentOrNull != "video" || !isYoutubeVideoId(id)) return false
    // The public upload title can reveal an alternate upload that the catalogue labels with the song title alone.
    if (json["title"]?.jsonPrimitive?.contentOrNull?.let(::isAlternateUpload) == true) return false
    val html = json["html"]?.jsonPrimitive?.contentOrNull ?: return false
    val url = iframeSource.find(html)?.groupValues?.get(1)?.toHttpUrlOrNull() ?: return false
    url.isHttps && url.host == "www.youtube.com" && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.pathSegments == listOf("embed", id)
}.getOrDefault(false)

/** Catalogue matching and embed availability are fetched only for the visible full player. */
internal class MusicVideos(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private fun isOnline() = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    val online = callbackFlow {
        val networks = connectivity
        if (networks == null) {
            trySend(false)
            close()
            return@callbackFlow
        }
        val listener = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                trySend(isOnline())
            }
            override fun onLost(network: Network) { trySend(isOnline()) }
        }
        networks.registerDefaultNetworkCallback(listener)
        trySend(isOnline())
        awaitClose { networks.unregisterNetworkCallback(listener) }
    }.distinctUntilChanged()

    private val matches = MusicVideoMatchCache()
    val catalogueGroups = matches.catalogueGroups
    private val http = OkHttpClient.Builder().callTimeout(4, TimeUnit.SECONDS).followRedirects(false).build()

    fun rememberCatalogueGroups(groups: List<Set<String>>) = matches.rememberCatalogueGroups(groups)

    suspend fun find(track: Track, recordingIds: Set<String>): String? {
        if (!isOnline() || !track.hasCatalogueVideoIdentity()) return null
        matches.get(recordingIds, System.currentTimeMillis())?.let { return it.videoId }
        val result = withTimeoutOrNull(12_000L) {
            coroutineScope {
                val source = async {
                    withTimeoutOrNull(3_000L) {
                        YouTube.queue(videoIds = listOf(track.id)).getOrNull()?.firstOrNull { it.id == track.id }
                    }
                }
                val results = YouTube.search("${track.artist} ${track.title}", YouTube.SearchFilter.FILTER_VIDEO,
                    useAccountContext = false).getOrThrow()
                val candidates = results.items.filterIsInstance<SongItem>().map { song ->
                    val details = song.catalogueSongMetadata()
                    MusicVideoCandidate(song.id, song.title, details.artists, details.videoType,
                        (song.duration ?: 0) * 1000L, details.albumId)
                }
                val original = source.await()
                val duration = original?.duration?.takeIf { it > 0 }?.times(1000L) ?: track.duration
                val candidatesInOrder = matchingMusicVideos(track, candidates, recordingIds, original?.catalogueSongMetadata(), duration)
                val verified = candidatesInOrder.take(3).firstOrNull { canEmbed(it) }
                val ttl = TimeUnit.MINUTES.toMillis(if (verified == null) 15 else 60)
                MusicVideoMatchCache.Match(verified, System.currentTimeMillis() + ttl)
            }
        } ?: return null
        return if (matches.put(track.id, recordingIds, result)) result.videoId else null
    }

    fun reportPlaybackFailure(trackId: String, videoId: String) =
        matches.reject(trackId, videoId, System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(15))

    private suspend fun canEmbed(id: String): Boolean = withContext(Dispatchers.IO) {
        val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://www.youtube.com/watch?v=$id")
            .addQueryParameter("format", "json").build()
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            when (response.code) {
                200 -> verifiesMusicVideoEmbed(id, response.peekBody(16_384L).string())
                400, 401, 403, 404, 410 -> false
                else -> throw IOException("Couldn’t check music video availability.")
            }
        }
    }
}
