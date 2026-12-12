package dev.aura.music.provider

import dev.aura.music.data.Track
import dev.aura.music.playback.ResolvedPlaybackSource
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import moe.rukamori.archivetune.innertube.YouTube
import moe.rukamori.archivetune.innertube.YouTube.SearchFilter
import moe.rukamori.archivetune.innertube.models.*
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiAudioQuality

data class CatalogueItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val kind: String,
    val track: Track? = null,
    val releaseYear: Int? = null,
    val releaseKind: String? = null,
    val songMetadata: CatalogueSongMetadata? = null,
)

data class CatalogueSongMetadata(
    val artists: List<ArtistCredit>,
    val albumId: String?,
    val watchId: String?,
    val videoType: String?,
    val explicit: Boolean,
)

internal fun SongItem.catalogueSongMetadata() = CatalogueSongMetadata(
    artists = artists.map { ArtistCredit(it.id, it.name) },
    albumId = album?.id?.takeIf(String::isNotBlank),
    watchId = endpoint?.videoId?.takeIf(::isYoutubeVideoId),
    videoType = endpoint?.watchEndpointMusicSupportedConfigs?.watchEndpointMusicConfig?.musicVideoType,
    explicit = explicit,
)

data class Shelf(val title: String, val items: List<CatalogueItem>)

interface MusicProvider {
    suspend fun related(track:Track):List<Track> = emptyList()

    suspend fun home(): List<Shelf>

    suspend fun search(query: String, kind: String = "Songs"): List<CatalogueItem>

    suspend fun searchProgressively(
        query: String, kind: String,
        onDirect: suspend (List<CatalogueItem>) -> Unit,
        onSuggestions: (suspend (List<String>) -> Unit)?,
        expandQuery: Boolean = true,
    ): List<CatalogueItem> = search(query, kind)

    suspend fun suggestions(query:String):List<String> = emptyList()

    suspend fun collection(item: CatalogueItem): List<Shelf>

    suspend fun resolve(track: Track): ResolvedPlaybackSource

    suspend fun resolveForPlayback(track: Track, entryId: String): ResolvedPlaybackSource = resolve(track)

    suspend fun resolveForDownload(track: Track): ResolvedPlaybackSource = resolve(track)

    suspend fun refreshPlayback(
        track: Track,
        rejectedFormatId: Int?,
        excludeRejected: Boolean,
        failedReadOffset: Long? = null,
        forDownload: Boolean = false,
    ): Boolean = false

    suspend fun lyrics(track: Track): String?
    suspend fun albumReleaseYear(track: Track): Int? = null
    suspend fun recordingArtwork(id: String): String? = null

    suspend fun artistCredits(track: Track): List<ArtistCredit> = emptyList()
    suspend fun artistProfile(id: String): ArtistProfile = throw IOException("Artist profiles are unavailable from this source.")
    suspend fun artistSection(endpoint: BrowseEndpoint): Shelf = throw IOException("This artist section is unavailable.")
}

