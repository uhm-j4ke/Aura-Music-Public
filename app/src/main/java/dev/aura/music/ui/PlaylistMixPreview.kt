package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.SavedTrack
import dev.aura.music.data.Track
import dev.aura.music.data.isOnDevice
import dev.aura.music.data.trackListenCount
import dev.aura.music.offline.completedDownloadTrackIds

internal enum class PlaylistPreviewMode(val label: String) {
    ABitOfEverything("A bit of everything"), Favourites("Favourites"), LessPlayed("Less played"), Artist("By artist");
}

internal fun playlistPreviewTracks(
    songs: List<Track>, saved: Map<String, SavedTrack>, prefs: Map<String, String>,
    mode: PlaylistPreviewMode, artist: String?,
): List<Track> {
    val unique = songs.distinctBy { it.id }
    val limit = 8
    return when (mode) {
        PlaylistPreviewMode.ABitOfEverything -> {
            if (unique.size <= limit) unique
            else List(limit) { slot -> unique[(slot.toLong() * unique.lastIndex / (limit - 1)).toInt()] }
        }
        PlaylistPreviewMode.Favourites -> unique.filter { saved[it.id]?.liked == true }.take(limit)
        PlaylistPreviewMode.LessPlayed -> unique.sortedWith(compareBy<Track> { trackListenCount(prefs, it) }
            .thenBy { saved[it.id]?.playedAt ?: 0L }).take(limit)
        PlaylistPreviewMode.Artist -> unique.filter { it.artist.trim().equals(artist, ignoreCase = true) }.take(limit)
    }
}

@Composable
internal fun PlaylistMixPreview(vm: MainViewModel, songs: List<Track>, onClose: () -> Unit) {
    val saved by vm.saved.collectAsStateWithLifecycle()
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val offline by vm.downloads.collectAsStateWithLifecycle()
    val eligible = remember(songs, offline, prefs["offlineOnly"]) {
        if (prefs["offlineOnly"] == "true") {
            val downloaded = completedDownloadTrackIds(offline)
            songs.filter { it.isOnDevice(downloaded) }
        } else songs
    }
    val artists = remember(eligible) { eligible.map { it.artist.trim() }.filter { it.isNotBlank() }
        .distinctBy { it.lowercase(java.util.Locale.ROOT) }.sortedWith(String.CASE_INSENSITIVE_ORDER) }
    var modeName by rememberSaveable { mutableStateOf(PlaylistPreviewMode.ABitOfEverything.name) }
    val mode = PlaylistPreviewMode.valueOf(modeName)
    var chosenArtist by rememberSaveable { mutableStateOf<String?>(null) }
    val artist = chosenArtist?.takeIf(artists::contains) ?: artists.firstOrNull()
    val preview = remember(eligible, saved, prefs, mode, artist) {
        playlistPreviewTracks(eligible, saved.associateBy { it.trackId }, prefs, mode, artist)
    }
    val scroll = rememberLazyListState()
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Playlist sampler") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionMenu("Choose up to 8 songs", mode.label, PlaylistPreviewMode.entries.map { it.label }) { label ->
                    modeName = PlaylistPreviewMode.entries.first { it.label == label }.name
                }
                if (mode == PlaylistPreviewMode.Artist && artists.isNotEmpty())
                    OptionMenu("Artist", artist.orEmpty(), artists) { chosenArtist = it }
                if (preview.isEmpty()) Text("No songs match this mix.")
                else SongEntrances(mode to artist, isScrolling = { scroll.isScrollInProgress }) {
                    LazyColumn(Modifier.heightIn(max = 242.dp), state = scroll) {
                        itemsIndexed(preview, key = { _, song -> song.id }) { slot, song ->
                            SongEntranceItem(song.id) {
                                Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("${slot + 1}", style = MaterialTheme.typography.labelMedium)
                                    Column {
                                        SingleLineLabel(song.title)
                                        SingleLineLabel(song.artist, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = preview.isNotEmpty(), onClick = { vm.playQueue(preview, 0); onClose() }) { Text("Play sample") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
