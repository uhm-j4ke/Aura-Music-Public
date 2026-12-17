package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track
import dev.aura.music.playback.*
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

private val recipes = linkedMapOf(
    "Auto" to MixTransition(),
    "Fade" to MixTransition(4),
    "Rise" to MixTransition(8, FadeShape.Late, BassMode.Late, MixFilter.LowPass),
    "Blend" to MixTransition(6, FadeShape.Early, BassMode.Early),
)

internal fun MixTransition.shortName(): String =
    recipes.entries.firstOrNull { it.value == this }?.key ?: when {
        matched -> "Beat match"
        useBars -> if (bars == 1) "1 bar" else "$bars bars"
        seconds == 0 -> "No overlap"
        seconds > 0 -> "$seconds s"
        else -> "Custom"
    }

@Composable
internal fun MixHeader(mix: PlaylistMix, paused: Boolean, toggle: () -> Unit, edit: () -> Unit, flow: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowButton(flow)
        MixToggle(mix.enabled, toggle)
        if (mix.enabled) IconButton(edit) { Icon(Icons.Rounded.Tune, "Edit mix") }
    }
    if (mix.enabled && paused) Text("Mix is paused by your power settings.", color = Muted)
}

@Composable
internal fun MixToggle(enabled: Boolean, toggle: () -> Unit) {
    FilterChip(selected = enabled, onClick = toggle,
        shape = CircleShape, label = { Text(if (enabled) "Mix on" else "Mix") },
        leadingIcon = { Icon(Icons.Rounded.GraphicEq, null, Modifier.size(18.dp)) })
}

@Composable
internal fun MixLink(from: Track, to: Track, value: MixTransition, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val label = if (from.id == to.id) "Repeat" else value.shortName()
    if (widePlaylist()) {
        TextButton(onClick, modifier = Modifier.widthIn(max = 172.dp).heightIn(min = 48.dp).semantics {
            contentDescription = "Mix ${from.title} into ${to.title}, $label"
        }, shape = mixShape(), colors = ButtonDefaults.textButtonColors(containerColor = accent.copy(.1f))) {
            Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
            SingleLineLabel("Mix · $label", Modifier.weight(1f, fill = false).padding(horizontal = 6.dp),
                style = MaterialTheme.typography.labelMedium)
            Icon(Icons.Rounded.ArrowDownward, null, Modifier.size(16.dp))
        }
        return
    }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalDivider(Modifier.width(25.dp), color = accent.copy(.22f))
        TextButton(onClick, modifier = Modifier.heightIn(min = 48.dp).semantics {
            contentDescription = "Mix ${from.title} into ${to.title}, $label"
        }, contentPadding = PaddingValues(0.dp)) {
            Row(Modifier.background(accent.copy(.09f), CircleShape).padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(16.dp))
                SingleLineLabel("Mix · $label", style = MaterialTheme.typography.labelMedium)
                Icon(Icons.Rounded.ChevronRight, null, Modifier.size(16.dp))
            }
        }
        HorizontalDivider(Modifier.weight(1f), color = accent.copy(.16f))
    }
}

@Composable
private fun mixShape() = when {
    LocalSpotifyStyle.current -> RoundedCornerShape(10.dp)
    LocalPulseInterface.current -> RoundedCornerShape(24.dp, 10.dp, 24.dp, 10.dp)
    LocalEmberInterface.current -> RoundedCornerShape(22.dp)
    else -> RoundedCornerShape(16.dp)
}

