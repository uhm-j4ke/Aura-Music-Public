package dev.aura.music.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import dev.aura.music.data.Track
import kotlin.math.abs
import kotlin.math.roundToInt

private val diameter = 64.dp
private val gap = 8.dp
private val destinations = listOf("Home", "Search", "Library")

internal data class PrismWidths(val tabs: Dp, val player: Dp, val expandedPlayer: Dp)

internal fun prismWidths(width: Dp, hasTrack: Boolean, expansion: Float, search: Boolean): PrismWidths {
    val available = minOf(width, if (search) 840.dp else 460.dp)
    if (!hasTrack) return PrismWidths(if (search) available else minOf(188.dp, width), 0.dp, 0.dp)
    val space = available - gap
    val resting = (space - diameter).coerceIn(0.dp, 188.dp)
    val full = if (search) (space - 260.dp).coerceIn(diameter, 304.dp) else space - diameter
    val fraction = expansion.coerceIn(0f, 1f)
    val player = androidx.compose.ui.unit.lerp(diameter, full, fraction)
    val tabs = if (search) space - player else androidx.compose.ui.unit.lerp(resting, diameter, fraction)
    return PrismWidths(tabs, player, full)
}

@Composable
private fun Modifier.prismSurface(fill: Color, ink: Color): Modifier {
    val glass = LocalDockFrost.current?.takeIf { it.liquid }
    val base = shadow(6.dp, CircleShape, spotColor = Color.Black.copy(.22f))
        .clip(CircleShape).background(fill)
    return if (glass != null) base.liquidSurface(glass, CircleShape, diameter / 2, fill, ink)
        else base.border(1.dp, ink.copy(.15f), CircleShape)
}

@Composable
internal fun PrismDock(
    track: Track?, playing: Boolean, requested: Boolean, position: Long, duration: Long,
    selected: String, look: PlayerLook, albumTint: Color?, motion: Boolean, rounded: Boolean,
    minimise: Boolean, countdown: Boolean, search: DockSearch?, modifier: Modifier, artwork: Modifier,
    navigate: (String) -> Unit, open: () -> Unit, toggle: () -> Unit, previous: () -> Unit,
    next: () -> Unit, progressVisible: ((Boolean) -> Unit)?,
) {
    var expanded by remember(track != null) { mutableStateOf(false) }
    var menu by remember(expanded, selected, search != null) { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val active = LocalNavigationActive.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        DOCK_IDLE_MILLIS, containsText = true, containsIcons = true, containsControls = true,
    ) ?: DOCK_IDLE_MILLIS
    val timed = expanded && minimise && countdown && active && !menu &&
        lifecycle == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(timed, timeout, interaction) {
        if (timed) {
            delay(timeout)
            expanded = false
        }
    }
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(active && menu) { menu = false }
    }
    ReportDockProgressVisibility(track != null && duration > 0, progressVisible)
    val spec = if (motion) LocalMotionStyle.current.spec(spring<Float>(.88f, 410f)) else snap()
    val expand by animateFloatAsState(if (expanded) 1f else 0f, spec, label = "floating-player")
    val reveal by animateFloatAsState(if (menu) 1f else 0f, spec, label = "floating-menu")
    val colours = LocalDockColours.current
    val fill = colours.background ?: lerp(look.background, albumTint ?: look.foreground, .12f)
    val ink = fill.readableInk()
    val indicator = colours.button ?: lerp(fill, ink, .20f)
    val focus = LocalFocusManager.current
    val go: (String) -> Unit = {
        menu = false
        interaction++
        focus.clearFocus()
        navigate(it)
    }
    val touch = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            interaction++
        }
    }
    val frame = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
        .padding(horizontal = 14.dp, vertical = 8.dp)
    CompositionLocalProvider(LocalContentColor provides ink) {
        // Only the baseline reserves list padding. The vertical menu floats above it.
        Box(Modifier.fillMaxSize()) {
            Spacer(modifier.fillMaxWidth().then(frame).height(diameter))
            if (menu) Box(Modifier.matchParentSize().background(Color.Black.copy(.18f * reveal.coerceIn(0f, 1f)))
                .clickable(remember { MutableInteractionSource() }, indication = null,
                    onClickLabel = "Dismiss navigation") { menu = false })
            BoxWithConstraints(Modifier.fillMaxSize().then(frame), contentAlignment = Alignment.BottomStart) {
                // On small split windows let the player temporarily replace the input.
                val useSearch = search != null && !(expanded && maxWidth < 428.dp)
                val widths = prismWidths(maxWidth, track != null, expand, useSearch)
                val step = ((maxHeight - diameter) / 2).coerceIn(48.dp, 56.dp)
                val resting = prismWidths(maxWidth, track != null, 0f, false).tabs
                val mini = expanded || expand > .01f
                if (useSearch) {
                    Box(Modifier.width(widths.tabs).height(diameter).then(touch).prismSurface(fill, ink)) {
                        SearchNavigation(search, go, ink, 1f, widths.tabs, rounded)
                    }
                } else if (mini && track != null) {
                    PrismMenu(selected, rounded, menu, reveal.coerceIn(0f, 1f), step, ink, fill, indicator,
                        Modifier.width(widths.tabs).then(touch), { menu = it }, go)
                } else {
                    Box(Modifier.width(widths.tabs).height(diameter).prismSurface(fill, ink),
                        contentAlignment = Alignment.CenterStart) {
                        DockNavigationBar(selected, motion, go,
                            Modifier.requiredWidth(resting).height(diameter).padding(8.dp),
                            indicatorColor = indicator, indicatorRadius = 24.dp, indicatorInset = 2.dp,
                        ) { name, highlighted, iconMotion ->
                            DockTabIcon(name, rounded, highlighted, Modifier.size(28.dp).then(iconMotion),
                                if (highlighted) indicator.readableInk() else ink)
                        }
                    }
                }
                if (track != null) {
                    PrismPlayer(track, playing, requested, position, duration, expanded,
                        expand.coerceIn(0f, 1f), widths.expandedPlayer, fill, ink, artwork,
                        Modifier.padding(start = widths.tabs + gap).width(widths.player).height(diameter).then(touch),
                        { menu = false; expanded = !expanded }, { menu = false; open() },
                        toggle, previous, next)
                }
            }
        }
    }
}

