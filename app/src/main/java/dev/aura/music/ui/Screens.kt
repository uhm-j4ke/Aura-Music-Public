@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.aura.music.ui

import androidx.activity.compose.BackHandler
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import dev.aura.music.search.ON_DEVICE_SEARCH
import dev.aura.music.search.RECENT_SEARCHES
import dev.aura.music.search.recentSearches
import dev.aura.music.search.searchWords
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import dev.aura.music.*
import dev.aura.music.data.*
import dev.aura.music.importing.*
import dev.aura.music.provider.*
import kotlin.math.*
import kotlinx.coroutines.*

@Composable
internal fun searchColumns(): Int {
    val width = LocalConfiguration.current.screenWidthDp
    return if ((LocalTabletBrowse.current || LocalLandscapeBrowse.current) && width >= 760 * LocalDensity.current.fontScale.coerceAtLeast(1f)) 2 else 1
}

// Keep section headings full width, and preserve the original result order and entrance slots.
internal fun <T> LazyListScope.searchRows(
    values: List<T>, columns: Int, rowKey: (T) -> String, content: @Composable (Int, T) -> Unit,
) {
    items((values.size + columns - 1) / columns, key = { rowKey(values[it * columns]) }) { row ->
        val first = row * columns
        if (columns == 1) content(first, values[first])
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            repeat(columns) { column ->
                val index = first + column
                Box(Modifier.weight(1f)) {
                    if (index < values.size) key(rowKey(values[index])) { content(index, values[index]) }
                }
            }
        }
    }
}

@Composable
internal fun SearchScreen(
    vm: MainViewModel,
    state: LazyListState,
    onImport: () -> Unit,
    onMenu: (Track) -> Unit,
    onOpen: (CatalogueItem) -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    val landscape = LocalLandscapeBrowse.current
    if (landscape) {
        // The dock stays mounted even when the result header has scrolled off screen.
        var last by remember { mutableStateOf(vm.query to vm.filter) }
        LaunchedEffect(vm.query, vm.filter) {
            val current = vm.query to vm.filter
            if (last != current) state.scrollToItem(0)
            last = current
        }
    }
    val columns = searchColumns()
    val onDevice = vm.filter == ON_DEVICE_SEARCH
    val pulse = LocalPulseInterface.current
    val results = vm.results
    val sections = if (pulse) listOf("Songs", "Albums", "Artists", "Playlists")
        else listOf("Songs", "Artists", "Albums", "Playlists")
    val firstSection = if (landscape && vm.filter == "Blend" && vm.searchError == null)
        sections.firstOrNull { kind -> results.any { it.kind == kind } } else null
    val hintsInHeader = landscape && results.isNotEmpty()
    val queryLength = remember(vm.query) { searchWords(vm.query).sumOf { it.length } }
    val entrance = rememberListEntrance(vm.filter, results.isNotEmpty())
    val selectFilter: (String) -> Unit = { next ->
        if (vm.filter != next) {
            state.requestScrollToItem(0)
            vm.search(kind = next)
        }
    }
    LazyColumn(
        state = state,
        contentPadding = searchPagePadding(),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            SearchHeader(vm.query, vm.filter, { vm.search(it) }, selectFilter, onImport,
                includeDeviceSearch = true, firstSection = firstSection,
                suggestions = if (hintsInHeader) vm.searchHints else emptyList())
        }
        if (onDevice) {
            when {
                vm.query.isBlank() -> item {
                    Empty("Search on this device", "Find completed downloads, local audio and saved playlists.")
                }
                vm.searchLoading && results.isEmpty() -> item { Loading() }
                results.isEmpty() -> item {
                    Empty("No library matches", "Try another song, artist, album or playlist name.")
                }
                else -> searchRows(results, columns, { "${it.kind}:${it.id}" }) { slot, result ->
                    val track = result.track
                    if (track != null) TrackRow(track, vm, onMenu, searchGlass = true)
                    else ListEntranceItem(entrance, slot) { EntityRow(result) { onOpenPlaylist(result.id) } }
                }
            }
            return@LazyColumn
        }
        if (vm.query.isBlank())
            item {
                val prefs by vm.settings.collectAsStateWithLifecycle()
                val recent = remember(prefs[RECENT_SEARCHES]) { recentSearches(prefs[RECENT_SEARCHES]) }
                if (recent.isEmpty())
                    Empty(
                        "Start with a song",
                        "Search the ArchiveTune catalogue, or import a playlist to bring your favourites along.",
                    )
                else {
                    RecentSearches(recent, { vm.search(it) }, vm::forgetRecentSearch, vm::clearRecentSearches)
                }
            }
        if (!hintsInHeader && vm.searchHints.isNotEmpty()) item {
            Chips(vm.searchHints,""){vm.search(it)}
        }
        if (vm.searchLoading && results.isEmpty()) item { Loading() }
        vm.searchError?.let { item { Empty("Couldn't search", it, "Retry") { vm.search() } } }
        if (
            !vm.searchLoading &&
                vm.query.isNotBlank() &&
                vm.searchError == null &&
                results.isEmpty()
        )
            item {if(queryLength<2)Empty("Keep typing","Type at least two letters to search the catalogue.")
                else Empty("No results","Try another song title or artist.")}
        if(vm.filter=="Blend") {
            var nextSlot = 0
            for (kind in sections) {
                val matches=results.filter{it.kind==kind}
                if(matches.isNotEmpty()) {
                    val firstSlot = nextSlot
                    nextSlot += matches.size
                    if (kind != firstSection) item(key="heading:$kind") {
                        SearchSectionHeading(kind) { selectFilter(kind) }
                    }
                    if (pulse && kind == "Albums") {
                        item(key = "pulse-search-albums") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                itemsIndexed(matches, key = { _, album -> album.id }) { slot, album ->
                                    ListEntranceItem(entrance, firstSlot + slot) { Tile(album) { onOpen(album) } }
                                }
                            }
                        }
                    } else searchRows(matches, columns, { "$kind:${it.id}" }) { slot, item ->
                        if (item.track != null) TrackRow(item.track, vm, onMenu, searchGlass = true)
                        else ListEntranceItem(entrance, firstSlot + slot) { EntityRow(item) { onOpen(item) } }
                    }
                }
            }
        } else searchRows(results, columns, { "${it.kind}:${it.id}" }) { slot, item ->
            if (item.track != null) TrackRow(item.track, vm, onMenu, searchGlass = true)
            else ListEntranceItem(entrance, slot) { EntityRow(item) { onOpen(item) } }
        }
    }
}

