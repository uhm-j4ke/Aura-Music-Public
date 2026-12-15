package dev.aura.music.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@Composable
internal fun SpotifyPlayer(
    state: PlayerViewState, actions: PlayerActions, artworkModifier: Modifier, motion: Boolean, fullCover: Boolean,
    onBounds: ((String, Rect) -> Unit)? = null,
    showHeader: Boolean = true,
    video: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = pageInset()).spotifyBounds("viewport", onBounds)) {
        val availableHeight = maxHeight
        val wide = maxWidth > availableHeight && video == null
        val landscapeArt = minOf(maxWidth * .35f, (maxHeight - 66.dp).coerceAtLeast(0.dp))
        val compact = maxHeight < 680.dp || LocalDensity.current.fontScale > 1.25f
        val showWideLyrics = maxHeight >= 302.dp && LocalDensity.current.fontScale <= 1.25f
        Column(Modifier.fillMaxSize().padding(bottom = 8.dp)) {
            if (showHeader) Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayerControlButton(Icons.Rounded.KeyboardArrowDown, "Close player", actions.close, PlayerGesture.Close, tone = LocalContentColor.current.copy(.09f))
                Text("NOW PLAYING", Modifier.weight(1f), fontSize = 10.sp, letterSpacing = 1.6.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
                PlayerControlButton(Icons.Rounded.MoreVert, "More options", actions.more, PlayerGesture.Menu, tone = LocalContentColor.current.copy(.09f))
            }
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (fullCover) Spacer(Modifier.width(landscapeArt))
                    else Artwork(state.track.artwork, landscapeArt, artworkModifier, radius = 18.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                        if (fullCover && showWideLyrics && state.currentLyric != null)
                            SpotifyLyric(state, actions, true, maxLines = 1)
                        SpotifyMetadata(state, actions, compact = true, showCover = fullCover)
                        SpotifyPosition(state, actions, motion, Modifier.spotifyBounds("seek", onBounds))
                        SpotifyTransport(state, actions, compact = true, modifier = Modifier.spotifyBounds("transport", onBounds))
                        SpotifyPlayerFooter(state, actions, showLabels = false, modifier = Modifier.spotifyBounds("footer", onBounds))
                        if (!fullCover && showWideLyrics && state.currentLyric != null)
                            SpotifyLyric(state, actions, false, maxLines = 1)
                    }
                }
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    if (video != null) video()
                    else if (!fullCover) Artwork(state.track.artwork, minOf(maxWidth, maxHeight, 420.dp),
                        artworkModifier, radius = 18.dp)
                }
                if (fullCover && state.currentLyric != null && availableHeight >= 410.dp)
                    SpotifyLyric(state, actions, true, maxLines = if (compact) 1 else 2)
                SpotifyMetadata(state, actions, compact, showCover = fullCover)
                SpotifyPosition(state, actions, motion, Modifier.spotifyBounds("seek", onBounds))
                SpotifyTransport(state, actions, compact, Modifier.spotifyBounds("transport", onBounds))
                if (!fullCover && state.currentLyric != null && availableHeight >= 465.dp)
                    SpotifyLyric(state, actions, false, maxLines = if (compact) 1 else 2)
                state.error?.let {
                    Text("Audio unavailable. Open More to retry.", fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                }
                SpotifyPlayerFooter(state, actions, showLabels = LocalDensity.current.fontScale <= 1.25f,
                    modifier = Modifier.spotifyBounds("footer", onBounds))
            }
        }
    }
}

private fun Modifier.spotifyBounds(name: String, onBounds: ((String, Rect) -> Unit)?): Modifier =
    if (onBounds == null) this else onGloballyPositioned { onBounds(name, it.boundsInRoot()) }