@Composable
private fun DeckTrack(track: Track, colour: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Artwork(track.artwork, 46.dp, radius = 6.dp)
        Column(Modifier.weight(1f)) {
            SingleLineLabel(track.title, fontWeight = FontWeight.Bold)
            SingleLineLabel(track.artist, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        if (track.duration > 0) Text(clock(track.duration), style = MaterialTheme.typography.labelMedium)
        Box(Modifier.size(9.dp).background(colour, CircleShape))
    }
}

@Composable
internal fun PairEditor(
    from: Track, to: Track, initial: MixTransition, paused: Boolean,
    save: (MixTransition?) -> Unit, preview: (MixTransition) -> Unit, close: () -> Unit,
    peaks: Pair<FloatArray?, FloatArray?>? = null, playing: Boolean = false, progress: Float? = null,
    detect: suspend () -> MixTransition? = { null },
) {
    var raw by rememberSaveable(from.id, to.id) { mutableStateOf(Json.encodeToString(initial)) }
    val value = remember(raw) { Json.decodeFromString<MixTransition>(raw) }
    fun update(next: MixTransition) { if (playing) preview(value); raw = Json.encodeToString(next) }
    var checking by remember { mutableStateOf(false) }
    var unmatched by remember { mutableStateOf(false) }
    var detail by rememberSaveable(from.id, to.id) { mutableStateOf<String?>(null) }
    fun toggle(name: String) { detail = if (detail == name) null else name }
    LaunchedEffect(checking) {
        if (checking) {
            val suggested = detect()
            unmatched = suggested == null
            if (suggested != null) {
                val latest = Json.decodeFromString<MixTransition>(raw)
                update(latest.copy(seconds = -1, bpm = suggested.bpm, bars = suggested.bars,
                    beatShiftMs = suggested.beatShiftMs, tempoRatio = suggested.tempoRatio))
            }
            checking = false
        }
    }
    val duration = value.durationMs(from.duration, to.duration)
    val dark = MaterialTheme.colorScheme.surface.luminance() < .4f
    val wide = widePlaylist()
    val (outgoing, incoming) = when {
        !wide -> Color(0xFF64D5FB) to Color(0xFFF8A1DF)
        LocalSpotifyStyle.current -> Color(0xFF57E69C) to Color(0xFFE2F5DE)
        LocalPulseInterface.current -> PulseCitron to PulsePeriwinkle
        LocalEmberInterface.current -> Color(0xFFFFB460) to Color(0xFFFF8394)
        else -> Color(0xFF64D5FB) to Color(0xFFF8A1DF)
    }
    val timelineHeight = if (wide)
        (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - 260.dp).coerceIn(96.dp, 196.dp)
        else 166.dp
    val same = from.id == to.id
    val canPreview = !checking && !paused && !same && from.duration > 0L
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.Rounded.Close, "Cancel") }
            SingleLineLabel("Transition", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton({ save(null) }) { Icon(Icons.Rounded.Restore, "Reset to playlist default") }
            TextButton({ save(value) }, enabled = !same && !checking) { Text("Save", fontWeight = FontWeight.Bold) }
        }
        val decks: @Composable () -> Unit = {
            DeckTrack(from, if (dark) outgoing else lerp(outgoing, Color.Black, .48f))
            Box(Modifier.fillMaxWidth().height(timelineHeight).clip(if (wide) mixShape() else RoundedCornerShape(16.dp))
                .background(Color(0xFF19191E)), contentAlignment = Alignment.Center) {
                MixTimeline(value, duration, peaks, progress, outgoing, incoming)
                FilledIconButton({ preview(value) }, enabled = canPreview, colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color.DarkGray)) {
                    Icon(if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, if (playing) "Stop preview" else "Preview transition")
                }
            }
            DeckTrack(to, if (dark) incoming else lerp(incoming, Color.Black, .48f))
            val message = when {
                same -> "Repeated recordings play without a crossfade."
                paused -> "Mix is paused by your power settings."
                from.duration <= 0L -> "Preview needs the first song’s duration."
                else -> null
            }
            if (message != null) Text(message, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        val adjustments: @Composable () -> Unit = {
            if (!same) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clip(CircleShape).clickable(enabled = !checking) { toggle("Timing") }
                        .heightIn(min = 48.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        val label = when {
                            duration == 0L -> "Off"
                            value.useBars -> if (value.bars == 1) "1 bar" else "${value.bars} bars"
                            value.seconds < 0 -> "Auto · %.1f s".format(duration / 1000.0)
                            else -> "%.1f s".format(duration / 1000.0)
                        }
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(label, fontWeight = FontWeight.SemiBold)
                            if (value.matched) Text("%d BPM · %+.1f%%".format(value.bpm, (value.tempoRatio - 1f) * 100f),
                                style = MaterialTheme.typography.labelSmall, color = Muted)
                        }
                        Icon(if (detail == "Timing") Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "Overlap and timing")
                    }
                    FilterChip(value.matched, {
                        unmatched = false
                        if (value.matched) update(value.copy(tempoRatio = 0f, beatShiftMs = 0))
                        else {
                            if (playing) preview(value)
                            checking = true
                        }
                    }, enabled = !checking && !paused, leadingIcon = {
                        Icon(Icons.Rounded.GraphicEq, null, Modifier.size(16.dp))
                    }, label = { Text(if (checking) "Checking…" else if (value.matched) "Matched" else "Match beats") })
                }
                if (unmatched) Text("No compatible beats found. Use downloads or analyse streams in Aura Flow first.",
                    color = Muted, style = MaterialTheme.typography.bodySmall)
                if (value.matched && duration != value.durationMs(0, 0))
                    Text("Short track. Reduce the bars or offset to sync.", color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                if (detail == "Timing" && !checking) {
                    val units = listOf("Auto", "Off", "Seconds", "Bars")
                    val unit = when {
                        value.useBars -> "Bars"
                        value.seconds == 0 -> "Off"
                        value.seconds > 0 -> "Seconds"
                        else -> "Auto"
                    }
                    ChoiceStrip("Overlap", units, unit, onSelect = {
                        val free = value.copy(tempoRatio = 0f, beatShiftMs = 0)
                        update(when (it) {
                            "Bars" -> if (value.useBars) value else free.copy(bars = 4, seconds = -1)
                            "Seconds" -> free.copy(bars = 0, seconds = (duration / 1000).toInt().coerceIn(1,12))
                            "Off" -> free.copy(bars = 0, seconds = 0)
                            else -> free.copy(bars = 0, seconds = -1)
                        })
                    })
                    if (value.useBars) {
                        if (value.matched) {
                            val maxBars = (1..8).lastOrNull {
                                val candidate = value.copy(bars = it)
                                candidate.durationMs(from.duration, to.duration) == candidate.durationMs(0, 0)
                            } ?: 1
                            if (maxBars > 1) MixSlider("Bars", value.bars, 1, maxBars) { update(value.copy(bars = it)) }
                            MixSlider("Beat offset · ms", value.beatShiftMs, -450, 450) { update(value.copy(beatShiftMs = it)) }
                        } else {
                            MixSlider("Bars", value.bars, 1, 8) { update(value.copy(bars = it)) }
                            MixSlider("Tempo · BPM (4/4)", value.bpm, 60, 200) { update(value.copy(bpm = it)) }
                        }
                    } else if (value.seconds > 0) {
                        MixSlider("Overlap · seconds", value.seconds, 1, 12) { update(value.copy(seconds = it)) }
                    }
                }
                if (duration > 0L) {
                    val modes = listOf("Smooth", "Early", "Late")
                    val fields = listOf("Volume" to modes[value.shape.ordinal],
                        "Bass EQ" to value.bass.label.removeSuffix(" bass"), "Effects" to value.filter.label)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(LocalContentColor.current.copy(.065f))) {
                        for ((name, setting) in fields) {
                            val open = detail == name
                            Column(Modifier.weight(1f).background(if (open) MaterialTheme.colorScheme.primary.copy(.14f)
                                else Color.Transparent).clickable(enabled = !checking) { toggle(name) }
                                .padding(horizontal = 3.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(name, style = MaterialTheme.typography.labelSmall, color = Muted)
                                Text(setting, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                    if (!checking) when (detail) {
                        "Volume" -> {
                            ChoiceStrip("Volume", modes, modes[value.shape.ordinal], onSelect = {
                                update(value.copy(shape = FadeShape.entries[modes.indexOf(it)]))
                            })
                            MixSlider("Fade timing · %", value.midpoint, 10, 90) { update(value.copy(midpoint = it)) }
                        }
                        "Bass EQ" -> ChoiceStrip("Bass EQ", BassMode.entries.map { it.label }, value.bass.label,
                            onSelect = { label -> update(value.copy(bass = BassMode.entries.first { it.label == label })) })
                        "Effects" -> ChoiceStrip("Effects", MixFilter.entries.map { it.label }, value.filter.label,
                            onSelect = { label -> update(value.copy(filter = MixFilter.entries.first { it.label == label })) })
                    }
                }
                if (!checking) ChoiceStrip("Preset", recipes.keys.toList(),
                    recipes.entries.firstOrNull { it.value == value }?.key ?: "Custom",
                    onSelect = {
                        unmatched = false
                        detail = null
                        update(value.withRecipe(recipes.getValue(it)))
                    })
            }
        }
        if (wide && !same) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Column(Modifier.weight(.95f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) { decks() }
                Column(Modifier.weight(1.05f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) { adjustments() }
            }
        } else {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                decks()
                adjustments()
            }
        }
    }
}

