package dev.aura.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

private val dockTabs = listOf("Home", "Search", "Library")

@Composable
internal fun DockNavigationBar(
    selected: String,
    motion: Boolean,
    onNavigate: (String) -> Unit,
    modifier: Modifier,
    indicatorColor: Color,
    indicatorRadius: Dp,
    indicatorInset: Dp = 0.dp,
    indicatorHeight: Dp = Dp.Unspecified,
    selectedIconScale: Float = 1f,
    tabColors: List<Color>? = null,
    icon: @Composable (String, Boolean, Modifier) -> Unit,
) {
    val profile = auraMotionProfile()
    val style = LocalMotionStyle.current
    val selectedIndex = dockTabs.indexOf(selected).coerceAtLeast(0)
    val navigate by rememberUpdatedState(onNavigate)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val slide = remember { Animatable(selectedIndex.toFloat()) }
    var dragSlot by remember { mutableFloatStateOf(Float.NaN) }
    var releaseSlot by remember { mutableFloatStateOf(Float.NaN) }
    val holding by remember { derivedStateOf { dragSlot.isFinite() } }
    val expansion by animateFloatAsState(
        if (holding) 1f else 0f, if (motion) style.spec(spring(dampingRatio = .78f, stiffness = 520f)) else snap(),
        label = "dock-hold",
    )

    fun displayedSlot(): Float = when {
        dragSlot.isFinite() -> dragSlot
        releaseSlot.isFinite() -> releaseSlot
        else -> slide.value
    }
    val visualIndex by remember { derivedStateOf { nearestSlot(displayedSlot()) } }
    SpotifyTransitionRefreshRate(motion && (holding || slide.isRunning))
    LaunchedEffect(selectedIndex, motion, holding, profile, style) {
        if (holding) return@LaunchedEffect
        if (releaseSlot.isFinite()) {
            slide.snapTo(releaseSlot)
            releaseSlot = Float.NaN
        }
        val target = selectedIndex.toFloat()
        if (motion) slide.animateTo(target, style.spec(when (profile) {
            AuraMotion.Classic -> spring(dampingRatio = .91f, stiffness = 475f)
            AuraMotion.Spotify -> spring(dampingRatio = .98f, stiffness = 760f)
            AuraMotion.Pulse -> spring(dampingRatio = .74f, stiffness = 440f)
        }))
        else slide.snapTo(target)
    }

    val pill = remember { Path() }
    val background = LocalDockColours.current.background
    val lens = rememberLiquidLens(LocalDockFrost.current)
    val dockInk = androidx.compose.material3.LocalContentColor.current
    Box(
        modifier.then(lens?.locate ?: Modifier)
            .selectableGroup()
            .pointerInput(rtl) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    var position = down.position
                    val endedBeforeHold = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed || change.isConsumed || event.changes.count { it.pressed } != 1 ||
                                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                            ) break
                            position = change.position
                        }
                        true
                    } ?: false
                    if (endedBeforeHold || size.width <= 0) return@awaitEachGesture
                    dragSlot = dockSlotAt(position.x, size.width, rtl)
                    try {
                        // Consume release before any child selectable can interpret the hold as a click.
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (event.changes.any { it.id != down.id && it.pressed }) {
                                change.consume()
                                break
                            }
                            dragSlot = dockSlotAt(change.position.x, size.width, rtl)
                            change.consume()
                            if (!change.pressed) {
                                navigate(dockTabs[nearestSlot(dragSlot)])
                                break
                            }
                        }
                    } finally {
                        releaseSlot = dragSlot
                        dragSlot = Float.NaN
                    }
                }
            }
            .drawWithContent {
                val slot = displayedSlot().coerceIn(0f, dockTabs.lastIndex.toFloat())
                val start = slot.toInt()
                val end = (start + 1).coerceAtMost(dockTabs.lastIndex)
                val progress = slot - start
                val width = size.width.roundToInt()
                val baseWidth = mix(cellWidth(width, start), cellWidth(width, end), progress) - 2f * indicatorInset.roundToPx()
                val baseHeight = if (indicatorHeight == Dp.Unspecified) size.height else indicatorHeight.roundToPx().toFloat()
                val stretch = expansion.coerceIn(0f, 1f)
                val travel = if (motion && !holding) (abs(slide.velocity) / 16f).coerceIn(0f, 1f) else 0f
                val pillWidth = (baseWidth + 18.dp.toPx() * stretch + 12.dp.toPx() * travel).coerceIn(0f, size.width)
                val pillHeight = baseHeight + 6.dp.toPx() * stretch - 3.dp.toPx() * travel
                val logicalCenter = mix(cellCenter(width, start), cellCenter(width, end), progress)
                val center = if (rtl) size.width - logicalCenter else logicalCenter
                val corner = (indicatorRadius.toPx() + 4.dp.toPx() * stretch).coerceAtMost(minOf(pillWidth, pillHeight) / 2f)
                val fill = if (tabColors == null) indicatorColor else lerp(tabColors[start], tabColors[end], progress)
                val origin = Offset((center - pillWidth / 2f).coerceIn(0f, size.width - pillWidth),
                    ((size.height - baseHeight) / 2f).roundToInt() - 3.dp.toPx() * stretch + 1.5.dp.toPx() * travel)
                val bounds = Size(pillWidth, pillHeight)
                val radius = CornerRadius(corner)
                drawRoundRect(fill, origin, bounds, radius)
                pill.reset()
                pill.addRoundRect(RoundRect(Rect(origin, bounds), radius))
                if (lens != null) {
                    val tone = fill.compositeOver(background ?: if (dockInk == Color.Black) Color.White else Color.Black)
                    clipPath(pill) { lens.paint(this, origin, bounds, corner, tone, tone.readableInk()) }
                    drawRoundRect(Color.White.copy(.42f), origin, bounds, radius, style = Stroke(1.dp.toPx()))
                }
                if (background != null && fill.compositeOver(background).needsDockOutline(background)) {
                    drawRoundRect(background.readableInk().copy(alpha = .8f), origin, bounds, radius,
                        style = Stroke(1.5.dp.toPx()))
                }
                // Both rows use the same shape, including spring stretch and RTL offset.
                drawContent()
            },
    ) {
        val interactions = remember { dockTabs.map { MutableInteractionSource() } }
        val scales = dockTabs.mapIndexed { index, name ->
            val pressed by interactions[index].collectIsPressedAsState()
            val highlighted = index == visualIndex
            animateFloatAsState(
                when {
                    !motion -> if (highlighted) selectedIconScale else 1f
                    pressed && !holding -> when (profile) {
                        AuraMotion.Classic -> .96f
                        AuraMotion.Spotify -> .92f
                        AuraMotion.Pulse -> .86f
                    }
                    highlighted && holding -> 1.15f
                    highlighted -> selectedIconScale
                    else -> 1f
                },
                if (!motion) snap() else when (profile) {
                    AuraMotion.Classic -> spring(dampingRatio = .89f, stiffness = 620f)
                    AuraMotion.Spotify -> tween(110, easing = LinearOutSlowInEasing)
                    AuraMotion.Pulse -> spring(dampingRatio = .56f, stiffness = 520f)
                },
                label = "dock-icon-$name",
            )
        }

        // Switching the whole icon at the nearest tab can briefly put white on white (or black
        // on black). Reveal the selected tint only where the pill covers it. One row owns input.
        for (inside in listOf(false, true)) {
            Row(Modifier.fillMaxSize().drawWithContent {
                clipPath(pill, if (inside) ClipOp.Intersect else ClipOp.Difference) {
                    this@drawWithContent.drawContent()
                }
            }) {
                dockTabs.forEachIndexed { index, name ->
                    val action = if (inside) Modifier else Modifier
                        .semantics { contentDescription = name }
                        .selectable(selected = selected == name, role = Role.Tab, interactionSource = interactions[index],
                            indication = null, onClick = { navigate(name) })
                    Box(Modifier.weight(1f).fillMaxHeight().then(action), contentAlignment = Alignment.Center) {
                        icon(name, inside, Modifier.graphicsLayer {
                            scaleX = scales[index].value
                            scaleY = scaleX
                        })
                    }
                }
            }
        }
    }
}

private fun dockSlotAt(x: Float, width: Int, rtl: Boolean): Float {
    val fromStart = if (rtl) width - x else x
    return (fromStart * dockTabs.size / width - .5f).coerceIn(0f, dockTabs.lastIndex.toFloat())
}

private fun nearestSlot(slot: Float): Int = slot.roundToInt().coerceIn(0, dockTabs.lastIndex)

private fun cellEdge(width: Int, slot: Int): Int {
    val cell = (width.toFloat() / dockTabs.size).roundToInt()
    val remainder = width - dockTabs.size * cell
    return slot * cell + remainder.sign * minOf(slot, abs(remainder))
}

private fun cellWidth(width: Int, slot: Int) = (cellEdge(width, slot + 1) - cellEdge(width, slot)).toFloat()
private fun cellCenter(width: Int, slot: Int) = (cellEdge(width, slot) + cellEdge(width, slot + 1)) / 2f
private fun mix(start: Float, end: Float, progress: Float) = start + (end - start) * progress
