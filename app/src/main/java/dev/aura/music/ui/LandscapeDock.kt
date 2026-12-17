package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.aura.music.data.Track
import dev.aura.music.search.ON_DEVICE_SEARCH
import kotlinx.coroutines.delay

internal val LocalLandscapeBrowse = staticCompositionLocalOf { false }
internal val LocalTabletBrowse = staticCompositionLocalOf { false }

// Use the current app window so a tablet in split screen can return to the phone layout.
internal fun tabletWindow(width: Int, height: Int) = minOf(width, height) >= 600
internal fun wideBrowseWindow(width: Int, height: Int) =
    tabletWindow(width, height) || (width >= 480 && width > height)

internal const val LANDSCAPE_MINIMISE = "landscapeMinimise"

internal data class DockSearch(
    val query: String, val filter: String, val type: (String) -> Unit, val select: (String) -> Unit,
)

internal data class LandscapeWidths(val navigation: Dp, val player: Dp, val gap: Dp = 0.dp)

/** Always centre the entire group, including the collapsed artwork and any gap. */
internal fun landscapeWidths(
    width: Dp, search: Boolean, track: Boolean, amount: Float, layout: DockLayout = DockLayout.Unified,
    tablet: Boolean = false,
): LandscapeWidths {
    val open = amount.coerceIn(0f, 1f)
    val gap = if (track && layout == DockLayout.Split) 8.dp else 0.dp
    val available = (if (tablet) minOf(width, 1120.dp) else width) - gap
    val expanded = minOf(if (tablet) 300.dp else 254.dp, available * if (search) .39f else .49f)
    val player = if (track) 64.dp + (expanded - 64.dp) * open else 0.dp
    val space = (available - player).coerceAtLeast(0.dp)
    val nav = if (search) space else minOf(if (tablet) 344.dp else 288.dp, available * .51f, space)
    return LandscapeWidths(nav, player, gap)
}

