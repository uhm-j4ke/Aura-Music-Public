package dev.aura.music.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.aura.music.QueueEntry

/** Duration of queued recordings, excluding the track already playing. Never report a partial total. */
internal fun queueSummary(rows: List<QueueEntry>): String? {
    if (rows.isEmpty()) return null
    val count = if (rows.size == 1) "1 song" else "${rows.size} songs"
    var total = 0L
    for (entry in rows) {
        val length = entry.track.duration
        if (length <= 0 || length > Long.MAX_VALUE - total) return count
        total += length
    }
    return "$count · ${listeningDuration(total)}"
}

@Composable
internal fun UpcomingQueuePanel(
    current: QueueEntry?,
    upcoming: List<QueueEntry>,
    shuffle: Boolean,
    repeat: Int,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onClear: () -> Unit,
    onPlay: (String) -> Unit,
    onRemove: (String, Boolean) -> Unit,
    onMove: (String, Int) -> Unit,
    listState: LazyListState = rememberLazyListState(),
    message: String? = null,
    onPlace: (String, String, Boolean) -> Unit = { _, _, _ -> },
    infinite: Boolean = false,
    onInfinite: (Boolean) -> Unit = {},
    onSavePlaylist: (() -> Unit)? = null,
    priorityIds: Set<String> = emptySet(),
    onPriorityCopy: ((QueueEntry) -> Unit)? = null,
) {
    var dragActive by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var queueMenu by remember { mutableStateOf(false) }
    val layout = LocalPlayerControlsStyle.current.layout
    val pulse = layout == PlayerLayout.Pulse
    val spotify = layout == PlayerLayout.Spotify
    val ember = layout == PlayerLayout.Ember
    val classic = layout == PlayerLayout.Classic
    val motion = LocalInterfaceMotion.current
    val ink = LocalContentColor.current
    val accent = when {
        spotify -> if (ink == Color.Black) spotifyLightColors.plum else spotifyAccent()
        pulse -> if (ink == Color.White) Color(0xFFCF9AFF) else PulseViolet
        ember -> MaterialTheme.colorScheme.primary
        else -> LocalPlayerControlsStyle.current.classicShroud.detailAccent(ink)
    }
    val family = if (classic) FontFamily.Serif else null
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("Queue", Modifier.weight(1f).semantics { heading() }, fontFamily = family,
                fontSize = if (pulse) 33.sp else 29.sp, fontWeight = if (classic) FontWeight.Normal else FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            PlayerControlButton(Icons.Rounded.Shuffle, if (shuffle) "Turn shuffle off" else "Shuffle queue", onShuffle,
                PlayerGesture.Shuffle, ink = if (shuffle) accent else ink, checked = shuffle,
                tone = if (pulse) ink.copy(.08f) else Color.Transparent, corner = 18.dp)
            PlayerControlButton(if (repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                when (repeat) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" }, onRepeat, PlayerGesture.Repeat,
                ink = if (repeat != 0) accent else ink, checked = repeat != 0, tone = if (pulse) ink.copy(.08f) else Color.Transparent, corner = 18.dp)
            Box {
                PlayerControlButton(Icons.Rounded.MoreHoriz, "Queue options", { queueMenu = true }, PlayerGesture.Menu,
                    tone = if (pulse) ink.copy(.08f) else Color.Transparent, corner = 18.dp)
                AuraPopup(queueMenu, onDismissRequest = { queueMenu = false }) {
                    if (onSavePlaylist != null) AuraMenuItem(
                        text = { Text("Save as playlist") },
                        enabled = !dragActive && (current != null || upcoming.isNotEmpty()),
                        onClick = { queueMenu = false; onSavePlaylist() },
                    )
                    AuraMenuItem(
                        text = { Text(if (infinite) "Turn infinite playback off" else "Turn infinite playback on") },
                        trailingIcon = if (infinite) ({ Icon(Icons.Rounded.Check, "On") }) else null,
                        onClick = { queueMenu = false; onInfinite(!infinite) },
                    )
                    AuraMenuItem(text = { Text("Clear queue") }, enabled = !dragActive && upcoming.isNotEmpty(),
                        onClick = { queueMenu = false; confirmClear = true })
                }
            }
        }
        message?.let { Text(it, color = ink.copy(.82f), fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)) }
        SongEntrances("up-next", isScrolling = { listState.isScrollInProgress || dragActive }) {
            QueueDragArea(upcoming, listState, onPlace, { dragActive = it }, Modifier.weight(1f).fillMaxWidth()) { displayed, draggedId ->
                val hasManual = (spotify || ember) && displayed.firstOrNull()?.id in priorityIds
                val normalStart = if (hasManual) displayed.indexOfFirst { it.id !in priorityIds } else -1
                val firstGroup = if (normalStart > 0) displayed.subList(0, normalStart) else displayed
                val selection = if (normalStart > 0) displayed.subList(normalStart, displayed.size) else emptyList()
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(if (pulse) 5.dp else 2.dp),
                ) {
                    current?.let { entry ->
                        item(key = "now-playing") {
                            QueueSectionTitle("Now playing", family)
                            QueueTrack(entry, Modifier.fillMaxWidth(), pulse, family, accent, marked = true)
                        }
                    }
                    item(key = "upcoming-heading") {
                        QueueSectionTitle(when {
                            repeat == 1 -> "After repeat"
                            hasManual -> "Play next"
                            else -> "Up next"
                        }, family, remember(firstGroup) { queueSummary(firstGroup) })
                        if (displayed.isEmpty()) Text("Your queue is empty.", color = ink.copy(.68f),
                            modifier = Modifier.padding(vertical = 12.dp))
                    }
                    fun LazyListScope.trackRows(rows: List<QueueEntry>) {
                        items(rows, key = { entry -> entry.id }) { entry ->
                            var menu by remember { mutableStateOf(false) }
                            val canMoveUp = entry.id != displayed.first().id
                            val canMoveDown = entry.id != displayed.last().id
                            val move = if (motion) Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null) else Modifier
                            val placement = Modifier.fillMaxWidth().then(move).alpha(if (draggedId == entry.id) 0f else 1f)
                            val copy = onPriorityCopy?.let { add -> { if (!dragActive) add(entry) } }
                            val row = Modifier.semantics {
                                customActions = listOfNotNull(
                                    copy?.let { CustomAccessibilityAction("Add a copy to Play next") { it(); true } },
                                    if (canMoveUp) CustomAccessibilityAction("Move up") { onMove(entry.id, -1); true } else null,
                                    if (canMoveDown) CustomAccessibilityAction("Move down") { onMove(entry.id, 1); true } else null,
                                    CustomAccessibilityAction("Remove from queue") { onRemove(entry.id, true); true },
                                )
                            }
                            val trackRow: @Composable (Modifier) -> Unit = { modifier ->
                                QueueTrack(entry, modifier.then(row), pulse, family, accent, onPlay = { onPlay(entry.id) }) {
                                    if (entry.id in priorityIds) QueuedNextIcon()
                                    Box {
                                        PlayerControlButton(Icons.Rounded.MoreHoriz, "Queue actions for ${entry.track.title}", { menu = true },
                                            PlayerGesture.Menu, iconSize = 20.dp, tone = if (pulse) ink.copy(.07f) else Color.Transparent)
                                        AuraPopup(menu, onDismissRequest = { menu = false }) {
                                            if (canMoveUp) AuraMenuItem(text = { Text("Play next") }, onClick = {
                                                val index = upcoming.indexOfFirst { it.id == entry.id }
                                                if (index > 0) onMove(entry.id, -index)
                                                menu = false
                                            })
                                            if (copy != null) AuraMenuItem(text = { Text("Add a copy to Play next") },
                                                onClick = { menu = false; copy() })
                                            if (canMoveUp) AuraMenuItem(text = { Text("Move up") }, onClick = { onMove(entry.id, -1); menu = false })
                                            if (canMoveDown) AuraMenuItem(text = { Text("Move down") }, onClick = { onMove(entry.id, 1); menu = false })
                                            AuraMenuItem(text = { Text("Remove") }, onClick = { onRemove(entry.id, true); menu = false })
                                        }
                                    }
                                    if (displayed.size > 1) {
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.Rounded.DragHandle, "Drag to reorder", Modifier.size(48.dp).padding(13.dp), tint = ink.copy(.63f))
                                    }
                                }
                            }
                            QueueSwipeRow(entry.id, copy, motion, modifier = placement,
                                trailingInset = 48.dp, accessibilityLabel = null,
                                onRemove = { onRemove(entry.id, true) }, content = trackRow)
                            if (classic) HorizontalDivider(color = ink.copy(.09f))
                        }
                    }
                    trackRows(firstGroup)
                    if (selection.isNotEmpty()) {
                        item(key = "selection-heading") {
                            QueueSectionTitle("From your selection", family, remember(selection) { queueSummary(selection) })
                        }
                        trackRows(selection)
                    }
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear the upcoming queue?") },
        text = { Text("The current song will keep playing. You can undo this action.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; onClear() }) { Text("Clear queue") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep queue") } },
    )
}

