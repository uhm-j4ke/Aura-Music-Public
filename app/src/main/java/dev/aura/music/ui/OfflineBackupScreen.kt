package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.Track
import dev.aura.music.offline.OfflineState
import dev.aura.music.offline.completedDownloadTrackIds

internal const val OFFLINE_BACKUP_ID="aura-offline-backup"
internal fun offlineBackupTracks(downloads:List<OfflineState>,tracks:List<Track>):List<Track> {
    val complete = completedDownloadTrackIds(downloads)
    return tracks.filter{it.id in complete}.distinctBy{it.id}.sortedWith(compareBy<Track>{it.title.lowercase()}.thenBy{it.id})
}

@Composable
internal fun OfflineBackupScreen(vm:MainViewModel,onBack:()->Unit,onMenu:(Track)->Unit,
    state: LazyListState = rememberLazyListState()) {
    val downloads by vm.downloads.collectAsStateWithLifecycle()
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val songs=remember(downloads,tracks){offlineBackupTracks(downloads,tracks)}
    val automatic by vm.graph.offline.smart.status.collectAsStateWithLifecycle()
    PlaylistSearchViewport(state, topPadding = pageInset(), toolbar = { reveal ->
        PlaylistToolbar(onBack, reveal)
    }) { scroll, query ->
        val shown = rememberPlaylistMatches(songs, query, Track::playlistSearchText)
        val wide = widePlaylist()
        LazyColumn(Modifier.fillMaxSize(), state = scroll,
            contentPadding = PaddingValues(start = pageInset(), end = pageInset(), top = LocalPlaylistTopInset.current, bottom = 24.dp + LocalDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(if (wide) 2.dp else 12.dp)) {
            if (query.isBlank()) item {
                val play: () -> Unit = { songs.firstOrNull()?.let { vm.play(it, songs) } }
                val shuffle: () -> Unit = { val order = songs.shuffled(); order.firstOrNull()?.let { vm.play(it, order) } }
                val title = "Offline Backup"
                val subtitle = "${songs.size} offline songs"
                val artwork = songs.firstOrNull()?.artwork
                if (wide) WideCollectionHeading(title, subtitle, artwork) {
                    if (songs.isNotEmpty()) {
                        BrowseAction(Icons.Rounded.PlayArrow, "Play", play, primary = true)
                        BrowseAction(Icons.Rounded.Shuffle, "Shuffle", shuffle)
                    }
                } else {
                    EntityHero(title, subtitle, artwork)
                    CollectionActions(songs.isNotEmpty(), play, shuffle)
                }
            }
            if (query.isNotBlank() && shown.isEmpty()) {
                item { Empty("No songs match", "Try another title, artist or album.") }
            } else if (songs.isEmpty()) {
                item { Empty("No complete downloads yet", "Download a song, album or playlist, or enable Smart downloads in Settings.") }
            }
            items(shown, key = { it.id }) { track ->
                Column {
                    TrackRow(track,vm,onMenu,onPlay={vm.play(track,songs)})
                    if(track.id in automatic.automaticIds)TextButton(onClick={vm.graph.offline.keep(track.id)}) {
                        Icon(Icons.Rounded.BookmarkAdd,null);Text("Keep permanently")
                    }
                }
            }
        }
    }
}
