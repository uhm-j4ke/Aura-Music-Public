package dev.aura.music.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val SCROLL_STAGGERED_ENTRANCES = "scrollStaggeredEntrances"
internal val LocalScrollStaggeredEntrances = staticCompositionLocalOf { false }

internal fun scrollStaggerEnabled(preferences: Map<String, String>): Boolean =
    preferences[SCROLL_STAGGERED_ENTRANCES] == "true"

private class SongEntranceSession(val isScrolling: () -> Boolean, val atBeginning: () -> Boolean) {
    private var nextSlot = 0L
    fun scrollDelay(now: Long, gap: Int): Long {
        val delay = (nextSlot - now).coerceIn(0L, 84L)
        nextSlot = now + delay + gap
        return delay
    }

    private var firstVisibleAt: Long? = null
    var openingClosed by mutableStateOf(false)
        private set

    fun admitOpening(now: Long): Boolean {
        if (openingClosed || isScrolling() || !atBeginning()) {
            closeOpening()
            return false
        }
        val openedAt = firstVisibleAt ?: now.also { firstVisibleAt = it }
        return songOpeningWindow(openedAt, now)
    }

    fun closeOpening() { openingClosed = true }
}

private val LocalSongEntranceSession = staticCompositionLocalOf<SongEntranceSession?> { null }
private val LocalSongEntranceBottomOcclusion = staticCompositionLocalOf { 0f }
internal val LocalListOpeningAllowed = staticCompositionLocalOf<() -> Boolean> { { true } }

@Composable
internal fun SongEntrances(
    section: Any, isScrolling: () -> Boolean = { false }, bottomOcclusion: Dp = 0.dp,
    atBeginning: () -> Boolean = { true }, content: @Composable () -> Unit,
) {
    val scrolling by rememberUpdatedState(isScrolling)
    val atTop by rememberUpdatedState(atBeginning)
    val session = remember(section) { SongEntranceSession({ scrolling() }, { atTop() }) }
    if (LocalInterfaceMotion.current && LocalStaggeredEntrances.current) {
        LaunchedEffect(session) {
            if (!session.openingClosed) {
                snapshotFlow { session.openingClosed || session.isScrolling() || !session.atBeginning() }.first { it }
                session.closeOpening()
            }
        }
    }
    val occludedPixels = with(LocalDensity.current) { bottomOcclusion.toPx() }
    CompositionLocalProvider(LocalSongEntranceSession provides session,
        LocalListOpeningAllowed provides { !session.openingClosed && session.atBeginning() && !session.isScrolling() },
        LocalSongEntranceBottomOcclusion provides occludedPixels, content = content)
}

// Let rows expand behind the floating dock. The list still reserves its full height at the end.
internal fun scrollRevealOcclusion(clearance: Dp, wide: Boolean): Dp =
    (clearance - if (wide) 56.dp else 28.dp).coerceAtLeast(0.dp)

internal fun scrollSongReveal(visiblePixels: Float, rowPixels: Int): Float =
    (visiblePixels / (rowPixels.coerceAtLeast(1) * .90f)).coerceIn(0f, 1f)

internal fun unobscuredSongHeight(top: Float, bottom: Float, dockTop: Float): Float =
    (minOf(bottom, dockTop) - top).coerceAtLeast(0f)

internal fun songOpeningWindow(firstVisibleAt: Long, now: Long): Boolean = now - firstVisibleAt in 0L..90L

internal fun songStaggerDelay(topPixels: Float, rowPixels: Int, stagger: Int): Int =
    (topPixels.coerceAtLeast(0f) / rowPixels.coerceAtLeast(1)).coerceAtMost(4f).roundToInt() * stagger

private class ScrollReveal {
    var visible = false
    var fraction by mutableFloatStateOf(1f)
    var direction by mutableFloatStateOf(1f)
    var reveal: Job? = null
    val clock = Animatable(1f)
}

/** Scrub the edge with scroll position, then let adjacent rows arrive in sequence.
 * Observe outside the painted layer so a transformed row cannot feed back into its own visibility. */