@Composable
private fun PrismMenu(
    selected: String, rounded: Boolean, open: Boolean, reveal: Float, step: Dp,
    ink: Color, fill: Color, indicator: Color, modifier: Modifier,
    show: (Boolean) -> Unit, navigate: (String) -> Unit,
) {
    var hover by remember { mutableIntStateOf(-1) }
    val go by rememberUpdatedState(navigate)
    val change by rememberUpdatedState(show)
    val height = diameter + step * 2 * reveal
    Box(modifier.height(height).prismSurface(fill, ink).selectableGroup(), contentAlignment = Alignment.BottomStart) {
        // Keep the original hit target alive under the finger while the other two rise above it.
        val hold = Modifier.pointerInput(step) {
            var distance = 0f
            detectDragGesturesAfterLongPress(
                onDragStart = { distance = 0f; change(true) },
                onDrag = { event, delta ->
                    distance -= delta.y
                    hover = (distance / step.toPx()).roundToInt().coerceIn(0, 2)
                    event.consume()
                },
                onDragCancel = { hover = -1 },
                onDragEnd = {
                    if (hover > 0) go(destinations[hover])
                    hover = -1
                },
            )
        }
        for (i in destinations.indices) {
            if (i != 0 && reveal <= .01f) continue
            val name = if (open || i != 0) destinations[i] else selected
            val picked = if (hover >= 0) hover == i else selected == name
            val action = if (i == 0 && !open) Modifier.clickable(role = Role.Button, onClick = { show(true) })
                .semantics { contentDescription = "Show navigation" }
            else Modifier.selectable(picked, enabled = open, role = Role.Tab, onClick = { navigate(name) })
                .semantics { contentDescription = name }
            Box(Modifier.align(Alignment.BottomCenter).offset(y = if (i == 0) 0.dp else -diameter - step * (i - 1))
                .size(width = diameter, height = if (i == 0) diameter else step)
                .then(if (i == 0) hold else Modifier).then(action), contentAlignment = Alignment.Center) {
                val highlighted = open && picked
                val colour = if (highlighted) indicator.readableInk() else ink
                val selectedSurface = if (highlighted) Modifier.background(indicator, CircleShape)
                    .liquidSurface(LocalDockFrost.current, CircleShape, 24.dp, indicator, colour)
                    .then(if (indicator.needsDockOutline(fill)) Modifier.border(1.dp, ink.copy(.4f), CircleShape) else Modifier)
                    else Modifier
                Box(Modifier.size(48.dp).then(selectedSurface), contentAlignment = Alignment.Center) {
                    DockTabIcon(name, rounded, picked, Modifier.size(28.dp), colour)
                    if (!open && i == 0) Icon(Icons.Rounded.KeyboardArrowUp, null,
                        Modifier.align(Alignment.TopCenter).size(14.dp), tint = ink)
                }
            }
        }
    }
}

