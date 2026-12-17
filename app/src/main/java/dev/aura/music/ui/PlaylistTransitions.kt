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

internal class MixControls(
    val mix: PlaylistMix, val paused: Boolean, val toggle: () -> Unit,
    val defaults: () -> Unit, val open: (Int) -> Unit, val flow: () -> Unit = {},
) {
    @Composable fun Header() = MixHeader(mix, paused, toggle, defaults, flow)

    @Composable fun Link(songs: List<Pair<String, Track>>, index: Int) {
        if (!mix.enabled || index !in 0 until songs.lastIndex) return
        val (a, from) = songs[index]
        val (b, to) = songs[index + 1]
        val choice = if (sameAlbum(from, to) && !mix.custom(a, b)) MixTransition(0) else mix.transition(a, b)
        MixLink(from, to, choice) { open(index) }
    }
}

private fun sameAlbum(from: Track, to: Track) =
    from.album.isNotBlank() && from.album.trim().equals(to.album.trim(), true)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberMixControls(vm: MainViewModel, playlist: String, songs: List<Pair<String, Track>>): MixControls {
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val key = playlistMixKey(playlist)
    val mix = remember(prefs[key]) { PlaylistMix.read(prefs[key]) }
    var flowOpen by rememberSaveable(playlist) { mutableStateOf(false) }
    if (flowOpen) FlowSheet(vm, songs, mix, prefs) { flowOpen = false }
    var defaults by rememberSaveable(playlist) { mutableStateOf(false) }
    var fromId by rememberSaveable(playlist) { mutableStateOf<String?>(null) }
    var toId by rememberSaveable(playlist) { mutableStateOf<String?>(null) }
    val paused = mixingSuspended(prefs)
    fun update(edit: (PlaylistMix) -> PlaylistMix) {
        vm.task { vm.graph.preferences.update(key) { edit(PlaylistMix.read(it)).encode() } }
    }
    val close = { fromId = null; toId = null; defaults = false }
    val index = if (fromId == null) -1 else songs.indexOfFirst { it.first == fromId }
    val valid = index >= 0 && songs.getOrNull(index + 1)?.first == toId && toId != null
    if (mix.enabled && (defaults || valid)) AuraBottomSheet(close, sheetMaxWidth = if (widePlaylist()) 1100.dp else BottomSheetDefaults.SheetMaxWidth) {
        if (valid) {
            val (a, from) = songs[index]
            val (b, to) = songs[index + 1]
            val peaks by produceState<Pair<FloatArray?, FloatArray?>?>(null, a, b) {
                value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    mixPeaks(vm.graph, from, true) to mixPeaks(vm.graph, to, false)
                }
            }
            val initial = if (sameAlbum(from, to) && !mix.custom(a, b)) MixTransition(0) else mix.transition(a, b)
            var preview by remember(a, b) { mutableStateOf<MixTransition?>(null) }
            var progress by remember(a, b) { mutableStateOf<Float?>(null) }
            val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
            DisposableEffect(lifecycle) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) preview = null
                }
                lifecycle.addObserver(observer)
                onDispose { lifecycle.removeObserver(observer) }
            }
            LaunchedEffect(preview, paused, a, b) {
                progress = null
                val draft = preview ?: return@LaunchedEffect
                if (!paused) {
                    vm.controller?.pause()
                    try {
                        playMixSample(vm.graph, from, to, draft) { progress = it }
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        vm.notify("Couldn’t preview this transition.")
                    }
                }
                preview = null
            }
            PairEditor(from, to, initial, paused, save = { value ->
                update { it.edit(a, b, value) }
                close()
            }, preview = { draft -> preview = if (preview == null) draft else null },
                close = close, peaks = peaks, playing = preview != null, progress = progress,
                detect = {
                    val left = FlowRow(a, from, vm.graph.flowFeatures(from, online = false))
                    val right = FlowRow(b, to, vm.graph.flowFeatures(to, online = false))
                    flowTransition(left, right).takeIf { it.matched }
                })
        } else {
            TransitionEditor(songs, mix, paused, onSave = { vm.set(key, it.encode()) }, onClose = close) { i, ms ->
                vm.playPlaylist(playlist, songs, i, ms)
                close()
            }
        }
    }
    return MixControls(mix, paused, { update { it.copy(enabled = !it.enabled) } }, { defaults = true }, { i ->
        fromId = songs[i].first
        toId = songs[i+1].first
    }, { flowOpen = true })
}

@Composable
internal fun TransitionEditor(
    songs: List<Pair<String, Track>>, mix: PlaylistMix, paused: Boolean, onSave: (PlaylistMix) -> Unit,
    onClose: () -> Unit, onPlay: (Int, Long) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val defaults: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Mix transitions", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onClose) { Text("Done") }
            }
            Text("Tap Mix between songs to edit a transition.",
                style = MaterialTheme.typography.bodySmall, color = Muted)
            Text("Playlist default", Modifier.padding(top = 18.dp), style = MaterialTheme.typography.titleMedium)
            TransitionOptions(mix.default) { onSave(mix.copy(default = it)) }
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
        }
    }
    val pairs: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {
        items(count = (songs.size - 1).coerceAtLeast(0), key = { songs[it].first }) { i ->
            val (a, from) = songs[i]
            val (b, to) = songs[i + 1]
            val choice = mix.transition(a, b)
            val natural = from.id == to.id || (sameAlbum(from, to) && !mix.custom(a, b))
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
                            else -> "${choice.shortName()} · ${choice.shape.label}"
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
    val padding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
    val frame = Modifier.fillMaxWidth().heightIn(max = 640.dp).navigationBarsPadding()
    if (widePlaylist()) {
        Row(frame) {
            LazyColumn(Modifier.weight(1f), contentPadding = padding, content = defaults)
            LazyColumn(Modifier.weight(1f), contentPadding = padding, content = pairs)
        }
    } else LazyColumn(frame, contentPadding = padding) {
        defaults()
        pairs()
    }
}

@Composable
private fun TransitionOptions(value: MixTransition, update: (MixTransition) -> Unit) {
    val outgoing = MaterialTheme.colorScheme.onSurface.copy(alpha = .55f)
    val incoming = MaterialTheme.colorScheme.primary
    if (value.useBars || value.seconds != 0) Canvas(Modifier.fillMaxWidth().height(48.dp).padding(vertical = 6.dp)) {
        fun point(i: Int, fadeIn: Boolean): Offset {
            val t = i / 48f
            val gain = value.blend(t)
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
            OptionMenu("Overlap", if (value.useBars) value.shortName() else durationLabel(value.seconds), labels) { update(value.copy(seconds = durations[labels.indexOf(it)], bars = 0, tempoRatio = 0f, beatShiftMs = 0)) }
        }
        if (value.useBars || value.seconds != 0) Box(Modifier.weight(1f)) {
            OptionMenu("Fade", value.shape.label, FadeShape.entries.map { it.label }) { label ->
                update(value.copy(shape = FadeShape.entries.first { it.label == label }))
            }
        }
    }
}
