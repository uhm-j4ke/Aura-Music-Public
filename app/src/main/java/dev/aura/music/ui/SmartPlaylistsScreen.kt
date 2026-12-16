package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.playback.playlistMixKey
import dev.aura.music.data.*
import dev.aura.music.offline.completedDownloadTrackIds
import java.util.UUID
import kotlinx.coroutines.delay

internal const val SMART_PLAYLISTS_ROUTE = "smart-playlists"
internal const val SMART_PLAYLIST_ROUTE = "smart-playlist:"

@Composable
internal fun SmartPlaylistsScreen(
    vm: MainViewModel, requestedId: String?, state: LazyListState, onBack: () -> Unit,
    onOpen: (String) -> Unit, onMenu: (Track) -> Unit,
) {
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val definitions = remember(prefs[SMART_PLAYLISTS]) { smartPlaylists(prefs[SMART_PLAYLISTS]) }
    val rule = definitions.firstOrNull { it.id == requestedId }
    var editing by rememberSaveable(requestedId) { mutableStateOf(false) }
    var deleting by rememberSaveable(requestedId) { mutableStateOf(false) }
    val results = if (rule == null) emptyList() else smartPlaylistResults(vm, rule, prefs)
    val tracks = results.orEmpty()
    val rows = remember(tracks) { tracks.map { it.id to it } }
    val mixId = "smart:${rule?.id}"
    val mix = rememberMixControls(vm, mixId, rows)
    CollectionViewport(state) {
        item(key = "smart-header") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                if (requestedId == null && definitions.isNotEmpty()) BrowseAction(Icons.Rounded.Add, "New smart playlist", { editing = true })
                else if (rule != null) BrowseAction(Icons.Rounded.Edit, "Edit smart playlist", { editing = true })
            }
            when {
                rule != null -> {
                    EntityHero(rule.title, "${rule.source.label} · ${rule.rule.label}", tracks.firstOrNull()?.artwork)
                    if (results != null) Text(if (tracks.size == 1) "1 matching song" else "${tracks.size} matching songs")
                    CollectionActions(tracks.isNotEmpty(), onPlay = { vm.playPlaylist(mixId, rows, 0) },
                        onShuffle = { vm.playPlaylist(mixId, rows.shuffled(), 0) }) {}
                    if (rows.size > 1) mix.Header()
                }
                requestedId == null -> Heading("Smart playlists")
            }
        }
        when {
            rule != null -> {
                if (results == null) item { Loading() }
                else if (tracks.isEmpty()) item { Empty("No matching songs", "Try a different source or playback rule.") }
                itemsIndexed(tracks, key = { _, song -> song.id }) { index, song ->
                    Column {
                        CompositionLocalProvider(LocalPlaylistPosition provides (index + 1)) {
                            TrackRow(song, vm, onMenu, onPlay = { vm.playPlaylist(mixId, rows, index) })
                        }
                        mix.Link(rows, index)
                    }
                }
            }
            requestedId != null -> item { Empty("Smart playlist unavailable", "Go back to your saved smart playlists.", "Back", onBack) }
            definitions.isEmpty() -> item {
                Empty("Build your first smart playlist", "Try Liked Songs you haven’t played in 30 days or downloaded songs you repeat.",
                    "Create smart playlist") { editing = true }
            }
            else -> items(definitions, key = SmartPlaylist::id) { saved ->
                EntityRow(dev.aura.music.provider.CatalogueItem(saved.id, saved.title,
                    "${saved.source.label} · ${saved.rule.label}", null, "Playlists")) { onOpen(saved.id) }
            }
        }
    }
    if (editing && (requestedId == null || rule != null)) SmartPlaylistEditor(rule, close = { editing = false },
        save = { updated ->
            vm.task {
                vm.graph.preferences.updateSmartPlaylists { list ->
                    if (rule == null) list.filterNot { it.id == updated.id } + updated
                    else list.map { if (it.id == updated.id) updated else it }
                }
                editing = false
            }
        }, delete = rule?.let { { editing = false; deleting = true } })
    if (deleting && rule != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete smart playlist?") },
        text = { Text("This removes the saved rule. Your music stays in the library.") },
        confirmButton = {
            TextButton(onClick = {
                vm.task {
                    vm.graph.preferences.updateSmartPlaylists { list -> list.filterNot { it.id == rule.id } }
                    vm.graph.preferences.set(playlistMixKey(mixId), "")
                    deleting = false
                    onBack()
                }
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
private fun smartPlaylistResults(vm: MainViewModel, rule: SmartPlaylist, prefs: Map<String, String>): List<Track>? {
    val library by vm.tracks.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val entries by vm.entries.collectAsStateWithLifecycle()
    val offline by vm.downloads.collectAsStateWithLifecycle()
    val downloaded = remember(offline) { completedDownloadTrackIds(offline) }
    val visible = LocalNavigationActive.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(visible, rule) {
        if (!visible || rule.rule.days == null) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000)
        }
    }
    val result by produceState<List<Track>?>(null, library, saved, entries, downloaded, prefs, now, rule) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            smartPlaylistTracks(rule, library, saved, entries, downloaded, prefs, now)
        }
    }
    return result
}

@Composable
private fun SmartPlaylistEditor(
    current: SmartPlaylist?, close: () -> Unit, save: (SmartPlaylist) -> Unit, delete: (() -> Unit)?,
) {
    var title by rememberSaveable(current) { mutableStateOf(current?.title.orEmpty()) }
    var source by rememberSaveable(current) { mutableStateOf(current?.source?.name ?: SmartSource.Library.name) }
    var rule by rememberSaveable(current) { mutableStateOf(current?.rule?.name ?: SmartRule.Month.name) }
    val id = remember(current?.id) { current?.id ?: UUID.randomUUID().toString() }
    var saving by remember { mutableStateOf(false) }
    val window = rememberChildGlassWindow()
    AlertDialog(
        modifier = Modifier.recordGlassWindow(window),
        onDismissRequest = close,
        title = { Text(if (current == null) "New smart playlist" else "Edit smart playlist") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it.take(80) }, label = { Text("Playlist name") }, singleLine = true)
                CompositionLocalProvider(LocalGlassWindow provides window) {
                    OptionMenu("Song source", SmartSource.valueOf(source).label, SmartSource.entries.map { it.label }) {
                        source = SmartSource.entries.first { choice -> choice.label == it }.name
                    }
                    OptionMenu("Listening rule", SmartRule.valueOf(rule).label, SmartRule.entries.map { it.label }) {
                        rule = SmartRule.entries.first { choice -> choice.label == it }.name
                    }
                }
                if (delete != null) TextButton(onClick = delete) { Text("Delete smart playlist") }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && !saving, onClick = {
                saving = true
                save(SmartPlaylist(id, title.trim(),
                    SmartSource.valueOf(source), SmartRule.valueOf(rule)))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
    )
}

@Composable
internal fun OptionMenu(label: String, selected: String, options: List<String>, onChoose: (String) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        ActionSelector(label, selected.ifEmpty { "Choose" }, options, onChoose)
    }
}
