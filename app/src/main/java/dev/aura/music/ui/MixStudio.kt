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
        useBars -> "$bars bars"
        seconds == 0 -> "No overlap"
        seconds > 0 -> "$seconds s"
        else -> "Custom"
    }

@Composable
internal fun MixHeader(mix: PlaylistMix, paused: Boolean, toggle: () -> Unit, edit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        MixToggle(mix.enabled, toggle)
        if (mix.enabled) TextButton(onClick = edit) { ActionLabel("Edit transitions") }
        else if (!LocalSimpleInterface.current) Text("Blend songs as they play", style = MaterialTheme.typography.bodySmall, color = Muted)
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
) {
    var raw by rememberSaveable(from.id, to.id) { mutableStateOf(Json.encodeToString(initial)) }
    val value = remember(raw) { Json.decodeFromString<MixTransition>(raw) }
    fun update(next: MixTransition) { if (playing) preview(value); raw = Json.encodeToString(next) }
    val duration = value.durationMs(from.duration, to.duration)
    val dark = MaterialTheme.colorScheme.surface.luminance() < .4f
    val cyan = if (dark) Color(0xFF64D5FB) else Color(0xFF006689)
    val pink = if (dark) Color(0xFFF8A1DF) else Color(0xFFA00066)
    val same = from.id == to.id
    val canPreview = !paused && !same && from.duration > 0L
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(close) { Icon(Icons.Rounded.Close, "Cancel") }
            SingleLineLabel("Transition", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton({ save(value) }, enabled = !same) { Text("Save", fontWeight = FontWeight.Bold) }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            DeckTrack(from, cyan)
            Box(Modifier.fillMaxWidth().height(166.dp).clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF19191E)), contentAlignment = Alignment.Center) {
                MixTimeline(value, duration, peaks, progress)
                FilledIconButton({ preview(value) }, enabled = canPreview, colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color.White, contentColor = Color.Black, disabledContainerColor = Color.DarkGray)) {
                    Icon(if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, if (playing) "Stop preview" else "Preview transition")
                }
            }
            DeckTrack(to, pink)
            val message = when {
                same -> "Repeated recordings play without a crossfade."
                paused -> "Mix is paused by your power settings."
                from.duration <= 0L -> "Preview needs the first song’s duration."
                duration == 0L -> "No overlap"
                else -> "%.1f s overlap · Preview starts 4 s before the mix".format(duration / 1000.0)
            }
            Text(message, color = Muted, style = MaterialTheme.typography.bodySmall)
            if (!same) {
                ChoiceStrip("Preset", recipes.keys.toList(), recipes.entries.firstOrNull { it.value == value }?.key ?: "Custom",
                    onSelect = { update(recipes.getValue(it)) })
                val units = listOf("Auto", "Off", "Seconds", "Bars")
                val unit = when {
                    value.useBars -> "Bars"
                    value.seconds == 0 -> "Off"
                    value.seconds > 0 -> "Seconds"
                    else -> "Auto"
                }
                ChoiceStrip("Overlap", units, unit, onSelect = {
                    update(when (it) {
                        "Bars" -> value.copy(bars = 4, seconds = -1)
                        "Seconds" -> value.copy(bars = 0, seconds = (duration / 1000).toInt().coerceIn(1,12))
                        "Off" -> value.copy(bars = 0, seconds = 0)
                        else -> value.copy(bars = 0, seconds = -1)
                    })
                })
                if (value.useBars) {
                    MixSlider("Bars", value.bars, 1, 8) { update(value.copy(bars = it)) }
                    MixSlider("Tempo · BPM (4/4)", value.bpm, 60, 200) { update(value.copy(bpm = it)) }
                } else if (value.seconds > 0) {
                    MixSlider("Overlap · seconds", value.seconds, 1, 12) { update(value.copy(seconds = it)) }
                }
                if (duration > 0L) {
                    MixSlider("Fade timing · %", value.midpoint, 10, 90) { update(value.copy(midpoint = it)) }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val wide = maxWidth >= 350.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.1f
                        val modes = listOf("Smooth", "Early", "Late")
                        val fields: @Composable (Modifier) -> Unit = { modifier ->
                            Box(modifier) { OptionMenu("Volume", modes[value.shape.ordinal], modes) {
                                update(value.copy(shape = FadeShape.entries[modes.indexOf(it)]))
                            } }
                            Box(modifier) { OptionMenu("Bass EQ", value.bass.label, BassMode.entries.map { it.label }) { label ->
                                update(value.copy(bass = BassMode.entries.first { it.label == label }))
                            } }
                            Box(modifier) { OptionMenu("Effects", value.filter.label, MixFilter.entries.map { it.label }) { label ->
                                update(value.copy(filter = MixFilter.entries.first { it.label == label }))
                            } }
                        }
                        if (wide) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { fields(Modifier.weight(1f)) }
                        else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { fields(Modifier.fillMaxWidth()) }
                    }
                }
                Text("Preview pauses playback and keeps your queue. Save to keep this transition.", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            TextButton({ save(null) }) { Text("Reset to playlist default") }
        }
    }
}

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
private fun MixTimeline(value: MixTransition, duration: Long, peaks: Pair<FloatArray?, FloatArray?>?, progress: Float?) {
    Canvas(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp)) {
        val w = size.width
        val h = size.height
        val span = if (duration == 0L) .001f else (duration.toFloat() / (duration + 2 * PREVIEW_MARGIN_MS))
        val left = (1f - span) * .5f
        drawRect(Color.White.copy(.05f), Offset(w * left, 0f), androidx.compose.ui.geometry.Size(w * span, h))
        for (i in 0..8) drawLine(Color.White.copy(.12f), Offset(i * w / 8, 0f), Offset(i * w / 8, h))
        progress?.let {
            val x = w * it.coerceIn(0f, 1f)
            drawLine(Color.White, Offset(x, 0f), Offset(x, h), 1.dp.toPx())
        }
        for (incoming in listOf(false, true)) {
            val y = h * (if (incoming) .76f else .24f)
            val tone = if (incoming) Color(0xFFF8A1DF) else Color(0xFF64D5FB)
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
    add: () -> Unit, preview: () -> Unit, toggle: () -> Unit, edit: () -> Unit,
    download: (() -> Unit)? = null, canMix: Boolean = true,
) {
    val accent = spotifyAccent()
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        download?.let { IconButton(it) { Icon(Icons.Rounded.DownloadForOffline, "Download playlist") } }
        if (enabled) IconButton(preview) { Icon(Icons.Rounded.Headphones, "Preview mix") }
        Spacer(Modifier.weight(1f))
        IconButton(shuffle, enabled = enabled) { Icon(Icons.Rounded.Shuffle, "Shuffle") }
        FilledIconButton(play, Modifier.size(54.dp), enabled = enabled,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent, contentColor = accent.readableInk())) {
            Icon(Icons.Rounded.PlayArrow, "Play", Modifier.size(32.dp))
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(add, { Text("Add") }, leadingIcon = { Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)) }, shape = CircleShape)
        if (canMix) {
            MixToggle(mix.enabled, toggle)
            if (mix.enabled) AssistChip(edit, { Text("Edit mix") }, shape = CircleShape,
                leadingIcon = { Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp)) })
        }
    }
    if (canMix && mix.enabled && paused) Text("Mix is paused by your power settings.", color = Muted)
    Spacer(Modifier.height(8.dp))
}
