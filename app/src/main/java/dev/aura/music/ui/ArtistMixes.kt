package dev.aura.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.*
import dev.aura.music.home.*
import dev.aura.music.offline.completedDownloadTrackIds
import java.time.LocalDate
import kotlinx.coroutines.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArtistMixes(
    vm: MainViewModel, tracks: List<Track>, saved: List<SavedTrack>, entries: List<Entry>,
    prefs: Map<String, String>,
) {
    val offline = prefs["offlineOnly"] == "true"
    val downloaded = if (offline) {
        val states by vm.downloads.collectAsStateWithLifecycle()
        remember(states) { completedDownloadTrackIds(states) }
    } else emptySet()
    val excluded = remember(entries, prefs) { mixExcludedTracks(entries, prefs) }
    val day = LocalDate.now().toEpochDay()
    val mixes by produceState(emptyList<ArtistMix>(), tracks, saved, prefs, excluded, downloaded, day) {
        value = withContext(Dispatchers.Default) {
            artistMixes(personalSeeds(tracks, saved, prefs, System.currentTimeMillis()), prefs, excluded, downloaded, day)
        }
    }
    if (mixes.isEmpty()) return
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    HomeSectionHeading("Artist mixes")
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(mixes, key = { it.artist }) { mix ->
            Column(Modifier.width(126.dp).clickable { selected = mix.artist }) {
                Artwork(mix.favourites.first().artwork, 126.dp, radius = 16.dp)
                Text(mix.artist, Modifier.padding(top = 7.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                Text("Artist mix", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
        }
    }
    val current = mixes.firstOrNull { it.artist == selected } ?: return
    ModalBottomSheet(onDismissRequest = { selected = null },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        ArtistMixSheet(vm, current, prefs, excluded) { selected = null }
    }
}

@Composable
private fun ArtistMixSheet(
    vm: MainViewModel, mix: ArtistMix, prefs: Map<String, String>, excluded: Set<String>, close: () -> Unit,
) {
    val seed = mix.seed?.takeUnless { prefs["offlineOnly"] == "true" }
    val related by produceState<List<Track>?>(null, seed?.id) {
        value = null
        value = if (seed == null) emptyList() else try {
            withTimeoutOrNull(12_000) { vm.graph.provider.related(seed) }.orEmpty()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            emptyList()
        }
    }
    val songs = remember(mix, related, prefs, excluded) { artistMixQueue(mix, related.orEmpty(), prefs, excluded) }
    val title = "${mix.artist} Mix"
    fun play(index: Int) { vm.playQueue(songs, index); close() }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 610.dp).navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
        item {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Text(when {
                related == null -> "Finding related songs…"
                songs.size > mix.favourites.size -> "Your favourites and related songs"
                seed != null -> "No related songs available. Your favourites are ready."
                else -> "From your library"
            }, color = Muted, style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 12.dp)) {
                Button(enabled = related != null, onClick = { play(0) }) { Text("Play mix") }
                OutlinedButton(enabled = related != null, onClick = { vm.saveQueuePlaylist(title, songs); close() }) { Text("Save playlist") }
            }
        }
        itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
            Row(Modifier.fillMaxWidth().clickable { play(index) }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Artwork(song.artwork, 48.dp)
                Column(Modifier.weight(1f)) {
                    SingleLineLabel(song.title)
                    SingleLineLabel(song.artist, style = MaterialTheme.typography.bodySmall, color = Muted)
                }
            }
        }
    }
}
