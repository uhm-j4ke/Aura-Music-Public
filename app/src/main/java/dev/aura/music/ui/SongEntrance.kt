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
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val SCROLL_STAGGERED_ENTRANCES = "scrollStaggeredEntrances"
internal val LocalScrollStaggeredEntrances = staticCompositionLocalOf { false }

internal fun scrollStaggerEnabled(preferences: Map<String, String>): Boolean =
    preferences[SCROLL_STAGGERED_ENTRANCES] == "true"

private class SongEntranceSession(val isScrolling: () -> Boolean, val atBeginning: () -> Boolean) {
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

internal fun scrollSongReveal(visiblePixels: Float, rowPixels: Int): Float =
    (visiblePixels / (rowPixels.coerceAtLeast(1) * .90f)).coerceIn(0f, 1f)

internal fun unobscuredSongHeight(top: Float, bottom: Float, dockTop: Float): Float =
    (minOf(bottom, dockTop) - top).coerceAtLeast(0f)

internal fun songOpeningWindow(firstVisibleAt: Long, now: Long): Boolean = now - firstVisibleAt in 0L..90L

internal fun songStaggerDelay(topPixels: Float, rowPixels: Int, stagger: Int): Int =
    (topPixels.coerceAtLeast(0f) / rowPixels.coerceAtLeast(1)).coerceAtMost(4f).roundToInt() * stagger

private data class SongExposure(val fraction: Float, val croppedAtTop: Boolean)

@Composable
internal fun SongEntranceItem(key: Any, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val session = LocalSongEntranceSession.current
    val opening = LocalStaggeredEntrances.current
    val scrub = LocalScrollStaggeredEntrances.current
    if (session == null || !LocalNavigationActive.current || !LocalInterfaceMotion.current || (!opening && !scrub)) {
        Box(modifier) { content() }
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
    var exposure by remember(session, key) { mutableStateOf<SongExposure?>(null) }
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
    val observer = if (scrub || openingAllowed && (!measured || openingActive)) Modifier.onGloballyPositioned { coordinates ->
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
        if (scrub) exposure = if (fraction < 1f) SongExposure(fraction, painted.top - top > 1f) else null
    } else Modifier
    val layer = if (scrub || openingActive) Modifier.graphicsLayer {
        val edge = if (scrub) exposure else null
        val drawOpening = openingActive && !session.isScrolling() && session.atBeginning()
        val progress = edge?.fraction ?: if (drawOpening) phase.value else 1f
        val movement = if (edge == null) timing.easing.transform(progress) else LinearOutSlowInEasing.transform(progress)
        val direction = if (edge?.croppedAtTop == true) -1 else 1
        alpha = .62f + .38f * LinearOutSlowInEasing.transform(progress)
        scaleX = if (edge == null) .98f + .02f * movement else 1f
        scaleY = scaleX
        val travel = if (edge == null) timing.travelDp.coerceAtMost(8) else (timing.travelDp + 2).coerceIn(3, 5)
        translationY = direction * travel.dp.toPx() * (1f - movement)
    } else Modifier
    Box(modifier.then(observer)) {
        Box(Modifier.fillMaxWidth().then(layer)) { content() }
    }
}
