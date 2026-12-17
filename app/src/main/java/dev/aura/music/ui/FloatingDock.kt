package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track

@Composable
internal fun FloatingPlaybackDock(
    track:Track?,playing:Boolean,position:Long,duration:Long,selected:String,look:PlayerLook,
    motion:Boolean,onNavigate:(String)->Unit,onOpen:()->Unit,onToggle:()->Unit,onNext:()->Unit,
    modifier:Modifier=Modifier,navigationMotion:Boolean=motion,artworkModifier:Modifier=Modifier,
    playbackRequested:Boolean=playing,
    controlsStyle:PlayerControlsStyle=PlayerControlsStyle(),
    layout:DockLayout=DockLayout.Unified,onPrevious:()->Unit={},
    minimise:Boolean=false,countdownEnabled:Boolean=true,showNavigation:Boolean=true,
    onProgressVisible: ((Boolean) -> Unit)? = null,
    dockSearch: DockSearch? = null,
) {
    if (LocalLandscapeBrowse.current) {
        LandscapeDock(track, playbackRequested, position, duration, selected, look, navigationMotion,
            onNavigate, onOpen, onToggle, onNext, onPrevious, modifier, artworkModifier,
            minimise, countdownEnabled, dockSearch, onProgressVisible, layout)
        return
    }
    val config=LocalConfiguration.current
    val wide=config.screenWidthDp>config.screenHeightDp
    if (minimise && track != null) {
        val unique = LocalUniqueInterface.current
        val expressive = controlsStyle.expressiveButtons || LocalExpressiveInterface.current
        DockMinimisation(track, modifier, look.background, navigationMotion, countdownEnabled,
            navigationHeight = if (unique) 64.dp else 66.dp,
            sideNavigation = !unique && wide && layout == DockLayout.Unified,
            onNavigate = onNavigate, onOpen = onOpen, onToggle = onToggle, onPrevious = onPrevious, onNext = onNext,
            onProgressVisible = onProgressVisible,
            expanded = { cover, navigate, open, toggle, previous, next ->
                FloatingPlaybackDock(track, playing, position, duration, selected, look, motion, navigate, open,
                    toggle, next, navigationMotion = navigationMotion, artworkModifier = artworkModifier.then(cover),
                    playbackRequested = playbackRequested,
                    controlsStyle = controlsStyle, layout = layout, onPrevious = previous, showNavigation = false)
            },
            navigationSurface = {
                if (unique) Box(Modifier.fillMaxSize().uniqueDockGlass(look.foreground, 32.dp))
                else DockGlass(look, track.artwork, motion) {}
            },
            navigation = { navigate ->
                CompositionLocalProvider(LocalContentColor provides look.foreground, LocalSpotifyStyle provides false) {
                    if (unique) UniqueNavigation(selected, navigate, motion = navigationMotion)
                    else DockNavigation(selected, navigationMotion, navigate, Modifier.fillMaxWidth(), expressive)
                }
            },
        )
        return
    }
    ReportDockProgressVisibility(track != null, onProgressVisible)
    if(LocalUniqueInterface.current) {
        UniquePlaybackDock(track,playing,position,duration,selected,look,motion,onNavigate,onOpen,onToggle,onPrevious,onNext,
            modifier,artworkModifier,playbackRequested,layout,whitePause=LocalSpotifyStyle.current,
            showNavigation=showNavigation,navigationMotion=navigationMotion);return
    }
    val c=look.foreground
    CompositionLocalProvider(LocalContentColor provides c,LocalPlayerControlsStyle provides controlsStyle) {
        Box(modifier.navigationBarsPadding().padding(horizontal=12.dp,vertical=8.dp)) {
            if(layout==DockLayout.Split) Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(track!=null) DockGlass(look,track.artwork,motion,playerSurface=true) {
                    MiniPlayerRow(track,playing,position,duration,motion,playbackRequested,onOpen,onToggle,onNext,artworkModifier,Modifier.fillMaxWidth())
                }
                if (showNavigation) DockGlass(look,track?.artwork,motion) {
                    DockNavigation(selected,navigationMotion,onNavigate,Modifier.fillMaxWidth(),controlsStyle.expressiveButtons || LocalExpressiveInterface.current)
                } else Spacer(Modifier.fillMaxWidth().height(66.dp))
            } else DockGlass(look, track?.artwork, motion, playerSurface = track != null, unified = true) {
                if(wide && track!=null) Row(verticalAlignment=Alignment.CenterVertically) {
                    MiniPlayerRow(track,playing,position,duration,motion,playbackRequested,onOpen,onToggle,onNext,
                        artworkModifier,Modifier.weight(1f))
                    DockNavigation(selected,navigationMotion,onNavigate,Modifier.width(216.dp),
                        controlsStyle.expressiveButtons || LocalExpressiveInterface.current,showNavigation)
                } else Column {
                    if(track!=null) MiniPlayerRow(track,playing,position,duration,motion,playbackRequested,
                        onOpen,onToggle,onNext,artworkModifier,Modifier.fillMaxWidth())
                    DockNavigation(selected,navigationMotion,onNavigate,Modifier.fillMaxWidth(),
                        controlsStyle.expressiveButtons || LocalExpressiveInterface.current,showNavigation)
                }
            }
        }
    }
}

