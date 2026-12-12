package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track
import kotlin.math.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay

data class PlayerLook(
    val background: Color,
    val foreground: Color,
    val accents: List<Color> = listOf(background),
)

internal fun playerLook(background: Color, accents: List<Color> = listOf(background)): PlayerLook {
    val blackContrast = (background.luminance() + .05f) / .05f
    val whiteContrast = 1.05f / (background.luminance() + .05f)
    return PlayerLook(
        background,
        if (blackContrast >= whiteContrast) Color.Black else Color.White,
        accents,
    )
}

data class PlayerViewState(
    val track: Track,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val position: Long = 0,
    val duration: Long = 0,
    val liked: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: Int = 0,
    val sleepUntil: Long = 0,
    val error: String? = null,
    val currentLyric: String? = null,
    val playbackRequested: Boolean = playing,
    val nextLyric: String? = null,
)

data class PlayerActions(
    val toggle: () -> Unit = {},
    val previous: () -> Unit = {},
    val next: () -> Unit = {},
    val like: () -> Unit = {},
    val shuffle: () -> Unit = {},
    val repeat: () -> Unit = {},
    val seek: (Long) -> Unit = {},
    val lyrics: () -> Unit = {},
    val queue: () -> Unit = {},
    val timer: () -> Unit = {},
    val more: () -> Unit = {},
    val close: () -> Unit = {},
    val artist: () -> Unit = {},
)

@Composable
internal fun PlayerMainScreen(
    state: PlayerViewState,
    look: PlayerLook,
    actions: PlayerActions,
    motion: Boolean = true,
    artworkModifier: Modifier = Modifier,
    fullScreenCover: Boolean = false,
    showHeader: Boolean = true,
    video: (@Composable () -> Unit)? = null,
) {
    if (LocalPlayerControlsStyle.current.layout != PlayerLayout.Classic) {
        AlternativePlayerScreen(state, look, actions, motion, artworkModifier, fullScreenCover, showHeader, video)
        return
    }
    CompositionLocalProvider(LocalContentColor provides look.foreground, LocalInterfaceMotion provides motion) {
        ClassicPlayer(state, actions, artworkModifier, motion, fullScreenCover, showHeader, video)
    }
}

