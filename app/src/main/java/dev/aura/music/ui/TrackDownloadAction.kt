package dev.aura.music.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.Track
import dev.aura.music.offline.OfflineState
import dev.aura.music.offline.canDownload

internal enum class TrackDownloadAction(val label: String) {
    Download("Download"),
    Remove("Remove download"),
    Cancel("Cancel download"),
    Retry("Retry download"),
    Resume("Resume download"),
}

internal fun trackDownloadAction(track: Track, status: String?): TrackDownloadAction? = when (status) {
    null -> TrackDownloadAction.Download.takeIf { canDownload(track) }
    "Downloaded" -> TrackDownloadAction.Remove
    "Removing" -> null
    "Failed", "File missing" -> TrackDownloadAction.Retry
    "Paused" -> TrackDownloadAction.Resume
    "Preparing", "Waiting for network", "Downloading", "Smart downloads off",
    "Waiting for smart storage", "Paused in Low energy" -> TrackDownloadAction.Cancel
    else -> null
}

// A bulk download must not restart active transfers or turn existing Smart downloads into manual ones.
internal fun missingDownloads(tracks: List<Track>, downloads: List<OfflineState>): List<Track> {
    val status = downloads.associate { it.id to it.status }
    return tracks.filter { track ->
        canDownload(track) && when (status[track.id]) {
            null, "Failed", "File missing" -> true
            else -> false
        }
    }.distinctBy { it.id }
}

@Composable
internal fun TrackDownloadMenu(
    vm: MainViewModel,
    track: Track,
    dismiss: () -> Unit,
    item: @Composable (ImageVector, String, () -> Unit) -> Unit,
) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val action = trackDownloadAction(track, downloads.firstOrNull { it.id == track.id }?.status) ?: return
    val icon = when (action) {
        TrackDownloadAction.Download -> Icons.Rounded.Download
        TrackDownloadAction.Remove -> Icons.Rounded.RemoveCircleOutline
        TrackDownloadAction.Cancel -> Icons.Rounded.Cancel
        TrackDownloadAction.Retry -> Icons.Rounded.Refresh
        TrackDownloadAction.Resume -> Icons.Rounded.PlayArrow
    }
    var confirming by remember(track.id, action) { mutableStateOf(false) }
    item(icon, action.label) {
        when (action) {
            TrackDownloadAction.Remove -> confirming = true
            TrackDownloadAction.Download -> vm.download(track)
            TrackDownloadAction.Retry -> vm.graph.offline.retry(track.id)
            TrackDownloadAction.Resume -> vm.graph.offline.resume(track.id)
            TrackDownloadAction.Cancel -> vm.graph.offline.remove(track.id)
        }
        if (action != TrackDownloadAction.Remove) dismiss()
    }
    if (confirming) RemoveDownloadDialog(track.title, onDismiss = { confirming = false }) {
        vm.graph.offline.remove(track.id)
        dismiss()
    }
}

@Composable
internal fun RemoveDownloadDialog(title: String, onDismiss: () -> Unit, onRemove: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove download?") },
        text = { Text("Remove the offline copy of “$title” from this device? Your playlists and likes stay the same.") },
        confirmButton = { TextButton(onClick = onRemove) { Text("Remove download") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
