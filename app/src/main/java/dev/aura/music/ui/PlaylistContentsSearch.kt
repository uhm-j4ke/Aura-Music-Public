package dev.aura.music.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Track
import dev.aura.music.search.searchWords

internal fun Track.playlistSearchText(): String = "$title $artist $album"

@Composable
internal fun <T> rememberPlaylistMatches(items: List<T>, query: String, text: (T) -> String): List<T> {
    if (query.isBlank()) return items
    val index = remember(items, text) { PlaylistContentsIndex(items, text) }
    return remember(index, query) { index.matches(query) }
}

/** Index only the already loaded playlist. Keep every occurrence and its position. */
internal class PlaylistContentsIndex<T>(items: List<T>, text: (T) -> String) {
    private val rows = items.map { it to searchWords(text(it)).joinToString(" ") }

    fun matches(query: String): List<T> {
        val words = searchWords(query)
        if (words.isEmpty() && query.isNotBlank()) return emptyList()
        return rows.filter { (_, text) -> words.all { text.contains(it) } }.map { it.first }
    }
}

internal val LocalPlaylistTopInset = staticCompositionLocalOf { 0.dp }
internal val LocalInlinePlaylistHeader = staticCompositionLocalOf { false }

@Composable
internal fun widePlaylist(): Boolean {
    val config = LocalConfiguration.current
    return LocalLandscapeBrowse.current && (!LocalTabletBrowse.current || config.screenWidthDp > config.screenHeightDp)
}