// A preset changes the sound without undoing a detected beat grid or a manual nudge.
internal fun MixTransition.withRecipe(recipe: MixTransition): MixTransition =
    if (!matched) recipe else copy(shape = recipe.shape, filter = recipe.filter,
        bass = recipe.bass, midpoint = recipe.midpoint)

@Composable
private fun MixSlider(label: String, value: Int, min: Int, max: Int, change: (Int) -> Unit) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(value.toString(), fontWeight = FontWeight.Bold)
        }
        Slider(value.toFloat(), { change(it.roundToInt()) }, valueRange = min.toFloat()..max.toFloat(),
            steps = if (max <= 12) max - min - 1 else 0, modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun MixTimeline(value: MixTransition, duration: Long, peaks: Pair<FloatArray?, FloatArray?>?, progress: Float?, outgoingColour: Color, incomingColour: Color) {
    Canvas(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp)) {
        val w = size.width
        val h = size.height
        val span = if (duration == 0L) .001f else (duration.toFloat() / (duration + 2 * PREVIEW_MARGIN_MS))
        val left = (1f - span) * .5f
        drawRect(Color.White.copy(.05f), Offset(w * left, 0f), androidx.compose.ui.geometry.Size(w * span, h))
        if (value.useBars) {
            for (i in 0..value.bars * 4) {
                val x = w * (left + span * i / (value.bars * 4))
                drawLine(Color.White.copy(if (i % 4 == 0) .32f else .11f), Offset(x, 0f), Offset(x, h))
            }
        } else for (i in 0..8) drawLine(Color.White.copy(.12f), Offset(i * w / 8, 0f), Offset(i * w / 8, h))
        progress?.let {
            val x = w * it.coerceIn(0f, 1f)
            drawLine(Color.White, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
        }
        for (incoming in listOf(false, true)) {
            val y = h * (if (incoming) .76f else .24f)
            val tone = if (incoming) incomingColour else outgoingColour
            val samples = if (incoming) peaks?.second else peaks?.first
            fun gain(x: Float): Float {
                val blend = value.blend((x - left) / span)
                return crossfadeGain(if (incoming) blend else 1f - blend)
            }
            var previous = Offset(0f, y + h * (.18f - .36f * gain(0f)))
            for (i in 1..180) {
                val x = i / 180f
                val volume = gain(x)
                val level = y + h * (.18f - .36f * volume)
                val index = if (incoming) (x - left) else (1f - left - x)
                val peak = samples?.let { it.getOrNull((index * (duration + 2 * PREVIEW_MARGIN_MS) / 100f).toInt()) }
                val amplitude = (peak ?: .76f) * h * .19f * volume
                drawLine(tone.copy(if (peak != null) .65f else .18f), Offset(w*x, y-amplitude), Offset(w*x, y+amplitude), w/210)
                val next = Offset(w*x, level)
                drawLine(tone, previous, next, 2.dp.toPx(), StrokeCap.Round)
                previous = next
            }
        }
    }
}

@Composable
internal fun SpotifyPlaylistActions(
    enabled: Boolean, mix: PlaylistMix, paused: Boolean, play: () -> Unit, shuffle: () -> Unit,
    add: () -> Unit, toggle: () -> Unit, edit: () -> Unit,
    download: (() -> Unit)? = null, canMix: Boolean = true, flow: () -> Unit = {},
) {
    val accent = spotifyAccent()
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        download?.let { IconButton(it) { Icon(Icons.Rounded.DownloadForOffline, "Download playlist") } }
        Spacer(Modifier.weight(1f))
        IconButton(shuffle, enabled = enabled) { Icon(Icons.Rounded.Shuffle, "Shuffle") }
        FilledIconButton(play, Modifier.size(54.dp), enabled = enabled,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent, contentColor = accent.readableInk())) {
            Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(32.dp))
        }
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        AssistChip(add, { Text("Add") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) }, shape = CircleShape)
        if (canMix) {
            FlowButton(flow)
            MixToggle(mix.enabled, toggle)
            if (mix.enabled) IconButton(edit) { Icon(Icons.Rounded.Tune, "Edit mix") }
        }
    }
    if (canMix && mix.enabled && paused) Text("Mix is paused by your power settings.", color = Muted)
    Spacer(Modifier.height(8.dp))
}
