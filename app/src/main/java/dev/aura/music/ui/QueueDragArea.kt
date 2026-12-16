package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.aura.music.QueueEntry
import kotlin.math.*
import kotlinx.coroutines.*

/**
 * The persistent parent handles touch, while optimistic rows and a floating tile follow the finger.
 */
@Composable
internal fun QueueDragArea(
    entries: List<QueueEntry>,
    listState: LazyListState,
    onPlace: (String, String, Boolean) -> Unit,
    onDragging: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (List<QueueEntry>, String?) -> Unit,
) {
    val latest by rememberUpdatedState(entries)
    val place by rememberUpdatedState(onPlace)
    val changed by rememberUpdatedState(onDragging)
    val edge = with(LocalDensity.current) { 48.dp.toPx() }
    val speed = with(LocalDensity.current) { 12.dp.toPx() }
    var dragged by remember { mutableStateOf<QueueEntry?>(null) }
    var preview by remember { mutableStateOf<List<QueueEntry>?>(null) }
    var center by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableIntStateOf(68) }
    val c = LocalContentColor.current

    fun placeAtCenter() {
        val id = dragged?.id ?: return
        val display = preview ?: latest
        val target =
            listState.layoutInfo.visibleItemsInfo
                .filter { item -> display.any { it.id == item.key } }
                .minByOrNull { abs(center - it.offset - it.size / 2f) } ?: return
        val from = display.indexOfFirst { it.id == id }
        val to = display.indexOfFirst { it.id == target.key }
        if (from < 0 || to < 0 || from == to) return
        preview = display.toMutableList().apply { add(to, removeAt(from)) }
        // Anchors are idempotent even when several live moves are awaiting the service.
        place(id, target.key as String, to > from)
    }
    LaunchedEffect(entries.map { it.id }, dragged?.id) {
        val pending = preview ?: return@LaunchedEffect
        if (pending.map { it.id }.toSet() != entries.map { it.id }.toSet()) {
            preview = null
            dragged = null
            changed(false)
        } else if (dragged == null) {
            if (pending.map { it.id } != entries.map { it.id }) delay(2000)
            preview = null
        }
    }
    LaunchedEffect(dragged?.id) {
        if (dragged == null) return@LaunchedEffect
        listState.stopScroll()
        while (isActive) {
            val end = listState.layoutInfo.viewportEndOffset
            val scroll =
                when {
                    center < edge -> -speed
                    center > end - edge -> speed
                    else -> 0f
                }
            if (scroll != 0f) {
                listState.scrollBy(scroll)
                placeAtCenter()
            }
            delay(16)
        }
    }
    Box(
        modifier.clipToBounds().pointerInput(listState, edge) {
            awaitEachGesture {
                val down =
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (latest.size < 2 || down.position.x < size.width - edge) return@awaitEachGesture
                val hit =
                    listState.layoutInfo.visibleItemsInfo.firstOrNull {
                        down.position.y >= it.offset &&
                            down.position.y <= it.offset + it.size &&
                            latest.any { entry -> entry.id == it.key }
                    } ?: return@awaitEachGesture
                val entry = latest.find { it.id == hit.key } ?: return@awaitEachGesture
                down.consume()
                rowHeight = hit.size
                center = hit.offset + hit.size / 2f
                preview = latest
                dragged = entry
                changed(true)
                try {
                    while (dragged?.id == entry.id) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.find { it.id == down.id } ?: break
                        center += change.positionChange().y
                        change.consume()
                        placeAtCenter()
                        if (!change.pressed) break
                    }
                } finally {
                    dragged = null
                    changed(false)
                }
            }
        }
    ) {
        content(preview ?: entries, dragged?.id)
        dragged?.let { entry ->
            Row(
                Modifier.fillMaxWidth()
                    .offset {
                        IntOffset(
                            0,
                            (center - rowHeight / 2f)
                                .roundToInt()
                                .coerceIn(
                                    0,
                                    (listState.layoutInfo.viewportEndOffset - rowHeight)
                                        .coerceAtLeast(0),
                                ),
                        )
                    }
                    .background(
                        if (c == Color.White) Color(0xFF25252B) else Color(0xFFF0F0F3),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .clearAndSetSemantics {},
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(entry.track.artwork, 52.dp, radius = 8.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    SingleLineLabel(entry.track.title, color = c)
                    Text(
                        entry.track.artist,
                        color = c.copy(.65f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(Icons.Rounded.DragHandle, null, Modifier.size(48.dp).padding(12.dp), tint = c)
            }
        }
    }
}
