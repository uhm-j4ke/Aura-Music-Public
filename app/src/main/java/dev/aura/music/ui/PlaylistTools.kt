package dev.aura.music.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.QueueEntry
import dev.aura.music.data.*
import dev.aura.music.home.MIX_EXCLUDED_PLAYLIST

internal data class PlaylistMoves(val up: Boolean, val down: Boolean)

// The DAO orders entries by position across all playlists. Gaps are normal after deletion.
internal fun playlistMoves(entries: List<Entry>, target: Entry): PlaylistMoves? {
    var before = false
    var found = false
    for (entry in entries) {
        if (entry.playlistId != target.playlistId) continue
        if (found) return PlaylistMoves(before, true)
        if (entry.id == target.id) found = true else before = true
    }
    return if (found) PlaylistMoves(before, false) else null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistToolsHost(
    playlist: Playlist, entries: List<Entry>, tracks: List<Track>, vm: MainViewModel,
    content: @Composable (@Composable (() -> Unit) -> Unit) -> Unit,
) {
    var tools by rememberSaveable(playlist.id) { mutableStateOf("") }
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val mixKey = MIX_EXCLUDED_PLAYLIST + playlist.id
    val excluded = prefs[mixKey] == "true"
    val duplicates = remember(entries) { duplicatePlaylistEntries(entries) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        it?.let { uri -> vm.exportPlaylist(playlist.id, uri) }
    }
    content { closeMenu ->
        if (playlist.id != LIKED_PLAYLIST_ID && entries.isNotEmpty())
            AuraMenuItem(text = { Text("Select songs") }, onClick = { closeMenu(); tools = "bulk" })
        if (entries.size > 1) AuraMenuItem(text = { Text("Reorder songs") },
            onClick = { closeMenu(); tools = "order" })
        if (entries.isNotEmpty()) AuraMenuItem(text = { Text("Export CSV") }, onClick = {
            closeMenu()
            val name = playlist.title.replace('/', '_').replace('\\', '_').trim().take(80).ifBlank { "Aura playlist" }
            export.launch("$name.csv")
        })
        if (playlist.id != LIKED_PLAYLIST_ID) {
            if (duplicates.isNotEmpty()) AuraMenuItem(text = { Text("Review duplicates") },
                onClick = { closeMenu(); tools = "duplicates" })
            AuraMenuItem(text = { Text(if (excluded) "Include in Your Mix" else "Hide from Your Mix") },
                onClick = { closeMenu(); tools = "mix" })
        }
    }
    if (tools == "mix") AuraDialog(
        onDismissRequest = { tools = "" },
        title = { Text(if (excluded) "Allow songs in Your Mix?" else "Hide songs from Your Mix?") },
        text = { Text(if (excluded) "Songs in this playlist can appear in future mixes, subject to any individual feedback."
            else "Songs in this playlist will be left out of future mixes wherever you play them.") },
        confirmButton = { TextButton(onClick = { vm.set(mixKey, (!excluded).toString()); tools = "" }) {
            Text(if (excluded) "Allow songs" else "Hide songs")
        } },
        dismissButton = { TextButton(onClick = { tools = "" }) { Text("Cancel") } },
    )
    if (tools == "bulk") AuraBottomSheet({ tools = "" }) {
        val destinations by vm.playlists.collectAsStateWithLifecycle()
        PlaylistBulkSheet(entries, destinations.filter { it.id != playlist.id && it.id != LIKED_PLAYLIST_ID },
            done = { tools = "" }, onMove = { ids, destination, first ->
                vm.movePlaylistSongs(playlist.id, ids, destination, first)
                tools = ""
            })
    }
    if (tools == "order" || tools == "duplicates") AuraBottomSheet({ tools = "" }) {
        SongEntrances(tools) {
            if (tools == "order") {
                val byId = remember(tracks) { firstTracksById(tracks) }
                val queue = remember(entries, byId) {
                    entries.sortedBy { it.position }.map { row ->
                        QueueEntry(row.id, row.trackId?.let(byId::get) ?: Track(row.id, row.title, row.artist))
                    }
                }
                PlaylistOrderSheet(queue, onPlace = { id, anchor, after ->
                    vm.placeEntry(playlist.id, id, anchor, after)
                }, done = { tools = "" })
            } else {
                PlaylistDuplicateSheet(duplicates, onRemove = { selected ->
                    vm.removePlaylistDuplicates(playlist.id, selected)
                    tools = ""
                }, close = { tools = "" })
            }
        }
    }
}

@Composable
private fun PlaylistOrderSheet(
    songs: List<QueueEntry>, onPlace: (String, String, Boolean) -> Unit, done: () -> Unit,
) {
    val list = rememberLazyListState()
    Column(Modifier.fillMaxWidth().heightIn(max = 660.dp).padding(20.dp)) {
        BrowseHeader("Reorder songs") { TextButton(onClick = done) { Text("Done") } }
        Text("Drag the handles to move songs.", modifier = Modifier.padding(bottom = 10.dp), color = Muted)
        QueueDragArea(songs, list, onPlace, onDragging = {}, modifier = Modifier.weight(1f)) { display, dragged ->
            LazyColumn(state = list) {
                itemsIndexed(display, key = { _, song -> song.id }) { index, song ->
                    SongEntranceItem(song.id) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).semantics {
                            customActions = buildList {
                                display.getOrNull(index - 1)?.let { before ->
                                    add(CustomAccessibilityAction("Move up") { onPlace(song.id, before.id, false); true })
                                }
                                display.getOrNull(index + 1)?.let { after ->
                                    add(CustomAccessibilityAction("Move down") { onPlace(song.id, after.id, true); true })
                                }
                            }
                        }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (dragged != song.id) {
                                Artwork(song.track.artwork, 48.dp)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    SongTitle(song.track.title)
                                    Text(song.track.artist, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Rounded.DragHandle, "Drag to reorder", Modifier.size(48.dp).padding(12.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistDuplicateSheet(duplicates: List<Entry>, onRemove: (Set<String>) -> Unit, close: () -> Unit) {
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    val visible = duplicates.mapTo(hashSetOf()) { it.id }
    val chosen = selected.filterTo(hashSetOf(), visible::contains)
    Column(Modifier.fillMaxWidth().heightIn(max = 660.dp).padding(20.dp)) {
        BrowseHeader("Review duplicates") { TextButton(onClick = close) { Text("Done") } }
        if (duplicates.isEmpty()) Text("No repeated recordings found.", color = Muted)
        else {
            Text("Choose repeats to remove. The first occurrence stays in the playlist.", color = Muted)
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(duplicates, key = { it.id }) { row ->
                    SongEntranceItem(row.id) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(row.id in chosen, { checked ->
                                selected = ArrayList(selected).apply { if (checked) add(row.id) else remove(row.id) }
                            })
                            Column(Modifier.weight(1f)) {
                                SongTitle(row.title)
                                SingleLineLabel("${row.artist} · Position ${row.position + 1}", color = Muted,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            TextButton(enabled = chosen.isNotEmpty(), onClick = { onRemove(chosen) }) {
                Text(if (chosen.size == 1) "Remove one repeat" else "Remove ${chosen.size} repeats")
            }
        }
    }
}
