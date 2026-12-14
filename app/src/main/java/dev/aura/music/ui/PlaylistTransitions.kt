package dev.aura.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.data.Track
import dev.aura.music.playback.*

private val durations = listOf(-1, 0, 2, 3, 4, 6, 8, 10, 12)
private fun durationLabel(seconds: Int) = when (seconds) {
    -1 -> "Auto"
    0 -> "No overlap"
    else -> "$seconds s"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlaylistTransitions(vm: MainViewModel, playlist: String, songs: List<Pair<String, Track>>) {
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val key = playlistMixKey(playlist)
    val mix = remember(prefs[key]) { PlaylistMix.read(prefs[key]) }
    var open by rememberSaveable(playlist) { mutableStateOf(false) }
    val paused = mixingSuspended(prefs)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        FilterChip(selected = mix.enabled, onClick = { vm.set(key, mix.copy(enabled = !mix.enabled).encode()) },
            label = { Text(if (mix.enabled) "Mix on" else "Mix") },
            leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(18.dp)) })
        if (mix.enabled) TextButton(onClick = { open = true }) { Text("Edit transitions") }
        else Text("Blend songs as they play", style = MaterialTheme.typography.bodySmall, color = Muted)
    }
    if (mix.enabled && paused) Text("Mix is paused by your power settings.", color = Muted)
    if (open && mix.enabled) ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        TransitionEditor(songs, mix, paused, onSave = { vm.set(key, it.encode()) }, onClose = { open = false }) { index, ms ->
            vm.playPlaylist(playlist, songs, index, ms)
            open = false
        }
    }
}

@Composable
internal fun TransitionEditor(
    songs: List<Pair<String, Track>>, mix: PlaylistMix, paused: Boolean, onSave: (PlaylistMix) -> Unit,
    onClose: () -> Unit, onPlay: (Int, Long) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mix transitions", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onClose) { Text("Done") }
            }
            Text("Auto sets the overlap from the shorter song’s length. Album neighbours and repeated tracks play without overlap.",
                style = MaterialTheme.typography.bodySmall, color = Muted)
            Text("Playlist default", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleMedium)
            TransitionOptions(mix.default) { onSave(mix.copy(default = it)) }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
        }
        items(count = (songs.size - 1).coerceAtLeast(0), key = { songs[it].first }) { i ->
            val (a, from) = songs[i]
            val (b, to) = songs[i + 1]
            val choice = mix.transition(a, b)
            val natural = from.id == to.id || (from.album.isNotBlank() && from.album.trim().equals(to.album.trim(), true))
            val window = choice.durationMs(from.duration, to.duration)
            val active = expanded == a && !natural
            Column {
                Row(Modifier.fillMaxWidth().clickable(enabled = !natural) { expanded = if (active) null else a }
                    .padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${from.title} → ${to.title}", maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            natural -> "Natural transition"
                            window == 0L -> "No overlap"
                            else -> "${durationLabel(choice.seconds)} · ${choice.shape.label}"
                        }, style = MaterialTheme.typography.bodySmall, color = Muted)
                    }
                    if (!natural) Icon(if (active) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                if (active) {
                    TransitionOptions(choice) { onSave(mix.edit(a, b, it)) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { onSave(mix.edit(a, b, null)) }) { Text("Use default") }
                        if (from.duration > 0) TextButton(enabled = !paused, onClick = {
                            onPlay(i, (from.duration - window - 4000L).coerceAtLeast(0L))
                        }) { Text("Play from here") }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransitionOptions(value: MixTransition, update: (MixTransition) -> Unit) {
    val outgoing = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)
    val incoming = MaterialTheme.colorScheme.primary
    if (value.seconds != 0) Canvas(Modifier.fillMaxWidth().height(48.dp).padding(vertical = 6.dp)) {
        fun point(i: Int, fadeIn: Boolean): Offset {
            val t = i / 48f
            val gain = value.shape.progress(t)
            return Offset(size.width * t, size.height * (1 - crossfadeGain(if (fadeIn) gain else 1 - gain)))
        }
        for (i in 1..48) {
            drawLine(outgoing, point(i-1, false), point(i, false), 3.dp.toPx(), StrokeCap.Round)
            drawLine(incoming, point(i-1, true), point(i, true), 3.dp.toPx(), StrokeCap.Round)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val labels = durations.map(::durationLabel)
        Box(Modifier.weight(1f)) {
            OptionMenu("Overlap", durationLabel(value.seconds), labels) { update(value.copy(seconds = durations[labels.indexOf(it)])) }
        }
        if (value.seconds != 0) Box(Modifier.weight(1f)) {
            OptionMenu("Fade", value.shape.label, FadeShape.entries.map { it.label }) { label ->
                update(value.copy(shape = FadeShape.entries.first { it.label == label }))
            }
        }
    }
}