@Composable
internal fun ReportDockProgressVisibility(hasProgress: Boolean, onProgressVisible: ((Boolean) -> Unit)?) {
    if (onProgressVisible == null) return
    val visible = hasProgress && LocalNavigationActive.current
    DisposableEffect(visible, onProgressVisible) {
        onProgressVisible(visible)
        onDispose { onProgressVisible(false) }
    }
}

@Composable
private fun DockGlass(
    look: PlayerLook, artwork: String?, motion: Boolean, playerSurface: Boolean = false, unified: Boolean = false,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(28.dp)
    val shadow = if (unified) 16.dp else 14.dp
    val travel = if (playerSurface) LocalDockSurfaceTransition.current else Modifier
    val modifier = if (unified) Modifier else Modifier.fillMaxWidth()
    val fill = LocalDockColours.current.background
    if (fill != null && LocalDockFrost.current?.liquid != true) {
        Box(modifier) {
            Box(Modifier.matchParentSize().then(travel).shadow(shadow, shape).background(fill, shape))
            content()
        }
        return
    }
    if (LocalDockFrost.current != null) {
        Box(modifier) {
            Box(Modifier.matchParentSize().then(travel).shadow(shadow, shape).dockFrost(look.foreground, 28.dp))
            content()
        }
        return
    }
    if (travel == Modifier) {
        Box(modifier.shadow(shadow, shape).clip(shape)) {
            Box(Modifier.matchParentSize()) {
                ArtworkBackdrop(look, motion, artwork = artwork, coverPhoto = artwork != null,
                    mutedCover = LocalExpressiveInterface.current && look.foreground == Color.White)
            }
            Box(Modifier.matchParentSize().glassPanel(look.foreground, 28))
            content()
        }
    } else {
        Box(modifier) {
            Box(Modifier.matchParentSize().then(travel).shadow(shadow, shape).clip(shape)) {
                ArtworkBackdrop(look, motion, artwork = artwork, coverPhoto = artwork != null,
                    mutedCover = LocalExpressiveInterface.current && look.foreground == Color.White)
                Box(Modifier.matchParentSize().glassPanel(look.foreground, 28))
            }
            content()
        }
    }
}

