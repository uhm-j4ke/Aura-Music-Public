package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.material.icons.outlined.Home
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track

@Composable internal fun UniquePlaybackDock(track:Track?,playing:Boolean,position:Long,duration:Long,
    selected:String,look:PlayerLook,motion:Boolean,onNavigate:(String)->Unit,onOpen:()->Unit,
    onToggle:()->Unit,onPrevious:()->Unit,onNext:()->Unit,modifier:Modifier,artworkModifier:Modifier,
    requested:Boolean,layout:DockLayout,whitePause:Boolean=false,showNavigation:Boolean=true,navigationMotion:Boolean=motion) {
    val c=look.foreground
    CompositionLocalProvider(LocalContentColor provides c,LocalSpotifyStyle provides false) {
        Column(modifier.navigationBarsPadding().padding(horizontal=12.dp,vertical=8.dp),verticalArrangement=Arrangement.spacedBy(if(layout==DockLayout.Split)8.dp else 0.dp)) {
            if (layout == DockLayout.Unified) {
                UniqueDockSurface(c, playerSurface = track != null) {
                    Column {
                        if(track!=null)UniqueMiniRow(track,position,duration,requested,onOpen,onToggle,onPrevious,onNext,artworkModifier,whitePause)
                        if (showNavigation) UniqueNavigation(selected,onNavigate,motion=navigationMotion)
                        else Spacer(Modifier.fillMaxWidth().height(64.dp))
                    }
                }
            } else {
                if (track != null) UniqueDockSurface(c, playerSurface = true) {
                    UniqueMiniRow(track,position,duration,requested,onOpen,onToggle,onPrevious,onNext,artworkModifier,whitePause)
                }
                if (showNavigation) Box(Modifier.fillMaxWidth().uniqueDockGlass(c,32.dp)) { UniqueNavigation(selected,onNavigate,motion=navigationMotion) }
                else Spacer(Modifier.fillMaxWidth().height(64.dp))
            }
        }
    }
}

@Composable private fun UniqueDockSurface(ink: Color, playerSurface: Boolean, content: @Composable () -> Unit) {
    val travel = if (playerSurface) LocalDockSurfaceTransition.current else Modifier
    if (travel == Modifier) {
        Box(Modifier.uniqueDockGlass(ink)) { content() }
    } else {
        Box {
            Box(Modifier.matchParentSize().then(travel).uniqueDockGlass(ink))
            content()
        }
    }
}

@Composable private fun UniqueMiniRow(track:Track,position:Long,duration:Long,requested:Boolean,
    onOpen:()->Unit,onToggle:()->Unit,onPrevious:()->Unit,onNext:()->Unit,artworkModifier:Modifier,whitePause:Boolean) {
    val c=LocalContentColor.current;val palette=uniqueColors()
    val pulse = LocalPulseInterface.current
    val accent = if (LocalDockColours.current.background != null) c else if (pulse) PulseViolet else palette.plum
    val open by rememberUpdatedState(onOpen);val threshold=with(LocalDensity.current){24.dp.toPx()}
    Row(Modifier.fillMaxWidth().pointerInput(track.id,threshold) {
        var drag=0f
        detectVerticalDragGestures(onDragStart={drag=0f},onDragCancel={drag=0f},onDragEnd={if(drag < -threshold)open();drag=0f},
            onVerticalDrag={change,dy->drag+=dy;change.consume()})
    }.clickable(onClick=onOpen).padding(start=12.dp,end=6.dp,top=10.dp,bottom=10.dp),verticalAlignment=Alignment.CenterVertically) {
        Artwork(track.artwork, 44.dp, artworkModifier, shape = CircleShape)
        Column(Modifier.weight(1f).padding(start=10.dp,end=2.dp)) {
            SongTitle(track.title, color = c, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(track.artist,fontSize=11.sp,lineHeight=14.sp,color=c.copy(.78f),maxLines=1,overflow=TextOverflow.Ellipsis)
            Canvas(Modifier.padding(top=6.dp).fillMaxWidth(.84f).height(4.dp).semantics {
                contentDescription="Playback position";progressBarRangeInfo=ProgressBarRangeInfo(if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f) else 0f,0f..1f)
            }) {
                drawRoundRect(accent.copy(.18f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.height/2))
                if(duration>0)drawRoundRect(accent,size=androidx.compose.ui.geometry.Size(size.width*(position.toFloat()/duration).coerceIn(0f,1f),size.height),cornerRadius=androidx.compose.ui.geometry.CornerRadius(size.height/2))
            }
        }
        IconButton(onPrevious,Modifier.size(48.dp)){Icon(Icons.Rounded.SkipPrevious,"Previous track",Modifier.size(24.dp), tint=c)}
        val button = LocalDockColours.current.button ?: if (LocalDockFrost.current?.liquid == true) {
            if (whitePause) Color.White else if (pulse) PulseViolet else palette.plum
        } else null
        if (button != null) DockPlayButton(button, requested, onToggle)
        else if (whitePause) {
            SpotifyIconAction(
                if (requested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (requested) "Pause" else "Play",
                onToggle,
                container = Color.White,
                tint = Color.Black,
                corner = 13.dp,
            )
        } else if (pulse) {
            val style = PlayerControlsStyle(expressiveButtons = true, motion = LocalInterfaceMotion.current)
            CompositionLocalProvider(LocalPlayerControlsStyle provides style) {
                PlayerIconButton(onToggle, Modifier.size(48.dp), primary = true, active = requested, containerColor = PulseViolet) {
                    Icon(if (requested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (requested) "Pause" else "Play", tint = Color.White)
                }
            }
        } else {
            UniqueIconAction(if(requested)Icons.Rounded.Pause else Icons.Rounded.PlayArrow,if(requested)"Pause" else "Play",onToggle,
                size=48.dp,flower=true,container=palette.plum,tint=Color.White)
        }
        IconButton(onNext,Modifier.size(48.dp)){Icon(Icons.Rounded.SkipNext,"Next track",Modifier.size(24.dp), tint=c)}
    }
}

@Composable
internal fun UniqueNavigation(
    selected: String, onNavigate: (String) -> Unit, modifier: Modifier = Modifier,
    motion: Boolean = LocalInterfaceMotion.current,
) {
    val ink = LocalContentColor.current
    val custom = LocalDockColours.current.button
    val indicator = custom ?: uniqueColors().blue
    val selectedInk = indicator.readableInk()
    DockNavigationBar(
        selected, motion, onNavigate,
        modifier.fillMaxWidth().height(64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        indicatorColor = indicator, indicatorRadius = 24.dp,
        indicatorInset = 14.dp, indicatorHeight = 40.dp,
        tabColors = PulseDockColors.takeIf { LocalPulseInterface.current && custom == null },
    ) { name, highlighted, motionModifier ->
        val size = Modifier.size(29.dp).then(motionModifier)
        val tint = if (highlighted) selectedInk else ink
        when (name) {
            "Home" -> Icon(if (highlighted) Icons.Rounded.Home else Icons.Outlined.Home, null, size, tint)
            "Search" -> Icon(Icons.Rounded.Search, null, size, tint)
            else -> Icon(painterResource(dev.aura.music.R.drawable.ic_unique_library), null, size, tint)
        }
    }
}
