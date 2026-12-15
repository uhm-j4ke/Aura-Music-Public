package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.PI
import kotlin.math.sin

/** The approved soft Unique reference, backed only by the existing player state and actions. */
@Composable internal fun UniquePlayer(state:PlayerViewState,look:PlayerLook,actions:PlayerActions,
    artworkModifier:Modifier=Modifier,motion:Boolean=false,fullCover:Boolean=false,
    onBounds:(String,Rect)->Unit={_,_->},
    onLyricLayout:(androidx.compose.ui.text.TextLayoutResult)->Unit={},
    showHeader: Boolean = true, video: (@Composable () -> Unit)? = null) {
    val ink=look.foreground
    val pulse = LocalPlayerControlsStyle.current.layout == PlayerLayout.Pulse
    val shapeStyle = playerControlsStyle(if (pulse) PlayerLayout.Pulse else PlayerLayout.Unique, motion)
    MaterialTheme(typography=uniqueTypography()) {
    CompositionLocalProvider(LocalContentColor provides ink, LocalPlayerControlsStyle provides shapeStyle,
        LocalInterfaceMotion provides (if (pulse) motion else LocalInterfaceMotion.current)) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = pageInset())
            .onGloballyPositioned{onBounds("viewport",it.boundsInRoot())}) {
            val wide=maxWidth>maxHeight && video==null
            val short=maxHeight<680.dp || LocalDensity.current.fontScale>1.25f
            val width=maxWidth;val height=maxHeight
            Column(Modifier.fillMaxSize()) {
                if (showHeader) Row(Modifier.fillMaxWidth().height(48.dp),verticalAlignment=Alignment.CenterVertically) {
                    if (pulse) PlayerControlButton(Icons.Rounded.KeyboardArrowDown, "Close player", actions.close,
                        PlayerGesture.Close, tone = if (fullCover) Color.Black.copy(.23f) else ink.copy(.07f))
                    else UniqueIconAction(Icons.Rounded.KeyboardArrowDown,"Close player",actions.close,
                        container=if(fullCover)Color.Black.copy(.23f) else null)
                    Text(state.track.album.ifBlank{"NOW PLAYING"}.uppercase(),Modifier.weight(1f).padding(horizontal=8.dp),
                        fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=1.5.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
                        textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                    if (pulse) PlayerControlButton(Icons.Rounded.MoreVert, "More options", actions.more,
                        PlayerGesture.Menu, tone = if (fullCover) Color.Black.copy(.23f) else ink.copy(.07f))
                    else UniqueIconAction(Icons.Rounded.MoreVert,"More options",actions.more,
                        container=if(fullCover)Color.Black.copy(.23f) else null)
                }
                if(wide) {
                    Row(Modifier.weight(1f).fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(28.dp),verticalAlignment=Alignment.CenterVertically) {
                        val art=minOf(width*.35f,(height-168.dp).coerceAtLeast(56.dp))
                        if(fullCover)Spacer(Modifier.width(width*.32f)) else Artwork(state.track.artwork,art,artworkModifier,radius=24.dp)
                        Column(Modifier.weight(1f)) {
                            UniqueMetadata(state,actions,true)
                            if (pulse) PulseTransport(state, actions, true, onBounds)
                            else UniqueTransport(state,actions,true,onBounds)
                        }
                    }
                    UniqueSeek(state,actions,ink,motion,onBounds)
                } else {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top=8.dp,bottom=14.dp),contentAlignment=Alignment.Center) {
                        if (video != null) video()
                        else if(!fullCover) Artwork(state.track.artwork,minOf(maxWidth,maxHeight,390.dp),artworkModifier
                            .onGloballyPositioned{onBounds("artwork",it.boundsInRoot())},radius=26.dp)
                    }
                    if(fullCover)Text(state.currentLyric ?: "Open lyrics",Modifier.fillMaxWidth().clickable(onClick=actions.lyrics)
                        .padding(bottom=16.dp),fontSize=if(short)17.sp else 20.sp,lineHeight=if(short)22.sp else 27.sp,
                        fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis,color=ink.copy(.92f))
                    UniqueMetadata(state,actions,false)
                    UniqueSeek(state,actions,if(ink==Color.White)Color.White else uniqueColors().plum,motion,onBounds)
                    if (pulse) PulseTransport(state, actions, short, onBounds)
                    else UniqueTransport(state,actions,short,onBounds)
                    if(!fullCover) {
                        UniqueLyricPreview(state.currentLyric,actions.lyrics,Modifier.fillMaxWidth()
                            .height(if(short)90.dp else 118.dp).padding(top=6.dp,bottom=4.dp),onTextLayout=onLyricLayout)
                    }
                }
                state.error?.let {Text("Audio unavailable. Open More to retry.",fontSize=11.sp,color=ink.copy(.85f),maxLines=2)}
                UniquePlayerFooter(state,actions,wide,onBounds)
            }
        }
    }
    }
}

