package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track
import kotlin.math.abs

@Composable
internal fun Modifier.pillGlass(ink: Color, height: Dp): Modifier {
    val edge = remember(ink) {
        Brush.verticalGradient(listOf(ink.copy(.46f), ink.copy(.20f), ink.copy(.38f)))
    }
    return uniqueDockGlass(ink, height / 2).border(1.25.dp, edge, CircleShape)
}

/** One capsule in either orientation. Only the backdrop travels during portrait minimisation. */
@Composable
internal fun PillPlayer(
    track: Track, position: Long, duration: Long, requested: Boolean, artwork: Modifier,
    open: () -> Unit, toggle: () -> Unit, next: () -> Unit, previous: () -> Unit,
    modifier: Modifier = Modifier, compact: Boolean = false, expansion: Float = 1f,
    expandedWidth: Dp? = null, expand: () -> Unit = {},
) {
    val ink = LocalContentColor.current
    val travel = LocalDockSurfaceTransition.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val onOpen by rememberUpdatedState(open)
    val onNext by rememberUpdatedState(next)
    val onPrevious by rememberUpdatedState(previous)
    BoxWithConstraints(modifier) {
        val width = expandedWidth ?: maxWidth
        val wide = expandedWidth != null
        val height = if (wide) 64.dp else (width / 4).coerceIn(72.dp, 92.dp)
        val inset = height / 8
        val diameter = height - inset * 2
        val showNext = width >= 210.dp
        val showPlay = width >= 150.dp
        Box(Modifier.fillMaxWidth().height(height).then(travel).pillGlass(ink, height))
        Row(Modifier.fillMaxWidth().height(height).clip(CircleShape)
            .pointerInput(compact, rtl) {
                if (compact) return@pointerInput
                var dx = 0f
                var dy = 0f
                detectDragGestures(
                    onDragStart = { dx = 0f; dy = 0f },
                    onDragEnd = {
                        when {
                            abs(dy) > abs(dx) && dy < -24.dp.toPx() -> onOpen()
                            abs(dx) > abs(dy) && abs(dx) > 42.dp.toPx() ->
                                if ((dx > 0) != rtl) onPrevious() else onNext()
                        }
                    },
                    onDrag = { change, drag -> dx += drag.x; dy += drag.y; change.consume() },
                )
            }
            .clickable(role = Role.Button, onClickLabel = if (compact) "Expand mini-player" else "Open player",
                onClick = if (compact) expand else open)
            .semantics {
                if (compact) contentDescription = "Mini-player, ${track.title}"
                customActions = buildList {
                    add(CustomAccessibilityAction("Previous track") { previous(); true })
                    if (compact || !showNext) add(CustomAccessibilityAction("Next track") { next(); true })
                    if (compact || !showPlay) add(CustomAccessibilityAction(if (requested) "Pause" else "Play") { toggle(); true })
                }
            }
            .padding(start = inset, end = inset), verticalAlignment = Alignment.CenterVertically) {
            Artwork(track.artwork, diameter, artwork, shape = CircleShape)
            // The cover stays centred as the rest of the player slides behind the edge.
            if (expansion > .55f) {
                Row(Modifier.weight(1f).clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true)
                    .width((width - diameter - inset * 2).coerceAtLeast(1.dp))
                    .graphicsLayer { alpha = ((expansion - .55f) / .45f).coerceIn(0f, 1f) },
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(horizontal = inset),
                        verticalArrangement = Arrangement.spacedBy(if (wide) 6.dp else 10.dp)) {
                        SongTitle(track.title, color = ink, fontWeight = FontWeight.ExtraBold,
                            fontSize = if (wide) 15.sp else 21.sp, lineHeight = if (wide) 18.sp else 25.sp)
                        if (duration > 0L) {
                            val progress = (position.toFloat() / duration).coerceIn(0f, 1f)
                            Box(Modifier.fillMaxWidth().height(if (wide) 4.dp else 5.dp)
                                .clip(CircleShape).background(ink.copy(.20f)).semantics {
                                    contentDescription = "Playback position"
                                    progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
                                }) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(ink))
                            }
                        }
                    }
                    if (showPlay) PillPlayButton(diameter, requested, toggle)
                    if (showNext) IconButton(next, Modifier.size(diameter)) {
                        Icon(Icons.Rounded.SkipNext, "Next track", Modifier.size(diameter * .48f), tint = ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun PillPlayButton(diameter: Dp, requested: Boolean, toggle: () -> Unit) {
    val colours = LocalDockColours.current
    val ink = LocalContentColor.current
    val tone = colours.button ?: ink
    val glass = LocalDockFrost.current?.takeIf { it.liquid }
    val outline = colours.background?.let { tone.needsDockOutline(it) } == true
    val gloss = remember { Brush.verticalGradient(listOf(Color.White.copy(.08f), Color.Black.copy(.15f), Color.White.copy(.04f))) }
    Box(Modifier.size(diameter).clip(CircleShape)
        .background(tone.copy(alpha = if (colours.button == null) .88f else 1f))
        .liquidSurface(glass, CircleShape, diameter / 2, tone, tone.readableInk())
        .background(gloss)
        .border(if (outline) 1.5.dp else 1.dp, if (outline) ink else Color.White.copy(.40f), CircleShape)
        .clickable(role = Role.Button, onClick = toggle), contentAlignment = Alignment.Center) {
        Icon(if (requested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (requested) "Pause" else "Play", Modifier.size(diameter * .51f), tint = tone.readableInk())
    }
}
