package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.*
import kotlinx.coroutines.*

internal data class PlaylistSongSearchResult(
    val results: List<Track> = emptyList(), val loading: Boolean = false, val error: String? = null,
)

@Composable
internal fun rememberPlaylistSongSearch(vm: MainViewModel, query: String, retry: Int): PlaylistSongSearchResult {
    val text = query.trim()
    val state by produceState(PlaylistSongSearchResult(), vm, text, retry) {
        value = PlaylistSongSearchResult(loading = text.isNotEmpty())
        if (text.isEmpty()) return@produceState
        delay(300)
        value = try {
            val results = withTimeout(15_000) { vm.graph.provider.search(text, "Songs") }
            PlaylistSongSearchResult(results.mapNotNull { it.track }.distinctBy { it.id })
        } catch (_: TimeoutCancellationException) {
            PlaylistSongSearchResult(error = "Song search timed out.")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            PlaylistSongSearchResult(error = "Couldn't search for songs.")
        }
    }
    return state
}

@Composable
internal fun PlaylistSongSearch(vm:MainViewModel,playlist:Playlist,onClose:()->Unit) {
    var query by rememberSaveable {mutableStateOf("")}
    var retry by remember {mutableIntStateOf(0)}
    val (results, loading, error) = rememberPlaylistSongSearch(vm, query, retry)
    val entries by vm.entries.collectAsStateWithLifecycle()
    val added=remember(entries,playlist.id){entries.filter{it.playlistId==playlist.id}.mapNotNull{it.trackId}.toSet()}
    val pending=remember {mutableStateListOf<String>()}
    val scope=rememberCoroutineScope()
    Dialog(onDismissRequest=onClose,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=20.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical=12.dp)) {
                        Text("Add songs",style=MaterialTheme.typography.headlineSmall)
                        Text(playlist.title,maxLines=1,overflow=TextOverflow.Ellipsis,color=Muted)
                    }
                    if (LocalSpotifyStyle.current) TextButton(onClick = onClose) { Text("Done") }
                    else Action(Icons.Rounded.Close,"Close song search",onClick=onClose)
                }
                OutlinedTextField(query,{query=it},Modifier.fillMaxWidth(),singleLine=true,
                    placeholder={Text("Search songs or artists")},leadingIcon={Icon(Icons.Rounded.Search,null)},
                    shape=if(LocalSpotifyStyle.current) androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
                    else OutlinedTextFieldDefaults.shape)
                if(loading) AuraProgressBar(Modifier.fillMaxWidth().padding(top=8.dp))
                error?.let {Text(it,Modifier.padding(top=12.dp));TextButton(onClick={retry++}){Text("Retry search")}}
                val scroll = rememberLazyListState()
                SongEntrances(query.trim(), isScrolling = { scroll.isScrollInProgress }) {
                    LazyColumn(Modifier.weight(1f), state = scroll, contentPadding = PaddingValues(vertical = 16.dp)) {
                        if (!loading && error == null && results.isEmpty()) item {
                            Text(if (query.isBlank()) "Search the catalogue and tap + to add songs here." else "No songs found.", color = Muted)
                        }
                        items(results, key = { it.id }) { track ->
                            SongEntranceItem(track.id) {
                                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Artwork(track.artwork, 52.dp)
                                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                        SongTitle(track.title)
                                        Text(track.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted)
                                    }
                                    val done = track.id in added
                                    IconButton(enabled = !done && track.id !in pending, onClick = {
                                        pending.add(track.id)
                                        scope.launch {
                                            try { vm.addToPlaylist(playlist, track).join() }
                                            finally { pending.remove(track.id) }
                                        }
                                    }) {
                                        Icon(if (done) Icons.Rounded.Check else Icons.Rounded.Add,
                                            if (done) "Added to ${playlist.title}" else "Add ${track.title} to ${playlist.title}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