@Composable
internal fun PlayerMetadata(state: PlayerViewState, actions: PlayerActions, large: Boolean = false, fullScreenCover: Boolean = false, compact: Boolean = false) {
    val c = LocalContentColor.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (compact) 56.dp else 70.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            SongTitle(
                state.track.title,
                fontSize = if (compact) 23.sp else if (large) 32.sp else 27.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-.6).sp,
                lineHeight = if (compact) 27.sp else if (large) 36.sp else 31.sp,
            )
            Text(
                state.track.artist,
                fontSize = if (compact) 15.sp else 17.sp,
                color = c.copy(if (fullScreenCover) .82f else .58f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp).heightIn(min = if (compact) 32.dp else 40.dp)
                    .clickable(enabled=state.track.artist.isNotBlank(), role = Role.Button, onClick = actions.artist).wrapContentHeight()
                    .semantics { contentDescription = "View artist: ${state.track.artist}" },
            )
        }
        Spacer(Modifier.width(8.dp))
        PlayerIconButton(
            onClick = actions.like, variant = 3, active = state.liked,
            modifier = Modifier.size(44.dp).coverControlSurface(fullScreenCover, c).background(c.copy(.07f), CircleShape),
        ) {
            Icon(
                if (state.liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (state.liked) "Unlike song" else "Like song",
                Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun CoverLyricLine(line: String?, onOpen: () -> Unit) {
    Text(line ?: "Open lyrics", color = LocalContentColor.current.copy(.9f),
        fontSize = 17.sp, fontWeight = FontWeight.Medium, maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)
            .padding(top = 8.dp, bottom = 14.dp))
}

@Composable
internal fun ExpressiveSeekBar(
    position: Long,
    duration: Long,
    playing: Boolean,
    color: Color,
    onSeek: (Long) -> Unit,
    motion: Boolean = true,
    showTotal:Boolean=false,
) {
    val spotify = LocalPlayerControlsStyle.current.layout == PlayerLayout.Spotify
    val ember = LocalPlayerControlsStyle.current.layout == PlayerLayout.Ember
    val pulse = LocalPlayerControlsStyle.current.layout == PlayerLayout.Pulse
    val unique = LocalPlayerControlsStyle.current.layout.usesUniqueLayout
    val ink = LocalContentColor.current
    val materialWave = LocalPlayerControlsStyle.current.materialWave
    val classic = LocalPlayerControlsStyle.current.classicSlider
    var scrub by remember { mutableStateOf<Float?>(null) }
    val value = (scrub ?: if (duration > 0) position.toFloat() / duration else 0f).coerceIn(0f, 1f)
    var phase by remember { mutableFloatStateOf(0f) }
    val waveMotion = playing && motion && value > 0f && !spotify && !ember && !classic && LocalNavigationActive.current &&
        (LocalAppMotion.current?.continuous != false)
    LaunchedEffect(waveMotion, pulse) {
        var previous = android.os.SystemClock.elapsedRealtime()
        if (waveMotion)
            while (kotlinx.coroutines.currentCoroutineContext().isActive) {
                delay(if (pulse) 32 else 50)
                val now = android.os.SystemClock.elapsedRealtime()
                phase = if (pulse) (phase + (now - previous) / 1250f * (2 * PI).toFloat()) % (2 * PI).toFloat()
                    else (now % 5000L) / 5000f * (2 * PI).toFloat()
                previous = now
            }
    }
    val onScrub by rememberUpdatedState(onSeek)
    val timestampColor = if (spotify || classic || pulse || ember) ink.copy(alpha = .78f) else color.copy(if (unique) .85f else .55f)
    Column {
        Box(
            Modifier.fillMaxWidth()
                .height(if (spotify || ember) 38.dp else 48.dp)
                .semantics {
                    contentDescription = "Playback position"
                    progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                    setProgress { next ->
                        onSeek((next.coerceIn(0f, 1f) * duration).toLong())
                        true
                    }
                }
                .pointerInput(duration) {
                    detectTapGestures { point ->
                        onScrub((point.x / size.width).coerceIn(0f, 1f).times(duration).toLong())
                    }
                }
                .pointerInput(duration) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            scrub = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            scrub?.let { onScrub((it * duration).toLong()) }
                            scrub = null
                        },
                        onDragCancel = { scrub = null },
                    )
                }
        ) {
            if (spotify) SpotifySeekTrack(value, color, motion && scrub == null)
            else Canvas(Modifier.fillMaxSize()) {
                if (pulse) drawPulseWave(value, phase, ink)
                else if (ember) drawEmberWave(value, color, ink.copy(.40f))
                else if(unique)drawUniqueWave(value,phase,waveMotion,color)
                else if (classic) drawClassicTrack(value,color,false)
                else if (materialWave) drawMaterialWave(value, phase, playing, color, false)
                else drawLayeredWave(value, phase, playing, color, false)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                clock(if (scrub != null) (value * duration).toLong() else position),
                fontSize = if(unique)12.sp else 11.sp,
                lineHeight = if(unique)14.sp else TextUnit.Unspecified,
                color = timestampColor,
            )
            Text(
                if(showTotal)clock(duration) else "−${clock((duration-(if(scrub!=null)(value*duration).toLong() else position)).coerceAtLeast(0))}",
                fontSize = if(unique)12.sp else 11.sp,
                lineHeight = if(unique)14.sp else TextUnit.Unspecified,
                color = timestampColor,
            )
        }
    }
}

