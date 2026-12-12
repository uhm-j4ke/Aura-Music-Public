@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.aura.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import dev.aura.music.importing.LyricLine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

internal fun activeLyricIndex(lines: List<LyricLine>, position: Long): Int = lines.indexOfLast {
    it.time != null && it.time <= position
}

@Composable
internal fun LyricsPanel(
    lines: List<LyricLine>,
    position: Long,
    source: String,
    foreground: Color,
    reducedMotion: Boolean,
    playing: Boolean,
    fontSize: Float = 32f,
    onSeek: (Long) -> Unit = {},
    onSource: () -> Unit = {},
) {
    val timed = lines.any { it.time != null }
    val layout = LocalPlayerControlsStyle.current.layout
    val pulse = layout == PlayerLayout.Pulse
    val spotify = layout == PlayerLayout.Spotify
    val classic = layout == PlayerLayout.Classic
    val accent = when {
        layout == PlayerLayout.Ember -> MaterialTheme.colorScheme.primary
        spotify -> if (foreground == Color.Black) spotifyLightColors.plum else spotifyAccent()
        pulse -> if (foreground == Color.White) Color(0xFFD5ADFF) else PulseViolet
        else -> LocalPlayerControlsStyle.current.classicShroud.detailAccent(foreground)
    }
    val active = activeLyricIndex(lines, position)
    val state =
        rememberLazyListState(
            initialFirstVisibleItemIndex = if (timed) active.coerceAtLeast(0) else 0
        )
    var following by remember(lines) { mutableStateOf(true) }
    var lastBrowse by remember { mutableLongStateOf(0) }
    LaunchedEffect(state) {
        state.interactionSource.interactions.collect {
            if (it is DragInteraction.Start) {
                following = false
                lastBrowse = System.currentTimeMillis()
            } else if (it is DragInteraction.Stop || it is DragInteraction.Cancel)
                lastBrowse = System.currentTimeMillis()
        }
    }
    LaunchedEffect(active, following, lines) {
        if (timed && following && active >= 0) {
            val viewport = snapshotFlow { state.layoutInfo.viewportSize.height }.first { it > 0 }
            val anchor = -(viewport * if (classic) .36f else .29f).toInt()
            val visible = state.layoutInfo.visibleItemsInfo.find { it.index == active }
            if (reducedMotion || visible == null) state.scrollToItem(active, anchor)
            else state.animateScrollBy((visible.offset + anchor).toFloat(),
                if (pulse) spring(dampingRatio = .86f, stiffness = 420f) else tween(if (spotify) 230 else 180))
        }
    }
    LaunchedEffect(following, playing, lastBrowse) {
        if (!following && playing) {
            delay(8000)
            following = true
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onSource, enabled = source == "LRCLIB") {
                Text(
                    if (source.isBlank()) "Lyrics" else source,
                    color = foreground.copy(.8f),
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.weight(1f))
            if (timed && !following)
                TextButton(onClick = { following = true }) {
                    Text("Follow song", color = foreground)
                }
            else if (pulse && timed) Text("Synced", color = accent, fontSize = 12.sp)
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val padding = 12.dp
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(top = padding, bottom = maxHeight * .6f),
                verticalArrangement = Arrangement.spacedBy(if (classic) 22.dp else if (pulse) 12.dp else 27.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(lines) { index, line ->
                    val current = !timed || index == active
                    val activeInk = if (spotify || classic) accent else foreground
                    val color by
                        animateColorAsState(
                            if (timed && current) activeInk else if (current) foreground
                            else foreground.copy(if (index < active) .57f else .68f),
                            animationSpec = tween(if (reducedMotion) 0 else 120),
                            label = "lyric-color",
                        )
                    val scale by
                        animateFloatAsState(
                            if (current || classic) 1f else if (pulse) .965f else .985f,
                            animationSpec = if (reducedMotion) snap() else if (pulse) spring(dampingRatio = .68f, stiffness = 475f) else tween(180),
                            label = "lyric-scale",
                        )
                    val text = buildAnnotatedString {
                        if (line.words.isEmpty()) append(line.text.ifBlank { "•••" })
                        else
                            line.words.forEach { word ->
                                withStyle(
                                    SpanStyle(
                                        color =
                                            if (current && word.time <= position) activeInk
                                            else
                                                color.copy(
                                                    alpha = if (current) .45f else color.alpha
                                                )
                                    )
                                ) {
                                    append(word.text)
                                }
                            }
                    }
                    Text(
                        text,
                        color = color,
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * if (classic) 1.40f else 1.25f).sp,
                        fontWeight = if (classic) FontWeight.Normal else FontWeight.ExtraBold,
                        fontFamily = if (classic) FontFamily.Serif else null,
                        textAlign = if (classic) TextAlign.Center else TextAlign.Start,
                        modifier =
                            Modifier.fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = if (reducedMotion) 1f else scale
                                    scaleY = if (reducedMotion) 1f else scale
                                    transformOrigin = TransformOrigin(0f, .5f)
                                }
                                .semantics {
                                    if (timed && index == active) stateDescription = "Current lyric"
                                }
                                .then(if (pulse) Modifier.clip(RoundedCornerShape(21.dp))
                                    .background(if (current && timed) accent.copy(.16f) else Color.Transparent)
                                    else Modifier)
                                .clickable(enabled = line.time != null) {
                                    onSeek(line.time!!)
                                    following = true
                                }.padding(horizontal = if (pulse) 13.dp else 2.dp, vertical = if (pulse) 10.dp else 3.dp),
                    )
                }
            }
        }
        if (!timed)
            Text(
                "Timing isn't available for these lyrics.",
                color = foreground.copy(.7f),
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
    }
}
