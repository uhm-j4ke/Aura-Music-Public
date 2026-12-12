package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

/** The detector stays still while only the row content moves beneath the finger. */
@Composable
internal fun QueueSwipeRow(
    id: String,
    onQueue: (() -> Unit)?,
    motion: Boolean = true,
    modifier: Modifier = Modifier,
    trailingInset: Dp = 24.dp,
    accessibilityLabel: String? = "Play next",
    onRemove: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit,
) {
    var offset by remember(id) { mutableFloatStateOf(0f) }
    val action by rememberUpdatedState(onQueue)
    val remove by rememberUpdatedState(onRemove)
    val canAdd = onQueue != null
    val canRemove = onRemove != null
    val density = LocalDensity.current
    val threshold = with(density) { 72.dp.toPx() }
    val edge = with(density) { 24.dp.toPx() }
    val trailingEdge = with(density) { trailingInset.toPx() }
    val haptic = LocalHapticFeedback.current
    val shown by
        animateFloatAsState(
            offset,
            if (offset == 0f && motion) spring(dampingRatio = .85f, stiffness = 450f) else tween(0),
            label = "queue-swipe",
        )
    val accessibility = if (accessibilityLabel == null) Modifier else Modifier.semantics {
        customActions = buildList {
            if (canAdd) add(CustomAccessibilityAction(accessibilityLabel) { action?.invoke(); true })
            if (canRemove) add(CustomAccessibilityAction("Remove from queue") { remove?.invoke(); true })
        }
    }
    Box(
        modifier.fillMaxWidth().then(accessibility)
            .pointerInput(id, threshold, edge, trailingEdge, canAdd, canRemove) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (down.position.x < edge || down.position.x > size.width - trailingEdge)
                        return@awaitEachGesture
                    var direction = 0
                    val start =
                        awaitHorizontalTouchSlopOrCancellation(down.id) { change, over ->
                            if ((over > 0 && canAdd) || (over < 0 && canRemove)) {
                                direction = if (over > 0) 1 else -1
                                offset = over.coerceIn(-threshold * 1.4f, threshold * 1.4f)
                                change.consume()
                            }
                        }
                    if (start != null && direction != 0) {
                        val finished =
                            horizontalDrag(start.id) { change ->
                                offset =
                                    (offset + change.positionChange().x).coerceIn(
                                        if (direction < 0) -threshold * 1.4f else 0f,
                                        if (direction > 0) threshold * 1.4f else 0f,
                                    )
                                change.consume()
                            }
                        if (finished && kotlin.math.abs(offset) >= threshold) {
                            if (offset > 0) action?.invoke() else remove?.invoke()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                    offset = 0f
                }
            }
    ) {
        if (shown != 0f) {
            val adding = shown > 0
            val color = if (adding) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            Row(
                Modifier.matchParentSize()
                    .background(color.copy(.15f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (adding) Arrangement.Start else Arrangement.End,
            ) {
                Icon(
                    if (adding) Icons.Rounded.PlaylistAdd else Icons.Rounded.PlaylistRemove,
                    if (adding) "Release to play next" else "Release to remove from queue",
                    tint = MaterialTheme.colorScheme.onSurface.copy(
                        (kotlin.math.abs(shown) / threshold).coerceIn(.3f, 1f)
                    ),
                )
            }
        }
        content(Modifier.offset { IntOffset(shown.roundToInt(), 0) })
    }
}
