package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.aura.music.MainViewModel
import dev.aura.music.data.*
import dev.aura.music.offline.completedDownloadTrackIds
import dev.aura.music.playback.*
import kotlinx.coroutines.*

@Composable
internal fun FlowButton(open: () -> Unit) {
    val compact = LocalInlinePlaylistHeader.current
    AssistChip(open, { Text(if (compact) "Flow" else "Aura Flow") },
        modifier = if (compact) Modifier.semantics { contentDescription = "Aura Flow" } else Modifier,
        shape = CircleShape,
        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(17.dp)) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlowSheet(
    vm: MainViewModel, songs: List<Pair<String, Track>>, mix: PlaylistMix,
    prefs: Map<String, String>, close: () -> Unit,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val downloads by vm.downloads.collectAsState()
    val ids = remember(downloads) { completedDownloadTrackIds(downloads) }
    val offlineOnly = prefs["offlineOnly"] == "true"
    val eligible = remember(songs, ids, offlineOnly) {
        if (offlineOnly) songs.filter { it.second.isOnDevice(ids) } else songs
    }
    val paused = mixingSuspended(prefs)
    val allowed = !offlineOnly && !dataSaverEnabled(prefs)
    AuraBottomSheet(close) {
        key(eligible, paused, allowed) {
            val tracks = remember { eligible.map { it.second }.distinctBy { it.id } }
            var arranged by remember { mutableStateOf(true) }
            var online by remember { mutableStateOf(false) }
            var scanning by remember { mutableStateOf(true) }
            var processed by remember { mutableIntStateOf(0) }
            var features by remember { mutableStateOf(emptyMap<String, FlowFeatures>()) }
            val found = remember { mutableMapOf<String, FlowFeatures>() }
            var networkError by remember { mutableStateOf(false) }
            var play by remember { mutableStateOf<String?>(null) }
            val ready = !paused && eligible.size >= 2
            LaunchedEffect(scanning, online, active, ready) {
                if (ready && scanning && active) {
                    for (index in processed until tracks.size) {
                        val track = tracks[index]
                        if (online && !vm.graph.unmeteredFlowNetwork()) {
                            networkError = true
                            online = false
                            break
                        }
                        if (track.id !in found) vm.graph.flowFeatures(track, online)?.let { found[track.id] = it }
                        ensureActive()
                        processed = index + 1
                    }
                    features = found.toMap()
                    scanning = false
                }
            }
            var result by remember { mutableStateOf<FlowPlan?>(null) }
            LaunchedEffect(features, arranged, mix, scanning, ready) {
                result = null
                if (ready && !scanning) result = withContext(Dispatchers.Default) {
                    planFlow(eligible, features, mix, arranged)
                }
            }
            val plan = result
            LaunchedEffect(play, plan, active) {
                val id = play ?: return@LaunchedEffect
                if (!active) { play = null; return@LaunchedEffect }
                val i = plan?.rows?.indexOfFirst { it.entry == id } ?: -1
                if (plan != null && i in 0 until plan.rows.lastIndex) {
                    val row = plan.rows[i]
                    try {
                        vm.controller?.pause()
                        playMixSample(vm.graph, row.track, plan.rows[i + 1].track, row.link!!.value) {}
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { vm.notify("Couldn’t preview this transition.") }
                }
                play = null
            }
            val unavailable = when {
                dev.aura.music.ultraLowPowerEnabled(prefs) -> "Exit Ultra low power to use Aura Flow."
                paused -> "Turn off Skip crossfade in Low energy usage to play Aura Flow."
                !ready -> "Aura Flow needs two playable songs. Download more songs or turn off Offline-only library."
                else -> null
            }
            val missing = remember(tracks, ids, features) { tracks.count { !it.isOnDevice(ids) && it.id !in features } }
            FlowPanel(plan, unavailable, arranged, processed, tracks.size, tracks.getOrNull(processed)?.title,
                if (!online && allowed) missing else 0, networkError, play,
                arrange = { play = null; result = null; arranged = it },
                scanOnline = {
                    play = null
                    if (!vm.graph.unmeteredFlowNetwork()) networkError = true
                    else { networkError = false; online = true; processed = 0; result = null; scanning = true }
                },
                preview = { play = if (play == it) null else it },
                dataSaver = dataSaverEnabled(prefs) && !offlineOnly && missing > 0,
                finish = if (scanning && processed > 0) ({ features = found.toMap(); scanning = false }) else null,
                start = { if (plan != null) { play = null; vm.playFlow(plan); close() } },
                close = close)
        }
    }
}

@Composable
internal fun FlowPanel(
    plan: FlowPlan?, unavailable: String?, arranged: Boolean, processed: Int, total: Int,
    analysing: String?, missing: Int, networkError: Boolean, playing: String?,
    arrange: (Boolean) -> Unit, scanOnline: () -> Unit, preview: (String) -> Unit, start: () -> Unit, close: () -> Unit,
    finish: (() -> Unit)? = null, dataSaver: Boolean = false,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = accent)
            Spacer(Modifier.width(10.dp))
            Text("Aura Flow", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            IconButton(close) { Icon(Icons.Rounded.Close, if (plan == null) "Cancel" else "Close") }
        }
        if (unavailable != null) {
            Text(unavailable, Modifier.padding(vertical = 20.dp))
            return@Column
        }
        if (plan == null) {
            Text("Finding tempo, key and energy", Modifier.padding(top = 14.dp))
            LinearProgressIndicator(progress = { processed.toFloat() / total.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp))
            SingleLineLabel("$processed / $total  ·  ${analysing ?: "Arranging songs"}", color = Muted)
            if (finish != null) TextButton(finish) { Text("Use results so far") }
            else TextButton(close) { Text("Cancel") }
            return@Column
        }
        val rows = plan.rows
        LazyColumn(Modifier.weight(1f, fill = false)) {
            item {
                val summary = if (plan.analysed == 0) "No audio analysed. Using automatic fades."
                    else "${plan.analysed} of ${rows.size} analysed · ${plan.matched} beat-matched"
                Text(summary, color = Muted, style = MaterialTheme.typography.bodyMedium)
                if (plan.analysed > 0) {
                    FlowEnergyGraph(plan)
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(arranged, role = Role.Switch, onValueChange = arrange),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Arrange by sound", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        Switch(arranged, null)
                    }
                }
                if (missing > 0) {
                    Text("Check ${if (missing == 1) "one stream" else "$missing streams"} on an unmetered connection. Up to 1.5 MiB of audio per song.",
                        style = MaterialTheme.typography.bodySmall, color = Muted)
                    TextButton(scanOnline) { Text("Analyse streams") }
                }
                if (dataSaver) Text("Data Saver is on. Flow only checks saved audio.", color = Muted,
                    style = MaterialTheme.typography.bodySmall)
                if (networkError) Text("Connect to an unmetered network to analyse streams.", color = MaterialTheme.colorScheme.error)
                Text("Only your queue changes. Saved transitions stay together.", color = Muted,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                HorizontalDivider()
            }
            itemsIndexed(rows, key = { _, row -> row.entry }) { i, row ->
                val link = row.link
                val value = link?.value
                val ms = value?.durationMs(row.track.duration, rows.getOrNull(i + 1)?.track?.duration ?: 0) ?: 0L
                Column(Modifier.padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Artwork(row.track.artwork, 46.dp, radius = 8.dp)
                        Column(Modifier.weight(1f)) {
                            SingleLineLabel(row.track.title, fontWeight = FontWeight.Bold)
                            SingleLineLabel(row.track.artist, style = MaterialTheme.typography.bodySmall, color = Muted)
                            row.audio?.let { audio ->
                                val facts = listOfNotNull(audio.tempo?.let { "$it BPM" }, audio.keyName, "Energy ${audio.energy}").joinToString("  ·  ")
                                Text(facts, color = accent, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (value != null) {
                        val label = when {
                            link.manual -> "Saved · ${value.shortName()}"
                            ms == 0L -> "Natural transition"
                            value.matched -> if (value.bars == 1) "Beat match · 1 bar" else "Beat match · ${value.bars} bars"
                            else -> "Fade · %.1f s".format(ms / 1000.0)
                        }
                        if (row.track.duration > 0 && ms > 0) TextButton({ preview(row.entry) },
                            Modifier.heightIn(min = 48.dp).padding(start = 40.dp)) {
                            Icon(if (row.entry == playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                if (row.entry == playing) "Stop preview" else "Preview transition", Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(label)
                        } else Text(label, Modifier.padding(start = 56.dp, top = 6.dp), color = Muted, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Button(start, Modifier.fillMaxWidth().padding(top = 10.dp).heightIn(min = 52.dp)) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text(if (plan.analysed == 0) "Play with fades" else "Play Flow")
        }
    }
}

@Composable
private fun FlowEnergyGraph(plan: FlowPlan) {
    val colour = MaterialTheme.colorScheme.primary
    val muted = Muted
    Canvas(Modifier.fillMaxWidth().padding(top = 12.dp).height(52.dp)
        .clip(RoundedCornerShape(12.dp)).background(colour.copy(.07f)).padding(9.dp)
        .semantics { contentDescription = "Energy by song in queue order" }) {
        val n = minOf(plan.rows.size, 90)
        val width = size.width / n
        for (i in 0 until n) {
            val song = plan.rows[i * plan.rows.size / n]
            val height = size.height * (song.audio?.energy ?: 0) / 100f
            drawLine(if (song.audio != null) colour else muted.copy(.55f),
                Offset((i + .5f) * width, size.height - 2.dp.toPx()),
                Offset((i + .5f) * width, size.height - maxOf(height, 3.dp.toPx())),
                minOf(width * .65f, 8.dp.toPx()), StrokeCap.Round)
        }
    }
}
