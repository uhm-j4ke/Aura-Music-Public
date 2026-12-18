package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.ScreenOrientation
import dev.aura.music.analytics.*
import dev.aura.music.data.Playlist
import dev.aura.music.data.Entry
import dev.aura.music.data.PlaylistFolder
import dev.aura.music.data.Track
import dev.aura.music.importing.LyricsParser
import dev.aura.music.offline.OfflineState
import dev.aura.music.offline.SmartDownloadStatus
import dev.aura.music.playback.*
import dev.aura.music.provider.ArtistProfile
import dev.aura.music.provider.CatalogueItem
import dev.aura.music.provider.Shelf
import dev.aura.music.ui.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** S23 Ultra's 1440 × 3088 viewport at half raster size and density, preserving dp dimensions.
 * Offline fixture data, real Compose views. Run :app:testReleaseUnitTest --tests '*S23Screenshots'.
 */
class S23Screenshots {
    private val device = DeviceConfig(screenWidth = 720, screenHeight = 1544, xdpi = 280, ydpi = 280,
        density = Density.create(280), softButtons = false)
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = device,
        theme = "android:Theme.Material.NoActionBar.Fullscreen",
        appCompatEnabled = false, useDeviceResolution = true,
    )

    private val songs = listOf(
        "Everything In Bloom (Extended Studio Recording, Live in Copenhagen)",
        "Amber Skies", "Night Windows", "Daybreak", "Once Around the Sun", "Still Here",
        "Slow Motion", "The Last Bus Home", "Where We Belong", "Afterglow", "A Quiet Light",
        "Moonrise", "Under Water", "Empty Streets", "In The Air", "Northern Lights", "On The Road",
    ).mapIndexed { i, title ->
        Track("id-$i", title, if (i == 0) "Mira Cole, Nova Lane & The North Coast" else "Nova Lane",
            "Album $i", 210000L, "preview:$i")
    }
    private val song = songs.first()
    private val playlists = songs.drop(1).map { Playlist(it.id, it.title, artwork = it.artwork) }
    private val cards = listOf(LibraryCard("liked", "Liked Songs", "160 songs", null, liked = true),
        LibraryCard(OFFLINE_BACKUP_ID, "Offline Backup", "25 songs · ready offline", song.artwork)) +
        songs.map { LibraryCard(it.id, it.title, "17 songs", it.artwork) }
    private val albums = Shelf("Recommended albums", songs.map {
        CatalogueItem("album:${it.id}", it.title, it.artist, it.artwork, "Albums")
    })
    private val mix = PlaylistMix(enabled = true).edit("id-0", "id-1", MixTransition(4, FadeShape.Late))
    private val zone = ZoneId.of("UTC")
    private val week = ListeningWeek(LocalDate.of(2026, 11, 23))
    private val summary = summarizeListening(List(12) { index ->
        val track = songs[index % 4]
        Listen("$index", ListeningTrack(track.id, track.title, track.artist, track.album, track.artwork),
            week.start(zone) + 42000000L + index * 250000L, 180000L)
    }, zone)
    private val cover = playerLook(Color(0xFF433059), listOf(Color(0xFF584484), Color(0xFFD8895A)))

    private var dockTop = 0f
    private var lastSongBottom = Float.MAX_VALUE
    private var songWidth = 0f

    @Test fun browse() = scan(listOf("Home", "Search", "SearchHistory", "Library", "List",
        "Selection", "Local", "Downloads", "Playlist", "Artist", "Album", "Pair", "Transitions", "Bulk", "Folder", "ImportHelp",
        "PairBars", "PairRepeat", "PlaylistEnd", "Flow", "FlowScan", "FlowStreams", "FlowPaused", "FlowPartial", "BeatMatch", "Wheel", "MoreMenu"))
    @Test fun settings() = scan(SettingsPage.entries.map { "Settings-${it.name}" })
    @Test fun settingsPreviews() {
        val pages = listOf("Settings-Interface", "Settings-Player")
        scan(pages)
        paparazzi.unsafeUpdateConfig(deviceConfig = device.copy(orientation = ScreenOrientation.LANDSCAPE))
        scan(pages, landscape = true)
    }

    @Test fun settingsWide() {
        paparazzi.unsafeUpdateConfig(deviceConfig = device.copy(orientation = ScreenOrientation.LANDSCAPE))
        scan(SettingsPage.entries.map { "Settings-${it.name}" }, landscape = true)
    }
    @Test fun settingsLargeText() =
        scan(SettingsPage.entries.map { "Settings-${it.name}" }, large = true)

    @Test fun playback() = scan(listOf("Player", "FullCover", "Video", "Queue", "Timer", "Lyrics") +
        (0..5).map { "Recap$it" })
    @Test fun largeText() = scan(listOf("Home", "Search", "Library", "Selection", "Local", "Playlist", "Pair",
        "Settings-Appearance", "Settings-Dock", "Settings-Background", "Player", "PlaylistEnd", "Flow", "FlowPartial", "FlowStreams", "Queue", "BeatMatch", "Wheel", "MoreMenu"), large = true)

    @Test fun compact() = scan(listOf("Playlist", "Flow", "FlowPartial", "BeatMatch", "Pair", "Queue", "Home",
        "Library", "Search", "Settings-Home", "Wheel", "Settings-Playback", "Settings-Downloads", "Settings-Lyrics", "Selection"), compact = true)

    @Test fun landscape176() {
        paparazzi.unsafeUpdateConfig(deviceConfig = device.copy(orientation = ScreenOrientation.LANDSCAPE))
        scan(listOf("Playlist", "PlaylistEnd", "Library", "Search", "Pair", "PairBars", "Transitions",
            "Settings-Home", "Settings-Appearance", "Settings-Dock", "Settings-Motion", "Settings-Downloads",
            "Settings-Management", "Settings-Playback"), landscape = true)
        scan(listOf("Playlist", "Pair", "Settings-Dock", "Settings-Motion", "Settings-Downloads"), large = true, landscape = true)
    }

    @Test fun landscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = device.copy(orientation = ScreenOrientation.LANDSCAPE))
        scan(listOf("Home", "Search", "SearchHistory", "Library", "List", "Selection", "Local", "Playlist", "HomeSongs"),
            landscape = true)
        scan(listOf("Home", "Search", "Library"), large = true, landscape = true)
    }

    @Test fun landscapeDetails() {
        paparazzi.unsafeUpdateConfig(deviceConfig = device.copy(orientation = ScreenOrientation.LANDSCAPE))
        scan(SettingsPage.entries.map { "Settings-${it.name}" } + listOf(
            "Player", "FullCover", "Queue", "Timer", "Lyrics", "Flow", "Downloads", "MoreMenu",
            "Artist", "Selection", "PairRepeat", "Wheel", "Folder", "Local", "Bulk",
        ), landscape = true)
    }

    @Test fun tablet() {
        for ((w, h) in listOf(600 to 960, 800 to 1280, 1280 to 800, 1600 to 1000, 450 to 900, 740 to 520)) {
            paparazzi.unsafeUpdateConfig(deviceConfig = device.copy(screenWidth = minOf(w, h), screenHeight = maxOf(w, h),
                xdpi = 160, ydpi = 160, density = Density.MEDIUM,
                orientation = if (w > h) ScreenOrientation.LANDSCAPE else ScreenOrientation.PORTRAIT))
            val wide = wideBrowseWindow(w, h)
            val pages = listOf("Home", "Search", "Library")
            scan(pages, landscape = wide, window = w to h)
            if (w == 800 || w == 1280) scan(pages, large = true, landscape = wide, window = w to h)
        }
    }

    private fun scan(pages: List<String>, large: Boolean = false, compact: Boolean = false,
                     landscape: Boolean = false, window: Pair<Int, Int>? = null) {
        val issues = mutableSetOf<String>()
        for (simple in listOf(false, true)) for (style in InterfaceStyle.available) for (page in pages) {
            val mode = if (simple) "Simple" else "Full"
            val name = "${style.name}-$mode-$page" + (if (landscape) "-wide" else "") + if (large) "-large" else if (compact) "-compact" else ""
            val frameName = if (window == null) name else "$name-${window.first}x${window.second}"
            dockTop = 0f
            lastSongBottom = Float.MAX_VALUE
            songWidth = 0f
            var inspected = false
            paparazzi.snapshot(frameName) {
                val view = LocalView.current as RootForTest
                val density = LocalDensity.current
                val config = android.content.res.Configuration(LocalConfiguration.current).apply {
                    if (window != null) {
                        screenWidthDp = window.first
                        screenHeightDp = window.second
                        smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
                        densityDpi = 160
                        orientation = if (screenWidthDp > screenHeightDp) android.content.res.Configuration.ORIENTATION_LANDSCAPE
                            else android.content.res.Configuration.ORIENTATION_PORTRAIT
                    } else if (landscape) {
                        screenWidthDp = 882
                        screenHeightDp = 411
                        orientation = android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    }
                    if (compact) {
                        screenWidthDp = 320
                        screenHeightDp = 686
                        smallestScreenWidthDp = 320
                        densityDpi = 360
                    }
                    fontScale = if (large) 1.5f else if (compact) 1.25f else 1f
                }
                CompositionLocalProvider(
                    LocalConfiguration provides config,
                    LocalLandscapeBrowse provides landscape,
                    LocalTabletBrowse provides tabletWindow(config.screenWidthDp, config.screenHeightDp),
                    LocalDensity provides androidx.compose.ui.unit.Density(
                        if (compact) 2.25f else density.density, config.fontScale),
                ) {
                    Box(Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        if (window != null) assertTrue("Wrong viewport for $frameName: $size",
                            size.width.toInt() == window.first && size.height.toInt() == window.second)
                        else if (landscape) assertTrue("Expected a landscape device", size.width > size.height)
                        inspect(view.semanticsOwner.unmergedRootSemanticsNode, size.width) { issues += "$frameName $it" }
                        inspected = true
                    }) { Fixture(style, simple, page, large) }
                }
            }
            assertTrue("No draw for $name", inspected)
            if (page == "PlaylistEnd") {
                if (lastSongBottom > dockTop + 1) issues += "$name last song behind dock ($lastSongBottom > $dockTop)"
                if (songWidth < 720 * .90f) issues += "$name only $songWidth px for a song row"
            }
        }
        assertTrue(issues.joinToString("\n"), issues.isEmpty())
    }

    /** Ignore off-screen content inside horizontal carousels and intentionally ellipsised titles. */
    private fun inspect(node: SemanticsNode, width: Float, report: (String) -> Unit) {
        val config = node.config
        if (SemanticsProperties.HorizontalScrollAxisRange in config) return
        if (!node.boundsInRoot.isEmpty) {
            val layouts = mutableListOf<TextLayoutResult>()
            config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
            for (result in layouts) {
                if (result.layoutInput.overflow == TextOverflow.Ellipsis) continue
                // Android rounds fractional paragraph widths when placing the text node.
                val overhang = (0 until result.lineCount).maxOfOrNull { i ->
                    result.getLineRight(i) - result.getLineLeft(i) - result.size.width
                } ?: 0f
                if (overhang > 1f) report("text overflow by $overhang px: ${result.layoutInput.text}")
            }
            if (SemanticsActions.OnClick in config) {
                val x = node.positionInRoot.x
                if (x < -1 || x + node.size.width > width + 1) report("button outside viewport: $config")
            }
        }
        // The appearance picker draws a scaled, noninteractive phone preview via clearAndSetSemantics.
        if (!config.isClearingSemantics) node.children.forEach { inspect(it, width, report) }
    }

    @Composable
    private fun Fixture(style: InterfaceStyle, simple: Boolean, page: String, large: Boolean) {
        val pulse = style == InterfaceStyle.Pulse
        val spotify = style == InterfaceStyle.Spotify
        val ember = style == InterfaceStyle.Ember
        val classic = style == InterfaceStyle.Classic
        val prefs = mapOf("interfaceStyle" to style.label, "playerLayout" to style.label,
            "reducedMotion" to "true", SIMPLE_INTERFACE to simple.toString(),
            DOCK_COLOUR to if (large) "FFECBE" else "271F45",
            BUTTON_COLOUR to if (large) "873AE8" else "91EDCE",
            BROWSE_COLOUR to if (large) (if (pulse || classic) "141418" else "FFEFBA") else "")
        val light = usesLightTheme(prefs)
        val custom = parseColour(prefs[BROWSE_COLOUR])
        val look = appInterfaceLook(style, cover, light, false).withBackground(custom)
        val scheme = when (style) {
            InterfaceStyle.Pulse -> pulseColorScheme(look)
            InterfaceStyle.Spotify -> spotifyColorScheme(look)
            InterfaceStyle.Ember -> emberColorScheme(look)
            else -> browsingColorScheme(look)
        }
        val typography = when {
            pulse || spotify -> uniqueTypography()
            classic -> classicBrowsingTypography(Typography())
            else -> Typography()
        }
        val dock = DockColours(parseColour(prefs[DOCK_COLOUR]), parseColour(prefs[BUTTON_COLOUR]))
        MaterialTheme(colorScheme = scheme, typography = typography) {
            CompositionLocalProvider(
                LocalContentColor provides look.foreground, LocalClassicInterface provides classic,
                LocalExpressiveInterface provides (pulse || spotify), LocalUniqueInterface provides (pulse || spotify),
                LocalPulseInterface provides pulse, LocalSpotifyStyle provides spotify, LocalEmberInterface provides ember,
                LocalInterfaceMotion provides false, LocalStaggeredEntrances provides false,
                LocalSimpleInterface provides simple, LocalBrowseColour provides custom, LocalDockColours provides dock,
                LocalSongOutlinePreference provides songOutlinePreference(prefs, style),
                LocalArtworkPreview provides { url, modifier ->
                    val tint = if (url.hashCode() % 2 == 0) Color(0xFFAB472F) else Color(0xFF295684)
                    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFFF6C169), tint, Color(0xFF1C1734)))))
                },
            ) {
                Box(Modifier.fillMaxSize().background(look.background).padding(top = 28.dp, bottom = 20.dp)) {
                    when {
                        page.startsWith("Settings-") -> Settings(SettingsPage.valueOf(page.substringAfter('-')), style, prefs)
                        page.startsWith("Recap") -> WeeklyRecap(summary, week, songs.associate { it.id to 2012 },
                            yearsLoading = false, canLoadYears = false, onLoadYears = {}, onClose = {},
                            initialPage = page.last().digitToInt(), appearance = style, onShare = {})
                        page == "Bulk" -> Surface {
                            PlaylistBulkSheet(songs.mapIndexed { i, track ->
                                Entry(track.id, "playlist", i, track.id, track.title, track.artist)
                            }, playlists, {}, { _, _, _ -> })
                        }
                        page == "ImportHelp" -> Column(Modifier.padding(20.dp)) { SpotifyLinkHelp() }
                        page.startsWith("Flow") -> Surface {
                            val audio = songs.mapIndexed { index, t ->
                                val beat = BeatGrid(118 + index, 125)
                                t.id to FlowFeatures(beat, beat, index, 20 + index * 7)
                            }.toMap()
                            val features = when (page) {
                                "FlowPartial" -> audio.filterKeys { it == "id-1" || it == "id-2" }
                                "FlowStreams" -> emptyMap()
                                else -> audio
                            }
                            val plan = planFlow(songs.map { it.id to it }, features, mix)
                            FlowPanel(if (page == "FlowScan") null else plan,
                                if (page == "FlowPaused") "Turn off Skip crossfade in Low energy usage to play Aura Flow." else null,
                                true, 5, songs.size, song.title, songs.size - features.size, false, null,
                                {}, {}, {}, {}, {})
                        }
                        page == "MoreMenu" -> {
                            val fill = auraMenuSurface()
                            val ink = auraMenuInk()
                            assertTrue("Menu lost the dock colour", fill == dock.background && ink == fill.readableInk())
                            CompositionLocalProvider(LocalDockColours provides DockColours()) {
                                if (custom != null) assertTrue("Menu lost the browsing colour", auraMenuSurface() == custom)
                            }
                            Column(Modifier.fillMaxSize().padding(16.dp)) {
                                Surface(shape = auraMenuShape(), color = fill, contentColor = ink, border = auraMenuBorder()) {
                                    Column {
                                        AuraMenuItem({ Text("Queue playlist") }, {})
                                        AuraMenuItem({ Text("Playlist sampler") }, {})
                                        AuraMenuItem({ Text("Download playlist") }, {})
                                    }
                                }
                                Spacer(Modifier.weight(1f))
                                FloatingPlaybackDock(song, true, 92000, song.duration, "Library",
                                    look.withBackground(dock.background), false, {}, {}, {}, {})
                            }
                        }
                        page == "Wheel" -> Surface(Modifier.padding(12.dp).fillMaxWidth()) {
                            ColourControls("Dock buttons", "873AE8", listOf("873AE8", "1A153B", "6FF7CE"), {}, {}, {})
                        }
                        page == "BeatMatch" -> Surface {
                            val sample = FloatArray(180) { (it * 37 % 79 + 20) / 100f }
                            PairEditor(song, songs[1], MixTransition(bars = 4, bpm = 124, tempoRatio = .96f, beatShiftMs = -57),
                                false, {}, {}, {}, sample to sample.reversedArray())
                        }
                        page == "PairBars" -> Surface {
                            val sample = FloatArray(180) { (it * 37 % 79 + 20) / 100f }
                            PairEditor(song, songs[1], MixTransition(bars = 4, bpm = 132, bass = BassMode.Early,
                                filter = MixFilter.HighPass), false, {}, {}, {}, sample to sample.reversedArray(),
                                playing = true, progress = .45f)
                        }
                        page == "PairRepeat" -> Surface { PairEditor(song, song, MixTransition(), false, {}, {}, {}) }
                        page == "Pair" -> Surface {
                            PairEditor(song, songs[1], mix.transition(song.id, songs[1].id), false, {}, {}, {})
                        }
                        page == "Transitions" -> Surface {
                            TransitionEditor(songs.map { it.id to it }, mix, false, {}, {}, { _, _ -> })
                        }
                        page in listOf("Player", "FullCover", "Video", "Queue", "Timer", "Lyrics") ->
                            Player(page, PlayerLayout.from(style.label), light)
                        else -> {
                            val tab = when {
                                page.startsWith("Home") -> "Home"
                                page.startsWith("Search") || page in listOf("Artist", "Album") -> "Search"
                                else -> "Library"
                            }
                            BrowsingDockLayout(frostLook = null, liveFrost = false, dock = { modifier ->
                                FloatingPlaybackDock(song, true, 92000, song.duration, tab, look.withBackground(dock.background), false,
                                    {}, {}, {}, {}, modifier.onGloballyPositioned { dockTop = it.boundsInRoot().top },
                                    dockSearch = if (page.startsWith("Search"))
                                        DockSearch(if (page == "Search") "Night" else "", "Blend", {}, {}) else null,
                                    pill = large, layout = if (large || (LocalTabletBrowse.current && simple)) DockLayout.Split else DockLayout.Unified,
                                    controlsStyle = playerControlsStyle(prefs, false))
                            }) { Browse(page) }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Browse(page: String) {
        when (page) {
            "Home", "HomeSongs" -> HomeContent(songs, listOf(albums), if (page == "Home") "All" else "Songs", false, null, playlists = playlists,
                personalMix = songs, onCustomise = {}, onDiscover = {}, onReleases = {}, onLibrary = {})
            "Search", "SearchHistory" -> {
                val wide = LocalLandscapeBrowse.current
                val columns = searchColumns()
                val count = if (LocalTabletBrowse.current) songs.size else if (wide) 7 else 3
                LazyColumn(contentPadding = searchPagePadding()) {
                    val results = page == "Search"
                    item { SearchHeader(if (results) "Night" else "", "Blend", {}, {}, {}, includeDeviceSearch = true,
                        firstSection = if (wide && results) "Songs" else null,
                        suggestions = if (wide && results) listOf("Night swim", "Night shift") else emptyList()) }
                    if (results) {
                        if (!wide) item { SearchSectionHeading("Songs") {} }
                        searchRows(songs.take(count), columns, { it.id }) { _, track -> SongRow(track, searchTreatment = true) }
                        item { SearchSectionHeading("Albums") {} }
                        searchRows(albums.items.take(3), columns, { it.id }) { _, album -> EntityRow(album) {} }
                    } else item { RecentSearches(songs.map { it.title }, {}, {}, {}) }
                }
            }
            "Library", "List", "Selection", "Local", "Folder" -> LibraryCollection(
                cards, if (page == "Local") "Local audio" else "Playlists", "",
                onSection = {}, onQuery = {}, onOpen = {}, onAdd = {}, onDownloads = {}, onSmartPlaylists = {},
                accountName = "Alexandra Rivers", onSettings = {}, onAccount = {}, onSelect = {},
                playlistView = if (page == "List") SpotifyPlaylistView.List else SpotifyPlaylistView.Grid,
                playlistContent = {
                    val folder = PlaylistFolder("folder", song.title)
                    if (page == "Folder") item { OpenLibraryFolder(folder, {}, {}, {}) }
                    else if (page == "List") item { LibraryFolderRow(folder, 4, {}) }
                },
                selection = if (page == "Selection") LibrarySelection(setOf(song.id), {}, {}, {}, {}, "Pin", {}, {}) else null,
            ) {
                item { LocalAudioControls(true, false, LocalGrouping.Songs, {}, {}, {}, {}, {}) }
                items(songs.size) { SongRow(songs[it]) }
            }
            "Downloads" -> DownloadsList(
                listOf(OfflineState(song.id, "Downloaded", 100f, 4000000),
                    OfflineState(songs[1].id, "Downloading", 34f, 300000),
                    OfflineState(songs[2].id, "Failed", 4f, 120000, "Download interrupted. Check your connection and retry.")),
                songs, {}, {}, {}, {}, {}, {}, onBackup = {},
            )
            "Playlist", "PlaylistEnd", "Album" -> {
                val playlist = page != "Album"
                val spotify = playlist && LocalSpotifyStyle.current && !LocalSimpleInterface.current
                val controls = MixControls(mix, false, {}, {}, {})
                val playable = songs.map { it.id to it }
                // Only scroll to the last item after the dock has measured its actual clearance.
                if (page == "PlaylistEnd" && LocalDockClearance.current == 0.dp) return
                val state = rememberLazyListState(if (page == "PlaylistEnd") songs.size else 0)
                PlaylistSearchViewport(state, inlineHeader = playlist, toolbar = { reveal ->
                    PlaylistToolbar({}, reveal) {
                        if (playlist && (!spotify || widePlaylist())) Action(Icons.Rounded.Add, "Add songs to playlist") {}
                        BrowseAction(Icons.Rounded.MoreVert, "Manage", {})
                    }
                }) { scroll, _ ->
                    CollectionViewport(scroll, topPadding = 0.dp) {
                        item {
                            if (playlist && widePlaylist()) {
                                WidePlaylistHeader("Late Night Drive", "11 songs", song.artwork, songs.size, controls, {}, {})
                            } else {
                                EntityHero("Late Night Drive", "11 songs", song.artwork)
                                if (spotify) SpotifyPlaylistActions(true, mix, false, {}, {}, {}, {}, {}, download = {})
                                else {
                                    CollectionActions(onPlay = {}, onShuffle = {})
                                    if (playlist) controls.Header()
                                }
                            }
                        }
                        items(songs.size) { index ->
                            val track = songs[index]
                            val measure = if (index == songs.lastIndex) Modifier.onGloballyPositioned {
                                lastSongBottom = it.boundsInRoot().bottom
                                songWidth = it.boundsInRoot().width
                            } else Modifier
                            PlaylistTrackLine(controls, playable, index, playlist) {
                                CompositionLocalProvider(LocalPlaylistPosition provides if (playlist) index + 1 else null) {
                                    SongRow(track, downloaded = index == 1, modifier = measure)
                                }
                            }
                        }
                    }
                }
            }
            "Artist" -> LazyColumn {
                item { ArtistPageHero(ArtistProfile("artist", song.artist, song.artwork, "Artist biography",
                    "24K monthly listeners", emptyList()), true, true, {}, {}, {}) }
                item { Box(Modifier.padding(horizontal = pageInset())) { Heading("Popular") } }
                items(songs.size) { SongRow(songs[it], modifier = Modifier.padding(horizontal = pageInset())) }
            }
        }
    }

    @Composable
    private fun Settings(page: SettingsPage, style: InterfaceStyle, prefs: Map<String, String>) {
        SettingsWindow(page, song.artwork, usesLightTheme(prefs), false, {},
            neutralControls = style == InterfaceStyle.Spotify, appStyle = style, background = appBackground(prefs)) {
            when (it) {
                SettingsPage.Home -> SettingsHub {}
                SettingsPage.Playback -> PlaybackSettings(prefs) { _, _ -> }
                SettingsPage.Lyrics -> LyricsSettings(prefs) { _, _ -> }
                SettingsPage.Sources -> SourcesSettings({}, {}, {})
                SettingsPage.About -> AboutSettings(songs.size, 300)
                SettingsPage.Backup -> BackupSettings(false, {}, {})
                SettingsPage.YouTube -> YouTubeSettings(true, "Mira Cole", "mira@example.com", null, {}, {})
                SettingsPage.Accounts -> {
                    ProfileSettings(AuraProfile("Mira Cole", song.artwork), {}, {}, {})
                    if (!LocalSettingsSplit.current) SettingsLinks(
                        SettingsPage.YouTube to "Mira Cole", SettingsPage.Analytics to null, open = {})
                }
                SettingsPage.AppIcon -> LauncherIconChoices(LauncherIcon.Halo) {}
                SettingsPage.Management -> ManagementSettings(false, {}, {}, {}) {
                    if (!LocalSettingsSplit.current) SettingsLinks(SettingsPage.LowEnergy to "Off", open = {})
                    PlaybackEngineSettings(false, false) {}
                }
                SettingsPage.Downloads -> DownloadSettings(prefs + ("smartDownloads" to "true"),
                    SmartDownloadStatus(enabled = true, usedBytes = 83000000), { _, _ -> }, {}, {})
                SettingsPage.LowEnergy -> LowEnergySettings(prefs) { _, _ -> }
                SettingsPage.Analytics -> AnalyticsOverview(summary, 7, "History", {}, {}, {}, week, {},
                    appearance = style, onTrends = {})
                SettingsPage.Appearance, SettingsPage.Theme, SettingsPage.Dock, SettingsPage.Motion, SettingsPage.Background,
                SettingsPage.Interface, SettingsPage.Player -> AppearanceSettings(it, prefs, song, {}, {})
            }
        }
    }

    @Composable
    private fun Player(page: String, layout: PlayerLayout, light: Boolean) {
        val controls = playerControlsStyle(layout, motion = false)
        val full = page == "FullCover"
        val look = playerPresetLook(cover, layout, full, light, controls.classicShroud)
        val state = PlayerViewState(song, true, position = 92000, duration = song.duration, liked = true,
            currentLyric = "The sky holds on to the light", nextLyric = "A quiet moment in the night")
        MaterialTheme(
            colorScheme = when (layout) {
                PlayerLayout.Ember -> emberColorScheme(look)
                PlayerLayout.Spotify -> spotifyColorScheme(look)
                else -> MaterialTheme.colorScheme
            },
            typography = if (layout.usesUniqueLayout || layout == PlayerLayout.Spotify)
                uniqueTypography() else MaterialTheme.typography,
        ) {
            PlayerInterface(controls, look.foreground) {
                Box(Modifier.fillMaxSize().background(look.background)) {
                    when (page) {
                        "Queue" -> Box(Modifier.padding(16.dp)) {
                            UpcomingQueuePanel(QueueEntry("current", song), songs.drop(1).map { QueueEntry(it.id, it) },
                                false, 0, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, infinite = true, onInfinite = {},
                                priorityIds = if (layout == PlayerLayout.Ember || layout == PlayerLayout.Spotify)
                                    songs.drop(1).take(2).map { it.id }.toSet() else emptySet())
                        }
                        "Timer" -> SleepTimerPanel(15) {}
                        "Video" -> {
                            Box(Modifier.fillMaxSize().padding(top = musicVideoHeaderHeight)) {
                                PlayerMainScreen(state, look, PlayerActions(), motion = false, showHeader = false,
                                    video = { PortraitVideoFrame(true, {}) {
                                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(cover.accents)))
                                    } })
                            }
                            MusicVideoPlayerHeader(true, {}, {}, {}, {})
                        }
                        "Lyrics" -> Column(Modifier.fillMaxSize().padding(16.dp)) {
                            PlayerMetadata(state, PlayerActions())
                            val lines = LyricsParser.parse("[00:12.00]The sky holds on to the light\n" +
                                "[00:16.00]A quiet moment in the night\n[00:22.00]The last bus takes us home")
                            AdaptiveLyricsLayout(
                                lyrics = { modifier -> Box(modifier) {
                                    LyricsPanel(lines, 17000, "LRCLIB", look.foreground, true, false)
                                } },
                                timing = { LyricTimingControls(0, look.foreground, {}, {}, {}) },
                                controls = { TransportRow(state, PlayerActions()) },
                            )
                        }
                        else -> {
                            if (full) ArtworkBackdrop(look, false, artwork = song.artwork, fullScreenCover = true)
                            PlayerMainScreen(state, look, PlayerActions(), motion = false, fullScreenCover = full)
                        }
                    }
                }
            }
        }
    }
}
