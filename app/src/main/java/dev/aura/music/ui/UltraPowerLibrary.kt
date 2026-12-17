package dev.aura.music.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.Entry
import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.offline.completedDownloadTrackIds

internal data class DownloadedPlaylist(val playlist: Playlist, val tracks: List<Track>)

internal fun downloadedPowerPlaylists(
    playlists: List<Playlist>, entries: List<Entry>, tracks: List<Track>, completed: Set<String>,
): List<DownloadedPlaylist> {
    if (completed.isEmpty()) return emptyList()
    val offlineTracks = tracks.filter { it.id in completed }.associateBy(Track::id)
    val grouped = entries.groupBy(Entry::playlistId)
    return playlists.mapNotNull { playlist ->
        val rows = grouped[playlist.id].orEmpty()
        if (rows.isEmpty()) return@mapNotNull null
        val songs = rows.sortedBy(Entry::position).mapNotNull { offlineTracks[it.trackId] }
        if (songs.size == rows.size) DownloadedPlaylist(playlist, songs) else null
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.playlist.title })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UltraPowerAura(
    vm: MainViewModel, preferences: Map<String, String>, management: Boolean,
    onOpenSettings: () -> Unit, onCloseSettings: () -> Unit,
) {
    val appearance = InterfaceStyle.from(preferences["interfaceStyle"])
    val light = usesLightTheme(preferences, appearance)
    val black = preferences[SOLID_BLACK_BACKGROUND] == "true"
    val look = remember(appearance, light, black) { appInterfaceLook(appearance, null, light, black) }
    val scheme = when (appearance) {
        InterfaceStyle.Pulse -> pulseColorScheme(look)
        InterfaceStyle.Spotify -> spotifyColorScheme(look)
        InterfaceStyle.Ember -> emberColorScheme(look)
        else -> browsingColorScheme(look)
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val playerOpen = expanded && !management && vm.current != null
    val notices = remember { SnackbarHostState() }
    LaunchedEffect(vm) {
        vm.notices.collect { notice ->
            val result = notices.showSnackbar(notice.text, if (notice.undo != null) "Undo" else null,
                duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) notice.undo?.invoke()
        }
    }
    DisposableEffect(vm, playerOpen) {
        vm.setNowPlayingVisible(playerOpen)
        onDispose { vm.setNowPlayingVisible(false) }
    }
    SystemBarAppearance(light = look.foreground == Color.Black)
    MaterialTheme(colorScheme = scheme, typography = if (appearance == InterfaceStyle.Classic)
        classicBrowsingTypography(MaterialTheme.typography) else MaterialTheme.typography) {
        CompositionLocalProvider(
            LocalRippleConfiguration provides null,
            LocalContentColor provides look.foreground,
            LocalUltraPower provides true,
            LocalInterfaceMotion provides false,
            LocalPredictedSwipe provides false,
            LocalSongOutlinePreference provides false,
            LocalClassicInterface provides (appearance == InterfaceStyle.Classic),
            LocalPulseInterface provides (appearance == InterfaceStyle.Pulse),
            LocalSpotifyStyle provides (appearance == InterfaceStyle.Spotify),
            LocalEmberInterface provides (appearance == InterfaceStyle.Ember),
        ) {
            Box(Modifier.fillMaxSize().background(look.background)) {
                PlaybackRecoveryDialog(vm.graph, allowDownload = false)
                when {
                    management -> {
                        var stack by rememberSaveable { mutableStateOf(arrayListOf(SettingsPage.Management.name)) }
                        BackHandler {
                            if (stack.size > 1) stack = ArrayList(stack.dropLast(1)) else onCloseSettings()
                        }
                        SettingsScreen(vm, onCloseSettings, {}, {}, stack, { stack = it })
                    }
                    playerOpen -> {
                        BackHandler { expanded = false }
                        UltraPowerPlayer(vm, onBack = { expanded = false })
                    }
                    else -> {
                        val tracks by vm.tracks.collectAsStateWithLifecycle()
                        val downloads by vm.downloads.collectAsStateWithLifecycle()
                        val playlists by vm.playlists.collectAsStateWithLifecycle()
                        val entries by vm.entries.collectAsStateWithLifecycle()
                        val ids = remember(downloads) { completedDownloadTrackIds(downloads) }
                        val available = remember(playlists, entries, tracks, ids) {
                            downloadedPowerPlaylists(playlists, entries, tracks, ids)
                        }
                        val allSongs = remember(downloads, tracks) { offlineBackupTracks(downloads, tracks) }
                        val chosen = available.firstOrNull { it.playlist.id == selected }
                        val songs = if (selected == OFFLINE_BACKUP_ID) allSongs else chosen?.tracks.orEmpty()
                        BackHandler(selected != null) { selected = null }
                        UltraPowerLibrary(available, allSongs.size, selected, chosen?.playlist?.title, songs,
                            open = { selected = it }, onBack = { selected = null }, onSettings = onOpenSettings,
                            onPlay = { vm.playQueue(songs, it, alreadySaved = true) }, miniPlayer = {
                                vm.current?.let { track ->
                                    HorizontalDivider(color = LocalContentColor.current.copy(alpha = .15f))
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).clickable { expanded = true }.padding(vertical = 9.dp)) {
                                            SingleLineLabel(track.title, fontWeight = FontWeight.Bold)
                                            SingleLineLabel(track.artist, style = MaterialTheme.typography.bodySmall)
                                        }
                                        IconButton(vm::toggle) {
                                            Icon(if (vm.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                if (vm.playbackRequested) "Pause" else "Play")
                                        }
                                        IconButton(vm::next) { Icon(Icons.Rounded.SkipNext, "Next track") }
                                    }
                                }
                            })
                    }
                }
                SnackbarHost(notices, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
            }
        }
    }
}