@Composable
private fun PrismPlayer(
    track: Track, playing: Boolean, requested: Boolean, position: Long, duration: Long,
    expanded: Boolean, amount: Float, fullWidth: Dp, fill: Color, ink: Color, artwork: Modifier,
    modifier: Modifier, resize: () -> Unit, open: () -> Unit, toggle: () -> Unit,
    previous: () -> Unit, next: () -> Unit,
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val onPrevious by rememberUpdatedState(previous)
    val onNext by rememberUpdatedState(next)
    val onOpen by rememberUpdatedState(open)
    val onResize by rememberUpdatedState(resize)
    val button = LocalDockColours.current.button
    val accent = button?.takeUnless { it.needsDockOutline(fill) } ?: ink
    val progress = if (duration > 0L) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val showPlay = fullWidth >= 160.dp
    val playLabel = if (requested) "Pause" else "Play"
    Box(modifier.prismSurface(fill, ink).pointerInput(rtl, expanded) {
        var drag = Offset.Zero
        detectDragGestures(
            onDragStart = { drag = Offset.Zero },
            onDrag = { change, delta -> drag += delta; change.consume() },
            onDragEnd = {
                if (abs(drag.x) > abs(drag.y)) {
                    if (abs(drag.x) > 28.dp.toPx()) {
                        if ((drag.x > 0) != rtl) onPrevious() else onNext()
                    }
                } else if (drag.y < -24.dp.toPx()) onOpen()
                else if (expanded && drag.y > 24.dp.toPx()) onResize()
            },
        )
    }, contentAlignment = Alignment.CenterStart) {
        Box(Modifier.size(diameter).clip(CircleShape).clickable(role = Role.Button, onClick = resize)
            .semantics {
                contentDescription = if (expanded) "Collapse mini-player" else "Expand mini-player"
                stateDescription = track.title
                customActions = buildList {
                    add(CustomAccessibilityAction("Previous track") { previous(); true })
                    add(CustomAccessibilityAction("Next track") { next(); true })
                    if (!expanded || !showPlay) add(CustomAccessibilityAction(playLabel) { toggle(); true })
                    if (!expanded) add(CustomAccessibilityAction("Open player") { open(); true })
                }
            }, contentAlignment = Alignment.Center) {
            Artwork(track.artwork, 52.dp, artwork, shape = CircleShape)
            if (amount < 1f) {
                Canvas(Modifier.size(59.dp).alpha(1f - amount)) {
                    val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(ink.copy(.16f), style = stroke)
                    drawArc(accent, -90f, 360f * progress, false, style = stroke)
                }
                Box(Modifier.size(30.dp).alpha(1f - amount).background(Color.Black.copy(.50f), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(if (requested) Icons.Rounded.Equalizer else Icons.Rounded.PlayArrow,
                        null, Modifier.size(19.dp), tint = Color.White)
                }
            }
        }
        if (amount > .10f) {
            // A stable text width avoids repeated marquee restarts during the reveal.
            Row(Modifier.padding(start = diameter).clipToBounds()
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .width((fullWidth - diameter).coerceAtLeast(1.dp)).height(diameter)
                .graphicsLayer { alpha = ((amount - .10f) / .90f).coerceIn(0f, 1f) },
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Button,
                    onClickLabel = "Open player", onClick = open).padding(horizontal = 5.dp),
                    verticalArrangement = Arrangement.Center) {
                    SongTitle(track.title, color = ink, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
                    if (duration > 0L) MiniWaveProgress(position, duration, playing && expanded, accent,
                        Modifier.fillMaxWidth().height(14.dp))
                }
                if (showPlay) {
                    if (button != null) DockPlayButton(button, requested, toggle)
                    else IconButton(toggle, Modifier.size(48.dp)) {
                        Icon(if (requested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, playLabel,
                            Modifier.size(28.dp), tint = ink)
                    }
                    Spacer(Modifier.width(7.dp))
                }
            }
        }
    }
}
