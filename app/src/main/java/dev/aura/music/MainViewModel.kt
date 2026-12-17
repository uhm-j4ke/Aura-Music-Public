@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.session.*
import dev.aura.music.data.*
import androidx.room.withTransaction
import dev.aura.music.importing.*
import kotlinx.serialization.json.Json
import dev.aura.music.offline.completedDownloadTrackIds
import dev.aura.music.playback.QueueCommands
import dev.aura.music.playback.MusicVideoSession
import dev.aura.music.playback.mediaItem
import dev.aura.music.provider.*
import dev.aura.music.search.ON_DEVICE_SEARCH
import dev.aura.music.search.RECENT_SEARCHES
import dev.aura.music.search.addRecentSearch
import dev.aura.music.search.onlineCatalogueResults
import dev.aura.music.search.prefixMatch
import dev.aura.music.search.rankSearch
import dev.aura.music.search.removeRecentSearch
import dev.aura.music.search.searchOnDevice
import dev.aura.music.search.searchWords
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class Notice(val text: String, val undo: (() -> Unit)? = null)

data class QueueEntry(val id: String, val track: Track)

private data class PlaybackProgressVisibility(
    val dock: Boolean,
    val player: Boolean,
    val ultraPlayer: Boolean,
)

internal fun playbackProgressIntervalMillis(
    ultraPower: Boolean?,
    dockVisible: Boolean,
    playerVisible: Boolean,
    ultraPlayerVisible: Boolean,
    dialBackDock: Boolean,
): Long? = when {
    ultraPower == null -> null
    ultraPower -> if (ultraPlayerVisible) 1_000L else null
    playerVisible -> 200L
    dockVisible -> if (dialBackDock) 1_000L else 500L
    else -> null
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    internal var musicVideoSession by mutableStateOf<MusicVideoSession?>(null)
        private set
    val graph = (app as AuraApp).graph
    val dao = graph.dao
    val tracks = dao.tracks().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val saved = dao.saved().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val playlists = dao.playlists().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val entries = dao.entries().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings =
        graph.loadedPreferences.filterNotNull().stateIn(viewModelScope, SharingStarted.Eagerly, graph.loadedPreferences.value.orEmpty())
    val downloads = graph.offline.states
    val notices = MutableSharedFlow<Notice>(extraBufferCapacity = 20)
    internal val followedReleases = dev.aura.music.home.FollowedReleaseCatalogue(graph.provider)
    internal val personalMix=dev.aura.music.home.PersonalMixController(viewModelScope,
        {tracks.value},{saved.value},{settings.value},graph.provider::related,{dao.putTracks(it)},
        playlistEntries = { entries.value }, followedReleases = followedReleases::mixTracks)
    var home by mutableStateOf<List<Shelf>>(emptyList())
        private set

    var homeLoading by mutableStateOf(false)
        private set

    var homeError by mutableStateOf<String?>(null)
        private set

    internal var homeDiscoveryLimited by mutableStateOf<Boolean?>(null)
        private set

    var query by mutableStateOf("")
        private set

    var filter by mutableStateOf("Blend")
        private set

    var results by mutableStateOf<List<CatalogueItem>>(emptyList())
        private set

    var searchHints by mutableStateOf<List<String>>(emptyList())
        private set

    var searchLoading by mutableStateOf(false)
        private set

    var searchError by mutableStateOf<String?>(null)
        private set

    private val browsingPages = mutableMapOf<String, BrowsingPage>()
    private val artistProfiles = mutableMapOf<String, ArtistProfile>()

    internal fun browsingPage(route: String?): BrowsingPage? = browsingPages[route]

    internal fun openCataloguePage(route: String, item: CatalogueItem) {
        val page = if (item.kind == "Artists") BrowsingPage.Artist(item = item) else BrowsingPage.Collection(item)
        browsingPages[route] = page
        loadBrowsingPage(page)
    }

    internal fun openTrackArtistPage(route: String, track: Track) {
        val page = BrowsingPage.Artist(track = track)
        browsingPages[route] = page
        loadBrowsingPage(page)
    }

    internal fun closeBrowsingPage(route: String?) {
        browsingPages.remove(route)?.job?.cancel()
    }

    internal fun loadBrowsingPage(page: BrowsingPage) {
        if (graph.ultraLowPower.value == true) return
        page.job?.cancel()
        page.loading = true
        page.error = null
        page.job = task {
            try {
                when (page) {
                    is BrowsingPage.Collection -> {
                        val shelves = graph.provider.collection(page.item)
                        dao.putTracks(shelves.flatMap { shelf -> shelf.items.mapNotNull { it.track } })
                        page.shelves = shelves
                    }
                    is BrowsingPage.Artist -> loadBrowsingArtist(page)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                page.error = when (page) {
                    is BrowsingPage.Artist -> "Artist information could not be loaded. Check your connection and retry."
                    is BrowsingPage.Collection -> e.message ?: "Collection unavailable. Try again."
                }
            } finally {
                if (currentCoroutineContext().isActive) page.loading = false
            }
        }
    }

    private suspend fun loadBrowsingArtist(page: BrowsingPage.Artist) {
        val track = page.track
        val item = page.item
        val id = when {
            track != null -> {
                val credits = graph.provider.artistCredits(track)
                if (credits.size == 1 && credits[0].id != null) credits[0].id
                else {
                    page.choices = if (credits.isNotEmpty()) credits.map { credit ->
                        CatalogueItem(credit.id ?: "artist-search:${credit.name}", credit.name,
                            if (credit.id == null) "Search for this artist" else "Credited artist", null, "Artists")
                    } else graph.provider.search(track.artist, "Artists")
                    null
                }
            }
            item != null && item.id.startsWith("artist-search:") -> {
                page.choices = graph.provider.search(item.title, "Artists")
                null
            }
            else -> item?.id
        }
        if (id != null) {
            page.profile = artistProfiles[id] ?: graph.provider.artistProfile(id).also {
                if (artistProfiles.size >= 12) artistProfiles.remove(artistProfiles.keys.first())
                artistProfiles[id] = it
            }
        } else if (page.choices.isEmpty()) {
            page.error = "No matching artist profile was supplied. Try Search."
        }
    }

    internal fun expandArtist(page: BrowsingPage.Artist, shelf: ArtistShelf) {
        val endpoint = shelf.more ?: return
        page.job?.cancel()
        page.sectionLoading = true
        page.sectionError = null
        page.job = task {
            try {
                val expanded = graph.provider.artistSection(endpoint)
                dao.putTracks(expanded.items.mapNotNull { it.track })
                page.expanded = expanded
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                page.sectionError = "The complete section could not be loaded. Retry this section."
            } finally {
                if (currentCoroutineContext().isActive) page.sectionLoading = false
            }
        }
    }

    var controller by mutableStateOf<MediaController?>(null)
        private set

    var queue by mutableStateOf<List<QueueEntry>>(emptyList())
        private set

    var upcomingQueue by mutableStateOf<List<QueueEntry>>(emptyList())
        private set

    internal val upcomingTrackIds by derivedStateOf(structuralEqualityPolicy()) {
        upcomingQueue.mapTo(hashSetOf()) { it.track.id }
    }

    internal var priorityQueueIds by mutableStateOf<Set<String>>(emptySet())
        private set

    internal val priorityTrackIds by derivedStateOf(structuralEqualityPolicy()) {
        if (priorityQueueIds.isEmpty()) emptySet()
        else queue.filter { it.id in priorityQueueIds }.mapTo(hashSetOf()) { it.track.id }
    }

    var queueError by mutableStateOf<String?>(null)
        private set

    var playbackRequested by mutableStateOf(false)
        private set

    var current by mutableStateOf<Track?>(null)
        private set

    var playing by mutableStateOf(false)
        private set

    var playbackError by mutableStateOf<String?>(null)
        private set

    var buffering by mutableStateOf(false)
        private set

    var position by mutableLongStateOf(0)
        private set

    var duration by mutableLongStateOf(0)
        private set

    var shuffle by mutableStateOf(false)
        private set

    var repeat by mutableIntStateOf(0)
        private set

    var lyricLines by mutableStateOf<List<LyricLine>>(emptyList())
        private set

    var lyricSource by mutableStateOf("")
        private set

    var lyricInstrumental by mutableStateOf(false)
        private set

    private var lyricGeneration = 0L

    var lyricLoading by mutableStateOf(false)
        private set

    var lyricError by mutableStateOf<String?>(null)
        private set

    internal var importDraft by mutableStateOf<String?>(null)
    private var incomingImportText by mutableStateOf<String?>(null)
    var sharedImportText: String?
        get() = incomingImportText
        set(value) {
            incomingImportText = value
            importDraft = null
        }

    internal var importPreviews by mutableStateOf<List<PlaylistImportPreview>>(emptyList())
        private set

    var importProgress by mutableStateOf<String?>(null)
        private set

    var importError by mutableStateOf<String?>(null)
        private set

    var importBusy by mutableStateOf(false)
        private set

    var importedId by mutableStateOf<String?>(null)
        private set

    var matchingPlaylistId by mutableStateOf<String?>(null)
        private set

    var sleepUntil by mutableLongStateOf(0)
        private set

    private var homeJob: Job? = null
    private var automaticHomeRequest = false
    private var homeRequestId = 0L
    private var searchJob: Job? = null
    private var lyricJob: Job? = null
    private var lyricRequestKey: String? = null
    private var importedLyricsFor: String? = null
    private var importJob: Job? = null
    private var importFromSheet = false
    private val controllerFuture =
        MediaController.Builder(
                app,
                SessionToken(
                    app,
                    ComponentName(app, dev.aura.music.playback.PlaybackService::class.java),
                ),
            )
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: android.os.Bundle) {
                    updatePriorityQueue(extras)
                }
            })
            .buildAsync()

    private var browsingVisible by mutableStateOf(false)
    private var nowPlayingVisible by mutableStateOf(false)
    private var dockProgressVisible by mutableStateOf(false)
    private var nowPlayingProgressVisible by mutableStateOf(false)
    private var homeVisible = false
    private var knownTracks = emptyMap<String, Track>()

    fun setUiActive(active: Boolean) {
        if (browsingVisible == active) return
        browsingVisible = active
        if (active) controller?.let(::syncPlaybackPosition)
        updateHomeDemand()
        updateLyricDemand()
    }

    internal fun setNowPlayingVisible(visible: Boolean) {
        if (nowPlayingVisible == visible) return
        nowPlayingVisible = visible
        updateLyricDemand()
    }

    internal fun setDockProgressVisible(visible: Boolean) {
        if (dockProgressVisible == visible) return
        dockProgressVisible = visible
        if (visible && browsingVisible) controller?.let(::syncPlaybackPosition)
    }

    internal fun setNowPlayingProgressVisible(visible: Boolean) {
        if (nowPlayingProgressVisible == visible) return
        nowPlayingProgressVisible = visible
        if (visible && browsingVisible) controller?.let(::syncPlaybackPosition)
    }

    internal fun setHomeVisible(visible: Boolean) {
        homeVisible = visible
        updateHomeDemand()
    }

    private fun updateHomeDemand() {
        if (!browsingVisible || !homeVisible || graph.ultraLowPower.value != false) {
            homeJob?.cancel()
            personalMix.cancelPreparation()
        } else if (homeDiscoveryLimited != false) {
            if (automaticHomeRequest) homeJob?.cancel()
        } else if (home.isEmpty() && homeError == null) {
            requestHome(automatic = true)
        }
    }

    private fun syncPlaybackPosition(player: Player) {
        position = player.currentPosition.coerceAtLeast(0)
        duration = dev.aura.music.playback.displayedPlaybackDuration(
            player.duration, player.currentMediaItem?.mediaMetadata?.durationMs,
        )
    }

    private fun updatePriorityQueue(extras: android.os.Bundle) {
        priorityQueueIds = extras.getStringArrayList(QueueCommands.PRIORITY_ENTRIES).orEmpty().toSet()
    }

    init {
        controllerFuture.addListener(
            {
                runCatching {
                    controller = controllerFuture.get()
                    updatePriorityQueue(controller!!.sessionExtras)
                    controller!!.addListener(
                        object : Player.Listener {
                            override fun onEvents(player: Player, events: Player.Events) {
                                val rebuildQueue = events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED)
                                val refreshOrder = rebuildQueue || events.containsAny(
                                    Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY,
                                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                                )
                                updatePlayer(rebuildQueue, refreshOrder)
                            }
                        }
                    )
                    updatePlayer()
                }
                    .onFailure { notify("Playback service failed: ${it.message}") }
            },
            androidx.core.content.ContextCompat.getMainExecutor(app),
        )
        viewModelScope.launch { graph.messages.collect { notify(it) } }
        viewModelScope.launch {
            tracks.collectLatest { rows ->
                val index = withContext(Dispatchers.Default) { rows.associateBy { it.id } }
                val changed = queue.any { index[it.track.id] != knownTracks[it.track.id] }
                knownTracks = index
                if (changed) updatePlayer()
            }
        }
        viewModelScope.launch {
            graph.preferences.values.collect { prefs ->
                sleepUntil = prefs["sleepUntil"]?.toLongOrNull() ?: 0
                val limited = lowEnergyOptionEnabled(prefs, LOW_ENERGY_DISCOVERY)
                if (homeDiscoveryLimited != limited) {
                    homeDiscoveryLimited = limited
                    if (limited) personalMix.cancelPreparation()
                    updateHomeDemand()
                }
            }
        }
        viewModelScope.launch {
            graph.ultraLowPower.filterNotNull().collect { restricted ->
                updateHomeDemand()
                if (restricted) {
                    searchRevision++
                    searchJob?.cancel()
                    searchLoading = false
                    browsingPages.values.forEach { page ->
                        page.job?.cancel()
                        page.loading = false
                        if (page is BrowsingPage.Artist) page.sectionLoading = false
                    }
                    cancelLyrics()
                    lyricRequestKey = null
                    cancelImport()
                    sharedImportText = null
                    cancelFolderScan()
                } else updateLyricDemand()
            }
        }
        viewModelScope.launch {
            combine(
                snapshotFlow {
                    controller.takeIf { browsingVisible && playing }?.let {
                        it to PlaybackProgressVisibility(dockProgressVisible, nowPlayingProgressVisible, nowPlayingVisible)
                    }
                },
                graph.ultraLowPower,
                settings.map { lowEnergyOptionEnabled(it, LOW_ENERGY_PROGRESS) }.distinctUntilChanged(),
            ) { visible, ultra, dialBackDock ->
                visible?.let { (player, demand) ->
                    playbackProgressIntervalMillis(ultra, demand.dock, demand.player, demand.ultraPlayer, dialBackDock)
                        ?.let { player to it }
                }
            }.distinctUntilChanged().collectLatest { progress ->
                val (player, interval) = progress ?: return@collectLatest
                while (isActive) {
                    syncPlaybackPosition(player)
                    delay(interval)
                }
            }
        }
        task { dao.ensureLikedPlaylist() }
    }

    fun notify(message: String, undo: (() -> Unit)? = null) {
        notices.tryEmit(Notice(message, undo))
    }

    fun task(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            notify(e.message ?: "Something went wrong. Please retry.")
        }
    }

    private fun updatePlayer(rebuildQueue: Boolean = true, refreshOrder: Boolean = rebuildQueue) {
        val p = controller ?: return
        musicVideoSession?.let { video ->
            if (p.currentMediaItem?.mediaId != video.entryId || (video.audioQuiescent && p.playWhenReady)) {
                musicVideoSession = null
            } else if (!p.playWhenReady && !p.isPlaying) video.audioQuiescent = true
        }
        syncPlaybackPosition(p)
        playbackError =
            p.playerError?.let { it.cause?.message ?: it.message ?: "Audio source unavailable." }
        if (rebuildQueue) queue =
            (0 until p.mediaItemCount).map { i ->
                val m = p.getMediaItemAt(i)
                val id = m.mediaMetadata.extras?.getString("trackId") ?: m.mediaId
                val metadata = m.mediaMetadata
                QueueEntry(
                    m.mediaId,
                    knownTracks[id]
                        ?: Track(
                            id,
                            metadata.title?.toString() ?: "Unknown track",
                            metadata.artist?.toString().orEmpty(),
                            metadata.albumTitle?.toString().orEmpty(),
                            duration = metadata.durationMs ?: 0,
                            artwork = metadata.artworkUri?.toString(),
                        ),
                )
            }
        val track = queue.find { it.id == p.currentMediaItem?.mediaId }?.track
        val changedTrack = current?.id != track?.id
        current = track
        if (changedTrack) {
            cancelLyrics()
            importedLyricsFor = null
            lyricRequestKey = null
            lyricLines = emptyList()
            lyricSource = ""
            lyricInstrumental = false
            lyricError = null
        }
        updateLyricDemand()
        if (refreshOrder) {
            val ordered = dev.aura.music.playback.playbackOrderIndices(p).mapNotNull { queue.getOrNull(it) }
            upcomingQueue = dev.aura.music.playback.upcomingInOrder(
                ordered, p.currentMediaItem?.mediaId, p.repeatMode == Player.REPEAT_MODE_ALL,
            )
        }
        playbackRequested =
            p.playWhenReady &&
                p.playbackState != Player.STATE_IDLE &&
                p.playbackState != Player.STATE_ENDED
        playing = p.isPlaying
        buffering = p.playbackState == Player.STATE_BUFFERING
        shuffle = p.shuffleModeEnabled
        repeat = p.repeatMode
    }

    fun refreshHome() = requestHome(automatic = false)

    private fun requestHome(automatic: Boolean) {
        if (graph.ultraLowPower.value != false) return
        if (homeJob?.isActive == true) {
            // An explicit request keeps the already running fetch useful when the power setting changes.
            if (!automatic) automaticHomeRequest = false
            return
        }
        automaticHomeRequest = automatic
        val request = ++homeRequestId
        homeJob = task {
            homeLoading = true
            homeError = null
            try {
                val shelves = graph.provider.home()
                currentCoroutineContext().ensureActive()
                if (request != homeRequestId) return@task
                home = shelves
                dao.putTracks(home.flatMap { it.items }.mapNotNull { it.track })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (request == homeRequestId) homeError = e.message ?: "Couldn't load music."
            } finally {
                if (request == homeRequestId) {
                    homeLoading = false
                    automaticHomeRequest = false
                }
            }
        }
    }

    private var searchRevision = 0L

    fun search(text: String = query, kind: String = filter) {
        if (graph.ultraLowPower.value == true) return
        val revision = ++searchRevision
        val criteriaChanged = query != text || filter != kind
        val typing = query != text && filter == kind
        val started = SystemClock.elapsedRealtime()
        searchJob?.cancel()
        query = text
        filter = kind
        if (criteriaChanged) results = emptyList()
        searchHints = emptyList()
        searchError = null
        val words = searchWords(text)
        searchLoading = words.isNotEmpty()
        if (words.isEmpty()) return

        searchJob = viewModelScope.launch {
            if (kind == ON_DEVICE_SEARCH) {
                combine(tracks, playlists, downloads.map(::completedDownloadTrackIds).distinctUntilChanged()) {
                    knownTracks, savedPlaylists, downloadedIds ->
                    withContext(Dispatchers.Default) {
                        searchOnDevice(text, knownTracks, savedPlaylists, downloadedIds)
                    }
                }.collect {
                    results = it
                    searchLoading = false
                }
                return@launch
            }

            try {
                val snapshot = tracks.value
                val local = withContext(Dispatchers.Default) {
                    if (kind != "Songs" && kind != "Blend") emptyList()
                    else snapshot.asSequence()
                        .filter { prefixMatch(words, "${it.title} ${it.artist} ${it.album}") }
                        .take(200)
                        .map { CatalogueItem(it.id, it.title, it.artist, it.artwork, "Songs", it) }
                        .toList()
                        .let { rankSearch(text, it) }
                }
                if (criteriaChanged || results.isEmpty()) results = local
                if (words.sumOf { it.length } < 2) return@launch
                val lowEnergySearch = lowEnergyOptionEnabled(settings.value, LOW_ENERGY_SEARCH)
                val debounceMs = if (lowEnergySearch) 350L else 160L
                if (typing) delay((debounceMs - (SystemClock.elapsedRealtime() - started)).coerceAtLeast(0L))
                val remote = graph.provider.searchProgressively(
                    text, kind,
                    onDirect = { direct ->
                        val presentation = onlineCatalogueResults(rankSearch(text, local + direct), direct)
                        withContext(Dispatchers.Main.immediate) {
                            if (revision == searchRevision) {
                                graph.musicVideos.rememberCatalogueGroups(presentation.recordingGroups)
                                results = presentation.items
                            }
                        }
                    },
                    onSuggestions = { hints ->
                        withContext(Dispatchers.Main.immediate) { searchHints = hints }
                    },
                    expandQuery = !lowEnergySearch,
                )
                val (ranked, presentation) = withContext(Dispatchers.Default) {
                    val ranked = rankSearch(text, local + remote)
                    ranked to onlineCatalogueResults(ranked, remote)
                }
                if (revision != searchRevision) return@launch
                graph.musicVideos.rememberCatalogueGroups(presentation.recordingGroups)
                results = presentation.items
                dao.putTracks(ranked.mapNotNull { it.track })
                graph.preferences.update(RECENT_SEARCHES) { addRecentSearch(it, text) }
            } catch (e: TimeoutCancellationException) {
                searchError = "Catalogue search timed out. Retry when connected; saved matches remain available."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                searchError = e.message ?: "Search failed."
            } finally {
                if (revision == searchRevision) searchLoading = false
            }
        }
    }

    internal fun forgetRecentSearch(query: String) {
        task { graph.preferences.update(RECENT_SEARCHES) { removeRecentSearch(it, query) } }
    }

    internal fun clearRecentSearches() = set(RECENT_SEARCHES, "")

    internal fun saveCollection(page: BrowsingPage.Collection) {
        val item = page.item
        if (item.kind != "Playlists" || page.loading || page.error != null) return
        val songs = page.shelves.flatMap { it.items }.mapNotNull { it.track }
        task {
            val p = Playlist(id = cataloguePlaylistId(item.id), title = item.title,
                artwork = item.artwork, sourceLink = "https://music.youtube.com/playlist?list=${android.net.Uri.encode(item.id.removePrefix("VL"))}",
                attribution = item.subtitle.ifBlank { "YouTube Music" })
            val added = dao.savePlaylistWithTracks(p, songs)
            notify(if (added) "Saved to Library" else "Already in Library")
        }
    }

    private var queueRevision = 0L
    private var selectionRevision = 0L

    fun play(track: Track, list: List<Track> = listOf(track)) {
        playQueue(list, list.indexOfFirst { it.id == track.id }.coerceAtLeast(0))
    }

    internal fun playPlaylist(playlistId: String, rows: List<Pair<String, Track>>, index: Int, positionMs: Long = 0L) {
        playQueue(rows.map { it.second }, index, alreadySaved = true,
            playlistId = playlistId, playlistEntries = rows.map { it.first }, positionMs = positionMs)
    }

    internal fun playFlow(plan: dev.aura.music.playback.FlowPlan) {
        playQueue(plan.rows.map { it.track }, 0, alreadySaved = true,
            playlistId = "flow:${UUID.randomUUID()}", playlistEntries = plan.rows.map { it.entry },
            flow = plan.rows.map { it.link?.encode() })
    }

    internal fun playQueue(
        list: List<Track>, startIndex: Int, alreadySaved: Boolean = false,
        playlistId: String? = null, playlistEntries: List<String>? = null, positionMs: Long = 0L,
        flow: List<String?>? = null,
    ) {
        if (startIndex !in list.indices) return
        val selection = ++selectionRevision
        task {
            if (!alreadySaved) dao.putTracks(list)
            if (selection != selectionRevision) return@task
            val p = controller ?: error("Player is connecting. Please try again.")
            queueRevision++
            if (flow != null) {
                p.shuffleModeEnabled = false
                if (p.repeatMode == Player.REPEAT_MODE_ONE) p.repeatMode = Player.REPEAT_MODE_OFF
            }
            p.setMediaItems(
                list.mapIndexed { index, track ->
                    track.mediaItem(playlistId = playlistId, playlistEntry = playlistEntries?.get(index), flow = flow?.get(index))
                },
                startIndex,
                positionMs,
            )
            p.prepare()
            p.play()
        }
    }

    fun toggle() {
        controller?.let {
            if (
                it.playWhenReady &&
                    it.playbackState != Player.STATE_IDLE &&
                    it.playbackState != Player.STATE_ENDED
            )
                it.pause()
            else {
                if (it.playbackState == Player.STATE_IDLE) it.prepare()
                it.play()
            }
        }
    }

    internal fun showMusicVideo(track: Track, videoId: String, autoplay: Boolean = true) {
        val player = controller ?: return
        val entry = player.currentMediaItem ?: return
        if (entry.mediaMetadata.extras?.getString("trackId") != track.id || !isYoutubeVideoId(videoId)) return
        if (musicVideoSession?.entryId == entry.mediaId) return
        val video = MusicVideoSession(entry.mediaId, track.id, videoId, player.currentPosition, player.playWhenReady)
        video.playOnLoad = autoplay
        player.pause()
        video.audioQuiescent = !player.playWhenReady && !player.isPlaying
        musicVideoSession = video
    }

    internal fun failMusicVideo(video: MusicVideoSession) {
        if (musicVideoSession !== video) return
        if (video.audioQuiescent) graph.musicVideos.reportPlaybackFailure(video.trackId, video.videoId)
        leaveMusicVideo(returnToMusic = true, keepVideoPosition = false)
        notify("Couldn’t play the video. Switched back to Music.")
    }

    internal fun leaveMusicVideo(returnToMusic: Boolean, keepVideoPosition: Boolean = true) {
        val video = musicVideoSession ?: return
        if (returnToMusic && keepVideoPosition) video.captureVideoClock?.invoke()
        musicVideoSession = null
        if (returnToMusic) controller?.let { video.restoreAudio(it, keepVideoPosition) }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    fun seek(ms: Long) {
        controller?.seekTo(ms.coerceAtLeast(0))
    }

    fun toggleShuffle() {
        sendQueueCommand(dev.aura.music.playback.QueueCommands.SHUFFLE, android.os.Bundle.EMPTY)
    }

    fun toggleRepeat() {
        controller?.let { it.repeatMode = (it.repeatMode + 1) % 3 }
    }

    fun enqueue(track: Track, next: Boolean = false) {
        task {
            dao.putTracks(listOf(track))
            val p = controller ?: error("Player is connecting.")
            val m = track.mediaItem()
            queueRevision++
            sendQueueCommand(
                    if (next) dev.aura.music.playback.QueueCommands.NEXT else dev.aura.music.playback.QueueCommands.APPEND,
                    android.os.Bundle().apply {
                        putBundle("item", m.toBundleIncludeLocalConfiguration())
                    },
                )
            notify(if (next) "Playing next" else "Added to queue") { removeQueue(m.mediaId, false) }
        }
    }

    fun removeQueue(id: String, undo: Boolean = true) {
        val p = controller ?: return
        val index =
            (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == id } ?: return
        if (index == p.currentMediaItemIndex) return
        val item = p.getMediaItemAt(index)
        val priorityIndex = priorityQueueIds.indexOf(id)
        queueRevision++
        p.removeMediaItem(index)
        if (undo)
            notify("Removed from queue") {
                queueRevision++
                if (priorityIndex < 0) p.addMediaItem(index.coerceAtMost(p.mediaItemCount), item)
                else sendQueueCommand(QueueCommands.NEXT, android.os.Bundle().apply {
                    putBundle("item", item.toBundleIncludeLocalConfiguration())
                    putInt("priorityIndex", priorityIndex)
                })
            }
    }

    internal fun removeUpcomingTrack(trackId: String) {
        val matches = upcomingQueue.filter { it.track.id == trackId }
        val entry = matches.firstOrNull { it.id in priorityQueueIds } ?: matches.firstOrNull()
        entry?.let { removeQueue(it.id) }
    }

    private fun sendQueueCommand(action: String, args: android.os.Bundle) {
        val p = controller ?: return
        queueError = null
        val result =
            p.sendCustomCommand(dev.aura.music.playback.QueueCommands.command(action), args)
        result.addListener(
            {
                val ok = runCatching {
                    result.get().resultCode == SessionResult.RESULT_SUCCESS
                }
                    .getOrDefault(false)
                if (!ok) queueError = "The queue changed. Please try that move again."
                updatePlayer()
            },
            androidx.core.content.ContextCompat.getMainExecutor(getApplication()),
        )
    }

    fun moveQueue(id: String, delta: Int) {
        if (delta == 0) return
        queueRevision++
        sendQueueCommand(
            dev.aura.music.playback.QueueCommands.MOVE,
            android.os.Bundle().apply {
                putString("id", id)
                putInt("delta", delta)
            },
        )
    }

    fun placeQueue(id: String, target: String, after: Boolean) {
        sendQueueCommand(
            dev.aura.music.playback.QueueCommands.MOVE,
            android.os.Bundle().apply {
                putString("id", id)
                putString("target", target)
                putBoolean("after", after)
            },
        )
    }

    fun playQueue(id: String) {
        val p = controller ?: return
        val i =
            (0 until p.mediaItemCount).firstOrNull { p.getMediaItemAt(it).mediaId == id } ?: return
        p.seekToDefaultPosition(i)
        p.prepare()
        p.play()
    }

    fun clearQueue() {
        set("infinitePlayback","false")
        val p = controller ?: return
        queueRevision++
        val keep = p.currentMediaItemIndex
        val removed =
            (0 until p.mediaItemCount).filter { it != keep }.map { it to p.getMediaItemAt(it) }
        for (i in p.mediaItemCount - 1 downTo 0) if (i != keep) p.removeMediaItem(i)
        notify("Queue cleared") {
            queueRevision++
            removed.forEach { (i, m) -> p.addMediaItem(i.coerceAtMost(p.mediaItemCount), m) }
        }
    }

    fun liked(track: Track) = saved.value.any { it.trackId == track.id && it.liked }

    internal fun setMixFeedback(track: Track, feedback: dev.aura.music.home.MixFeedback?) = task {
        if (feedback != null) dao.insertMissingTracks(listOf(track))
        graph.preferences.set(dev.aura.music.home.MIX_FEEDBACK + track.id, feedback?.name.orEmpty())
        notify(feedback?.let { "${it.label} · Your Mix" } ?: "Mix feedback cleared")
    }

    fun like(track: Track) {
        task { dao.toggleLiked(track) }
    }

    internal fun createPlaylist(title: String, firstSong: Track?, onCreated: (Playlist) -> Unit) = task {
        val playlist = Playlist(title = title.ifBlank { "Untitled playlist" })
        graph.db.withTransaction {
            dao.playlist(playlist)
            if (firstSong != null) dao.addSongToPlaylist(playlist, firstSong)
        }
        onCreated(playlist)
    }

    internal fun saveQueuePlaylist(title: String, songs: List<Track>) {
        val name = title.trim()
        if (name.isEmpty() || songs.isEmpty()) return
        task {
            val playlist = Playlist(title = name)
            if (dao.savePlaylistWithTracks(playlist, songs, preserveExistingTracks = true)) {
                notify("Saved to Library: $name")
            }
        }
    }

    fun rename(p: Playlist, title: String) {
        task { dao.playlist(p.copy(title = title.ifBlank { p.title })) }
    }

    fun artwork(p: Playlist, uri: String) {
        task { dao.playlist(p.copy(artwork = uri)) }
    }

    fun delete(p: Playlist) {
        task {
            if (p.id == LIKED_PLAYLIST_ID)
                dao.likedRecords().forEach { saved ->
                    dao.track(saved.trackId)?.let { dao.setLiked(it, false) }
                }
            else {
                dao.deletePlaylist(p.id)
                graph.preferences.set(dev.aura.music.playback.playlistMixKey(p.id), "")
                graph.preferences.movePlaylistsToFolder(setOf(p.id), null)
            }
        }
    }

    fun addToPlaylist(p: Playlist, t: Track) = task {
        val added=dao.addSongToPlaylist(p,t)
        notify(if(added) "Added to ${p.title}" else "Already in ${p.title}")
    }

    fun removeEntry(e: Entry) {
        task {
            val likedTrack =
                if (e.playlistId == LIKED_PLAYLIST_ID) e.trackId?.let { dao.track(it) } else null
            if (likedTrack != null) dao.setLiked(likedTrack, false) else dao.removeEntry(e.id)
            notify("Removed from playlist") {
                task {
                    if (likedTrack != null) {
                        dao.setLiked(likedTrack, true)
                        dao.removeTrackEntries(LIKED_PLAYLIST_ID, likedTrack.id)
                    }
                    dao.entries(listOf(e))
                }
            }
        }
    }

    fun moveEntry(e: Entry, delta: Int) = task {
        graph.db.withTransaction {
            val rows = dao.playlistEntries(e.playlistId).toMutableList()
            val from = rows.indexOfFirst { it.id == e.id }
            if (from >= 0) {
                val target = (from + delta).coerceIn(0, rows.lastIndex)
                if (target != from) {
                    rows.add(target, rows.removeAt(from))
                    dao.reorder(e.playlistId, rows)
                }
            }
        }
    }

    fun set(key: String, value: String) {
        task { graph.preferences.set(key, value) }
    }

    fun adjustLyricTiming(delta: Long, reset: Boolean = false) {
        val id = current?.id ?: return
        task { graph.preferences.adjustSongLyricOffset(id, delta, reset) }
    }

    fun sleep(minutes: Int) {
        sleepUntil = if (minutes <= 0) 0 else System.currentTimeMillis() + minutes * 60000L
        set("sleepUntil", sleepUntil.toString())
    }

    fun download(track: Track) = graph.offline.download(track)

    fun downloadAll(list: List<Track>) {
        graph.offline.downloadAll(list)
        notify("Preparing selected songs. Open Library Downloads for progress and any failures.")
    }

    private fun lyricQuery(track: Track): Track {
        val actual = controller?.duration?.takeIf { it > 0 } ?: 0
        return if (track.duration > 0 || actual <= 0) track else track.copy(duration = actual)
    }

    private fun lyricKey(track: Track) =
        listOf(track.id, track.title, track.artist, track.album, track.duration.toString())
            .joinToString("\u0000")

    private fun updateLyricDemand() {
        if (!browsingVisible || !nowPlayingVisible || graph.ultraLowPower.value != false) {
            if (lyricJob?.isActive == true) {
                cancelLyrics()
                lyricRequestKey = null
            }
            return
        }
        val track = current ?: return
        if (importedLyricsFor != track.id && lyricRequestKey != lyricKey(lyricQuery(track))) loadLyrics()
    }

    private fun cancelLyrics() {
        lyricGeneration++
        lyricJob?.cancel()
        lyricJob = null
        lyricLoading = false
    }

    fun loadLyrics() {
        if (!browsingVisible || !nowPlayingVisible || graph.ultraLowPower.value != false) return
        val track = current ?: return
        cancelLyrics()
        importedLyricsFor = null
        val generation = lyricGeneration
        lyricError = null
        val query = lyricQuery(track)
        lyricRequestKey = lyricKey(query)
        lyricLoading = true
        lyricJob = viewModelScope.launch {
            try {
                // Allow the Room/controller metadata snapshot to catch up before making a request.
                delay(80)
                graph.lyrics.observe(query).collect { result ->
                    if (generation == lyricGeneration && current?.id == track.id) {
                        lyricLines = result.lines
                        lyricSource = result.source
                        lyricInstrumental = result.instrumental
                        lyricLoading = false
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                if (generation == lyricGeneration && lyricLines.isEmpty())
                    lyricError = failure.message
            } finally {
                if (generation == lyricGeneration) {
                    lyricLoading = false
                    lyricJob = null
                }
            }
        }
    }

    fun loadLyricFile(text: String) {
        importedLyricsFor = current?.id
        cancelLyrics()
        lyricLines = LyricsParser.parse(text)
        lyricSource = "Imported lyrics"
        lyricInstrumental = false
        lyricError = null
    }

    internal fun previewImportText(text: String) {
        if (importBusy) return
        clearImportPreview()
        runImportJob(fromSheet = true) {
            importPreviews = withContext(Dispatchers.Default) { listOf(PlaylistFiles.pasted(text)) }
        }
    }

    internal fun previewImportFile(uri: Uri) {
        if (importBusy) return
        clearImportPreview()
        runImportJob(fromSheet = true) {
            val resolver = getApplication<Application>().contentResolver
            importPreviews = withContext(Dispatchers.IO) {
                val importContext = currentCoroutineContext()
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                    ?: "Imported playlist"
                val stream = resolver.openInputStream(uri)
                    ?: error("Couldn't open the file. Choose it again.")
                stream.use { PlaylistFiles.read(it, name) { importContext.ensureActive() } }
            }
        }
    }

    internal fun clearImportPreview() {
        importPreviews = emptyList()
        importError = null
        if (!importBusy) {
            importedId = null
            if (matchingPlaylistId == null) importProgress = null
        }
    }

    internal fun importPlaylist(preview: PlaylistImportPreview, title: String) {
        if (preview !in importPreviews || preview.recordings.isEmpty() || title.isBlank()) return
        runImportJob(fromSheet = true) {
            val playlist = Playlist(title = title.trim())
            val rows = preview.recordings.mapIndexed { i, track ->
                Entry(playlistId = playlist.id, position = i, title = track.title, artist = track.artist,
                    album = track.album, duration = track.duration, isrc = track.isrc)
            }
            dao.saveImportedPlaylist(playlist, rows)
            importedId = playlist.id
            importPreviews = emptyList()
            matchEntries(playlist.id)
        }
    }

    fun retryImport(p: Playlist) {
        runImportJob { matchEntries(p.id) }
    }

    private fun runImportJob(fromSheet: Boolean = false, block: suspend () -> Unit) {
        if (importBusy || graph.ultraLowPower.value == true) return
        importFromSheet = fromSheet
        importBusy = true
        importError = null
        importProgress = null
        matchingPlaylistId = null
        importJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: IllegalArgumentException) {
                importError = failure.message ?: "Couldn't read the playlist."
            } catch (_: Exception) {
                importError = "Couldn't import this playlist. Check the file or connection and try again."
            } finally {
                importBusy = false
                importFromSheet = false
            }
        }
    }

    internal fun closeImportSheet() {
        if (importFromSheet) cancelImport()
        sharedImportText = null
        importPreviews = emptyList()
        importError = null
        importedId = null
    }

    private suspend fun matchEntries(id: String) {
        matchingPlaylistId = id
        val all = dao.playlistEntries(id)
        var matched = all.count { it.status == "Matched" }
        val localMatches = if (all.any { it.status == MISSING_LOCAL_STATUS }) LocalTrackMatches(dao.allTracks()) else null
        for ((i, e) in all.withIndex()) {
            if (e.status == "Matched" || e.status == "Skipped") continue
            importProgress = "Matching ${i+1} of ${all.size} • $matched matched"
            if (e.status == MISSING_LOCAL_STATUS) {
                val local = localMatches?.find(e.title, e.artist, e.album, e.duration) ?: continue
                graph.db.withTransaction {
                    if (dao.updateImportMatch(e.id, e.status, local.id, "Matched", 1.0) != 0) {
                        if (id == LOCAL_LIKES_ID) dao.setLiked(local, true)
                        matched++
                    }
                }
                continue
            }
            try {
                val candidates =
                    graph.provider
                        .search("${e.title} ${e.artist}")
                        .mapNotNull { it.track }
                        .distinctBy { it.id }
                dao.putTracks(candidates)
                val result =
                    ImportRules.match(
                        Recording(e.title, e.artist, e.album, e.duration, e.isrc),
                        candidates.map {
                            Recording(it.title, it.artist, it.album, it.duration, it.isrc)
                        },
                    )
                val accepted =
                    if (result.status == "Matched") result.index?.let { candidates[it].id }
                    else null
                val changed = dao.updateImportMatch(e.id, e.status, accepted, result.status, result.confidence)
                if (accepted != null && changed != 0) matched++
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                dao.updateImportMatch(e.id, e.status, null, "Failed", 0.0)
            }
        }
        val saved = dao.playlistEntries(id)
        val matchedCount = saved.count { it.status == "Matched" }
        val remaining = saved.count { it.status != "Matched" && it.status != "Skipped" }
        val progress = "$matchedCount of ${saved.size} songs matched. $remaining need review."
        importProgress = progress
        if (saved.isNotEmpty()) notify(progress)
    }

    fun cancelImport() {
        if (!importBusy) return
        importJob?.cancel()
        importProgress = if (matchingPlaylistId != null) {
            "Matching paused. Retry unresolved entries from the playlist."
        } else "Import cancelled."
    }

    fun resolveEntry(e: Entry, t: Track?) {
        task {
            if (t != null) dao.putTracks(listOf(t))
            dao.entries(
                listOf(
                    e.copy(
                        trackId = t?.id,
                        status = if (t == null) "Skipped" else "Matched",
                        confidence = if (t == null) 0.0 else 1.0,
                    )
                )
            )
        }
    }

    internal var libraryBackup by mutableStateOf<LibraryBackup?>(null)
        private set
    internal var backupBusy by mutableStateOf(false)
        private set
    internal var backupError by mutableStateOf<String?>(null)
        private set

    private fun backupTask(block: suspend () -> Unit) {
        if (backupBusy) return
        backupBusy = true
        backupError = null
        task {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                val message = if (failure is IllegalArgumentException) failure.message else null
                backupError = message ?: "Aura could not complete this library backup operation."
                if (libraryBackup == null) notify(backupError!!)
            } finally {
                backupBusy = false
            }
        }
    }

    internal fun exportLibrary(uri: Uri) = backupTask {
        val backup = graph.db.captureLibraryBackup(graph.preferences.values.first())
        withContext(Dispatchers.IO) {
            val bytes = backup.exportBytes()
            val output = graph.app.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not save the backup to this location.")
            output.use { it.write(bytes) }
        }
        notify("Library backup saved")
    }

    internal fun previewLibraryBackup(uri: Uri) = backupTask {
        libraryBackup = null
        libraryBackup = withContext(Dispatchers.IO) {
            val job = currentCoroutineContext()
            val input = graph.app.contentResolver.openInputStream(uri)
                ?: error("Could not open this backup file.")
            input.use { readLibraryBackup(it) { job.ensureActive() } }
        }
    }

    internal fun closeBackupPreview() {
        if (!backupBusy) libraryBackup = null
    }

    internal fun restoreBackup(merge: Boolean, applySettings: Boolean) = backupTask {
        val backup = libraryBackup ?: return@backupTask
        withContext(NonCancellable) {
            graph.db.restoreLibrary(backup, merge)
            if (applySettings) {
                try {
                    val pins = backup.settings[LIBRARY_PIN_SETTING]
                    if (merge && pins != null) {
                        graph.preferences.update(LIBRARY_PIN_SETTING) { existing ->
                            (existing.orEmpty().lineSequence() + pins.lineSequence())
                                .filter(String::isNotBlank).distinct().joinToString("\n")
                        }
                    }
                    val restored = if (merge) withContext(Dispatchers.Default) {
                        backup.mergeSettings(graph.preferences.values.first())
                    } else backup.settings
                    graph.preferences.setAll(dev.aura.music.ui.restoreDockChoice(restored))
                    graph.preferences.migratePlayerAppearance()
                } catch (_: Exception) {
                    notify("The library was restored. Settings could not be applied.")
                    libraryBackup = null
                    return@withContext
                }
            }
            libraryBackup = null
            notify(if (merge) "Backup merged into your library" else "Library restored from backup")
        }
    }

    internal var localScanBusy by mutableStateOf(false)
        private set
    private var localScanJob: Job? = null

    internal fun scanMusicFolder(tree: Uri, grantAccess: Boolean) {
        if (localScanBusy || graph.ultraLowPower.value == true) return
        localScanBusy = true
        localScanJob = task {
            try {
                val previous = dao.allTracks().filter { it.source?.startsWith("content:") == true }
                    .associateBy { audioDocumentKey(Uri.parse(it.source)) }
                val files = withContext(Dispatchers.IO) {
                    if (grantAccess) graph.app.keepReadAccess(tree)
                    graph.app.scanAudioFolder(tree, previous)
                }
                val indexed = graph.db.withTransaction {
                    indexLocalAudio(files, dao.allTracks()).also { batch ->
                        dao.putTracks(batch.map { it.track })
                    }
                }
                val paths = indexed.mapNotNull { file -> file.folder?.let { file.track.id to it } }.toMap()
                graph.preferences.setAll(mapOf(MUSIC_FOLDER_URI to tree.toString(), MUSIC_FOLDER_PATHS to Json.encodeToString(paths)))
                notify(if (indexed.isEmpty()) "No audio files found in this folder" else "Scanned ${indexed.size} local songs")
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: SecurityException) {
                notify("Aura cannot read that folder. Choose it again to grant access.")
            } catch (_: java.io.IOException) {
                notify("Could not scan this folder. Check that it is available and retry.")
            } finally {
                localScanBusy = false
            }
        }
    }

    internal fun cancelFolderScan() { localScanJob?.cancel() }

    internal fun openLocalFiles(uris: List<Uri>) = task {
        if (uris.isEmpty() || graph.ultraLowPower.value == true) return@task
        val files = withContext(Dispatchers.IO) {
            uris.mapNotNull { uri ->
                try {
                    graph.app.keepReadAccess(uri)
                    graph.app.readLocalFile(uri)
                } catch (_: SecurityException) { null }
                catch (_: java.io.IOException) { null }
            }
        }
        val songs = graph.db.withTransaction {
            indexLocalAudio(files, dao.allTracks()).map { it.track }.also { dao.putTracks(it) }
        }
        if (songs.size < uris.distinct().size && files.size < uris.size)
            notify("Some files could not be opened. Choose them again to grant access.")
        songs.firstOrNull()?.let { play(it, songs) }
    }

    internal fun placeEntry(playlistId: String, id: String, target: String, after: Boolean) = task {
        graph.db.withTransaction {
            val rows = dao.playlistEntries(playlistId)
            val next = placePlaylistEntry(rows, id, target, after)
            if (next != rows) dao.reorder(playlistId, next)
        }
    }

    internal fun movePlaylistSongs(source: String, selected: Set<String>, destination: Playlist?, toTop: Boolean = false) = task {
        val count = dao.moveSelectedEntries(source, selected, destination?.id, toTop)
        if (count > 0) notify(if (destination != null) "Moved $count to ${destination.title}" else "Moved $count in playlist")
        else notify("No playlist songs were moved.")
    }

    internal fun removePlaylistDuplicates(playlistId: String, chosenIds: Set<String>) = task {
        if (playlistId == LIKED_PLAYLIST_ID) return@task
        val removed = graph.db.withTransaction {
            val confirmed = duplicatePlaylistEntries(dao.playlistEntries(playlistId))
                .map { it.id }.filter(chosenIds::contains)
            confirmed.chunked(500).sumOf { dao.removeEntries(playlistId, it) }
        }
        notify(if (removed == 1) "Removed one repeat" else "Removed $removed repeats")
    }

    internal fun exportPlaylist(playlistId: String, uri: Uri) = task {
        val (rows, metadata) = graph.db.withTransaction {
            val rows = dao.playlistEntries(playlistId)
            val ids = rows.mapNotNullTo(hashSetOf()) { it.trackId }
            rows to dao.allTracks().filter { it.id in ids }.associateBy { it.id }
        }
        withContext(Dispatchers.IO) {
            val output = graph.app.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not save the playlist to this location.")
            output.use { writePlaylistCsv(rows, metadata, it) }
        }
        notify("Playlist exported as CSV")
    }

    internal suspend fun openAudius(input: String) {
        val track = graph.audius.resolve(input)
        dao.putTracks(listOf(track))
        dao.insertSavedTrack(SavedTrack(track.id))
        play(track)
    }

    fun openUri(
        uri: Uri,
        title: String,
        artist: String = "Local music",
        downloadAllowed: Boolean = false,
    ) {
        val t =
            Track(
                UUID.randomUUID().toString(),
                title,
                artist,
                source = uri.toString(),
                downloadAllowed = downloadAllowed,
            )
        task {
            dao.putTracks(listOf(t))
            dao.save(SavedTrack(t.id))
            play(t)
        }
    }

    override fun onCleared() {
        MediaController.releaseFuture(controllerFuture)
        super.onCleared()
    }
}

internal fun cataloguePlaylistId(id: String): String = "youtube-playlist:" + id.removePrefix("VL")