@Composable
private fun MiniPlayerRow(track:Track,playing:Boolean,position:Long,duration:Long,motion:Boolean,
    requested:Boolean,onOpen:()->Unit,onToggle:()->Unit,onNext:()->Unit,artworkModifier:Modifier,modifier:Modifier) {
    val c=LocalContentColor.current;val open by rememberUpdatedState(onOpen)
    val classic = LocalClassicInterface.current
    val ember = LocalEmberInterface.current
    val threshold=with(LocalDensity.current){24.dp.toPx()}
    Row(modifier.pointerInput(track.id,threshold) {
        var drag=0f
        detectVerticalDragGestures(onDragStart={drag=0f},onDragCancel={drag=0f},
            onDragEnd={if(drag < -threshold)open();drag=0f},
            onVerticalDrag={change,amount->drag+=amount;change.consume()})
    }.clickable(onClick=onOpen).padding(start=16.dp,end=10.dp,top=12.dp,bottom=10.dp),
        verticalAlignment=Alignment.CenterVertically) {
        Artwork(track.artwork, 48.dp, artworkModifier, shape = androidx.compose.foundation.shape.CircleShape)
        Column(Modifier.weight(1f).padding(start=14.dp,end=8.dp,bottom=4.dp)) {
            SongTitle(track.title, color = c, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 17.sp)
            Text(track.artist,color=c.copy(.78f),maxLines=1,overflow=TextOverflow.Ellipsis,fontSize=11.sp,lineHeight=14.sp)
            val progressBounds = Modifier.padding(top = 5.dp).fillMaxWidth(.82f).height(12.dp)
            if (classic || ember) CompositionLocalProvider(
                LocalPlayerControlsStyle provides LocalPlayerControlsStyle.current.copy(classicSlider = true),
            ) {
                MiniWaveProgress(position, duration, false, if (LocalDockColours.current.background != null) c else homeActionInk(), progressBounds)
            } else {
                MiniWaveProgress(position, duration, playing && motion, c, progressBounds)
            }
        }
        val play = if (requested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow
        val playLabel = if (requested) "Pause" else "Play"
        val customButton = LocalDockColours.current.button
            ?: if (LocalDockFrost.current?.liquid == true) MaterialTheme.colorScheme.primary else null
        if (customButton != null) {
            DockPlayButton(customButton, requested, onToggle)
            ClassicMiniControl(Icons.Rounded.SkipNext, "Next track", onNext)
        } else if (ember) {
            val accent = MaterialTheme.colorScheme.primary
            PlayerControlButton(play, playLabel, onToggle, PlayerGesture.Play,
                tone = accent, ink = MaterialTheme.colorScheme.onPrimary, corner = 15.dp)
            PlayerControlButton(Icons.Rounded.SkipNext, "Next track", onNext, PlayerGesture.Next)
        } else if (classic) {
            ClassicMiniControl(play, playLabel, onToggle)
            ClassicMiniControl(Icons.Rounded.SkipNext, "Next track", onNext)
        } else {
            PlayerIconButton(onToggle,primary=true,active=requested) {
                val ink=if(LocalPlayerControlsStyle.current.expressiveButtons){if(c==Color.White)Color.Black else Color.White}else c
                Icon(play,playLabel,tint=ink)
            }
            PlayerIconButton(onNext,variant=3) {Icon(Icons.Rounded.SkipNext,"Next track",tint=c)}
        }
    }
}

@Composable
private fun ClassicMiniControl(icon: ImageVector, label: String, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val ink = LocalContentColor.current
    IconButton(onClick, Modifier.size(48.dp).expressivePressMotion(interaction), interactionSource = interaction) {
        Icon(icon, label, Modifier.size(25.dp), tint = ink)
    }
}

@Composable
internal fun DockNavigation(selected:String,motion:Boolean,onNavigate:(String)->Unit,modifier:Modifier,expressive:Boolean,visible:Boolean=true) {
    val frame = modifier.height(66.dp)
    if (!visible) {
        Spacer(frame)
        return
    }
    val ink = LocalContentColor.current
    val expressivePalette = LocalExpressiveInterface.current
    val classic = LocalClassicInterface.current
    val ember = LocalEmberInterface.current
    val dock = LocalDockColours.current
    val accent = if (dock.background != null) ink else homeActionInk()
    val indicator = dock.button ?: when {
        expressivePalette -> expressiveAccent()
        classic || ember -> accent.copy(.20f)
        else -> ink.copy(.10f)
    }
    val selectedInk = when {
        dock.background != null -> indicator.compositeOver(dock.background).readableInk()
        dock.button != null -> dock.button.readableInk()
        expressivePalette -> Color.Black
        classic || ember -> accent
        else -> ink
    }
    DockNavigationBar(
        selected, motion, onNavigate, frame.padding(horizontal = 12.dp, vertical = 8.dp),
        indicatorColor = indicator,
        indicatorRadius = if (expressive) 25.dp else 16.dp,
        selectedIconScale = 1.08f,
    ) { name, highlighted, motionModifier ->
        val icon = when (name) {
            "Home" -> Icons.Rounded.Home
            "Search" -> Icons.Rounded.Search
            else -> Icons.Rounded.LibraryMusic
        }
        Icon(icon, null, Modifier.size(31.dp).then(motionModifier),
            tint = if (highlighted) selectedInk else if (dock.background != null) ink else ink.copy(.65f))
    }
}

internal fun homeGradientLook(light:Boolean,seed:Int):PlayerLook {
    val random=kotlin.random.Random(seed)
    val hues=listOf(268f,174f,335f).map{it+random.nextFloat()*16f-8f}
    val colors=hues.map{Color.hsv(it,if(light).15f else .48f,if(light).98f else .5f)}
    return PlayerLook(if(light)Color(0xFFF5F3F9) else Color(0xFF15141D),if(light)Color.Black else Color.White,colors)
}