@Composable
private fun SpotifyMetadata(state: PlayerViewState, actions: PlayerActions, compact: Boolean, showCover: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (showCover) Artwork(state.track.artwork, if (compact) 42.dp else 51.dp, Modifier.padding(end = 10.dp), radius = 6.dp)
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            SongTitle(state.track.title, fontSize = if (compact) 23.sp else 31.sp, lineHeight = if (compact) 26.sp else 34.sp,
                letterSpacing = (-.55).sp, fontWeight = FontWeight.ExtraBold)
            Text(state.track.artist, Modifier.styledClickable(actions.artist).heightIn(min = 32.dp).wrapContentHeight(),
                fontSize = if (compact) 14.sp else 17.sp, color = LocalContentColor.current.copy(alpha = .82f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayerLikeButton(state.liked, actions.like, if (state.liked) spotifyAccent() else LocalContentColor.current,
            LocalContentColor.current.copy(if (state.liked) .16f else .09f))
    }
}

@Composable
private fun SpotifyPosition(state: PlayerViewState, actions: PlayerActions, motion: Boolean, modifier: Modifier) {
    Box(modifier.fillMaxWidth()) {
        key(state.track.id) {
            val color = LocalContentColor.current
            ExpressiveSeekBar(state.position, state.duration, state.playing, color, actions.seek, motion, showTotal = true)
        }
    }
}

@Composable
private fun SpotifyTransport(state: PlayerViewState, actions: PlayerActions, compact: Boolean, modifier: Modifier) {
    val ink = LocalContentColor.current
    val accent = spotifyAccent()
    val primarySize = if (compact) 54.dp else 66.dp
    PlayerTransportRow(modifier, if (compact) 58.dp else 76.dp, 48.dp, primarySize) { side, center ->
        val secondary = Modifier.size(side)
        val tone = Color.Transparent
        if (!LocalSimpleInterface.current) PlayerControlButton(Icons.Rounded.Shuffle, if (state.shuffle) "Turn shuffle off" else "Shuffle queue",
            actions.shuffle, PlayerGesture.Shuffle, secondary, ink = if (state.shuffle) accent else ink, tone = tone, checked = state.shuffle)
        PlayerControlButton(Icons.Rounded.SkipPrevious, "Previous track", actions.previous, PlayerGesture.Previous, secondary, tone = tone)
        PlayerControlButton(if (state.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (state.playbackRequested) "Pause" else "Play", actions.toggle, PlayerGesture.Play,
            Modifier.size(center), tone = accent, ink = Color.Black, corner = center / 2, iconSize = 32.dp, loading = state.buffering)
        PlayerControlButton(Icons.Rounded.SkipNext, "Next track", actions.next, PlayerGesture.Next, secondary, tone = tone)
        if (!LocalSimpleInterface.current) PlayerControlButton(if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            when (state.repeat) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" },
            actions.repeat, PlayerGesture.Repeat, secondary, ink = if (state.repeat != 0) accent else ink, tone = tone, checked = state.repeat != 0)
    }
}

@Composable
private fun SpotifyLyric(state: PlayerViewState, actions: PlayerActions, inline: Boolean, maxLines: Int) {
    val ink = LocalContentColor.current
    val shape = RoundedCornerShape(15.dp)
    val chrome = if (inline) Modifier else Modifier.spotifyPanel(15.dp)
    Row(Modifier.fillMaxWidth().padding(bottom = 5.dp).then(chrome).clip(shape)
        .styledClickable(actions.lyrics).heightIn(min = 44.dp)
        .padding(horizontal = if (inline) 0.dp else 12.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (inline) Box(Modifier.width(3.dp).height(27.dp).clip(RoundedCornerShape(2.dp)).background(spotifyAccent()))
        Column(Modifier.weight(1f)) {
            val second = state.nextLyric?.takeIf { maxLines > 1 }
            Text(state.currentLyric.orEmpty(), fontSize = if (inline) 18.sp else 15.sp, lineHeight = 21.sp,
                fontWeight = FontWeight.Bold, maxLines = if (second != null) 1 else maxLines, overflow = TextOverflow.Ellipsis)
            if (second != null) Text(second, fontSize = 13.sp, lineHeight = 17.sp, color = ink.copy(.72f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun SpotifyPlayerFooter(state: PlayerViewState, actions: PlayerActions, showLabels: Boolean, modifier: Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().padding(top = 4.dp)) {
        val inline = maxWidth >= 340.dp && LocalDensity.current.fontScale <= 1.12f
        val narrow = maxWidth < 280.dp
        val timer = if (state.sleepUntil > 0) "Timer on" else "Sleep timer"
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpotifyFooterAction(Icons.Rounded.FormatQuote, "Lyrics", actions.lyrics, Modifier.weight(1f), showLabels, inline)
            if (!LocalSimpleInterface.current || state.sleepUntil > 0) SpotifyFooterAction(Icons.Rounded.Bedtime, timer, actions.timer, Modifier.weight(1f),
                showLabels, inline, caption = if (narrow) "Timer" else timer)
            SpotifyFooterAction(Icons.Rounded.PlaylistPlay, "Up next", actions.queue, Modifier.weight(1f),
                showLabels, inline, caption = if (narrow) "Queue" else "Up next")
        }
    }
}

@Composable
private fun SpotifyFooterAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, action: () -> Unit, modifier: Modifier,
    showLabel: Boolean, inline: Boolean, caption: String = label,
) {
    val gesture = when (icon) {
        Icons.Rounded.FormatQuote -> PlayerGesture.Lyrics
        Icons.Rounded.Bedtime -> PlayerGesture.Timer
        else -> PlayerGesture.Queue
    }
    val shape = RoundedCornerShape(14.dp)
    PlayerControlButton(icon, label, action, gesture, modifier.height(48.dp).border(1.dp, LocalContentColor.current.copy(.23f), shape),
        tone = LocalContentColor.current.copy(.045f), corner = 14.dp, iconSize = 19.dp,
        showCaption = showLabel, inlineCaption = inline, caption = caption)
}

/** Draw the seek track with the same scrubbing target and callbacks as the other players. */
@Composable
internal fun SpotifySeekTrack(value: Float, color: Color, animate: Boolean) {
    val progress = animateFloatAsState(value, if (animate) tween(140) else snap(), label = "spotify-seek-progress")
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val inset = 5.dp.toPx()
        val start = Offset(inset, size.height / 2)
        val end = Offset((size.width - inset).coerceAtLeast(inset), start.y)
        val stroke = 2.5.dp.toPx()
        onDrawBehind {
            val played = Offset(start.x + (end.x - start.x) * progress.value.coerceIn(0f, 1f), start.y)
            drawLine(color.copy(.32f), start, end, stroke, StrokeCap.Round)
            drawLine(color, start, played, stroke, StrokeCap.Round)
            drawCircle(color, inset, played)
        }
    })
}
