package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.*
import dev.aura.music.provider.*

internal const val HOME_RECENT_ROUTE = "home-recent"
internal const val HOME_DISCOVER_ROUTE = "home-discover"

@Composable
internal fun HomeScreen(
    vm: MainViewModel,
    state: LazyListState,
    saved: List<SavedTrack>,
    tracks: List<Track>,
    playlists: List<Playlist>,
    onSettings: () -> Unit,
    onMenu: (Track) -> Unit,
    onPlaylist: (Playlist) -> Unit,
    onAccount: () -> Unit = onSettings,
    onOpen: (CatalogueItem) -> Unit,
    route: String?,
    onRecent: () -> Unit,
    onDiscover: () -> Unit,
    onReleases: () -> Unit,
    onLibrary: () -> Unit,
    onBack: () -> Unit,
) {
    val mix by vm.personalMix.state.collectAsStateWithLifecycle()
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val counts = remember(prefs) { prefs.filterKeys {
        it.startsWith("listenCount:") || it.startsWith(dev.aura.music.home.MIX_FEEDBACK) ||
            it.startsWith(dev.aura.music.home.MIX_EXCLUDED_PLAYLIST) ||
            it == dev.aura.music.home.MIX_FOLLOWED_RELEASES || it == dev.aura.music.home.FOLLOWED_ARTISTS || it == "offlineOnly"
    } }
    val entries by vm.entries.collectAsStateWithLifecycle()
    val visible = LocalNavigationActive.current
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val started = lifecycleState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val discoveryLimited = vm.homeDiscoveryLimited
    LaunchedEffect(saved, tracks, counts, entries, visible, started, discoveryLimited) {
        if (visible && started && discoveryLimited == false) vm.personalMix.prepare()
    }
    LaunchedEffect(route, visible, started, discoveryLimited) {
        if (route == HOME_DISCOVER_ROUTE && visible && started && discoveryLimited == true &&
            vm.home.isEmpty() && vm.homeError == null
        ) {
            vm.refreshHome()
        }
    }
    val recent = remember(saved, tracks) {
        val byId = firstTracksById(tracks)
        saved.filter { it.playedAt > 0 }.sortedByDescending { it.playedAt }.mapNotNull { byId[it.trackId] }
    }
    var filter by rememberSaveable { mutableStateOf("All") }
    var editingHome by rememberSaveable { mutableStateOf(false) }
    val style = InterfaceStyle.from(prefs["interfaceStyle"])
    val homeKey = homeLayoutKey(style)
    val homeLayout = remember(style, prefs[homeKey]) { readHomeLayout(prefs[homeKey], style) }
    val defaultLayout = remember(style) { readHomeLayout(null, style) }
    if (editingHome && route == null && visible) {
        HomeLayoutEditor(style, homeLayout, playlists, { editingHome = false }) {
            vm.set(homeKey, it.encode())
            editingHome = false
        }
    }
    when (route) {
        HOME_RECENT_ROUTE -> {
            LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = browsingPadding(20.dp)) {
                item {
                    BrowseAction(Icons.Rounded.ArrowBack, "Back to Home", onBack)
                    Heading("Continue listening", "${recent.size} songs")
                }
                items(recent, key = { it.id }) { track ->
                    TrackRow(track, vm, onMenu, onPlay = { vm.play(track, recent) })
                }
            }
        }
        HOME_DISCOVER_ROUTE -> {
            val entrance = rememberListEntrance(route, vm.home.any { it.items.isNotEmpty() })
            LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = browsingPadding(20.dp)) {
                item {
                    BrowseAction(Icons.Rounded.ArrowBack, "Back to Home", onBack)
                    Heading("Discover")
                    if (discoveryLimited == true && !vm.homeLoading && vm.homeError == null) {
                        BrowseButton("Refresh Discover", vm::refreshHome, style = BrowseButtonStyle.Outlined)
                    }
                }
                var nextSlot = 0
                vm.home.forEachIndexed { index, shelf ->
                    item(key = "heading:$index") { HomeSectionHeading(shelf.title) }
                    val items = shelf.items.distinctBy { it.kind to it.id }
                    val songs = items.mapNotNull { it.track }
                    val firstSlot = nextSlot
                    nextSlot += items.size
                    itemsIndexed(items, key = { _, entry -> "shelf:$index:${entry.kind}:${entry.id}" }) { slot, entry ->
                        val track = entry.track
                        if (track == null) ListEntranceItem(entrance, firstSlot + slot) { EntityRow(entry) { onOpen(entry) } }
                        else TrackRow(track, vm, onMenu, onPlay = { vm.play(track, songs) }, entranceKey = index to track.id)
                    }
                }
                if (vm.homeLoading) item { Loading() }
                vm.homeError?.let { error ->
                    item { Empty("Discovery is unavailable", error, "Retry", vm::refreshHome) }
                }
            }
        }
        else -> {
            HomeContent(
                recent, vm.home, filter, vm.homeLoading, vm.homeError,
                playlists = playlists, personalMix = mix.tracks.takeIf { it.isNotEmpty() },
                mixLoading = mix.loading, recommended = mix.recommended, state = state,
                layout = homeLayout.takeUnless { it == defaultLayout },
                onCustomise = { editingHome = true },
                onSettings = onSettings, onAccount = onAccount, onFilter = { next ->
                    val selection = if (next == "For you") "All" else next
                    if (filter != selection) {
                        state.requestScrollToItem(0)
                        filter = selection
                    }
                },
                onRecent = onRecent, onDiscover = onDiscover, onReleases = onReleases, onLibrary = onLibrary, onPlay = { vm.play(it, recent) },
                onMenu = onMenu, onOpen = onOpen, onPlaylist = onPlaylist,
                onRetry = {
                    vm.refreshHome()
                    if (discoveryLimited == false) vm.personalMix.prepare(force = true)
                },
                onRefreshMix = {
                    if (discoveryLimited == false) vm.refreshHome()
                    vm.personalMix.prepare(force = true)
                },
                onPlayMix = { order -> order.firstOrNull()?.let { vm.play(it, order) } },
                discoveryOnDemand = discoveryLimited == true,
                artistMixes = { ArtistMixes(vm, tracks, saved, entries, counts) },
                songRow = { track, play -> TrackRow(track, vm, onMenu, onPlay = play) },
            )
        }
    }
}