@Composable
internal fun RecentSearches(
    terms: List<String>,
    onSearch: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
) {
    val landscape = LocalLandscapeBrowse.current
    Row(Modifier.fillMaxWidth().padding(top = if (landscape) 0.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
        SingleLineLabel("Recent searches", Modifier.weight(1f), fontSize = if (landscape) 18.sp else 22.sp, fontWeight = FontWeight.Bold)
        BrowseButton("Clear all", onClear, style = BrowseButtonStyle.Text)
    }
    terms.forEach { term ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).heightIn(min = if (landscape) 48.dp else 52.dp).styledClickable { onSearch(term) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Icon(Icons.Rounded.History, null, Modifier.size(22.dp))
                SingleLineLabel(term)
            }
            IconButton(onClick = { onDelete(term) }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Close, "Delete search for $term", Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun LibraryScreen(
    vm: MainViewModel,
    state: LazyListState,
    tracks: List<Track>,
    playlists: List<Playlist>,
    downloads: List<dev.aura.music.offline.OfflineState>,
    onPlaylist: (Playlist) -> Unit,
    onCreate: () -> Unit,
    onImport: () -> Unit,
    onLocal: () -> Unit,
    onFolder: () -> Unit,
    onDownloads: () -> Unit,
    onOpenBackup: () -> Unit,
    onSmartPlaylists: () -> Unit,
    onMenu: (Track) -> Unit,
    onSettings: (() -> Unit)? = null,
    onAccount: (() -> Unit)? = null,
    interfaceStyle: InterfaceStyle,
) {
    val entries by vm.entries.collectAsStateWithLifecycle()
    val account by vm.graph.youtube.account.collectAsStateWithLifecycle()
    val prefs by vm.settings.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf("Playlists") }
    var playlistQuery by rememberSaveable { mutableStateOf("") }
    var localQuery by rememberSaveable { mutableStateOf("") }
    var localGrouping by rememberSaveable { mutableStateOf(LocalGrouping.Songs.name) }
    var localGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedIds by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var folderEditor by remember { mutableStateOf(false) }
    var editingFolder by remember { mutableStateOf<PlaylistFolder?>(null) }
    var removingFolder by remember { mutableStateOf<PlaylistFolder?>(null) }
    var movingPlaylists by remember { mutableStateOf<Set<String>?>(null) }
    val folders = remember(prefs[PLAYLIST_FOLDERS]) { playlistFolders(prefs[PLAYLIST_FOLDERS]) }
    val openFolder = folders.firstOrNull { it.id == openFolderId }
    val assigned = remember(folders) { folders.flatMap { it.playlists }.toSet() }
    val closeFolder = {
        openFolderId = null
        selectedIds = null
        playlistQuery = ""
        state.requestScrollToItem(0)
    }
    val backup = remember(downloads, tracks) { offlineBackupTracks(downloads, tracks) }

    val showingPlaylists = section == "Playlists"
    val query = if (showingPlaylists) playlistQuery else localQuery
    val sortKey = if (showingPlaylists) "libraryPlaylistSort" else "libraryLocalSort"
    val sort = LibrarySort.from(prefs[sortKey])
    val landscape = LocalLandscapeBrowse.current
    val viewKey = (if (landscape) "landscape:" else "") + libraryViewPreference(interfaceStyle)
    val view = SpotifyPlaylistView.from(prefs[viewKey] ?:
        if (landscape || interfaceStyle == InterfaceStyle.Pulse) "Grid" else "List")
    val pinned = remember(prefs[LIBRARY_PINS]) { libraryPins(prefs[LIBRARY_PINS]) }
    val allCards = remember(playlists, entries, tracks, backup, pinned) { libraryCards(playlists, entries, tracks, backup, pinned) }
    val orderedCards = remember(allCards, sort) { sortLibraryCards(allCards, sort) }
    val cards = remember(orderedCards, query, assigned, openFolder) {
        val needle = query.trim()
        orderedCards.filter { card ->
            card.title.contains(needle, true) &&
                (openFolder?.let { card.id in it.playlists } ?: (needle.isNotEmpty() || card.pinned || card.id !in assigned))
        }
    }
    val playlistIds = remember(playlists) { playlists.mapTo(hashSetOf()) { it.id } }
    val allLocal = remember(tracks, sort) { sortLocalTracks(tracks.filter { it.source != null }, sort) }
    val local = remember(allLocal, query) {
        val needle = query.trim()
        allLocal.filter { it.title.contains(needle, true) || it.artist.contains(needle, true) }
    }

    val grouping = LocalGrouping.valueOf(localGrouping)
    val folderPaths = remember(prefs[MUSIC_FOLDER_PATHS]) { readFolderPaths(prefs[MUSIC_FOLDER_PATHS]) }
    val groups = remember(local, grouping, folderPaths) { localAudioGroups(local, grouping, folderPaths) }
    val groupSummary = grouping != LocalGrouping.Songs && localGroup == null
    val shownLocal = if (grouping == LocalGrouping.Songs) local else groups[localGroup].orEmpty()
    val localEntrance = rememberListEntrance(grouping to localGroup,
        !showingPlaylists && (shownLocal.isNotEmpty() || groups.isNotEmpty()))
    val folderUri = prefs[MUSIC_FOLDER_URI]

    val selected = selectedIds
    val startSelection: (String?) -> Unit = { id -> if (selectedIds == null) selectedIds = arrayListOf<String>().apply { id?.let(::add) } }
    val selection = if (selected == null) null else {
        val orderedIds = if (showingPlaylists) orderedCards.map { it.id } else allLocal.map { it.id }
        val ids = remember(orderedIds, selected) { orderedIds.filter(selected.toHashSet()::contains) }
        val songs = remember(ids, showingPlaylists, entries, tracks, backup) {
            if (showingPlaylists) {
                val byPlaylist = entries.groupBy { it.playlistId }
                val byTrack = firstTracksById(tracks)
                ids.flatMap { id ->
                    if (id == OFFLINE_BACKUP_ID) backup
                    else byPlaylist[id].orEmpty().sortedBy { it.position }.mapNotNull { it.trackId?.let(byTrack::get) }
                }
            } else {
                val byTrack = firstTracksById(tracks)
                ids.mapNotNull(byTrack::get)
            }
        }
        val missing = remember(songs, downloads, showingPlaylists) {
            if (showingPlaylists) missingDownloads(songs, downloads) else emptyList()
        }
        val pinnable = if (showingPlaylists) ids.filter { it != OFFLINE_BACKUP_ID && it != LIKED_PLAYLIST_ID } else emptyList()
        val shouldPin = pinnable.any { it !in pinned }
        LibrarySelection(
            onMoveFolder = if (pinnable.isNotEmpty() && folders.isNotEmpty()) {
                { movingPlaylists = pinnable.toSet() }
            } else null,
            ids = remember(ids) { ids.toSet() },
            onToggle = { id ->
                selectedIds = ArrayList(selectedIds.orEmpty()).apply { if (!remove(id)) add(id) }
            },
            onClose = { selectedIds = null },
            onPlay = songs.firstOrNull()?.let { first -> { selectedIds = null; vm.play(first, songs) } },
            onDownload = if (missing.isNotEmpty()) {
                { selectedIds = null; vm.downloadAll(missing) }
            } else null,
            pinLabel = if (shouldPin) "Pin selected playlists" else "Unpin selected playlists",
            onPin = if (pinnable.isNotEmpty()) {
                {
                    selectedIds = null
                    vm.task {
                        vm.graph.preferences.update(LIBRARY_PINS) { current ->
                            val currentPins = libraryPins(current)
                            (if (shouldPin) currentPins + pinnable else currentPins - pinnable.toSet()).joinToString("\n")
                        }
                    }
                }
            } else null,
        )
    }
    BackHandler(enabled = LocalNavigationActive.current && !showingPlaylists && localGroup != null && selection == null) {
        localGroup = null
        state.requestScrollToItem(0)
    }
    BackHandler(enabled = LocalNavigationActive.current && showingPlaylists && openFolder != null && selection == null, onBack = closeFolder)
    BackHandler(enabled = LocalNavigationActive.current && selection != null) { selectedIds = null }

    LibraryCollection(
        cards, section, query, state,
        onSection = { next ->
            if (section != next) {
                selectedIds = null
                section = next
                state.requestScrollToItem(0)
            }
        },
        onQuery = { if (showingPlaylists) playlistQuery = it else localQuery = it },
        onOpen = { id ->
            if (id == OFFLINE_BACKUP_ID) onOpenBackup() else playlists.firstOrNull { it.id == id }?.let(onPlaylist)
        },
        onAdd = { showAdd = true },
        onDownloads = { selectedIds = null; onDownloads() },
        onSmartPlaylists = onSmartPlaylists.takeIf { selection == null },
        accountName = LocalAuraProfile.current.username.ifBlank { account.name.takeIf { account.connected }.orEmpty() },
        onSettings = onSettings, onAccount = onAccount,
        playlistView = view,
        onPlaylistView = { next -> vm.set(viewKey, next.name) },
        sort = sort,
        onSort = { next -> vm.set(sortKey, next.name) },
        selection = selection,
        onSelect = startSelection.takeIf { showingPlaylists || !groupSummary },
        playlistContent = {
            if (openFolder != null) item(key = "open-playlist-folder") {
                OpenLibraryFolder(openFolder, closeFolder, {
                    editingFolder = openFolder
                    folderEditor = true
                }, { removingFolder = openFolder })
            } else if (query.isBlank() && selection == null) {
                items(folders, key = { "playlist-folder:${it.id}" }) { folder ->
                    LibraryFolderRow(folder, folder.playlists.count(playlistIds::contains)) {
                        openFolderId = folder.id
                        playlistQuery = ""
                        state.requestScrollToItem(0)
                    }
                }
            }
        },
    ) {
        item(key = "local-audio-controls") {
            LocalAudioControls(
                folderSelected = folderUri != null,
                scanning = vm.localScanBusy,
                grouping = grouping,
                onChooseFolder = onFolder,
                onChooseFiles = onLocal,
                onRescan = { folderUri?.let { vm.scanMusicFolder(Uri.parse(it), grantAccess = false) } },
                onCancel = vm::cancelFolderScan,
                onGrouping = { next ->
                    selectedIds = null
                    localGrouping = next.name
                    localGroup = null
                    state.requestScrollToItem(0)
                },
            )
            localGroup?.let { label ->
                TextButton(onClick = { selectedIds = null; localGroup = null; state.requestScrollToItem(0) }) {
                    Icon(Icons.Rounded.ArrowBack, null)
                    Spacer(Modifier.width(8.dp))
                    Text(label)
                }
            }
        }
        if (local.isEmpty()) {
            item {
                if (query.isNotBlank()) Empty("No local audio matches", "Try another song or artist name.")
                else Empty("No local audio yet", "Choose a music folder or add individual audio files.")
            }
        } else if (groupSummary) {
            itemsIndexed(groups.keys.toList(), key = { _, group -> "group:$group" }) { slot, group ->
                val count = groups[group].orEmpty().size
                ListEntranceItem(localEntrance, slot) {
                    EntityRow(CatalogueItem(group, group, if (count == 1) "1 song" else "$count songs", null, "Local audio")) {
                        localGroup = group
                        state.requestScrollToItem(0)
                    }
                }
            }
        } else if (shownLocal.isEmpty()) {
            item { Empty("No songs in this group", "Change your search or open another group.") }
        }
        items(shownLocal, key = { it.id }) { track ->
            TrackRow(track, vm, onMenu, onPlay = {
                if (selection == null) vm.play(track, shownLocal) else selection.onToggle(track.id)
            }, checked = selection?.ids?.contains(track.id),
                onLongPress = { if (selection == null) startSelection(track.id) else selection.onToggle(track.id) })
        }
    }

    if (folderEditor) PlaylistFolderNameDialog(editingFolder, { folderEditor = false }) { name ->
        val id = editingFolder?.id
        vm.task {
            vm.graph.preferences.savePlaylistFolder(id, name)
            folderEditor = false
        }
    }
    movingPlaylists?.let { ids ->
        MoveToFolderDialog(folders, { movingPlaylists = null }) { destination ->
            vm.task { vm.graph.preferences.movePlaylistsToFolder(ids.intersect(playlistIds), destination) }
            movingPlaylists = null
            selectedIds = null
        }
    }
    removingFolder?.let { folder ->
        AuraDialog(
            onDismissRequest = { removingFolder = null },
            title = { Text("Remove folder?") },
            text = { Text("Playlists in ${folder.title} will move back to Library.") },
            confirmButton = { TextButton(onClick = {
                vm.task { vm.graph.preferences.removePlaylistFolder(folder.id) }
                removingFolder = null
                closeFolder()
            }) { Text("Remove folder") } },
            dismissButton = { TextButton(onClick = { removingFolder = null }) { Text("Cancel") } },
        )
    }
    if (showAdd) AuraBottomSheet({ showAdd = false }, skipPartiallyExpanded = false) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp).padding(bottom = 24.dp)) {
            Text("Add to your library", fontSize = 25.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            MenuAction(Icons.Rounded.PlaylistAdd, "New playlist") { showAdd = false; onCreate() }
            MenuAction(Icons.Rounded.CreateNewFolder, "New playlist folder") {
                showAdd = false
                editingFolder = null
                folderEditor = true
            }
            MenuAction(Icons.Rounded.Link, "Import a playlist") { showAdd = false; onImport() }
            MenuAction(Icons.Rounded.FolderOpen, "Choose music folder") { showAdd = false; onFolder() }
            MenuAction(Icons.Rounded.AudioFile, "Choose audio files") { showAdd = false; onLocal() }
        }
    }
}