@Composable private fun UniqueMetadata(state:PlayerViewState,actions:PlayerActions,compact:Boolean) {
    val ink=LocalContentColor.current
    Row(Modifier.fillMaxWidth().padding(vertical=0.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end=8.dp)) {
            SongTitle(state.track.title, fontSize = if (compact) 25.sp else 32.sp, lineHeight = if (compact) 30.sp else 36.sp,
                fontWeight = FontWeight.ExtraBold, letterSpacing = (-.8).sp)
            Text(state.track.artist,Modifier.clickable(onClick=actions.artist).heightIn(min=40.dp).wrapContentHeight(),fontSize=if(compact)16.sp else 20.sp,
                maxLines=1,overflow=TextOverflow.Ellipsis,color=ink.copy(.84f))
            if(!compact && state.track.album.isNotBlank())Text("Album · ${state.track.album}",fontSize=12.sp,lineHeight=17.sp,color=ink.copy(.72f),maxLines=1,overflow=TextOverflow.Ellipsis)
        }
        if (LocalPlayerControlsStyle.current.layout == PlayerLayout.Pulse) PlayerLikeButton(state.liked, actions.like,
            ink, uniqueColors().lilac.copy(if (ink == Color.Black) .78f else .22f))
        else UniqueIconAction(if(state.liked)Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if(state.liked)"Unlike song" else "Like song",actions.like,flower=true,container=uniqueColors().lilac.copy(if(ink==Color.Black).78f else .22f),selected=state.liked)
    }
}

@Composable private fun UniqueSeek(state:PlayerViewState,actions:PlayerActions,ink:Color,motion:Boolean,onBounds:(String,Rect)->Unit) {
    Box(Modifier.fillMaxWidth().onGloballyPositioned{onBounds("seek",it.boundsInRoot())}) {
        ExpressiveSeekBar(state.position,state.duration,state.playing,ink,actions.seek,motion,showTotal=true)
    }
}

@Composable private fun UniqueTransport(state:PlayerViewState,actions:PlayerActions,compact:Boolean,onBounds:(String,Rect)->Unit) {
    val ink=LocalContentColor.current;val colors=uniqueColors()
    Row(Modifier.fillMaxWidth().height(if(compact)76.dp else 88.dp).onGloballyPositioned{onBounds("transport",it.boundsInRoot())},
        horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
        UniqueIconAction(Icons.Rounded.Shuffle,if(state.shuffle)"Turn shuffle off" else "Shuffle queue",actions.shuffle,
            size=if(compact)48.dp else 56.dp,container=if(state.shuffle)Color(0xFF87A9C9) else colors.blue,tint=Color.Black,selected=state.shuffle)
        UniqueIconAction(Icons.Rounded.SkipPrevious,"Previous track",actions.previous,size=if(compact)48.dp else 56.dp)
        UniqueIconAction(if(state.playbackRequested)Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if(state.playbackRequested)"Pause" else "Play",actions.toggle,size=if(compact)68.dp else 86.dp,
            flower=true,container=colors.plum,tint=Color.White,
            content=if(state.buffering){{CircularProgressIndicator(Modifier.size(27.dp),color=Color.White,strokeWidth=3.dp)}} else null)
        UniqueIconAction(Icons.Rounded.SkipNext,"Next track",actions.next,size=if(compact)48.dp else 56.dp)
        UniqueIconAction(if(state.repeat==1)Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            when(state.repeat){1->"Repeat one";2->"Repeat all";else->"Repeat off"},actions.repeat,
            size=if(compact)48.dp else 56.dp,container=if(state.repeat!=0)Color(0xFFEDAB99) else colors.peach,tint=Color.Black,selected=state.repeat!=0)
    }
}

