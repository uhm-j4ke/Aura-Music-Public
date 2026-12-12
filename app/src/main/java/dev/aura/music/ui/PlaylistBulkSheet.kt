package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Entry
import dev.aura.music.data.Playlist

@Composable
internal fun PlaylistBulkSheet(
    entries: List<Entry>, destinations: List<Playlist>, done: () -> Unit, onMove: (Set<String>, Playlist?, Boolean) -> Unit,
) {
    var selection by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var choosingDestination by rememberSaveable { mutableStateOf(false) }
    val selected = remember(entries, selection) { entries.map { it.id }.intersect(selection.toSet()) }
    Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
        if (choosingDestination) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back to selected songs", { choosingDestination = false })
                Text("Move ${selected.size} selected", style = MaterialTheme.typography.titleLarge)
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                item {
                    BulkMoveAction("Top of this playlist", selected.isNotEmpty()) { onMove(selected, null, true) }
                    BulkMoveAction("Bottom of this playlist", selected.isNotEmpty()) { onMove(selected, null, false) }
                }
                if (destinations.isNotEmpty()) item { HomeSectionHeading("Another playlist") }
                items(destinations, key = { it.id }) { playlist ->
                    BulkMoveAction(playlist.title, selected.isNotEmpty()) { onMove(selected, playlist, false) }
                }
            }
        } else {
            BrowseHeader("Select songs") { TextButton(onClick = done) { Text("Done") } }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SingleLineLabel("${selected.size} selected", Modifier.weight(1f))
                val all = entries.isNotEmpty() && selected.size == entries.size
                TextButton(onClick = { selection = if (all) arrayListOf() else ArrayList(entries.map { it.id }) }) {
                    Text(if (all) "Clear all" else "Select all")
                }
            }
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(entries, key = { it.id }) { entry ->
                    val checked = entry.id in selected
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .toggleable(checked, role = Role.Checkbox, onValueChange = { enabled ->
                            selection = ArrayList(selection).apply { if (enabled) add(entry.id) else remove(entry.id) }
                        }).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked, null, Modifier.padding(horizontal = 12.dp))
                        Column(Modifier.weight(1f)) {
                            SongTitle(entry.title)
                            SingleLineLabel(entry.artist, color = Muted, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            TextButton(onClick = { choosingDestination = true }, enabled = selected.isNotEmpty()) { Text("Move selected") }
        }
    }
}

@Composable
private fun BulkMoveAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        SingleLineLabel(label, Modifier.weight(1f))
    }
}