class ArchiveTuneProvider(
    private val session: dev.aura.music.auth.YouTubeSession? = null,
    private val playback: YouTubePlaybackResolver? = null,
    private val audioQuality: suspend (Boolean, String?) -> YoutubeiAudioQuality = { _, _ -> YoutubeiAudioQuality.HIGH },
) : MusicProvider {
    override suspend fun recordingArtwork(id: String): String? = withContext(Dispatchers.IO) {
        if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return@withContext null
        YouTube.queue(videoIds = listOf(id)).getOrThrow().firstOrNull { it.id == id }?.thumbnail
    }

    override suspend fun albumReleaseYear(track: Track): Int? = withContext(Dispatchers.IO) {
        if (track.source != null) return@withContext null
        val song = YouTube.queue(videoIds = listOf(track.id)).getOrThrow().firstOrNull { it.id == track.id }
        song?.album?.id?.let { YouTube.album(it, withSongs = false).getOrThrow().album.year }
    }
    override suspend fun related(track:Track):List<Track> = withContext(Dispatchers.IO) {
        if(track.source!=null) return@withContext emptyList()
        withTimeout(20000) {
            YouTube.next(WatchEndpoint(videoId=track.id,playlistId="RDAMVM${track.id}"))
                .getOrThrow().items.map{it.track()}.filter{it.id!=track.id}.distinctBy{it.id}
        }
    }

    override suspend fun artistCredits(track: Track): List<ArtistCredit> = withContext(Dispatchers.IO) {
        if (track.source != null) return@withContext emptyList()
        withTimeout(25000) {
            YouTube.queue(videoIds = listOf(track.id)).getOrThrow().firstOrNull { it.id == track.id }
                ?.artists.orEmpty().map { ArtistCredit(it.id,it.name) }.distinctBy { it.id ?: "name:${it.name}" }
        }
    }

    override suspend fun artistProfile(id: String): ArtistProfile = withContext(Dispatchers.IO) {
        withTimeout(30000) {
            val page=YouTube.artist(id).getOrThrow()
            ArtistProfile(page.artist.id,page.artist.title,page.artist.thumbnail,
                page.description?.takeIf { it.isNotBlank() },
                page.artist.monthlyListenerCountText?.takeIf { it.isNotBlank() },
                page.sections.map { section ->
                    val releaseKind = when (section.title.trim().lowercase(java.util.Locale.ROOT)) {
                        "singles" -> "Single"
                        "eps" -> "EP"
                        "singles & eps", "singles and eps" -> "Single / EP"
                        else -> null
                    }
                    ArtistShelf(section.title, section.items.map { source ->
                        val item = source.item()
                        if (releaseKind != null && source is AlbumItem && source.releaseType == AlbumReleaseType.ALBUM)
                            item.copy(releaseKind = releaseKind) else item
                    }, section.moreEndpoint)
                })
        }
    }

    override suspend fun artistSection(endpoint: BrowseEndpoint): Shelf = withContext(Dispatchers.IO) {
        withTimeout(120000) {
            val first=YouTube.artistItems(endpoint).getOrThrow()
            val all=collectCataloguePages(first.items,first.continuation) { token ->
                val page=withTimeout(20000) { YouTube.artistItemsContinuation(token).getOrThrow() }
                page.items to page.continuation
            }
            Shelf(first.title,all.map { it.item() })
        }
    }
    init {
        // The standalone Core library starts with networking disabled. Explicitly
        // enable its public network switch for this independently built client.
        moe.rukamori.archivetune.innertube.NetworkGatekeeperControl.allowConnections()
    }

    private fun SongItem.track() =
        Track(
            id,
            title,
            artists.joinToString(", ") { it.name },
            album?.name.orEmpty(),
            (duration ?: 0) * 1000L,
            thumbnail,
        )

    private fun YTItem.item(includeSongMetadata: Boolean = false): CatalogueItem =
        when (this) {
            is SongItem ->
                CatalogueItem(
                    id,
                    title,
                    artists.joinToString(", ") { it.name },
                    thumbnail,
                    "Songs",
                    track(),
                    songMetadata = if (includeSongMetadata && !isPodcast) catalogueSongMetadata() else null,
                )
            is AlbumItem ->
                CatalogueItem(
                    id,
                    title,
                    artists?.joinToString(", ") { it.name }.orEmpty(),
                    thumbnail,
                    "Albums",
                    releaseYear = year,
                    releaseKind = when (releaseType) {
                        AlbumReleaseType.ALBUM -> "Album"
                        AlbumReleaseType.SINGLE -> "Single"
                        AlbumReleaseType.EP -> "EP"
                    },
                )
            is ArtistItem -> CatalogueItem(id, title, "Artist", thumbnail, "Artists")
            is PlaylistItem ->
                CatalogueItem(id, title, author?.name ?: "Playlist", thumbnail, "Playlists")
            else -> CatalogueItem(id, title, "", thumbnail, "Other")
        }

    override suspend fun home() =
        withContext(Dispatchers.IO) {
            withTimeout(45000) {
                val shelves = YouTube.home().getOrThrow().sections.map {
                    Shelf(it.title, it.items.map { i -> i.item() })
                }
                val releases = try { withTimeout(8000) { YouTube.newReleaseAlbums().getOrThrow() } }
                    catch (cancel: kotlinx.coroutines.CancellationException) {
                        if (cancel !is kotlinx.coroutines.TimeoutCancellationException) throw cancel
                        emptyList()
                    } catch (_: Exception) { emptyList() }
                val all = shelves.flatMap { it.items }
                val recommended = listOf("Playlists" to "Recommended playlists", "Albums" to "Recommended albums").mapNotNull { (kind, title) ->
                    all.filter { it.kind == kind }.distinctBy { it.id }.takeIf { it.isNotEmpty() }?.let { Shelf(title, it) }
                }
                recommended + shelves + if (releases.isNotEmpty()) listOf(Shelf("New releases", releases.map { it.item() })) else emptyList()
            }
        }

    private val searchHints=object:LinkedHashMap<String,Pair<Long,List<String>>>(32,.75f,true) {
        override fun removeEldestEntry(entry:MutableMap.MutableEntry<String,Pair<Long,List<String>>>?)=size>32
    }
    override suspend fun suggestions(query:String):List<String> = withContext(Dispatchers.IO) {
        val cached=synchronized(searchHints){searchHints[query]}
        if(cached!=null && System.currentTimeMillis()-cached.first<60000)return@withContext cached.second
        val result=withTimeout(5000){YouTube.searchSuggestions(query).getOrThrow().queries.distinct().take(6)}
        synchronized(searchHints){searchHints[query]=System.currentTimeMillis() to result}
        result
    }
    override suspend fun search(query: String, kind: String): List<CatalogueItem> =
        searchProgressively(query, kind, {}, null)

    override suspend fun searchProgressively(
        query: String, kind: String,
        onDirect: suspend (List<CatalogueItem>) -> Unit,
        onSuggestions: (suspend (List<String>) -> Unit)?,
        expandQuery: Boolean,
    ): List<CatalogueItem> = withContext(Dispatchers.IO) {
        if (dev.aura.music.search.searchWords(query).sumOf { it.length } < 2) return@withContext emptyList()
        withTimeout(25000) {
            dev.aura.music.search.partialCatalogueSearch(
                query, kind, ::exactSearch, ::suggestions, onDirect, onSuggestions, expandQuery,
            )
        }
    }
    private suspend fun exactSearch(query:String,kind:String):List<CatalogueItem> {
        if(kind=="Blend")return YouTube.searchSummary(query).getOrThrow().summaries
            .flatMap{it.items}.map{it.item(includeSongMetadata = true)}.filter{it.kind in setOf("Songs","Albums","Artists","Playlists")}
        val filter=when(kind) {
            "Albums"->SearchFilter.FILTER_ALBUM
            "Artists"->SearchFilter.FILTER_ARTIST
            "Playlists"->SearchFilter.FILTER_COMMUNITY_PLAYLIST
            else->SearchFilter.FILTER_SONG
        }
        return YouTube.search(query,filter,session?.account?.value?.connected==true).getOrThrow().items.map{it.item(includeSongMetadata = true)}
    }

    override suspend fun collection(item: CatalogueItem) =
        withContext(Dispatchers.IO) {
            withTimeout(120000) {
                when (item.kind) {
                    "Albums" ->
                        listOf(
                            Shelf(
                                "Tracks",
                                YouTube.album(item.id, withSongs = false).getOrThrow().let { album ->
                                    YouTube.albumSongs(album.album.playlistId, album.album).getOrThrow().map { it.item() }
                                },
                            )
                        )
                    "Artists" ->
                        YouTube.artist(item.id).getOrThrow().sections.map {
                            Shelf(it.title, it.items.map { i -> i.item() })
                        }
                    "Playlists" -> {
                        val page = YouTube.playlist(item.id).getOrThrow()
                        val songs = collectCataloguePages(page.songs, page.songsContinuation ?: page.continuation) { token ->
                            val p = withTimeout(20000) { YouTube.playlistContinuation(token).getOrThrow() }
                            p.songs to p.continuation
                        }
                        listOf(Shelf("Tracks", songs.map { it.item() }))
                    }
                    else -> emptyList()
                }
            }
        }

    override suspend fun resolve(track: Track): ResolvedPlaybackSource = resolve(track, download = false)

    override suspend fun resolveForPlayback(track: Track, entryId: String): ResolvedPlaybackSource =
        resolve(track, download = false, entryId = entryId)

    override suspend fun resolveForDownload(track: Track): ResolvedPlaybackSource = resolve(track, download = true)

    private suspend fun resolve(track: Track, download: Boolean, entryId: String? = null): ResolvedPlaybackSource =
        withContext(Dispatchers.IO) {
            withTimeout(90000) {
                track.source?.let {
                    return@withTimeout ResolvedPlaybackSource(it)
                }
                val engine = playback ?: throw IOException("Playback engine is not initialized.")
                engine.resolve(track.id, audioQuality(download, entryId), forDownload = download, entryId = entryId)
            }
        }

    override suspend fun refreshPlayback(
        track: Track,
        rejectedFormatId: Int?,
        excludeRejected: Boolean,
        failedReadOffset: Long?,
        forDownload: Boolean,
    ): Boolean {
        if (track.source != null || playback == null) return false
        playback.invalidateTrack(track.id, rejectedFormatId, excludeRejected, failedReadOffset, forDownload)
        return true
    }

    override suspend fun lyrics(track: Track): String? =
        withContext(Dispatchers.IO) {
            withTimeout(20000) {
                if (track.source != null) return@withTimeout null
                val endpoint =
                    YouTube.next(WatchEndpoint(videoId = track.id)).getOrThrow().lyricsEndpoint
                        ?: return@withTimeout null
                YouTube.lyrics(endpoint).getOrThrow()
            }
        }
}
