package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aura.music.data.Track
import dev.aura.music.offline.OfflineState

@Composable
internal fun DownloadsList(
    downloads: List<OfflineState>,
    tracks: List<Track>,
    onBack: () -> Unit,
    onPlay: (Track) -> Unit,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    onRetry: (String) -> Unit,
    onRemove: (String) -> Unit,
    onKeep: (String) -> Unit = {},
    onBackup: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    val byId = remember(tracks) { firstTracksById(tracks) }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = browsingPadding(20.dp)) {
        item {
            Action(Icons.Rounded.ArrowBack, "Back", onClick = onBack)
            BrowseHeader("Downloads") {}
        }
        if (onBackup != null) item {
            TextButton(onClick = onBackup) {
                Icon(Icons.Rounded.OfflinePin, null)
                Spacer(Modifier.width(8.dp))
                Text("Offline Backup")
            }
        }
        if (downloads.isEmpty()) item {
            Empty("No downloads yet", "Choose Download from a song, album or playlist to start.")
        }
        items(downloads, key = { it.id }) { state ->
            val track = byId[state.id]
            val complete = state.status == "Downloaded"
            val downloading = state.status == "Downloading"
            val fraction = pulseProgressFraction(state.percent / 100f)
            val title = track?.title ?: "Saved recording"
            var menuOpen by remember { mutableStateOf(false) }
            SongRowContent(
                title, track?.artist.orEmpty(), track?.artwork,
                entranceKey = state.id,
                downloaded = complete,
                onClick = { if (complete && track != null) onPlay(track) else menuOpen = true },
                onLongPress = { menuOpen = true },
                detail = if (complete) null else {
                    {
                        Text(
                            if (!downloading) state.status
                            else if (fraction != null) "Downloading · ${state.percent.coerceIn(0f, 100f).toInt()}%" else "Downloading…",
                            color = Muted, fontSize = 12.sp,
                        )
                        if (downloading) AuraProgressBar(
                            progress = fraction?.let { value -> { value } },
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        )
                        state.error?.let {
                            Text(it, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                },
            ) {
                Box {
                    Action(Icons.Rounded.MoreHoriz, "More options for $title") { menuOpen = true }
                    AuraPopup(menuOpen, onDismissRequest = { menuOpen = false }) {
                        val primary = when (state.status) {
                            "Downloaded" -> track?.let { "Play offline" to { onPlay(it) } }
                            "Downloading", "Preparing", "Waiting for network" -> "Pause" to { onPause(state.id) }
                            "Paused" -> "Resume" to { onResume(state.id) }
                            "Failed", "File missing" -> "Retry" to { onRetry(state.id) }
                            else -> null
                        }
                        primary?.let { (label, action) ->
                            AuraMenuItem(text = { Text(label) }, onClick = { menuOpen = false; action() })
                        }
                        if (state.automatic) AuraMenuItem(
                            text = { Text("Keep permanently") },
                            onClick = { menuOpen = false; onKeep(state.id) },
                        )
                        AuraMenuItem(text = { Text("Remove") }, onClick = { menuOpen = false; onRemove(state.id) })
                    }
                }
            }
        }
    }
}


@Composable
internal fun LibraryDownloadsScreen(
    vm: dev.aura.music.MainViewModel,
    state: LazyListState,
    tracks: List<Track>,
    downloads: List<OfflineState>,
    onBack: () -> Unit,
    onBackup: () -> Unit,
) {
    val playable = remember(downloads, tracks) {
        val completed = dev.aura.music.offline.completedDownloadTrackIds(downloads)
        tracks.filter { it.id in completed }
    }
    // Media3 supplies the persisted download index in ascending start-time order.
    DownloadsList(downloads.asReversed(), tracks, onBack,
        onPlay = { vm.play(it, playable) }, onPause = vm.graph.offline::pause, onResume = vm.graph.offline::resume,
        onRetry = vm.graph.offline::retry, onRemove = vm.graph.offline::remove, onKeep = vm.graph.offline::keep,
        onBackup = onBackup, listState = state,
    )
}