@Composable
internal fun TransportRow(state: PlayerViewState, actions: PlayerActions, fullScreenCover: Boolean = false, compact: Boolean = false) {
    if(LocalPlayerControlsStyle.current.layout==PlayerLayout.Classic && LocalPlayerControlsStyle.current.expressiveButtons && !compact) {
        OriginalPlayfulTransport(state,actions);return
    }
    val c = LocalContentColor.current
    Row(
        Modifier.fillMaxWidth().height(if (compact) 64.dp else 88.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlayerIconButton(
            onClick = actions.shuffle, variant = 4, active = state.shuffle,
            modifier =
                Modifier.size(44.dp).coverControlSurface(fullScreenCover, c)
                    .background(
                        if (state.shuffle) c.copy(.10f) else Color.Transparent,
                        RoundedCornerShape(12.dp),
                    ),
        ) {
            Icon(
                Icons.Rounded.Shuffle,
                if (state.shuffle) "Turn shuffle off" else "Shuffle current queue",
                tint = c.copy(if (state.shuffle) 1f else .5f),
                modifier = Modifier.size(22.dp),
            )
        }
        PlayerIconButton(onClick = actions.previous, variant = 2, modifier = Modifier.size(52.dp).coverControlSurface(fullScreenCover, c)) {
            Icon(Icons.Rounded.SkipPrevious, "Previous track", Modifier.size(34.dp))
        }
        PlayerIconButton(onClick = actions.toggle, primary = true, active = state.playbackRequested, modifier = Modifier.size(if (compact) 56.dp else 68.dp).background(c, CircleShape)) {
            if (state.buffering)
                CircularProgressIndicator(Modifier.size(28.dp), color = if (c == Color.White) Color.Black else Color.White, strokeWidth = 2.dp)
            else
                Icon(
                    if (state.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if (state.playbackRequested) "Pause" else "Play",
                    Modifier.size(if (compact) 36.dp else 46.dp), tint = if (c == Color.White) Color.Black else Color.White,
                )
        }
        PlayerIconButton(onClick = actions.next, variant = 3, modifier = Modifier.size(52.dp).coverControlSurface(fullScreenCover, c)) {
            Icon(Icons.Rounded.SkipNext, "Next track", Modifier.size(34.dp))
        }
        PlayerIconButton(
            onClick = actions.repeat, variant = 5, active = state.repeat != 0,
            modifier =
                Modifier.size(44.dp).coverControlSurface(fullScreenCover, c)
                    .background(
                        if (state.repeat != 0) c.copy(.10f) else Color.Transparent,
                        RoundedCornerShape(12.dp),
                    ),
        ) {
            Icon(
                if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                when (state.repeat) {
                    1 -> "Repeat this track"
                    2 -> "Repeat entire queue"
                    else -> "Repeat off"
                },
                tint = c.copy(if (state.repeat == 0) .5f else 1f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
internal fun SleepTimerPanel(activeMinutes: Int, scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(), onSelect: (Int) -> Unit) {
    var custom by remember { mutableStateOf("") }
    val layout = LocalPlayerControlsStyle.current.layout
    val spotify = layout == PlayerLayout.Spotify
    Column(
        Modifier.fillMaxWidth().verticalScroll(scrollState).padding(26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Timer, null, Modifier.size(25.dp))
            Spacer(Modifier.width(12.dp))
            Text("Sleep timer", fontSize = 27.sp, fontWeight = FontWeight.Bold,
                fontFamily = if (layout == PlayerLayout.Classic) androidx.compose.ui.text.font.FontFamily.Serif else null)
        }
        Text(
            if (activeMinutes > 0) "Music pauses in about $activeMinutes minutes."
            else if (spotify) "Pause playback after" else "A softer end to your listening.",
            color = LocalContentColor.current.copy(.6f),
            fontSize = 14.sp,
        )
        listOf(15, 30, 45, 60, 90).forEach { minutes ->
            PlayerDetailAction(if (activeMinutes == minutes) Icons.Rounded.Check else Icons.Rounded.Bedtime,
                "$minutes minutes") { onSelect(minutes) }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                custom,
                { custom = it.filter(Char::isDigit).take(3) },
                Modifier.weight(1f),
                singleLine = true,
                label = { Text("Custom minutes") },
            )
            TextButton(
                onClick = { custom.toIntOrNull()?.let(onSelect) },
                enabled = (custom.toIntOrNull() ?: 0) in 1..720,
            ) {
                Text("Set")
            }
        }
        if (activeMinutes > 0) TextButton(onClick = { onSelect(0) }) { Text("Turn off timer") }
        Spacer(Modifier.height(12.dp))
    }
}


/** Draw-only, monochrome layers; no microphone/FFT permission and no fabricated beat precision. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawLayeredWave(
    progress: Float, phase: Float, playing: Boolean, ink: Color, compact: Boolean,
) {
    val end = size.width * progress.coerceIn(0f, 1f)
    val y = size.height * .72f
    val thickness = (if (compact) 1.6.dp else 3.5.dp).toPx()
    drawLine(ink.copy(.22f), Offset(0f,y), Offset(size.width,y), thickness, StrokeCap.Round)
    for (layer in 0..2) {
        val path = Path().apply { moveTo(0f,y) }
        val height = (if (compact) 5.dp else 15.dp).toPx() * (1f - layer*.22f)
        val step = maxOf(2.dp.toPx(), size.width / 200f)
        var x = 0f
        while (x <= end) {
            val normalized = if (end > 0) x/end else 0f
            val envelope = sin(normalized * PI).toFloat().coerceAtLeast(0f)
            val wave = ((sin(x / maxOf(size.width,1f) * 7f * PI - phase + layer*.8) + 1f)/2f).toFloat().pow(3)
            val pulse = if (playing) (.35f + .65f * ((sin(phase*.7f+layer)+1f)/2f)) else .28f
            path.lineTo(x, y - height * wave * envelope * pulse)
            x += step
        }
        path.lineTo(end,y); path.close()
        drawPath(path, ink.copy(listOf(.25f,.48f,.95f)[layer]))
    }
    drawLine(ink, Offset(0f,y), Offset(end,y), thickness, StrokeCap.Round)
    drawCircle(ink, (if (compact) 2.5.dp else 6.dp).toPx(), Offset(end.coerceIn(0f,size.width),y))
}

@Composable
internal fun MiniWaveProgress(position: Long, duration: Long, moving: Boolean, ink: Color, modifier: Modifier) {
    val materialWave = LocalPlayerControlsStyle.current.materialWave
    val classic = LocalPlayerControlsStyle.current.classicSlider
    var phase by remember { mutableFloatStateOf(0f) }
    val progress = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val waveMotion = moving && progress > 0f && !classic && LocalNavigationActive.current &&
        LocalAppMotion.current?.continuous != false
    LaunchedEffect(waveMotion) {
        while (waveMotion && isActive) {
            delay(66)
            phase = (android.os.SystemClock.elapsedRealtime() % 5000L) / 5000f * (2*PI).toFloat()
        }
    }
    Canvas(modifier.semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
    }) {
        if (classic) drawClassicTrack(progress,ink,true)
        else if (materialWave) drawMaterialWave(progress, phase, moving, ink, true)
        else drawLayeredWave(progress, phase, moving, ink, true)
    }
}

/** Material expressive-style squiggle, remaining track and vertical thumb; same seek input. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMaterialWave(
    progress: Float, phase: Float, playing: Boolean, ink: Color, compact: Boolean,
) {
    val end = size.width * progress.coerceIn(0f, 1f)
    val y = size.height * .5f
    val gap = (if (compact) 4.dp else 9.dp).toPx()
    val stroke = (if (compact) 1.6.dp else 3.dp).toPx()
    val stop = (end-gap).coerceAtLeast(0f)
    val amplitude = (if (compact) 2.dp else 4.dp).toPx() * if (playing) 1f else .25f
    val wavelength = (if (compact) 14.dp else 24.dp).toPx()
    if (end+gap < size.width) drawLine(ink.copy(.25f), Offset(end+gap,y), Offset(size.width,y), stroke, StrokeCap.Round)
    if (stop > 0f) {
        val path = Path().apply { moveTo(0f,y) }
        var x = 0f
        while (x < stop) {
            val envelope = minOf(1f, x/gap, (stop-x)/gap)
            path.lineTo(x, y + sin(x/wavelength * 2*PI-phase).toFloat()*amplitude*envelope)
            x += maxOf(1f, 1.dp.toPx())
        }
        path.lineTo(stop,y)
        drawPath(path, ink, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round))
    }
    val thumbWidth = (if (compact) 2.dp else 4.dp).toPx()
    val thumbHeight = (if (compact) 7.dp else 18.dp).toPx()
    val thumbX = end.coerceIn(thumbWidth/2, (size.width-thumbWidth/2).coerceAtLeast(thumbWidth/2))
    drawRoundRect(ink, Offset(thumbX-thumbWidth/2,y-thumbHeight/2),
        androidx.compose.ui.geometry.Size(thumbWidth,thumbHeight),
        androidx.compose.ui.geometry.CornerRadius(thumbWidth/2))
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawClassicTrack(progress:Float,ink:Color,compact:Boolean) {
    val y=size.height*.5f;val end=size.width*progress.coerceIn(0f,1f)
    val stroke=(if(compact)1.6.dp else 3.dp).toPx()
    drawLine(ink.copy(.24f),Offset(0f,y),Offset(size.width,y),stroke,StrokeCap.Round)
    drawLine(ink,Offset(0f,y),Offset(end,y),stroke,StrokeCap.Round)
    drawCircle(ink,(if(compact)2.dp else 4.dp).toPx(),Offset(end,y))
}


@Composable
internal fun OriginalLyricPreview(line:String?,onOpen:()->Unit,modifier:Modifier=Modifier,
    onTextLayout:(androidx.compose.ui.text.TextLayoutResult)->Unit={}) {
    val ink=LocalContentColor.current
    BoxWithConstraints(modifier.glassPanel(ink).clickable(onClick=onOpen)) {
        val scale=LocalDensity.current.fontScale
        val labelVisible=maxHeight>=(76f*scale).dp
        val small=maxHeight<(70f*scale).dp
        val font=if(small)17.sp else 20.sp
        val leading=if(small)22.sp else 25.sp
        val labelSpace=if(labelVisible)(11f*scale+6f).dp else 0.dp
        val vertical=if(small)8.dp else 12.dp
        val room=(maxHeight-vertical*2-labelSpace).value.coerceAtLeast(0f)
        val lines=(room/(leading.value*scale)).toInt().coerceIn(1,3)
        Row(Modifier.fillMaxSize().padding(horizontal=18.dp,vertical=vertical),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if(labelVisible)Text(if(line==null)"LYRICS" else "LIVE LYRICS",
                    color=ink.copy(.8f),fontSize=9.sp,lineHeight=11.sp,letterSpacing=1.4.sp,
                    modifier=Modifier.padding(bottom=6.dp))
                Text(line ?: "Open lyrics",color=ink,fontSize=font,lineHeight=leading,
                    fontWeight=FontWeight.SemiBold,maxLines=lines,softWrap=true,overflow=TextOverflow.Ellipsis,
                    onTextLayout=onTextLayout)
            }
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Rounded.ChevronRight,"Open full lyrics",Modifier.size(20.dp),tint=ink.copy(.8f))
        }
    }
}