@Composable
internal fun HomeContent(
    recent: List<Track>, shelves: List<Shelf>, filter: String, loading: Boolean, error: String?,
    playlists: List<Playlist> = emptyList(),
    personalMix: List<Track>? = null,
    mixLoading: Boolean = false,
    recommended: Int = 0,
    state: LazyListState = rememberLazyListState(),
    layout: HomeLayout? = null,
    onCustomise: (() -> Unit)? = null,
    onSettings: () -> Unit = {},
    onAccount: () -> Unit = {},
    onFilter: (String) -> Unit = {},
    onRecent: () -> Unit = {},
    onDiscover: (() -> Unit)? = null,
    onReleases: (() -> Unit)? = null,
    onLibrary: (() -> Unit)? = null,
    onPlay: (Track) -> Unit = {},
    onMenu: (Track) -> Unit = {},
    onOpen: (CatalogueItem) -> Unit = {},
    onPlaylist: (Playlist) -> Unit = {},
    onRetry: () -> Unit = {},
    onPlayMix: (List<Track>) -> Unit = {},
    discoveryOnDemand: Boolean = false,
    onRefreshMix: () -> Unit = onRetry,
    artistMixes: (@Composable () -> Unit)? = null,
    songRow: @Composable (Track, () -> Unit) -> Unit = { track, play ->
        SongRow(track, onPlay = play, onMenu = { onMenu(track) })
    },
) {
    if (LocalSimpleInterface.current) {
        HomeViewport(state, 16.dp) { grid ->
            item(key = "simple-home") {
                if (grid != null) LandscapeHomeHeader(onAccount, onSettings,
                    recent = onRecent.takeIf { recent.isNotEmpty() })
                else BrowseHeader("Home") {
                    BrowseAction(Icons.Rounded.PersonOutline, "Account", onAccount)
                    BrowseAction(Icons.Rounded.Settings, "Settings", onSettings)
                }
            }
            if (grid != null && recent.isNotEmpty()) {
                homeCoverRows("recent", grid, recent.take(grid.columns * 2).map { it.homeItem() },
                    { it.track?.let(onPlay) }, onMenu)
            } else if (recent.isNotEmpty()) {
                item { HomeSectionHeading("Recently played", onRecent.takeIf { recent.size > 6 }) }
                items(recent.take(6)) { track -> songRow(track) { onPlay(track) } }
            }
            if (playlists.isNotEmpty()) {
                item { HomeSectionHeading("Playlists", onLibrary) }
                if (grid != null) homeCoverRows("playlist", grid, playlists.take(grid.columns).map { it.homeItem() },
                    { entry -> playlists.firstOrNull { it.id == entry.id }?.let(onPlaylist) }, onMenu)
                else items(playlists.take(4)) { p -> EntityRow(p.homeItem()) { onPlaylist(p) } }
            }
            if (recent.isEmpty() && playlists.isEmpty()) item {
                Empty("Find your first song", "Search for music or add a playlist in Library.")
            }
            onDiscover?.let { open -> item { BrowseButton("Discover music", open, Modifier.fillMaxWidth()) } }
        }
        return
    }
    val selected = if (filter == "For you") "All" else filter
    val pulse = LocalPulseInterface.current
    val classic = LocalClassicInterface.current
    val spotify = LocalSpotifyStyle.current
    val ember = LocalEmberInterface.current
    val all = selected == "All"
    val allLabel = if (pulse) "For you" else "All"
    val filters = listOf(allLabel, "Songs", "Albums", "Playlists")
    val showRecent = (all || selected == "Songs") && recent.isNotEmpty()
    val showPlaylists = (all || selected == "Playlists") && playlists.isNotEmpty()
    val queue = personalMix ?: remember(recent) { listeningMixes(recent).firstOrNull()?.tracks.orEmpty() }
    val visible = remember(shelves, selected) {
        shelves.mapNotNull { shelf ->
            val entries = shelf.items.filter { all || it.kind == selected }.distinctBy { it.kind to it.id }
            if (entries.isEmpty()) null else Shelf(shelf.title, entries)
        }
    }
    val mixEntrance = if (all && pulse) rememberListEntrance("mix", queue.isNotEmpty()) else null
    val recentEntrance = if (all && pulse) rememberListEntrance("recent-cards", showRecent) else null
    val browseEntrance = rememberListEntrance(selected, showRecent || showPlaylists || visible.isNotEmpty())

    PulseSectionButtons(selected) {
        HomeViewport(state, 20.dp) { grid ->
            val recentFirst = grid != null && showRecent && (layout == null || !all)
            item(key = "header") {
                if (grid != null) {
                    val showFilters = !all || ember || layout?.hidden?.contains(HomeSection.Browse) != true
                    LandscapeHomeHeader(onAccount, onSettings, onCustomise, onRecent.takeIf { recentFirst },
                        if (showFilters) filters else emptyList(), if (all) allLabel else selected, onFilter)
                } else if (ember) {
                    HomeBrandHeader(onAccount, onSettings, onCustomise)
                    Text("Discover", Modifier.padding(top = 4.dp, bottom = 9.dp).semantics { heading() },
                        style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                    BrowseFilters(filters, selected, onFilter)
                } else if (classic || spotify || pulse) {
                    HomeBrandHeader(onAccount, onSettings, onCustomise)
                    if (!pulse) Text("Home", Modifier.padding(bottom = 5.dp).semantics { heading() },
                        fontSize = 42.sp, lineHeight = 46.sp, fontFamily = if (classic) FontFamily.SansSerif else null,
                        fontWeight = FontWeight.Bold)
                    if (!all) BrowseFilters(filters, selected, onFilter)
                } else {
                    BrowseHeader("Home", mark = true) {
                        onCustomise?.let { BrowseAction(Icons.Rounded.Tune, "Customise Home", it) }
                        BrowseAction(Icons.Rounded.PersonOutline, "Account", onAccount)
                        BrowseAction(Icons.Rounded.Settings, "Settings", onSettings)
                    }
                    HomeFilters(selected, onFilter)
                }
            }
            val appearance = when {
                pulse -> InterfaceStyle.Pulse
                spotify -> InterfaceStyle.Spotify
                ember -> InterfaceStyle.Ember
                else -> InterfaceStyle.Classic
            }
            if (all) layout?.pinnedPlaylistId?.let { id ->
                playlists.firstOrNull { it.id == id }?.let { pinned ->
                    item(key = "pinned-home-playlist") {
                        HomeSectionHeading("Pinned")
                        EntityRow(pinned.homeItem()) { onPlaylist(pinned) }
                    }
                }
            }
            var nextSlot = 0
            val defaultSections = defaultHomeSections(appearance)
            // The split layout draws its first Discover shelf in the Mix section.
            val splitSpotifyDiscovery = grid == null && all && spotify && (layout == null || layout.order == defaultSections) &&
                layout?.hidden?.contains(HomeSection.Discover) != true && layout?.hidden?.contains(HomeSection.Mix) != true
            val sections = if (!all) listOf(HomeSection.Recent, HomeSection.Playlists, HomeSection.Discover)
                else if (recentFirst) listOf(HomeSection.Recent) + (defaultSections - HomeSection.Recent)
                else if (splitSpotifyDiscovery) defaultSections - HomeSection.Discover + HomeSection.Discover
                else layout?.order ?: defaultSections
            val discoverLink = onDiscover?.takeIf {
                discoveryOnDemand && HomeSection.Discover in sections &&
                    (!all || layout?.hidden?.contains(HomeSection.Discover) != true)
            }
            fun spotifySpotlight() {
                val discovery = visible.firstOrNull()?.items.orEmpty()
                if (discovery.isNotEmpty()) item(key = "spotify-discover") {
                    HomeSectionHeading("Discover", onDiscover)
                    HomeCoverShelf(discovery, onOpen, rounded = 9.dp, entrance = browseEntrance)
                }
            }
            for (section in sections) {
                if (all && layout?.hidden?.contains(section) == true) continue
                when (section) {
                    HomeSection.Mix -> {
                        if (grid != null) {
                            if (pulse && queue.isNotEmpty()) {
                                item(key = "landscape-mix") {
                                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Your mix", Modifier.weight(1f).semantics { heading() },
                                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                                        BrowseButton("Play mix", { onPlayMix(queue) }, icon = Icons.Rounded.PlayArrow)
                                    }
                                }
                                val preview = queue.distinctBy { it.id }.take(grid.columns).map { it.homeItem() }
                                homeCoverRows("mix", grid, preview, { selectedTrack ->
                                    val index = queue.indexOfFirst { it.id == selectedTrack.id }
                                    if (index >= 0) onPlayMix(queue.drop(index) + queue.take(index))
                                }, onMenu, mixEntrance)
                            } else item(key = "landscape-mix") {
                                HomeSectionHeading("Your mix")
                                HomeMixRow(queue, mixLoading, { onPlayMix(queue) }, onRefreshMix, classic = !spotify)
                            }
                            if (artistMixes != null) item(key = "artist-mixes") { artistMixes() }
                            continue
                        }
                        if (splitSpotifyDiscovery) spotifySpotlight()
                        if (all && pulse) item(key = "pulse-mix") {
                            PulseHomeMix(queue, mixLoading, onPlayMix, onRefreshMix, mixEntrance)
                        }
                        if (all && ember) item(key = "ember-mix") {
                            EmberHomeFeature(queue, mixLoading, { onPlayMix(queue) }, onRefreshMix)
                        }
                        if (all && classic) item(key = "classic-mix") {
                            if (showRecent) HomeRule()
                            HomeSectionHeading("Your mix")
                            HomeMixRow(queue, mixLoading, { onPlayMix(queue) }, onRefreshMix, classic = true)
                        }
                        if (spotify) {
                            item(key = "spotify-mix") {
                                HomeRule()
                                HomeSectionHeading("Your mix")
                                HomeMixRow(queue, mixLoading, { onPlayMix(queue) }, onRefreshMix, classic = false)
                            }
                        }
                        if (all && !classic && !spotify && !pulse && !ember) item(key = "mix") {
                            HomeMixFeature(queue, recent.isNotEmpty() || queue.isNotEmpty(), recommended, mixLoading,
                                { onPlayMix(queue) }, onRefreshMix)
                        }
                        if (all && artistMixes != null) item(key = "artist-mixes") { artistMixes() }
                    }
                    HomeSection.Recent -> {
                        if (grid != null) {
                            if (showRecent) {
                                if (!recentFirst) item(key = "recent-title") { HomeSectionHeading("Recently played", onRecent) }
                                homeCoverRows("recent", grid, recent.take(grid.columns * 2).map { it.homeItem() },
                                    { it.track?.let(onPlay) }, onMenu, browseEntrance)
                            }
                            continue
                        }
                        if (all && spotify) {
                            if (recent.isNotEmpty() || playlists.isNotEmpty()) item(key = "spotify-shortcuts") {
                                SpotifyHomeShortcuts(recent, playlists, onPlay, onPlaylist, entrance = browseEntrance)
                            }
                        }
                        if (showRecent && !spotify) {
                            val preview = recent.take(if (pulse && all) 2 else 4)
                            item(key = "recent-title") {
                                HomeSectionHeading(if (classic) "Recently played" else "Continue listening",
                                    if (preview.size < recent.size) onRecent else null)
                            }
                            if (pulse && all) item(key = "pulse-recent") {
                                val featured = remember(queue) { queue.take(3).mapTo(hashSetOf()) { it.id } }
                                val cards = remember(recent, featured) { (recent.filter { it.id !in featured } + recent).distinctBy { it.id }.take(2) }
                                PulseRecentCards(cards, onPlay, onMenu, recentEntrance)
                            } else items(preview, key = { "recent:${it.id}" }) { track ->
                                if (classic) CompositionLocalProvider(LocalFlatHomeRows provides true) { songRow(track) { onPlay(track) } }
                                else songRow(track) { onPlay(track) }
                            }
                            if (!all) nextSlot += preview.size
                        }
                        if (spotify && !all && showRecent) {
                            item(key = "spotify-recent-title") { HomeSectionHeading("Recently played", onRecent) }
                            items(recent.take(4), key = { "recent:${it.id}" }) { track ->
                                songRow(track) { onPlay(track) }
                            }
                        }
                    }
                    HomeSection.Releases -> {
                        if (all && onReleases != null) item(key = "followed-releases-link") {
                            BrowseButton("New releases", onReleases, style = BrowseButtonStyle.Outlined, icon = Icons.Rounded.NewReleases)
                        }
                    }
                    HomeSection.Playlists -> {
                        if (showPlaylists) {
                            item(key = "playlists-heading") {
                                if (classic && grid == null) HomeRule()
                                HomeSectionHeading("Library playlists", if (classic || grid != null) onLibrary else null)
                            }
                            if (grid != null) {
                                val shown = if (all && onLibrary != null) playlists.take(grid.columns * 2) else playlists
                                homeCoverRows("playlist", grid, shown.map { it.homeItem() },
                                    { entry -> playlists.firstOrNull { it.id == entry.id }?.let(onPlaylist) }, onMenu, browseEntrance)
                            } else if (classic) {
                                itemsIndexed(playlists, key = { _, playlist -> "playlist:${playlist.id}" }) { slot, playlist ->
                                    ListEntranceItem(browseEntrance, slot) {
                                        EntityRow(playlist.homeItem()) { onPlaylist(playlist) }
                                    }
                                }
                            } else {
                                val firstSlot = nextSlot
                                nextSlot += playlists.size
                                item(key = "playlists") {
                                    HomeCoverShelf(playlists.map(Playlist::homeItem), { entry ->
                                        playlists.firstOrNull { it.id == entry.id }?.let(onPlaylist)
                                    }, rounded = if (pulse) 23.dp else 9.dp, entrance = browseEntrance, firstSlot = firstSlot)
                                }
                            }
                        }
                    }
                    HomeSection.Browse -> {
                        if (grid == null && all && (classic || spotify || pulse)) item(key = "filters") {
                            HomeSectionHeading("Browse")
                            BrowseFilters(filters, allLabel, onFilter)
                        }
                    }
                    HomeSection.Discover -> {
                        if (grid == null && all && spotify && !splitSpotifyDiscovery) spotifySpotlight()
                        if (discoverLink != null) item(key = "on-demand-discovery") {
                            BrowseButton(if (shelves.isEmpty()) "Load Discover" else "Open Discover",
                                discoverLink, style = BrowseButtonStyle.Outlined)
                        }
                        if (loading) item(key = "loading") { Loading() }
                        if (error != null) item(key = "error") { Empty("Discovery is unavailable", error, "Retry", onRetry) }
                        val catalogue = if (grid == null && all && spotify) visible.drop(1) else visible
                        catalogue.forEachIndexed { index, shelf ->
                            item(key = "heading:$index:${shelf.title}") {
                                val showAll = grid != null && all && spotify && index == 0 && discoverLink == null
                                HomeSectionHeading(shelf.title, onDiscover.takeIf { showAll })
                            }
                            if (grid != null) {
                                homeCoverRows("shelf:$index", grid, shelf.items, onOpen, onMenu, browseEntrance)
                                return@forEachIndexed
                            }
                            val entities = shelf.items.filter { it.track == null }
                            val firstEntitySlot = nextSlot
                            nextSlot += entities.size
                            if (entities.isNotEmpty()) item(key = "entities:$index:${shelf.title}") {
                                HomeCoverShelf(entities, onOpen, rounded = if (pulse) 21.dp else 10.dp,
                                    entrance = browseEntrance, firstSlot = firstEntitySlot)
                            }
                            val songs = shelf.items.filter { it.track != null }
                            nextSlot += songs.size
                            items(songs, key = { "song:$index:${it.kind}:${it.id}" }) { entry ->
                                songRow(requireNotNull(entry.track)) { onOpen(entry) }
                            }
                        }
                    }
                }
            }
            if (discoverLink == null && !loading && error == null && visible.isEmpty() &&
                !showRecent && !showPlaylists && (!all || queue.isEmpty())
            ) {
                item(key = "empty") {
                    Text(if (all) "No discovery recommendations yet." else "No ${selected.lowercase()} to show yet.",
                        Modifier.padding(vertical = 20.dp), color = Muted)
                }
            }
        }
    }
}