@Composable
internal fun CollectionScreen(
    vm: MainViewModel,
    page: BrowsingPage.Collection,
    state: LazyListState,
    onBack: () -> Unit,
    onMenu: (Track) -> Unit,
    onOpen: (CatalogueItem) -> Unit,
) {
    if (page.item.kind != "Playlists") {
        CollectionContents(vm, page, state, onBack, onMenu, onOpen)
    } else PlaylistSearchViewport(state, toolbar = { reveal ->
        PlaylistToolbar(onBack, reveal)
    }) { scroll, query ->
        if (query.isBlank()) {
            CollectionContents(vm, page, scroll, onBack, onMenu, onOpen, showBack = false)
        } else {
            val songs = remember(page.shelves) { page.shelves.flatMap { shelf -> shelf.items.mapNotNull { it.track } } }
            val shown = rememberPlaylistMatches(songs.withIndex().toList(), query) { it.value.playlistSearchText() }
            CollectionViewport(scroll, topPadding = 0.dp) {
                if (page.loading) item { Loading() }
                else if (page.error != null) item {
                    Empty("Couldn't load playlist", page.error.orEmpty(), "Retry") { vm.loadBrowsingPage(page) }
                }
                else if (shown.isEmpty()) item { Empty("No songs match", "Try another title, artist or album.") }
                items(shown, key = { it.index }) { (index, track) ->
                    TrackRow(track, vm, onMenu, onPlay = { vm.playQueue(songs, index) })
                }
            }
        }
    }
}

