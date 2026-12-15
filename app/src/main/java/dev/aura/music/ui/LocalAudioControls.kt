package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Track

internal enum class LocalGrouping(val label: String) {
    Songs("Songs"), Artists("Artists"), Albums("Albums"), Folders("Folders")
}

internal fun localAudioGroups(tracks: List<Track>, grouping: LocalGrouping, folders: Map<String, String>): Map<String, List<Track>> {
    if (grouping == LocalGrouping.Songs) return emptyMap()
    return tracks.groupBy { track ->
        when (grouping) {
            LocalGrouping.Artists -> track.artist.ifBlank { "Unknown artist" }
            LocalGrouping.Albums -> track.album.ifBlank { "Unknown album" }
            LocalGrouping.Folders -> folders[track.id] ?: "Individual files"
            LocalGrouping.Songs -> "Songs"
        }
    }.toList().sortedBy { (label, _) -> label.lowercase() }.toMap()
}

@Composable
internal fun LocalAudioControls(
    folderSelected: Boolean, scanning: Boolean, grouping: LocalGrouping,
    onChooseFolder: () -> Unit, onChooseFiles: () -> Unit, onRescan: () -> Unit,
    onCancel: () -> Unit, onGrouping: (LocalGrouping) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            ActionSelector("Group by", grouping.label, LocalGrouping.entries.map { it.label }) { label ->
                onGrouping(LocalGrouping.entries.first { it.label == label })
            }
        }
        if (scanning) TextButton(onClick = onCancel) { Text("Cancel scan") }
        else Box {
            BrowseAction(Icons.Rounded.FolderOpen, "Manage local audio", { menu = true })
            AuraPopup(menu, { menu = false }) {
                AuraMenuItem(text = { Text("Choose folder") }, onClick = { menu = false; onChooseFolder() })
                AuraMenuItem(text = { Text("Add files") }, onClick = { menu = false; onChooseFiles() })
                if (folderSelected) AuraMenuItem(text = { Text("Rescan folder") }, onClick = { menu = false; onRescan() })
            }
        }
    }
    if (scanning) AuraProgressBar(Modifier.fillMaxWidth())
}