internal val LocalUltraPower = staticCompositionLocalOf { false }

@Composable
internal fun UltraPowerLibrary(
    playlists: List<DownloadedPlaylist>, downloadCount: Int, selected: String?, playlistTitle: String?, songs: List<Track>,
    open: (String) -> Unit, onBack: () -> Unit, onSettings: () -> Unit, onPlay: (Int) -> Unit,
    miniPlayer: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Library") }
            Text(when (selected) {
                null -> "Library"
                OFFLINE_BACKUP_ID -> "Downloaded songs"
                else -> playlistTitle ?: "Playlist"
            }, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            IconButton(onSettings) { Icon(Icons.Rounded.Settings, "Management") }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 9.dp)) {
            if (selected == null) {
                item { Text("Ultra low power", style = MaterialTheme.typography.labelLarge, color = Muted) }
                if (downloadCount > 0) item {
                    UltraLibraryRow("Downloaded songs", downloadSongCount(downloadCount)) { open(OFFLINE_BACKUP_ID) }
                } else item { Text("No completed downloads.", Modifier.padding(vertical = 20.dp), color = Muted) }
                itemsIndexed(playlists, key = { _, item -> item.playlist.id }) { _, item ->
                    UltraLibraryRow(item.playlist.title, downloadSongCount(item.tracks.size)) { open(item.playlist.id) }
                }
            } else {
                if (songs.isEmpty()) item { Text("No completed downloads in this playlist.", Modifier.padding(vertical = 20.dp)) }
                itemsIndexed(songs) { index, track -> UltraLibraryRow(track.title, track.artist) { onPlay(index) } }
            }
        }
        miniPlayer()
    }
}

private fun downloadSongCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

@Composable
private fun UltraLibraryRow(title: String, detail: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.OfflinePin, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) {
            SingleLineLabel(title, fontWeight = FontWeight.SemiBold)
            SingleLineLabel(detail, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun UltraPowerPlayer(vm: MainViewModel, onBack: () -> Unit) {
    val track = vm.current ?: return
    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        IconButton(onBack) { Icon(Icons.Rounded.KeyboardArrowDown, "Close player") }
        SongTitle(track.title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        SingleLineLabel(track.artist, color = Muted)
        CompositionLocalProvider(LocalPlayerControlsStyle provides PlayerControlsStyle(classicSlider = true, motion = false)) {
            ExpressiveSeekBar(vm.position, vm.duration, vm.playing, LocalContentColor.current, vm::seek,
                motion = false, showTotal = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(vm::previous) { Icon(Icons.Rounded.SkipPrevious, "Previous track") }
            FilledIconButton(vm::toggle) {
                Icon(if (vm.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (vm.playbackRequested) "Pause" else "Play")
            }
            IconButton(vm::next) { Icon(Icons.Rounded.SkipNext, "Next track") }
        }
        vm.playbackError?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
