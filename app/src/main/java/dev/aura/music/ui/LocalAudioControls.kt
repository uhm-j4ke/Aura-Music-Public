package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
    ChoiceRow(if (folderSelected || scanning) 3 else 2) { compact ->
        BrowseButton(if (folderSelected) "Folder" else "Pick folder", onChooseFolder, Modifier.weight(1f),
            enabled = !scanning, compact = true)
        if (scanning) BrowseButton("Cancel", onCancel, Modifier.weight(1f),
            style = BrowseButtonStyle.Outlined, compact = true)
        else if (folderSelected) BrowseButton("Rescan", onRescan, Modifier.weight(1f),
            style = BrowseButtonStyle.Tonal, compact = true)
        BrowseButton("Pick files", onChooseFiles, Modifier.weight(1f), style = BrowseButtonStyle.Tonal,
            enabled = !scanning, icon = Icons.Rounded.AudioFile.takeUnless { compact }, compact = true)
    }
    if (scanning) AuraProgressBar(Modifier.fillMaxWidth())
    BrowseFilters(LocalGrouping.entries.map { it.label }, grouping.label) { label ->
        LocalGrouping.entries.firstOrNull { it.label == label }?.let(onGrouping)
    }
}