@Composable
private fun PulseTransport(state: PlayerViewState, actions: PlayerActions, compact: Boolean, onBounds: (String, Rect) -> Unit) {
    val ink = LocalContentColor.current
    val buttonHeight = if (compact) 59.dp else 68.dp
    PlayerTransportRow(Modifier.onGloballyPositioned { onBounds("transport", it.boundsInRoot()) },
        if (compact) 68.dp else 84.dp, if (compact) 48.dp else 53.dp, 112.dp,
        playing = state.playbackRequested, collapsedCenter = buttonHeight + 4.dp) { side, center ->
            val secondary = Modifier.size(side)
            if (!LocalSimpleInterface.current) PlayerControlButton(Icons.Rounded.Shuffle, if (state.shuffle) "Turn shuffle off" else "Shuffle queue", actions.shuffle,
                PlayerGesture.Shuffle, secondary, tone = if (state.shuffle) PulseCitron else PulsePeriwinkle.copy(alpha = .68f),
                ink = Color.Black, corner = if (state.shuffle) 15.dp else 22.dp, checked = state.shuffle)
            PlayerControlButton(Icons.Rounded.SkipPrevious, "Previous track", actions.previous, PlayerGesture.Previous,
                secondary, tone = ink.copy(.09f), corner = 18.dp)
            PulsePrimaryToggle(state, actions.toggle, center, buttonHeight)
            PlayerControlButton(Icons.Rounded.SkipNext, "Next track", actions.next, PlayerGesture.Next,
                secondary, tone = ink.copy(.09f), corner = 18.dp)
            if (!LocalSimpleInterface.current) PlayerControlButton(if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                when (state.repeat) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" }, actions.repeat,
                PlayerGesture.Repeat, secondary, tone = if (state.repeat != 0) PulsePeach else lerp(ink, PulsePeach, .87f),
                ink = Color.Black, corner = if (state.repeat != 0) 15.dp else 22.dp, checked = state.repeat != 0)
    }
}

@Composable
internal fun PulsePrimaryToggle(
    state: PlayerViewState, onClick: () -> Unit, width: Dp, height: Dp,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
) {
    val motion = LocalInterfaceMotion.current
    val preference = LocalMotionStyle.current
    val density = LocalDensity.current
    val pressed by interaction.collectIsPressedAsState()
    val playing = state.playbackRequested
    val visualWidth by animateDpAsState(
        when { pressed -> minOf(width, height); playing -> width; else -> minOf(width, height + 4.dp) },
        if (motion) preference.spec(spring(dampingRatio = .70f, stiffness = 470f)) else snap(),
        label = "Pulse play width",
    )
    val corner by animateDpAsState(when { pressed -> 12.dp; playing -> height / 2; else -> 19.dp },
        if (motion) preference.spec(spring(dampingRatio = .70f, stiffness = 540f)) else snap(),
        label = "Pulse play corners")
    // Morph the painted outline inside a fixed hit region so a press can start anywhere on the pill.
    val shape = remember(visualWidth, corner, density) {
        GenericShape { size, _ ->
            val paint = with(density) { visualWidth.toPx() }.coerceAtMost(size.width)
            val left = (size.width - paint) / 2f
            val radius = with(density) { corner.toPx() }.coerceAtMost(minOf(paint, size.height) / 2f)
            addRoundRect(RoundRect(Rect(left, 0f, left + paint, size.height), CornerRadius(radius)))
        }
    }
    FilledIconButton(onClick, Modifier.size(width, height).expressivePressMotion(interaction, motion),
        shape = shape, interactionSource = interaction,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = PulsePlum, contentColor = Color.White)) {
        if (state.buffering) PulseLoadingGlyph(Modifier.size(24.dp), Color.White)
        else Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (playing) "Pause" else "Play", Modifier.size(34.dp))
    }
}