@Composable
internal fun HomeBrandHeader(onAccount: () -> Unit, onSettings: () -> Unit, onCustomise: (() -> Unit)? = null) {
    val photo = LocalAuraProfile.current.photo
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Aura", if (photo == null) Modifier.weight(1f) else Modifier, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        if (photo != null) {
            IconButton(onClick = onAccount, modifier = Modifier.size(48.dp)
                .semantics { contentDescription = "Profile" }) { AuraAvatar(photo, Modifier.size(34.dp)) }
            Spacer(Modifier.weight(1f))
        } else HomeHeaderAction(Icons.Outlined.PersonOutline, "Profile", onAccount)
        onCustomise?.let { HomeHeaderAction(Icons.Rounded.Tune, "Customise Home", it) }
        HomeHeaderAction(Icons.Outlined.Settings, "Settings", onSettings)
    }
}

@Composable
private fun HomeHeaderAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    IconButton(onClick, Modifier.size(48.dp).pulseSectionButton().expressivePressMotion(interaction), interactionSource = interaction) {
        Icon(icon, label, Modifier.size(23.dp))
    }
}

@Composable
internal fun HomeSectionHeading(title: String, seeAll: (() -> Unit)? = null) {
    val classic = LocalClassicInterface.current
    Row(Modifier.fillMaxWidth().padding(top = if (classic) 14.dp else 18.dp, bottom = if (classic) 5.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
            fontWeight = if (LocalPulseInterface.current) FontWeight.ExtraBold else FontWeight.Bold)
        seeAll?.let {
            TextButton(onClick = it, modifier = Modifier.semantics { contentDescription = "See all ${title.lowercase()}" },
                colors = ButtonDefaults.textButtonColors(contentColor = homeActionInk())) { SingleLineLabel("See all") }
        }
    }
}