@Composable
internal fun Modifier.scrollEntrance(key: Any): Modifier {
    val session = LocalSongEntranceSession.current ?: return this
    if (!LocalScrollStaggeredEntrances.current || !LocalNavigationActive.current || !LocalInterfaceMotion.current) return this
    val dock = LocalDockClearance.current
    val wide = LocalLandscapeBrowse.current
    val occlusion = LocalSongEntranceBottomOcclusion.current
    val bottom = if (dock > 0.dp && occlusion > 0f) with(LocalDensity.current) {
        minOf(occlusion, scrollRevealOcclusion(dock, wide).toPx())
    } else occlusion
    val style = LocalMotionStyle.current
    val profile = auraMotionProfile()
    val timing = remember(style, profile) { listEntranceTiming(style, profile) }
    val scope = rememberCoroutineScope()
    val state = remember(session, key, wide) { ScrollReveal() }
    val travel = when (style) {
        MotionStyle.Springy -> 21
        MotionStyle.Quick -> 10
        else -> if (profile == AuraMotion.Pulse) 18 else 14
    }
    return onGloballyPositioned { coordinates ->
        val height = coordinates.size.height
        if (height <= 0) return@onGloballyPositioned
        val top = coordinates.positionInRoot().y
        val painted = coordinates.boundsInRoot()
        val dockTop = coordinates.findRootCoordinates().size.height - bottom
        val shown = unobscuredSongHeight(painted.top, painted.bottom, dockTop)
        val wasVisible = state.visible
        state.visible = shown > 0f
        if (!state.visible) {
            state.reveal?.cancel()
            state.fraction = 0f
        } else {
            // Tall cards should be legible before their entire artwork clears the dock.
            val band = minOf(height, (coordinates.size.width * .55f).roundToInt().coerceAtLeast(1))
            state.fraction = scrollSongReveal(shown, band)
            state.direction = if (painted.top - top > 1f || top + height / 2 < dockTop / 2) -1f else 1f
            if (!wasVisible) {
                state.reveal?.cancel()
                // The timed stagger can lag a fast flick by several rows on a short screen.
                // At the lower landscape edge the scroll itself drives the entire reveal.
                val moving = session.isScrolling() && !(wide && dock > 0.dp && state.direction > 0f)
                val wait = if (moving) session.scrollDelay(SystemClock.uptimeMillis(), timing.stagger) else 0L
                state.reveal = scope.launch {
                    if (moving) {
                        state.clock.snapTo(0f)
                        delay(wait)
                        state.clock.animateTo(1f, tween(timing.duration.coerceIn(165, 270), easing = LinearEasing))
                    } else state.clock.snapTo(1f)
                }
            }
        }
    }.graphicsLayer {
        val edge = state.fraction
        val time = state.clock.value
        val amount = minOf(edge, time)
        val eased = amount * amount * (3f - 2f * amount)
        alpha = .28f + .72f * eased
        scaleX = .925f + .075f * eased
        scaleY = .94f + .06f * eased
        translationY = state.direction * travel.dp.toPx() * (1f - eased)
    }
}

@Composable
internal fun SongEntranceItem(key: Any, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val session = LocalSongEntranceSession.current
    val opening = LocalStaggeredEntrances.current
    val row = modifier.scrollEntrance(key)
    if (session == null || !LocalNavigationActive.current || !LocalInterfaceMotion.current || !opening) {
        Box(row) { content() }
        return
    }
    val style = LocalMotionStyle.current
    val presentation = auraMotionProfile()
    val timing = remember(style, presentation) { listEntranceTiming(style, presentation) }
    val bottomOcclusion = LocalSongEntranceBottomOcclusion.current
    val phase = remember(session, key, opening) { Animatable(0f) }
    var openingDelay by remember(session, key, opening) { mutableStateOf<Int?>(null) }
    var measured by remember(session, key, opening) { mutableStateOf(false) }
    var firstTop by remember(session, key, opening) { mutableFloatStateOf(0f) }
    val openingAllowed = opening && !session.openingClosed
    val openingActive by remember(phase, openingDelay, openingAllowed) {
        derivedStateOf { openingAllowed && openingDelay != null && phase.value < 1f }
    }
    LaunchedEffect(session, key, openingDelay, openingAllowed, timing) {
        val wait = openingDelay ?: return@LaunchedEffect
        if (openingAllowed) {
            delay(wait.toLong())
            phase.animateTo(1f, tween(timing.duration.coerceAtMost(215), easing = LinearEasing))
        }
    }
    val observer = if (openingAllowed && (!measured || openingActive)) Modifier.onGloballyPositioned { coordinates ->
        val painted = coordinates.boundsInRoot()
        val height = coordinates.size.height
        val top = coordinates.positionInRoot().y
        val shown = if (bottomOcclusion > 0f) unobscuredSongHeight(painted.top, painted.bottom,
            coordinates.findRootCoordinates().size.height - bottomOcclusion) else painted.height
        val fraction = scrollSongReveal(shown, height)
        if (openingAllowed && shown > 0f && !measured) {
            measured = true
            firstTop = top
            if (session.admitOpening(SystemClock.uptimeMillis()) && fraction == 1f) {
                openingDelay = songStaggerDelay(top, height, timing.stagger)
            }
        } else if (openingActive && abs(top - firstTop) > 2f) {
            session.closeOpening()
        }
    } else Modifier
    val layer = if (openingActive) Modifier.graphicsLayer {
        val progress = if (!session.isScrolling() && session.atBeginning()) phase.value else 1f
        val movement = timing.easing.transform(progress)
        alpha = .62f + .38f * LinearOutSlowInEasing.transform(progress)
        scaleX = .98f + .02f * movement
        scaleY = scaleX
        translationY = timing.travelDp.coerceAtMost(8).dp.toPx() * (1f - movement)
    } else Modifier
    Box(row.then(observer)) {
        Box(Modifier.fillMaxWidth().then(layer)) { content() }
    }
}