@Composable
internal fun LandscapeDock(
    track: Track?, requested: Boolean, position: Long, duration: Long, selected: String,
    look: PlayerLook, motion: Boolean, navigate: (String) -> Unit, open: () -> Unit,
    toggle: () -> Unit, next: () -> Unit, previous: () -> Unit, modifier: Modifier,
    artwork: Modifier, minimise: Boolean, countdown: Boolean, search: DockSearch?,
    progressVisible: ((Boolean) -> Unit)?, layout: DockLayout = DockLayout.Unified,
    rounded: Boolean = LocalUniqueInterface.current,
    pill: Boolean = false,
) {
    val active by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        DOCK_IDLE_MILLIS, containsText = true, containsIcons = true, containsControls = true,
    ) ?: DOCK_IDLE_MILLIS
    var compact by remember(track != null, minimise) { mutableStateOf(false) }
    var interaction by remember { mutableIntStateOf(0) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(active, countdown, compact, interaction, track != null, minimise, timeout, focused) {
        if (track != null && minimise && countdown && !compact && active == Lifecycle.State.RESUMED && focused) {
            delay(timeout)
            compact = true
        }
    }
    ReportDockProgressVisibility(track != null && !compact, progressVisible)
    val expansion by animateFloatAsState(if (compact) 0f else 1f,
        if (motion) LocalMotionStyle.current.spec(spring(dampingRatio = 1f, stiffness = 215f)) else snap(),
        label = "landscape-dock-width")
    val searchProgress by animateFloatAsState(if (search != null) 1f else 0f,
        if (motion) LocalMotionStyle.current.spec(tween(330, easing = SmoothMotionEasing)) else snap(),
        label = "landscape-search")
    // Keep the outgoing field visible while the pill contracts back into Search.
    var lastSearch by remember { mutableStateOf<DockSearch?>(null) }
    SideEffect {
        if (search != null || searchProgress <= .01f) lastSearch = search
    }
    val focus = LocalFocusManager.current
    val go: (String) -> Unit = { focus.clearFocus(); navigate(it) }
    val ink = look.foreground
    val button = LocalDockColours.current.button
    val tint = button ?: when {
        LocalPulseInterface.current -> PulseCoral
        LocalSpotifyStyle.current -> spotifyAccent()
        LocalEmberInterface.current -> MaterialTheme.colorScheme.primary
        else -> look.accents.firstOrNull() ?: ink
    }
    // A landscape camera cutout or navigation bar may inset just one side.
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val side = maxOf(safe.calculateLeftPadding(LocalLayoutDirection.current), safe.calculateRightPadding(LocalLayoutDirection.current))
    BoxWithConstraints(modifier.fillMaxWidth()
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
        .padding(horizontal = side + 12.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        val tablet = LocalTabletBrowse.current
        val closed = landscapeWidths(maxWidth, false, track != null, expansion, layout, tablet)
        val opened = landscapeWidths(maxWidth, true, track != null, expansion, layout, tablet)
        val fraction = searchProgress.coerceIn(0f, 1f)
        // One animation drives the dock edges, field reveal and both tab positions.
        val widths = LandscapeWidths(
            androidx.compose.ui.unit.lerp(closed.navigation, opened.navigation, fraction),
            androidx.compose.ui.unit.lerp(closed.player, opened.player, fraction), closed.gap)

        val height = if (rounded) 64.dp else 66.dp
        val corner = if (rounded) 32.dp else 28.dp
        CompositionLocalProvider(LocalContentColor provides ink, LocalSpotifyStyle provides false) {
            val split = widths.gap > 0.dp
            val group = if (split || pill) Modifier else Modifier.uniqueDockGlass(ink, corner)
            Row(Modifier.height(height).then(group)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        interaction++
                    }
                }, verticalAlignment = Alignment.CenterVertically) {
                val segment = when {
                    pill -> Modifier.pillGlass(ink, height)
                    split -> Modifier.uniqueDockGlass(ink, corner)
                    else -> Modifier
                }
                Box(Modifier.width(widths.navigation).then(segment)) {
                    when {
                        search != null || fraction > .01f ->
                            SearchNavigation(search ?: lastSearch, go, ink, fraction, closed.navigation, rounded)
                        else -> DockNavigation(selected, motion, go, Modifier.fillMaxWidth(), rounded, pill)
                    }
                }
                if (track != null) {
                    if (split) Spacer(Modifier.width(widths.gap))
                    val available = this@BoxWithConstraints.maxWidth
                    val fullWidth = androidx.compose.ui.unit.lerp(
                        landscapeWidths(available, false, true, 1f, layout, tablet).player,
                        landscapeWidths(available, true, true, 1f, layout, tablet).player, fraction)
                    val expand = { compact = false; interaction += 1 }
                    if (pill) {
                        PillPlayer(track, position, duration, requested, artwork, open, toggle, next, previous,
                            Modifier.width(widths.player), compact, expansion, fullWidth, expand)
                    } else Box(if (split) Modifier.uniqueDockGlass(ink, corner) else Modifier) {
                        LandscapePlayer(track, position, duration, requested, compact, expansion, widths.player, fullWidth,
                            ink, tint, artwork, expand, open, toggle, next, previous)
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapePlayer(
    track: Track, position: Long, duration: Long, requested: Boolean, compact: Boolean,
    expansion: Float, width: Dp, fullWidth: Dp, ink: Color, tint: Color, artwork: Modifier,
    expand: () -> Unit, open: () -> Unit, toggle: () -> Unit, next: () -> Unit, previous: () -> Unit,
) {
    val fill = tint.copy(alpha = .25f).compositeOver(LocalDockColours.current.background
        ?: if (ink == Color.White) Color(0xFF202025) else Color(0xFFF3F2F4))
    val text = fill.readableInk()
    val showControls = fullWidth >= 196.dp
    val onOpen by rememberUpdatedState(open)
    Row(Modifier.width(width).padding(4.dp).fillMaxHeight().clip(CircleShape)
        .background(fill.copy(alpha = expansion.coerceIn(0f, 1f) *
            if (LocalDockFrost.current?.liquid == true) .34f else 1f))
        .pointerInput(compact) {
            if (!compact) {
                var distance = 0f
                detectVerticalDragGestures(onDragStart = { distance = 0f },
                    onDragEnd = { if (distance < -24.dp.toPx()) onOpen() },
                    onVerticalDrag = { change, dy -> distance += dy; change.consume() })
            }
        }
        .clickable(role = Role.Button,
            onClickLabel = if (compact) "Expand mini-player" else "Open player",
            onClick = if (compact) expand else open)
        .semantics {
            if (compact) contentDescription = "Mini-player, ${track.title}"
            customActions = buildList {
                add(CustomAccessibilityAction("Previous track") { previous(); true })
                if (compact || !showControls) add(CustomAccessibilityAction("Next track") { next(); true })
            }
        }
        .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(track.artwork, 48.dp, artwork, shape = CircleShape)
        // Clip a stable row during collapse so the title doesn't keep reflowing.
        if (expansion > .55f) {
            val fade = ((expansion - .55f) / .45f).coerceIn(0f, 1f)
            Row(Modifier.weight(1f).clipToBounds().wrapContentWidth(Alignment.Start, unbounded = true)
                .width((fullWidth - 64.dp).coerceAtLeast(1.dp)).graphicsLayer { alpha = fade },
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    SongTitle(track.title, color = text, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 17.sp)
                    if (duration > 0) {
                        val fraction = (position.toFloat() / duration).coerceIn(0f, 1f)
                        Box(Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp).clip(CircleShape)
                            .background(text.copy(.2f)).semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                            }) { Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(text)) }
                    }
                }
                if (showControls) {
                    DockPlayButton(tint, requested, toggle)
                    IconButton(next, Modifier.size(48.dp)) { Icon(Icons.Rounded.SkipNext, "Next track", tint = text) }
                } else if (fullWidth >= 150.dp) {
                    DockPlayButton(tint, requested, toggle)
                }
            }
        }
    }
}

@Composable
private fun SearchNavigation(
    search: DockSearch?, navigate: (String) -> Unit, ink: Color, fraction: Float, initial: Dp, rounded: Boolean,
) {
    val margin = androidx.compose.ui.unit.lerp((initial / 6 - 24.dp).coerceAtLeast(4.dp), 4.dp, fraction)
    val reveal = ((fraction - .25f) / .65f).coerceIn(0f, 1f)
    Row(Modifier.fillMaxSize().padding(horizontal = margin), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ navigate("Home") }) { DockTabIcon("Home", rounded, false, Modifier.size(24.dp), ink, "Home") }
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val width = androidx.compose.ui.unit.lerp(48.dp, maxWidth, fraction)
            Box(Modifier.width(width).height(48.dp).clip(CircleShape).background(ink.copy(.10f)),
                contentAlignment = Alignment.Center) {
                if (reveal < 1f) Icon(Icons.Rounded.Search, null, tint = ink.copy(alpha = 1f - reveal))
                if (search != null && width > 118.dp) {
                    SearchInput(search, ink, reveal)
                }
            }
        }
        IconButton({ navigate("Library") }) { DockTabIcon("Library", rounded, false, Modifier.size(24.dp), ink, "Library") }
    }
}

