@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.aura.music.ui

import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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

internal const val NOTIFICATIONS_ASKED = "notificationPermissionAsked"

internal fun shouldAskNotifications(api: Int, granted: Boolean, prefs: Map<String, String>): Boolean =
    api >= 33 && !granted && prefs[NOTIFICATIONS_ASKED] != "true"

private data class TrackOptions(val track: Track, val entry: Entry? = null)

@Composable
fun Aura(vm: MainViewModel) {
    val snapshot by vm.graph.loadedPreferences.collectAsStateWithLifecycle()
    val prefs = snapshot.orEmpty()
    val ultraPower = snapshot?.let(::ultraLowPowerEnabled)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(vm, lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> vm.setUiActive(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
        lifecycle.addObserver(observer)
        vm.setUiActive(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        onDispose { lifecycle.removeObserver(observer); vm.setUiActive(false) }
    }
    val light = usesLightTheme(prefs)
    val history = rememberSaveable(saver = TabHistory.Saver) { TabHistory() }
    val screens = rememberSaveableStateHolder()
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    var settingsStack by rememberSaveable { mutableStateOf(arrayListOf(SettingsPage.Home.name)) }
    if (ultraPower != false) {
        if (ultraPower == true) {
            UltraPowerAura(vm, prefs, settingsPage != null,
                onOpenSettings = {
                    settingsStack = arrayListOf(SettingsPage.Management.name)
                    settingsPage = SettingsPage.Management.title
                }, onCloseSettings = { settingsPage = null })
        } else Box(Modifier.fillMaxSize().background(if (light) Color(0xFFFAFAFA) else Ink))
        return
    }
    MaterialTheme(
        colorScheme =
            if (light)
                lightColorScheme(
                    primary = Color.Black,
                    onPrimary = Color.White,
                    background = Color(0xFFFAFAFA),
                    surface = Color.White,
                    onSurface = Color.Black,
                    onBackground = Color.Black,
                )
            else
                darkColorScheme(
                    primary = Color.White,
                    onPrimary = Color.Black,
                    background = Ink,
                    surface = Panel,
                    secondary = Color.LightGray,
                )
    ) {
        val snack = remember { SnackbarHostState() }
        val tab = history.selected
        var fullscreen by rememberSaveable { mutableStateOf(false) }
        val motion = rememberAppMotion(
            prefs["reducedMotion"] == "true", prefs["effects"] == "Lite",
            lowEnergyOptionEnabled(prefs, LOW_ENERGY_VISUALS),
        )
        val animationAllowed = motion.interactive
        LaunchedEffect(vm.current?.id) { if (vm.current == null) fullscreen = false }
        val solidBlack = prefs[SOLID_BLACK_BACKGROUND] == "true"
        val coverLook = rememberPlayerLook(vm.current?.artwork.takeIf { !solidBlack || fullscreen })
        val controlShapeSeed=rememberSaveable{kotlin.random.Random.nextInt()}
        val interfaceStyle = InterfaceStyle.from(prefs["interfaceStyle"])
        val spotify = interfaceStyle == InterfaceStyle.Spotify
        val pulse = interfaceStyle == InterfaceStyle.Pulse
        val ember = interfaceStyle == InterfaceStyle.Ember
        val unique = pulse || interfaceStyle == InterfaceStyle.Unique || spotify
        val expressive = interfaceStyle != InterfaceStyle.Classic && !ember
        val custom = parseColour(prefs[BROWSE_COLOUR])
        val dock = DockColours(parseColour(prefs[DOCK_COLOUR]), parseColour(prefs[BUTTON_COLOUR]))
        val backgroundMode = if (custom != null) AppBackground.Solid else appBackground(prefs, interfaceStyle)
        val hasArtwork = vm.current?.artwork != null
        val interfaceLook = remember(interfaceStyle, hasArtwork, coverLook, light, solidBlack) {
            appInterfaceLook(interfaceStyle, coverLook.takeIf { hasArtwork }, light, solidBlack)
        }.withBackground(custom)
        val interfaceScheme = remember(interfaceLook, interfaceStyle) {
            when (interfaceStyle) {
                InterfaceStyle.Spotify -> spotifyColorScheme(interfaceLook)
                InterfaceStyle.Pulse -> pulseColorScheme(interfaceLook)
                InterfaceStyle.Ember -> emberColorScheme(interfaceLook)
                else -> browsingColorScheme(interfaceLook)
            }
        }
        LaunchedEffect(Unit) { vm.graph.preferences.migratePlayerAppearance() }
        val nowPlayingVisible = fullscreen && settingsPage == null
        LaunchedEffect(vm, nowPlayingVisible) { vm.setNowPlayingVisible(nowPlayingVisible) }
        val homeVisible = settingsPage == null && !fullscreen && tab == "Home" &&
            history.page.route in listOf(null, HOME_RECENT_ROUTE, HOME_DISCOVER_ROUTE)
        DisposableEffect(vm, homeVisible) {
            vm.setHomeVisible(homeVisible)
            onDispose { vm.setHomeVisible(false) }
        }
        // The page stack belongs to the settings session. A theme or style change can rebuild its content.
        fun openSettings(page: SettingsPage) {
            settingsStack = arrayListOf(page.name)
            settingsPage = page.title
        }
        val playerLayout = PlayerLayout.from(prefs["playerLayout"])
        val motionStyle = MotionStyle.from(prefs[MOTION_STYLE])
        val fullCover = playerBackdropMode(prefs).fullCover
        val classicShroud = ClassicShroud.from(prefs[ClassicShroud.preferenceKey])
        val classicFullCover = settingsPage == null && fullscreen && playerLayout == PlayerLayout.Classic && fullCover
        val lightSystemBars = when {
            settingsPage != null -> interfaceLook.foreground == Color.Black
            fullscreen -> playerPresetLook(coverLook, playerLayout, fullCover, playerUsesLightTheme(prefs), classicShroud).foreground == Color.Black
            else -> interfaceLook.foreground == Color.Black
        }
        SystemBarAppearance(light = lightSystemBars && !classicFullCover, lightNavigation = lightSystemBars)
        var import by rememberSaveable { mutableStateOf(false) }
        var trackOptions by remember { mutableStateOf<TrackOptions?>(null) }
        var mixFeedbackTrack by remember { mutableStateOf<Track?>(null) }
        var shareArtworkTrack by remember { mutableStateOf<Track?>(null) }
        var addTrack by remember { mutableStateOf<Track?>(null) }
        var create by remember { mutableStateOf(false) }
        var sourceDialog by remember { mutableStateOf(false) }
        var editName by remember { mutableStateOf<Playlist?>(null) }
        var delete by remember { mutableStateOf<Playlist?>(null) }
        var artworkTarget by remember { mutableStateOf<Playlist?>(null) }
        val tracks by vm.tracks.collectAsStateWithLifecycle()
        val saved by vm.saved.collectAsStateWithLifecycle()
        val playlists by vm.playlists.collectAsStateWithLifecycle()
        val entries by vm.entries.collectAsStateWithLifecycle()
        val downloads by vm.downloads.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val localPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
            vm.openLocalFiles(it)
        }
        val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) {
            it?.let { tree -> vm.scanMusicFolder(tree, grantAccess = true) }
        }
        val artworkPicker =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION,
                        )
                    }
                    artworkTarget?.let { vm.artwork(it, uri.toString()) }
                }
            }
        val notificationPermission =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= 33 && prefs[NOTIFICATIONS_ASKED] != "true") {
                val permission = android.Manifest.permission.POST_NOTIFICATIONS
                val granted = context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
                // Returning from Ultra low power or rotating must not repeat a declined request.
                vm.set(NOTIFICATIONS_ASKED, "true")
                if (shouldAskNotifications(Build.VERSION.SDK_INT, granted, prefs)) notificationPermission.launch(permission)
            }
        }
        LaunchedEffect(vm) {
            vm.notices.collect { n ->
                val result =
                    snack.showSnackbar(
                        n.text,
                        if (n.undo != null) "Undo" else null,
                        duration = SnackbarDuration.Short,
                    )
                if (result == SnackbarResult.ActionPerformed) n.undo?.invoke()
            }
        }
        LaunchedEffect(vm.sharedImportText) { if (vm.sharedImportText != null) import = true }
        fun removePage(page: TabPage) {
            screens.removeState(page.stateKey)
            vm.closeBrowsingPage(page.route)
        }
        fun reset(tab: String) {
            history.reset(tab).forEach(::removePage)
        }
        fun goBack(tab: String) {
            history.back(tab)?.let(::removePage)
        }
        fun openCatalogue(tab: String, item: CatalogueItem) {
            val track = item.track
            if (track != null && item.kind != "Artists") {
                vm.play(track)
                return
            }
            val route = "catalogue:${java.util.UUID.randomUUID()}"
            vm.openCataloguePage(route, item)
            history.open(tab, route)
        }
        fun showPlaylist(id: String, tab: String = "Library") {
            settingsPage = null
            history.select(tab)
            history.open(tab, "playlist:$id")
        }
        val currentPage = history.page
        val activePlaylistId = currentPage.route?.takeIf { it.startsWith("playlist:") }?.substringAfter(':')
        val routeMissing = remember(activePlaylistId, playlists) {
            activePlaylistId != null && playlists.none { it.id == activePlaylistId }
        }
        LaunchedEffect(currentPage, routeMissing) {
            val route = currentPage.route ?: return@LaunchedEffect
            val missing = when {
                route.startsWith("catalogue:") -> vm.browsingPage(route) == null
                routeMissing -> vm.dao.findPlaylist(route.substringAfter(':')) == null
                else -> false
            }
            if (missing && history.page == currentPage) goBack(currentPage.tab)
        }
        val profile = remember(prefs[AURA_USERNAME], prefs[AURA_PROFILE_PHOTO]) {
            AuraProfile(auraUsername(prefs[AURA_USERNAME].orEmpty()), prefs[AURA_PROFILE_PHOTO]?.takeIf(String::isNotBlank))
        }
        val glass = rememberGlassWindow(glassEnabled(prefs, motion.dockFrost), interfaceLook)
        CompositionLocalProvider(
            LocalGlassWindow provides glass,
            LocalAuraProfile provides profile,
            LocalSimpleInterface provides (prefs[SIMPLE_INTERFACE] == "true"),
            LocalBrowseColour provides custom,
            LocalDockColours provides dock,
            LocalClassicInterface provides (interfaceStyle == InterfaceStyle.Classic),
            LocalExpressiveInterface provides expressive,
            LocalUniqueInterface provides unique,
            LocalSpotifyStyle provides spotify,
            LocalEmberInterface provides ember,
            LocalBrowsingBackground provides backgroundMode,
            LocalSongOutlinePreference provides songOutlinePreference(prefs, interfaceStyle),
            LocalAppMotion provides motion,
            LocalMotionStyle provides motionStyle,
            LocalStaggeredEntrances provides (prefs[STAGGERED_ENTRANCES] != "false"),
            LocalScrollStaggeredEntrances provides scrollStaggerEnabled(prefs),
            LocalInterfaceMotion provides animationAllowed,
            LocalPredictedSwipe provides (prefs[PREDICTED_SWIPE] != "false"),
            LocalSolidBlackBackground provides solidBlack,
            LocalControlShapeSeed provides controlShapeSeed,
        ) {
        MaterialTheme(
            colorScheme=if(spotify || pulse || ember)interfaceScheme else MaterialTheme.colorScheme,
            typography = when {
                unique -> uniqueTypography()
                interfaceStyle == InterfaceStyle.Classic -> classicBrowsingTypography(MaterialTheme.typography)
                else -> MaterialTheme.typography
            },
        ) {
        Box(Modifier.fillMaxSize().recordGlassWindow(glass)) {
            PlaybackRecoveryDialog(vm.graph)
            val shell = when {
                settingsPage != null -> "settings:$settingsPage"
                fullscreen && vm.current != null -> "player"
                else -> "browsing"
            }
            LaunchedEffect(shell) { if (shell != "player") vm.leaveMusicVideo(returnToMusic = true) }
            val playerVisible = fullscreen && vm.current != null
            val shellBackTarget = when {
                settingsPage != null && playerVisible -> "player"
                shell != "browsing" -> "browsing"
                else -> null
            }
            val closePlayer = {
                vm.leaveMusicVideo(returnToMusic = true)
                fullscreen = false
                screens.removeState("now-playing")
            }
            AuraScreenTransition(
                screen = shell,
                motion = animationAllowed,
                artworkKey = vm.current?.takeIf {
                    playerLayout == PlayerLayout.Classic && !fullCover && !it.artwork.isNullOrBlank()
                }?.id,
                modifier = Modifier.background(interfaceLook.background),
                backTarget = shellBackTarget,
                playerMotion = motionStyle.resolve(playerLayout.motionProfile()),
                onBack = { if (settingsPage != null) settingsPage = null else closePlayer() },
            ) { screen, coverLink ->
            if (screen.startsWith("settings:")) {
                SettingsScreen(
                    vm, onBack = { settingsPage = null },
                    onLocal = { localPicker.launch(arrayOf("audio/*")) },
                    onSource = { sourceDialog = true },
                    stack = settingsStack,
                    onStackChange = { settingsStack = it },
                )
            } else if (screen == "player" && vm.current != null) {
                screens.SaveableStateProvider("now-playing") {
                    NowPlaying(vm, onArtist = { track ->
                        val route = "catalogue:${java.util.UUID.randomUUID()}"
                        vm.openTrackArtistPage(route, track)
                        history.open(history.selected, route)
                        fullscreen = false
                    }, onAppearance = { openSettings(SettingsPage.Player) }, artworkModifier = coverLink, onClose = closePlayer)
                }
            } else if (screen == "browsing") {
                MaterialTheme(colorScheme=interfaceScheme) {
                val config = LocalConfiguration.current
                val tablet = tabletWindow(config.screenWidthDp, config.screenHeightDp)
                val landscape = wideBrowseWindow(config.screenWidthDp, config.screenHeightDp)
                CompositionLocalProvider(LocalContentColor provides interfaceLook.foreground, LocalPulseInterface provides pulse,
                    LocalLandscapeBrowse provides landscape, LocalTabletBrowse provides tablet) {
                Box(Modifier.fillMaxSize()) {
                BrowsingDockLayout(
                    frostLook = interfaceLook.takeIf { dock.background == null || glass != null },
                    liveFrost = motion.dockFrost && liveDockBlurSupported(),
                    vibrantFrost = prefs[VIBRANT_DOCK_BLUR] == "true",
                    backdrop = {
                        AppBackgroundSurface(interfaceLook, backgroundMode, vm.current?.artwork, motion.artwork, solidBlack)
                    },
                    dock = { dockModifier ->
                        FloatingPlaybackDock(
                            vm.current,
                            vm.playing,
                            vm.position,
                            vm.duration,
                            tab,
                            interfaceLook.withBackground(dock.background),
                            motion.artwork &&
                                !fullscreen &&
                                vm.playing,
                            onNavigate = { name ->
                                if (name == history.selected) reset(name)
                                else history.select(name)
                            },
                            onOpen = { fullscreen = true },
                            onToggle = vm::toggle,
                            onNext = vm::next,
                            modifier = dockModifier,
                            navigationMotion = animationAllowed,
                            artworkModifier = coverLink,
                            playbackRequested = vm.playbackRequested,
                            controlsStyle = playerControlsStyle(prefs,animationAllowed),
                            layout = effectiveDockLayout(prefs, landscape),
                            rounded = DockStyle.from(prefs).rounded(interfaceStyle),
                            pill = prefs[PILL_PLAYER] == "true",
                            onPrevious = vm::previous,
                            minimise = minimiseDock(prefs, landscape),
                            albumTint = coverLook.accents.firstOrNull().takeIf { hasArtwork && !solidBlack },
                            dockSearch = if (landscape && tab == "Search" && currentPage.route == null)
                                DockSearch(vm.query, vm.filter, { vm.search(it) }, { vm.search(kind = it) }) else null,
                            countdownEnabled = !fullscreen,
                            onProgressVisible = vm::setDockProgressVisible,
                        )
                    },
                ) {
                Scaffold(containerColor=Color.Transparent,snackbarHost={}) { padding ->
                    val direction=LocalLayoutDirection.current
                    Box(Modifier.fillMaxSize().padding(
                        start=padding.calculateStartPadding(direction),end=padding.calculateEndPadding(direction),
                        top=padding.calculateTopPadding())) {
                        NavigationPages(
                            page = currentPage,
                            previous = history.previousPage,
                            onBack = { goBack(currentPage.tab) },
                            motion = animationAllowed,
                            surface = interfaceLook.background,
                            direction = ::browsingPageDirection,
                            dockTabChanged = { from, to -> from.tab != to.tab },
                            modifier = Modifier.fillMaxSize(),
                        ) { destination ->
                            screens.SaveableStateProvider(destination.stateKey) {
                                val buttonSection = if (destination.tab == "Search" && destination.route == null)
                                    destination.stateKey to vm.filter else destination.stateKey
                                val scroll = rememberLazyListState()
                                SongEntrances(buttonSection, isScrolling = { scroll.isScrollInProgress },
                                    bottomOcclusion = LocalDockClearance.current, atBeginning = {
                                        scroll.firstVisibleItemIndex == 0 && scroll.firstVisibleItemScrollOffset == 0
                                    }) {
                                    PulseSectionButtons(buttonSection) {
                                        val route = destination.route
                                        val details = remember(route) { vm.browsingPage(route) }
                                        val destinationPlaylist = if (route?.startsWith("playlist:") == true) {
                                            playlists.firstOrNull { it.id == route.substringAfter(":") }
                                        } else null
                                        val onBack = { goBack(destination.tab) }
                                        val onOpen: (CatalogueItem) -> Unit = { openCatalogue(destination.tab, it) }
                                        when {
                                            destinationPlaylist != null ->
                                                PlaylistScreen(
                                                    vm, destinationPlaylist,
                                                    remember(entries, destinationPlaylist.id) { entries.filter { it.playlistId == destinationPlaylist.id } },
                                                    tracks, scroll, onBack = onBack, onMenu = { track, entry -> trackOptions = TrackOptions(track, entry) },
                                                    onRename = { editName = destinationPlaylist }, onDelete = { delete = destinationPlaylist },
                                                    onArtwork = {
                                                        artworkTarget = destinationPlaylist
                                                        artworkPicker.launch(arrayOf("image/*"))
                                                    },
                                                )
                                            details is BrowsingPage.Artist ->
                                                ArtistScreen(vm, details, scroll, onBack, { trackOptions = TrackOptions(it) }, onOpen)
                                            details is BrowsingPage.Collection ->
                                                CollectionScreen(vm, details, scroll, onBack, { trackOptions = TrackOptions(it) }, onOpen)
                                            route == SMART_PLAYLISTS_ROUTE || route?.startsWith(SMART_PLAYLIST_ROUTE) == true ->
                                                SmartPlaylistsScreen(vm, route.takeIf { it.startsWith(SMART_PLAYLIST_ROUTE) }
                                                    ?.removePrefix(SMART_PLAYLIST_ROUTE), scroll, onBack,
                                                    { id -> history.open(destination.tab, "$SMART_PLAYLIST_ROUTE$id") },
                                                    { trackOptions = TrackOptions(it) })
                                            route == FOLLOWED_RELEASES_ROUTE -> FollowedReleasesScreen(vm, scroll, onBack, onOpen)
                                            route == "downloads" -> LibraryDownloadsScreen(vm, scroll, tracks, downloads,
                                                onBack, onBackup = { history.open(destination.tab, "offline-backup") })
                                            route == "offline-backup" -> OfflineBackupScreen(vm, onBack,
                                                { trackOptions = TrackOptions(it) }, scroll)
                                            destination.tab == "Home" && (route == null || route == HOME_RECENT_ROUTE || route == HOME_DISCOVER_ROUTE) ->
                                                HomeScreen(
                                                    vm, scroll, saved, tracks, playlists,
                                                    onSettings = { openSettings(SettingsPage.Home) },
                                                    onAccount = { openSettings(SettingsPage.Accounts) },
                                                    onMenu = { trackOptions = TrackOptions(it) },
                                                    onPlaylist = { history.open(destination.tab, "playlist:${it.id}") },
                                                    onOpen = onOpen, route = route,
                                                    onRecent = { history.open("Home", HOME_RECENT_ROUTE) },
                                                    onDiscover = { history.open("Home", HOME_DISCOVER_ROUTE) },
                                                    onReleases = { history.open("Home", FOLLOWED_RELEASES_ROUTE) },
                                                    onLibrary = { history.select("Library"); reset("Library") },
                                                    onBack = onBack,
                                                )
                                            route != null -> Loading()
                                            destination.tab == "Search" ->
                                                SearchScreen(vm, scroll, onImport = { import = true }, onMenu = { trackOptions = TrackOptions(it) },
                                                    onOpen = onOpen, onOpenPlaylist = { showPlaylist(it, destination.tab) })
                                            else ->
                                                LibraryScreen(
                                                    vm, scroll, tracks, playlists, downloads,
                                                    onPlaylist = { history.open(destination.tab, "playlist:${it.id}") },
                                                    onCreate = { create = true }, onImport = { import = true },
                                                    onLocal = { localPicker.launch(arrayOf("audio/*")) },
                                                    onFolder = { folderPicker.launch(null) },
                                                    onDownloads = { history.open(destination.tab, "downloads") },
                                                    onOpenBackup = { history.open(destination.tab, "offline-backup") },
                                                    onSmartPlaylists = { history.open(destination.tab, SMART_PLAYLISTS_ROUTE) },
                                                    onMenu = { trackOptions = TrackOptions(it) },
                                                    onSettings = { openSettings(SettingsPage.Home) },
                                                    onAccount = { openSettings(SettingsPage.Accounts) },
                                                    interfaceStyle = interfaceStyle,
                                                )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                }
                }
                }
                }
            }
            }
            SnackbarHost(
                snack,
                Modifier.align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = if (fullscreen) 72.dp else 148.dp),
            )
        }
        CompositionLocalProvider(LocalPulseInterface provides pulse) {
        if (import)
            ImportSheet(
                vm,
                onDismiss = {
                    import = false
                    vm.closeImportSheet()
                },
                onOpen = { id ->
                    showPlaylist(id)
                    import = false
                    vm.closeImportSheet()
                },
            )
        trackOptions?.let { (t, entry) ->
            TrackActionSheet({ trackOptions = null }) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Artwork(t.artwork, 56.dp)
                        Column(Modifier.padding(16.dp).weight(1f)) {
                            SongTitle(t.title, fontWeight = FontWeight.Bold)
                            SingleLineLabel(t.artist, color = Muted)
                        }
                    }
                    ChoiceRow(3, Modifier.padding(bottom = 7.dp)) {
                        BrowseButton("Play", { vm.play(t); trackOptions = null }, Modifier.weight(1f), compact = true)
                        BrowseButton("Queue", { vm.enqueue(t); trackOptions = null }, Modifier.weight(1f),
                            style = BrowseButtonStyle.Tonal, compact = true)
                        BrowseButton("Play next", { vm.enqueue(t, true); trackOptions = null }, Modifier.weight(1f),
                            style = BrowseButtonStyle.Outlined, compact = true)
                    }
                    MenuAction(
                        Icons.Rounded.Favorite,
                        if (vm.liked(t)) "Unlike song" else "Like song",
                    ) {
                        vm.like(t)
                        trackOptions = null
                    }
                    MenuAction(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist") {
                        addTrack = t
                        trackOptions = null
                    }
                    TrackDownloadMenu(vm, t, dismiss = { trackOptions = null }) { icon, label, select ->
                        MenuAction(icon, label, select)
                    }
                    MenuAction(Icons.Rounded.Tune, "Your Mix feedback") {
                        mixFeedbackTrack = t
                        trackOptions = null
                    }
                    MenuAction(Icons.Rounded.Share, "Share artwork") {
                        shareArtworkTrack = t
                        trackOptions = null
                    }
                    val moves = remember(entries, entry) { entry?.let { playlistMoves(entries, it) } }
                    if (entry != null && moves != null) {
                        HorizontalDivider()
                        if (moves.up) MenuAction(Icons.Rounded.KeyboardArrowUp, "Move up in playlist") {
                            vm.moveEntry(entry, -1)
                            trackOptions = null
                        }
                        if (moves.down) MenuAction(Icons.Rounded.KeyboardArrowDown, "Move down in playlist") {
                            vm.moveEntry(entry, 1)
                            trackOptions = null
                        }
                        MenuAction(Icons.Rounded.RemoveCircleOutline, "Remove from playlist") {
                            vm.removeEntry(entry)
                            trackOptions = null
                        }
                    }
                }
            }
        }
        mixFeedbackTrack?.let { MixFeedbackDialog(it, vm) { mixFeedbackTrack = null } }
        shareArtworkTrack?.let { track ->
            ShareCardDialog(track, emptyList(), 0, playerLayout, { shareArtworkTrack = null }) {
                vm.notify("Couldn’t share the image")
            }
        }
        addTrack?.let { t ->
            TrackActionSheet({ addTrack = null }) {
                Column(Modifier.fillMaxWidth().heightIn(max = 550.dp).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add to playlist", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    LazyColumn(Modifier.weight(1f, fill = false)) {
                        if (playlists.isEmpty()) item { Text("There are no playlists yet.", color = Muted) }
                        items(playlists, key = { it.id }) { playlist ->
                            MenuAction(Icons.AutoMirrored.Rounded.QueueMusic, playlist.title) {
                                vm.addToPlaylist(playlist, t)
                                addTrack = null
                            }
                        }
                    }
                    TextButton(onClick = { create = true }) { Text("Create playlist") }
                }
            }
        }
        if (create)
            NameDialog(
                "Create playlist",
                "",
                onDismiss = { create = false },
                extra = {
                    TextButton(
                        onClick = {
                            create = false
                            addTrack = null
                            import = true
                        }
                    ) {
                        Text("Import a Spotify playlist")
                    }
                },
            ) { title ->
                val firstSong = addTrack
                addTrack = null
                create = false
                vm.createPlaylist(title, firstSong) { showPlaylist(it.id) }
            }
        editName?.let { p ->
            NameDialog("Rename playlist", p.title, onDismiss = { editName = null }) {
                vm.rename(p, it)
                editName = null
            }
        }
        delete?.let { p ->
            AuraDialog(
                onDismissRequest = { delete = null },
                title = {
                    Text(
                        if (p.id == LIKED_PLAYLIST_ID) "Clear ${p.title}?" else "Delete ${p.title}?"
                    )
                },
                text = {
                    Text(
                        if (p.id == LIKED_PLAYLIST_ID)
                            "This removes all songs from your liked collection. The audio files and other playlists are kept."
                        else "This removes the local playlist and its entries."
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            vm.delete(p)
                            delete = null
                            if (history.page.route == "playlist:${p.id}") goBack(history.selected)
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = { TextButton(onClick = { delete = null }) { Text("Cancel") } },
            )
        }
        if (sourceDialog) SourceDialog(vm) { sourceDialog = false }
        }
        }
        }
    }
}
