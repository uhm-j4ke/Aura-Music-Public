package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun EmberPlayerBackdrop(look: PlayerLook, art: String?, mode: PlayerBackdropMode, motion: Boolean) {
    when {
        mode.blurredCover -> AppBackgroundSurface(look, AppBackground.ArtworkBlur, art, motion, solidBlack = false)
        mode.solid -> Box(Modifier.fillMaxSize().background(look.background))
        else -> ArtworkBackdrop(look, motion, artwork = art, fullScreenCover = mode.fullCover)
    }
}

@Composable
internal fun EmberPlayer(
    state: PlayerViewState, actions: PlayerActions, artworkModifier: Modifier, motion: Boolean, fullCover: Boolean,
    showHeader: Boolean = true, video: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = pageInset())) {
        val landscape = maxWidth > maxHeight && video == null
        val compact = maxHeight < 620.dp || LocalDensity.current.fontScale > 1.25f
        val coverSize = minOf(maxWidth * .34f, (maxHeight - 58.dp).coerceAtLeast(0.dp))
        Column(Modifier.fillMaxSize().padding(bottom = 8.dp)) {
            if (showHeader) Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayerControlButton(Icons.Rounded.KeyboardArrowDown, "Close player", actions.close, PlayerGesture.Close)
                Text("NOW PLAYING", Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1,
                    fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
                PlayerControlButton(Icons.Rounded.MoreHoriz, "More options", actions.more, PlayerGesture.Menu)
            }
            if (landscape) {
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Artwork(state.track.artwork, coverSize, artworkModifier, radius = 12.dp)
                    Column(Modifier.weight(1f)) { EmberControls(state, actions, motion, compact = true, captions = false) }
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).padding(vertical = 5.dp),
                    contentAlignment = Alignment.Center) {
                    if (video != null) video()
                    else if (!fullCover) Artwork(state.track.artwork, minOf(maxWidth, maxHeight, 410.dp), artworkModifier, radius = 12.dp)
                }
                EmberControls(state, actions, motion, compact, captions = LocalDensity.current.fontScale <= 1.3f)
            }
        }
    }
}

@Composable
private fun EmberControls(state: PlayerViewState, actions: PlayerActions, motion: Boolean, compact: Boolean, captions: Boolean) {
    val ink = LocalContentColor.current
    val accent = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(48.dp))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            SongTitle(state.track.title, fontSize = if (compact) 22.sp else 30.sp, fontWeight = FontWeight.ExtraBold,
                lineHeight = if (compact) 25.sp else 33.sp, style = LocalTextStyle.current.copy(textAlign = TextAlign.Center))
            TextButton(actions.artist, enabled = state.track.artist.isNotBlank(),
                contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = ink.copy(.79f))) {
                SingleLineLabel(state.track.artist)
            }
        }
        PlayerLikeButton(state.liked, actions.like, if (state.liked) accent else ink, Color.Transparent)
    }
    key(state.track.id) {
        ExpressiveSeekBar(state.position, state.duration, state.playing, accent, actions.seek, motion, showTotal = true)
    }
    PlayerTransportRow(Modifier.fillMaxWidth(), if (compact) 56.dp else 76.dp, 48.dp, if (compact) 54.dp else 64.dp) { side, center ->
        val secondary = Modifier.size(side)
        if (!LocalSimpleInterface.current) PlayerControlButton(Icons.Rounded.Shuffle, "Shuffle", actions.shuffle, PlayerGesture.Shuffle,
            secondary, ink = if (state.shuffle) accent else ink, checked = state.shuffle)
        PlayerControlButton(Icons.Rounded.SkipPrevious, "Previous track", actions.previous, PlayerGesture.Previous, secondary)
        PlayerControlButton(if (state.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (state.playbackRequested) "Pause" else "Play", actions.toggle, PlayerGesture.Play,
            Modifier.size(center), tone = EmberOrange, ink = Color(0xFF181114), corner = 20.dp,
            iconSize = 32.dp, loading = state.buffering)
        PlayerControlButton(Icons.Rounded.SkipNext, "Next track", actions.next, PlayerGesture.Next, secondary)
        if (!LocalSimpleInterface.current) PlayerControlButton(if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            when (state.repeat) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" },
            actions.repeat, PlayerGesture.Repeat, secondary, ink = if (state.repeat != 0) accent else ink, checked = state.repeat != 0)
    }
    if (state.error != null) SingleLineLabel("Audio unavailable. Open More to retry.", style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PlayerControlButton(Icons.Rounded.Lyrics, "Lyrics", actions.lyrics, PlayerGesture.Lyrics,
            Modifier.weight(1f).height(48.dp), iconSize = 19.dp, showCaption = captions, inlineCaption = true)
        if (!LocalSimpleInterface.current || state.sleepUntil > 0) PlayerControlButton(Icons.Rounded.Timer, if (state.sleepUntil > 0) "Timer on" else "Timer", actions.timer,
            PlayerGesture.Timer, Modifier.weight(1f).height(48.dp), iconSize = 19.dp, showCaption = captions, inlineCaption = true)
        PlayerControlButton(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", actions.queue, PlayerGesture.Queue,
            Modifier.weight(1f).height(48.dp), iconSize = 19.dp, showCaption = captions, inlineCaption = true)
    }
}

private val emberSeekBars = FloatArray(61) { index ->
    val envelope = .44f + .56f * kotlin.math.abs(kotlin.math.sin(index * .13f))
    (.20f + ((index * 29 + index * index * 7) % 79) / 100f) * envelope
}

internal fun DrawScope.drawEmberWave(value: Float, played: Color, unplayed: Color) {
    val inset = 5.dp.toPx()
    val width = (size.width - 2 * inset).coerceAtLeast(0f)
    val middle = size.height / 2
    val seek = inset + value * width
    val barWidth = minOf(2.2.dp.toPx(), width / emberSeekBars.size * .53f)
    emberSeekBars.forEachIndexed { index, peak ->
        val x = inset + width * index / emberSeekBars.lastIndex
        val half = minOf(size.height * .38f, 15.dp.toPx()) * peak
        drawLine(if (x <= seek) played else unplayed, Offset(x, middle - half), Offset(x, middle + half), barWidth, StrokeCap.Round)
    }
    drawCircle(played, 4.dp.toPx(), Offset(seek, middle))
}