@Composable private fun UniquePlayerFooter(state:PlayerViewState,actions:PlayerActions,wide:Boolean,onBounds:(String,Rect)->Unit) {
    val ink=LocalContentColor.current;val colors=uniqueColors()
    val pulse = LocalPlayerControlsStyle.current.layout == PlayerLayout.Pulse
    val showLabels=!wide && LocalDensity.current.fontScale<1.4f
    Row(Modifier.fillMaxWidth().height(if(wide)56.dp else 64.dp).onGloballyPositioned{onBounds("footer",it.boundsInRoot())},
        horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.CenterVertically) {
        val icons=listOf(Icons.Rounded.FormatQuote,Icons.Rounded.Bedtime,Icons.Rounded.PlaylistPlay)
        val labels=listOf("Lyrics",if(state.sleepUntil>0)"Timer on" else "Sleep timer","Up next")
        val clicks=listOf(actions.lyrics,actions.timer,actions.queue)
        val tones=if (pulse) listOf(PulsePeriwinkle, colors.lilac, PulsePeach) else listOf(colors.blue,colors.lilac,colors.peach)
        icons.forEachIndexed {i,icon->
            if (i == 1 && LocalSimpleInterface.current && state.sleepUntil <= 0) return@forEachIndexed
            val item = Modifier.weight(1f).fillMaxHeight().padding(vertical = 4.dp)
            if (pulse) {
                val gesture = when (i) { 0 -> PlayerGesture.Lyrics; 1 -> PlayerGesture.Timer; else -> PlayerGesture.Queue }
                PlayerControlButton(icon, labels[i], clicks[i], gesture, item,
                    tone = tones[i].copy(if (ink == Color.White) .28f else .45f), corner = 30.dp,
                    iconSize = if (wide) 21.dp else 23.dp, showCaption = showLabels)
            } else {
                Column(item.clip(RoundedCornerShape(if (i == 1) 28.dp else 30.dp))
                    .background(tones[i].copy(if (ink == Color.White) .14f else .42f)).clickable(onClick = clicks[i])
                    .padding(vertical = 5.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
                    Icon(icon,labels[i],Modifier.size(if(wide)21.dp else 23.dp))
                    if(showLabels)Text(labels[i],fontSize=12.sp,lineHeight=14.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Long, smooth waves and a round playhead match Unique's reference; gestures stay shared. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawUniqueWave(value:Float,phase:Float,moving:Boolean,color:Color) {
    val path=Path();val amplitude=3.5.dp.toPx();val centre=size.height*.5f
    val offset=if(moving)phase*.35f else 0f
    fun y(f:Float)=centre+kotlin.math.sin((f*2.35f*2*kotlin.math.PI+offset).toFloat())*amplitude
    for(i in 0..120){val f=i/120f;if(i==0)path.moveTo(0f,y(f)) else path.lineTo(size.width*f,y(f))}
    val stroke=androidx.compose.ui.graphics.drawscope.Stroke(width=3.5.dp.toPx(),cap=StrokeCap.Round)
    drawPath(path,color.copy(.25f),style=stroke)
    clipRect(right=size.width*value.coerceIn(0f,1f)){drawPath(path,color,style=stroke)}
    val point=androidx.compose.ui.geometry.Offset(size.width*value.coerceIn(0f,1f),y(value))
    drawCircle(color.copy(.20f),8.dp.toPx(),point)
    drawCircle(Color.White,6.dp.toPx(),point)
    drawCircle(color.copy(.22f),6.dp.toPx(),point,style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
}

internal fun DrawScope.drawPulseWave(value: Float, phase: Float, ink: Color) {
    val position = value.coerceIn(0f, 1f)
    val radius = 5.dp.toPx()
    val width = (size.width - 2f * radius).coerceAtLeast(0f)
    val center = size.height / 2f
    val slowAmplitude = 4.dp.toPx()
    val ripple = 2.dp.toPx()
    val period = 13.dp.toPx()
    val angle = (2 * PI).toFloat()
    fun slow(fraction: Float) = center - sin(fraction * 2.35f * angle) * slowAmplitude
    val track = Path().apply {
        moveTo(radius, slow(0f))
        for (step in 1..100) {
            val fraction = step / 100f
            lineTo(radius + fraction * width, slow(fraction))
        }
    }
    val dark = ink == Color.White
    val active = if (dark) Color(0xFFC786FF) else Color(0xFF8439C3)
    val base = if (dark) Color(0xFFD6B6E8).copy(.76f) else Color(0xFFAE83C9).copy(.66f)
    clipRect(left = radius + position * width) {
        drawPath(track, base, style = Stroke(2.8.dp.toPx(), cap = StrokeCap.Round))
    }
    if (position > 0f) {
        val played = Path().apply {
            moveTo(radius, slow(0f))
            val length = position * width
            val samples = (length / (period / 8f)).toInt().coerceIn(2, 480)
            for (step in 1..samples) {
                val x = length * step / samples
                val fraction = position * step / samples
                val taper = (minOf(x, length - x) / radius).coerceIn(0f, 1f)
                lineTo(radius + x, slow(fraction) + sin(x / period * angle - phase) * ripple * taper)
            }
        }
        drawPath(played, active, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
    }
    val thumb = Offset(radius + position * width, slow(position))
    drawCircle(Color.White, radius, thumb)
    drawCircle(active.copy(.40f), radius, thumb, style = Stroke(1.dp.toPx()))
}