@Composable
private fun QueueSectionTitle(label: String, family: FontFamily?, summary: String? = null) {
    FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.align(Alignment.CenterVertically).padding(end = 8.dp).semantics { heading() }, fontFamily = family,
            fontWeight = if (family == null) FontWeight.Bold else FontWeight.Normal, fontSize = 18.sp)
        if (summary != null) {
            Text(summary, Modifier.align(Alignment.CenterVertically), fontFamily = family,
                color = LocalContentColor.current.copy(.75f), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun QueueTrack(
    entry: QueueEntry,
    modifier: Modifier,
    pulse: Boolean,
    family: FontFamily?,
    accent: Color,
    marked: Boolean = false,
    onPlay: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val ink = LocalContentColor.current
    val content: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = if (pulse) 62.dp else 54.dp)
            .padding(start = if (pulse) 9.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
            val track = Modifier.weight(1f).heightIn(min = 48.dp)
            Row(if (onPlay == null) track else track.clickable(onClick = onPlay), verticalAlignment = Alignment.CenterVertically) {
                Artwork(entry.track.artwork, if (marked) 46.dp else 40.dp, radius = if (pulse) 12.dp else 5.dp)
                Column(Modifier.weight(1f).padding(start = 10.dp, end = 3.dp)) {
                    SongTitle(entry.track.title, fontFamily = family, fontWeight = if (family == null) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (marked) accent else ink, fontSize = 15.sp)
                    Text(entry.track.artist, color = ink.copy(.72f), fontFamily = family,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            actions()
        }
    }
    SongEntranceItem(entry.id, modifier) {
        if (pulse) CompositionLocalProvider(LocalPulseInterface provides true, LocalSpotifyStyle provides false) {
            SongTile(entry.track.artwork, Modifier, marked, content)
        } else content()
    }
}