@Composable
private fun SearchInput(search: DockSearch, ink: Color, reveal: Float) {
    val focus = LocalFocusManager.current
    var menu by remember { mutableStateOf(false) }
    fun label(filter: String) = if (filter == "Blend") "All" else filter
    val choices = listOf("Blend", ON_DEVICE_SEARCH, "Songs", "Albums", "Artists", "Playlists")
    Row(Modifier.fillMaxSize().graphicsLayer { alpha = reveal }
        .padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(search.query, search.type, singleLine = true,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { contentDescription = "Search music" },
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = ink),
            cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (search.query.isEmpty()) SingleLineLabel(
                        if (search.filter == ON_DEVICE_SEARCH) "Search on this device" else "Search music",
                        color = ink.copy(.72f))
                    field()
                }
            })
        if (search.query.isNotEmpty()) IconButton({ search.type("") }) {
            Icon(Icons.Rounded.Close, "Clear search", tint = ink, modifier = Modifier.size(19.dp))
        }
        Box {
            IconButton({ focus.clearFocus(); menu = true }) {
                Icon(Icons.Rounded.Tune, "Search in ${label(search.filter)}", tint = ink)
            }
            AuraPopup(menu, { menu = false }) {
                choices.forEach { kind ->
                    AuraMenuItem({ Text(label(kind)) }, { menu = false; search.select(kind) },
                        trailingIcon = if (kind == search.filter) ({ Icon(Icons.Rounded.Check, "Selected") }) else null)
                }
            }
        }
    }
}