@Composable
private fun PlaylistPill(content: @Composable RowScope.() -> Unit) {
    val ink = LocalDockColours.current.background?.readableInk() ?: LocalContentColor.current
    CompositionLocalProvider(LocalContentColor provides ink) {
        Row(Modifier.uniqueDockGlass(ink, 28.dp).padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

@Composable
internal fun PlaylistToolbar(onBack: () -> Unit, reveal: () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (widePlaylist()) {
            PlaylistPill { Action(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack) }
            Spacer(Modifier.weight(1f))
            PlaylistPill {
                BrowseAction(Icons.Rounded.Search, "Search this playlist", reveal)
                trailing()
            }
            return@Row
        }
        Action(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
        Spacer(Modifier.weight(1f))
        BrowseAction(Icons.Rounded.Search, "Search this playlist", reveal)
        trailing()
    }
}

@Composable
internal fun PlaylistSearchViewport(
    state: LazyListState,
    topPadding: Dp = pageInset(),
    inlineHeader: Boolean = false,
    toolbar: @Composable (() -> Unit) -> Unit,
    content: @Composable (LazyListState, String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var revealOnSwipe by rememberSaveable { mutableStateOf(true) }
    val results = rememberLazyListState()
    val active = LocalNavigationActive.current
    val motion = LocalInterfaceMotion.current
    val style = LocalMotionStyle.current
    val profile = auraMotionProfile()
    val focus = LocalFocusManager.current
    val threshold = with(LocalDensity.current) { 28.dp.toPx() }
    val requester = remember { FocusRequester() }
    var focusOnOpen by remember { mutableStateOf(false) }
    val reveal = {
        focusOnOpen = true
        expanded = true
    }
    val dismiss = {
        focusOnOpen = false
        focus.clearFocus()
        query = ""
        revealOnSwipe = false
        expanded = false
    }
    val scroll = remember(state, threshold, active) {
        object : NestedScrollConnection {
            private var distance = 0f
            private var openingGesture = false

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!active || source != NestedScrollSource.UserInput) return Offset.Zero
                if (openingGesture && expanded) return Offset(0f, available.y)
                if (expanded) return Offset.Zero
                val atCover = state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0
                // Closing search at the cover must let the next swipe scroll the songs.
                // Only arm the gesture again when scrolling back towards the cover.
                if (!atCover) {
                    if (available.y > 0) revealOnSwipe = true
                    distance = 0f
                    return Offset.Zero
                }
                if (!revealOnSwipe && state.canScrollForward) return Offset.Zero
                distance = (distance - available.y).coerceAtLeast(0f)
                if (distance >= threshold) {
                    openingGesture = true
                    expanded = true
                }
                // Keep the cover visible while the first swipe opens the inline field.
                if (available.y < 0) return Offset(0f, available.y)
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val consumed = if (openingGesture) Velocity(0f, available.y) else Velocity.Zero
                openingGesture = false
                distance = 0f
                return consumed
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                openingGesture = false
                distance = 0f
                return Velocity.Zero
            }
        }
    }
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = active && expanded, onBack = dismiss)
    }
    if (widePlaylist()) {
        val source = LocalDockFrost.current
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // At the top of the list the heading can sit between the two floating pills.
            // Give large fonts and narrow windows a separate line instead.
            val inline = inlineHeader && !expanded && maxWidth - topPadding * 2 >= 800.dp &&
                LocalDensity.current.fontScale <= 1.1f
            val inset = when {
                inline -> 0.dp
                expanded -> 72.dp
                else -> 60.dp
            }
            CompositionLocalProvider(LocalPlaylistTopInset provides inset, LocalInlinePlaylistHeader provides inline) {
                FrostedScene(Modifier.imePadding(), source?.look, source?.layer != null, source?.vibrant == true,
                    overlay = {
                        Box(Modifier.fillMaxWidth().padding(horizontal = topPadding, vertical = 4.dp),
                            contentAlignment = Alignment.TopCenter) {
                            if (!expanded) toolbar(reveal)
                            else {
                                PlaylistPill {
                                    IconButton(dismiss) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Close playlist search") }
                                    BrowseSearchField(query, "Search in playlist", {
                                        query = it
                                        results.requestScrollToItem(0)
                                    }, Modifier.weight(1f).focusRequester(requester))
                                }
                                LaunchedEffect(active) { if (active) requester.requestFocus() }
                            }
                        }
                    }) { content(if (query.isBlank()) state else results, query) }
            }
        }
        return
    }
    val revealMotion = if (style == MotionStyle.MatchAppearance) when (profile) {
        AuraMotion.Classic -> MotionStyle.Smooth
        AuraMotion.Spotify -> MotionStyle.Quick
        AuraMotion.Pulse -> MotionStyle.Springy
    } else style
    val (enter, exit) = remember(revealMotion, motion) { playlistSearchTransitions(revealMotion, motion) }
    Column(Modifier.fillMaxSize().nestedScroll(scroll).imePadding()) {
        Box(Modifier.fillMaxWidth().padding(start = topPadding, end = topPadding, top = topPadding)) {
            toolbar(reveal)
        }
        AnimatedVisibility(visible = expanded, enter = enter, exit = exit) {
            Row(
                Modifier.fillMaxWidth().padding(start = topPadding, end = topPadding - 4.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BrowseSearchField(query, "Search in playlist", { value ->
                    query = value
                    results.requestScrollToItem(0)
                }, Modifier.weight(1f).focusRequester(requester))
                if (focusOnOpen && active && expanded) LaunchedEffect(Unit) {
                    requester.requestFocus()
                    focusOnOpen = false
                }
                IconButton(dismiss, Modifier.size(48.dp)) {
                    Icon(Icons.Rounded.KeyboardArrowUp, "Close playlist search")
                }
            }
        }
        Box(Modifier.weight(1f)) { content(if (query.isBlank()) state else results, query) }
    }
}

private fun playlistSearchTransitions(style: MotionStyle, motion: Boolean): Pair<EnterTransition, ExitTransition> {
    if (!motion) return EnterTransition.None to ExitTransition.None
    val timing = when (style) {
        MotionStyle.Springy -> 260 to FastOutSlowInEasing
        MotionStyle.MatchAppearance, MotionStyle.Smooth -> 370 to SmoothMotionEasing
        MotionStyle.Quick -> 100 to LinearOutSlowInEasing
    }
    val (duration, easing) = timing
    val shape = expandVertically(tween(duration, easing = easing), expandFrom = Alignment.Top)
    val fade = fadeIn(tween(if (style == MotionStyle.Springy) 150 else duration, easing = easing))
    val movement = when (style) {
        MotionStyle.Springy -> slideInVertically(style.spec(tween(260))) { -it / 3 } +
            scaleIn(style.spec(tween(260)), initialScale = .94f, transformOrigin = TransformOrigin(.5f, 0f))
        MotionStyle.Smooth -> slideInVertically(tween(duration, easing = easing)) { -it / 6 }
        else -> EnterTransition.None
    }
    return (shape + fade + movement) to (
        shrinkVertically(tween(duration, easing = easing), shrinkTowards = Alignment.Top) +
            fadeOut(tween(duration, easing = easing))
        )
}