@Composable
private fun CollectionContents(
    vm: MainViewModel,
    page: BrowsingPage.Collection,
    state: LazyListState,
    onBack: () -> Unit,
    onMenu: (Track) -> Unit,
    onOpen: (CatalogueItem) -> Unit,
    showBack: Boolean = true,
) {
    val item = page.item
    val shelves = page.shelves
    val collectionSongs = remember(shelves) { shelves.flatMap { it.items.mapNotNull(CatalogueItem::track) } }
    var showMix by rememberSaveable { mutableStateOf(false) }
    if (showMix && collectionSongs.isNotEmpty()) PlaylistMixPreview(vm, collectionSongs) { showMix = false }
    val entrance = rememberListEntrance(item.id, shelves.any { it.items.isNotEmpty() })
    CollectionViewport(state, topPadding = if (showBack) 20.dp else 0.dp) {
        item {
            if (showBack) Action(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
            val songs = collectionSongs
            val play = { vm.playQueue(songs, 0) }
            val shuffle = { vm.playQueue(songs.shuffled(), 0) }
            val save: @Composable () -> Unit = {
                val library by vm.playlists.collectAsStateWithLifecycle()
                val isSaved = library.any { it.id == cataloguePlaylistId(item.id) }
                TextButton(onClick = { vm.saveCollection(page) }, enabled = !page.loading && page.error == null && !isSaved) {
                    Icon(if (isSaved) Icons.Rounded.Check else Icons.Rounded.PlaylistAdd, null)
                    Text(if (isSaved) "Saved to Library" else "Save to Library")
                }
            }
            val download: @Composable () -> Unit = {
                val downloads by vm.downloads.collectAsStateWithLifecycle()
                val missing = remember(songs, downloads) { missingDownloads(songs, downloads) }
                if (missing.isNotEmpty()) Action(Icons.Rounded.Download, "Download all") { vm.downloadAll(missing) }
            }
            if (widePlaylist()) {
                WideCollectionHeading(item.title, item.subtitle, item.artwork) {
                    if (songs.isNotEmpty()) {
                        BrowseAction(Icons.Rounded.PlayArrow, "Play", play, primary = true)
                        BrowseAction(Icons.Rounded.Shuffle, "Shuffle", shuffle)
                        if (item.kind == "Playlists") BrowseAction(Icons.Rounded.GraphicEq, "Playlist sampler", { showMix = true })
                        download()
                    }
                    if (item.kind == "Playlists") save()
                }
            } else {
                EntityHero(item.title, item.subtitle, item.artwork)
                if (item.kind == "Playlists") save()
                CollectionActions(songs.isNotEmpty(), onPlay = play, onShuffle = shuffle,
                    onPreview = if (item.kind == "Playlists" && songs.isNotEmpty()) ({ showMix = true }) else null) {
                    download()
                }
            }
        }
        if (page.loading) item { Loading() }
        page.error?.let {
            item { Empty("Couldn't load collection", it, "Retry") { vm.loadBrowsingPage(page) } }
        }
        var nextSlot = 0
        shelves.forEachIndexed { index, shelf ->
            val firstSlot = nextSlot
            nextSlot += shelf.items.size
            val songs = shelf.items.mapNotNull { it.track }
            if (songs.isEmpty()) {
                item(key = "shelf:$index") {
                    Text(shelf.title, fontSize = 23.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 24.dp, bottom = 16.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        itemsIndexed(shelf.items) { slot, entry ->
                            ListEntranceItem(entrance, firstSlot + slot) { Tile(entry) { onOpen(entry) } }
                        }
                    }
                }
            } else {
                itemsIndexed(shelf.items, key = { position, item -> "shelf:$index:$position:${item.id}" }) { slot, item ->
                    val track = item.track
                    if (track != null) TrackRow(track, vm, onMenu, onPlay = { vm.play(track, songs) },
                        entranceKey = Triple(index, slot, track.id))
                    else ListEntranceItem(entrance, firstSlot + slot) { EntityRow(item) { onOpen(item) } }
                }
            }
        }
    }
}

@Composable
internal fun PlaylistScreen(
    vm: MainViewModel,
    p: Playlist,
    entries: List<Entry>,
    tracks: List<Track>,
    state: LazyListState,
    onBack: () -> Unit,
    onMenu: (Track, Entry) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onArtwork: () -> Unit,
) = PlaylistToolsHost(p, entries, tracks, vm) { tools ->
    var searchSongs by rememberSaveable { mutableStateOf(false) }
    if(searchSongs) PlaylistSongSearch(vm,p) {searchSongs=false}
    var review by remember { mutableStateOf<Entry?>(null) }
    val uriHandler = LocalUriHandler.current
    var playlistMenu by remember { mutableStateOf(false) }
    val tracksById = remember(tracks) { firstTracksById(tracks) }
    val playable = remember(entries, tracksById) { orderedPlayableEntries(entries, tracksById) }
    val controls = rememberMixControls(vm, p.id, playable)
    val spotify = LocalSpotifyStyle.current && !LocalSimpleInterface.current
    val songs = remember(playable) { playable.map { it.second } }
    var showMix by rememberSaveable { mutableStateOf(false) }
    if (showMix && songs.isNotEmpty()) PlaylistMixPreview(vm, songs) { showMix = false }
    val playbackIndices = remember(playable) { playable.mapIndexed { index, (id, _) -> id to index }.toMap() }
    val entryIndices = remember(entries) { entries.mapIndexed { index, row -> row.id to index }.toMap() }
    val offline by vm.downloads.collectAsStateWithLifecycle()
    val wide = widePlaylist()
    PlaylistSearchViewport(state, inlineHeader = true, toolbar = { reveal ->
        PlaylistToolbar(onBack, reveal) {
            if (!spotify || wide) Action(Icons.Rounded.Add, "Add songs to playlist") { searchSongs = true }
            Box {
                BrowseAction(Icons.Rounded.MoreVert, "Manage playlist", { playlistMenu = true })
                AuraPopup(playlistMenu, onDismissRequest = { playlistMenu = false }) {
                    if (songs.isNotEmpty()) AuraMenuItem(text = { Text("Queue playlist") },
                        onClick = { playlistMenu = false; songs.forEach { vm.enqueue(it) } })
                    if (songs.isNotEmpty()) AuraMenuItem(text = { Text("Playlist sampler") },
                        onClick = { playlistMenu = false; showMix = true })
                    val missing = remember(songs, offline) { missingDownloads(songs, offline) }
                    if ((!spotify || wide) && missing.isNotEmpty()) AuraMenuItem(text = { Text("Download playlist") },
                        onClick = { playlistMenu = false; vm.downloadAll(missing) })
                    tools { playlistMenu = false }
                    AuraMenuItem(text = { Text("Rename playlist") },
                        onClick = { playlistMenu = false; onRename() })
                    AuraMenuItem(text = { Text("Change artwork") },
                        onClick = { playlistMenu = false; onArtwork() })
                    AuraMenuItem(text = { Text(if (p.id == LIKED_PLAYLIST_ID) "Clear liked songs" else "Delete playlist") },
                        onClick = { playlistMenu = false; onDelete() })
                }
            }
        }
    }) { scroll, query ->
        val shown = rememberPlaylistMatches(entries, query) { row ->
            val matched = row.trackId?.let(tracksById::get)?.playlistSearchText().orEmpty()
            "${row.title} ${row.artist} ${row.album} $matched"
        }
        CollectionViewport(scroll, topPadding = 0.dp) {
            if (query.isBlank()) item(key = "playlist-header") {
                val play = { vm.playPlaylist(p.id, playable, 0) }
                val shuffle = { vm.playPlaylist(p.id, playable.shuffled(), 0) }
                val subtitle = if (songs.size != entries.size) "${songs.size} of ${entries.size} playable"
                    else if (spotify && songs.isNotEmpty() && songs.all { it.duration > 0 }) {
                        val minutes = songs.sumOf { it.duration } / 60_000
                        val total = if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
                        "${songs.size} songs · $total"
                    } else "${songs.size} songs"
                val artwork = p.artwork ?: songs.firstOrNull()?.artwork
                if (wide) WidePlaylistHeader(p.title, subtitle, artwork, songs.size, controls, play, shuffle)
                else EntityHero(p.title, subtitle, artwork)
                if (p.description.isNotBlank())
                    Text(p.description, color = MaterialTheme.colorScheme.onSurface.copy(.8f))
                p.attribution?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.onSurface.copy(.8f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                }
                p.sourceLink?.let { link ->
                    TextButton(
                        onClick = { runCatching { uriHandler.openUri(link) }.onFailure { vm.notify("Couldn't open the original playlist.") } }
                    ) {
                        Text("Open original ↗")
                    }
                }
                if (!wide && spotify) {
                    val missing = remember(songs, offline) { missingDownloads(songs, offline) }
                    SpotifyPlaylistActions(songs.isNotEmpty(), controls.mix, controls.paused,
                        play, shuffle, { searchSongs = true }, controls.toggle, controls.defaults,
                        download = if (missing.isEmpty()) null else ({ vm.downloadAll(missing) }),
                        canMix = playable.size > 1, flow = controls.flow)
                } else if (!wide) {
                    CollectionActions(songs.isNotEmpty(), play, shuffle)
                    if (playable.size > 1) controls.Header()
                }
                val downloadSummary = remember(songs, offline) {
                    val statuses = offline.associate { it.id to it.status }
                    val done = songs.count { statuses[it.id] == "Downloaded" }
                    val failed = songs.count { statuses[it.id] == "Failed" || statuses[it.id] == "File missing" }
                    listOfNotNull(
                        "$done of ${songs.size} downloaded".takeIf { done > 0 },
                        "$failed failed".takeIf { failed > 0 },
                    ).joinToString(" · ")
                }
                if (downloadSummary.isNotBlank()) Text(downloadSummary, fontSize = 12.sp, color = Muted)
                if (entries.any { it.status == MISSING_LOCAL_STATUS }) {
                    Text("Add the audio files in Library, then retry to match the missing local songs.", color = Muted)
                }
                if (entries.any { it.status != "Matched" && it.status != "Skipped" }) {
                    Text(
                        "${entries.count {it.status=="Matched"}} of ${entries.size} matched. Review unresolved entries below.",
                        color = MaterialTheme.colorScheme.onSurface.copy(.8f),
                    )
                    val thisPlaylist = vm.matchingPlaylistId == p.id
                    if (thisPlaylist && vm.importBusy) {
                        TextButton(onClick = vm::cancelImport) { Text("Pause matching") }
                    } else {
                        TextButton(onClick = { vm.retryImport(p) }, enabled = !vm.importBusy) {
                            Text("Retry unresolved entries")
                        }
                    }
                    if (thisPlaylist) {
                        vm.importProgress?.let { Text(it, fontSize = 12.sp) }
                        vm.importError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            if (query.isNotBlank() && shown.isEmpty())
                item { Empty("No songs match", "Try another title, artist or album.") }
            else if (entries.isEmpty())
                item {
                    Empty(
                        "Your playlist starts here",
                        "Use Add to search for songs.",
                    )
                }
            items(shown, key = { it.id }) { entry ->
                val index = entryIndices.getValue(entry.id)
                val track = entry.trackId?.let(tracksById::get)
                val placement = if (LocalInterfaceMotion.current) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                    else Modifier
                Column(placement) {
                    if (track != null) PlaylistTrackLine(controls, playable, playbackIndices.getValue(entry.id), query.isBlank()) {
                        CompositionLocalProvider(LocalPlaylistPosition provides (index + 1)) {
                            TrackRow(track, vm, { onMenu(it, entry) }, onPlay = {
                                vm.playPlaylist(p.id, playable, playbackIndices.getValue(entry.id))
                            }, entranceKey = entry.id)
                        }
                    }
                    if (track == null) {
                        var menuOpen by remember { mutableStateOf(false) }
                        SongRowContent(
                            entry.title, entry.artist, artwork = null, entranceKey = entry.id,
                            detail = { Text(entry.status, color = Muted, fontSize = 12.sp) },
                            onClick = { if (entry.status == MISSING_LOCAL_STATUS) vm.retryImport(p) else review = entry },
                            onLongPress = { menuOpen = true },
                        ) {
                            Box {
                                Action(Icons.Rounded.MoreHoriz, "More options for ${entry.title}") { menuOpen = true }
                                AuraPopup(menuOpen, onDismissRequest = { menuOpen = false }) {
                                    if (entry.status == MISSING_LOCAL_STATUS) {
                                        AuraMenuItem(text = { Text("Find local file") }, onClick = { menuOpen = false; vm.retryImport(p) })
                                    } else {
                                        AuraMenuItem(text = { Text("Find a match") }, onClick = { menuOpen = false; review = entry })
                                    }
                                    AuraMenuItem(text = { Text("Move up") }, enabled = index > 0,
                                        onClick = { menuOpen = false; vm.moveEntry(entry, -1) })
                                    AuraMenuItem(text = { Text("Move down") }, enabled = index < entries.lastIndex,
                                        onClick = { menuOpen = false; vm.moveEntry(entry, 1) })
                                    AuraMenuItem(text = { Text("Remove from playlist") },
                                        onClick = { menuOpen = false; vm.removeEntry(entry) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    review?.let { e ->
        var query by rememberSaveable(e.id) { mutableStateOf("${e.title} ${e.artist}") }
        var retry by rememberSaveable(e.id) { mutableIntStateOf(0) }
        val search = rememberPlaylistSongSearch(vm, query, retry)
        AuraBottomSheet({ review = null }, skipPartiallyExpanded = false, containerColor = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxWidth().heightIn(max = 580.dp).padding(20.dp)) {
                Text("Review match", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("${e.title} — ${e.artist}", color = Muted)
                BrowseSearchField(query, "Search for a recording", { query = it })
                if (search.loading) Loading()
                search.error?.let { message -> TextButton(onClick = { retry++ }) { Text("$message Retry") } }
                LazyColumn(Modifier.weight(1f, false)) {
                    items(search.results, key = { it.id }) { track ->
                        EntityRow(CatalogueItem(track.id, track.title, track.artist, track.artwork, "Songs")) {
                            vm.resolveEntry(e, track)
                            review = null
                        }
                    }
                }
                TextButton(onClick = { vm.resolveEntry(e, null); review = null }) { Text("Skip this entry") }
            }
        }
    }
}

/** The viewport is fixed to its parent, not the currently recycled item heights. */
@Composable
internal fun CollectionViewport(
    state: LazyListState,
    topPadding: Dp = 20.dp,
    content: LazyListScope.() -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = pageInset(), end = pageInset(), top = maxOf(topPadding, LocalPlaylistTopInset.current), bottom = 36.dp+LocalDockClearance.current), content = content)
}
