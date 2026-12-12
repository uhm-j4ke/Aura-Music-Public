package dev.aura.music.home

import dev.aura.music.data.Preferences
import dev.aura.music.data.Track
import dev.aura.music.provider.ArtistProfile
import dev.aura.music.provider.CatalogueItem
import dev.aura.music.provider.MusicProvider
import java.time.Year
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val FOLLOWED_ARTISTS = "followedArtists"
internal const val MIX_FOLLOWED_RELEASES = "mixFollowedReleases"

@Serializable
internal data class FollowedArtist(val id: String, val name: String, val photo: String?)

internal fun followedArtists(value: String?): List<FollowedArtist> =
    value?.let { runCatching { Json.decodeFromString<List<FollowedArtist>>(it) }.getOrNull() }.orEmpty()

internal suspend fun Preferences.setArtistFollowed(artist: FollowedArtist, following: Boolean) {
    update(FOLLOWED_ARTISTS) {
        val updated = followedArtists(it).filterNot { row -> row.id == artist.id }
        Json.encodeToString(if (following) listOf(artist) + updated else updated)
    }
}

internal fun recentArtistReleases(profile: ArtistProfile, year: Int): List<CatalogueItem> =
    profile.shelves.asSequence().filterNot { it.title.contains("Appears on", ignoreCase = true) }
        .flatMap { it.items.asSequence() }
        .filter { it.kind == "Albums" && (it.releaseYear == null || it.releaseYear in (year - 1)..year) }
        .distinctBy { it.id }
        .sortedWith(compareByDescending<CatalogueItem> { it.releaseYear ?: 0 })
        .take(4).toList()

internal data class FollowedReleaseGroup(val artist: FollowedArtist, val releases: List<CatalogueItem>?)

internal class FollowedReleaseCatalogue(
    private val provider: MusicProvider,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val slots = Semaphore(3)
    private val cacheLock = Mutex()
    private val releases = linkedMapOf<String, Pair<Long, List<CatalogueItem>>>()
    private val albumTracks = linkedMapOf<String, Pair<Long, List<Track>>>()

    suspend fun feed(artists: List<FollowedArtist>, force: Boolean = false): List<FollowedReleaseGroup> = coroutineScope {
        artists.map { artist ->
            async {
                FollowedReleaseGroup(artist, cached(releases, artist.id, force) {
                    recentArtistReleases(provider.artistProfile(artist.id), Year.now().value)
                })
            }
        }.awaitAll()
    }

    suspend fun mixTracks(artists: List<FollowedArtist>): List<Track> {
        val albums = feed(artists.take(3)).mapNotNull { it.releases?.firstOrNull { item -> item.releaseYear != null } }
            .distinctBy { it.id }
        return coroutineScope {
            albums.map { album ->
                async {
                    cached(albumTracks, album.id, force = false) {
                        provider.collection(album).flatMap { shelf -> shelf.items.mapNotNull { it.track } }.take(3)
                    }.orEmpty()
                }
            }.awaitAll().flatten().distinctBy { it.id }
        }
    }

    private suspend fun <T> cached(
        cache: MutableMap<String, Pair<Long, List<T>>>, id: String, force: Boolean, load: suspend () -> List<T>,
    ): List<T>? = slots.withPermit {
        val now = clock()
        val previous = cacheLock.withLock { cache[id] }
        if (!force && previous != null && now - previous.first < 30 * 60_000) return@withPermit previous.second
        val result = try {
            withTimeoutOrNull(9_000) { load() }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        }
        if (result != null) cacheLock.withLock {
            if (cache.size >= 48 && id !in cache) cache.remove(cache.keys.first())
            cache[id] = clock() to result
        }
        result ?: previous?.second
    }
}
