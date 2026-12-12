package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

/** The M3E reference's actual player only; queue/lyrics remain the existing separate pages. */
@Composable
internal fun AlternativePlayerScreen(state:PlayerViewState,look:PlayerLook,actions:PlayerActions,motion:Boolean,
    artworkModifier:Modifier,fullScreenCover:Boolean,showHeader:Boolean=true,video:(@Composable () -> Unit)?=null) {
    if (LocalPlayerControlsStyle.current.layout == PlayerLayout.Ember) {
        EmberPlayer(state, actions, artworkModifier, motion, fullScreenCover, showHeader, video)
        return
    }
    if(LocalPlayerControlsStyle.current.layout==PlayerLayout.Spotify) {
        SpotifyPlayer(state,actions,artworkModifier,motion,fullScreenCover,showHeader=showHeader,video=video);return
    }
    if(LocalPlayerControlsStyle.current.layout.usesUniqueLayout) {
        UniquePlayer(state,look,actions,artworkModifier,motion,fullScreenCover,showHeader=showHeader,video=video);return
    }
    val c=look.foreground
    CompositionLocalProvider(LocalContentColor provides c) {
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal=24.dp)) {
            val wide=maxWidth>maxHeight && video==null;val frameWidth=maxWidth;val frameHeight=maxHeight
            Column(Modifier.fillMaxSize()) {
                if (showHeader) Row(Modifier.fillMaxWidth().height(48.dp),verticalAlignment=Alignment.CenterVertically) {
                    Action(Icons.Rounded.KeyboardArrowDown,"Close player",Modifier.coverControlSurface(fullScreenCover,c),actions.close)
                    Text("NOW PLAYING",Modifier.weight(1f).padding(horizontal=12.dp).clip(RoundedCornerShape(18.dp))
                        .background(if(fullScreenCover)coverReadabilityScrim(c) else Color.Transparent).padding(horizontal=10.dp,vertical=8.dp),
                        fontSize=11.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                    Action(Icons.Rounded.MoreHoriz,"More options",Modifier.coverControlSurface(fullScreenCover,c),actions.more)
                }
                if(wide) {
                    Row(Modifier.weight(1f),horizontalArrangement=Arrangement.spacedBy(24.dp),verticalAlignment=Alignment.CenterVertically) {
                        val art=minOf((frameHeight-126.dp).coerceAtLeast(64.dp),frameWidth*.33f)
                        if(fullScreenCover)Spacer(Modifier.width(frameWidth*.25f))
                        else Artwork(state.track.artwork,art,artworkModifier,radius=24.dp)
                        Column(Modifier.weight(1f)) {
                            PlayerMetadata(state,actions,large=true,fullScreenCover=fullScreenCover,compact=true)
                            MaterialTransport(state,actions,true)
                        }
                    }
                    ExpressiveSeekBar(state.position,state.duration,state.playing,c,actions.seek,motion)
                } else {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(top=16.dp,bottom=20.dp),contentAlignment=Alignment.Center) {
                        if (video != null) video()
                        else if(!fullScreenCover)Artwork(state.track.artwork,minOf(maxWidth,maxHeight,350.dp),artworkModifier,radius=24.dp)
                    }
                    if(fullScreenCover)CoverLyricLine(state.currentLyric,actions.lyrics)
                    PlayerMetadata(state,actions,fullScreenCover=fullScreenCover)
                    Spacer(Modifier.height(8.dp))
                    ExpressiveSeekBar(state.position,state.duration,state.playing,c,actions.seek,motion)
                    MaterialTransport(state,actions,false)
                    Spacer(Modifier.height(12.dp))
                }
                state.error?.let{Text("Audio unavailable. Open More to retry.",fontSize=11.sp,color=c.copy(.8f),maxLines=1)}
                ApprovedPlayerFooter(state,actions,!wide,fullScreenCover)
            }
        }
    }
}

@Composable
private fun MaterialTransport(state:PlayerViewState,actions:PlayerActions,compact:Boolean) {
    val c=LocalContentColor.current
    Row(Modifier.fillMaxWidth().height(if(compact)66.dp else 92.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
        PlayerIconButton(actions.shuffle,Modifier.size(44.dp),variant=4,active=state.shuffle) {
            Icon(Icons.Rounded.Shuffle,if(state.shuffle)"Turn shuffle off" else "Shuffle queue",Modifier.size(21.dp))
        }
        PlayerIconButton(actions.previous,Modifier.size(48.dp),variant=1) {Icon(Icons.Rounded.SkipPrevious,"Previous track",Modifier.size(29.dp))}
        PlayerIconButton(actions.toggle,Modifier.size(if(compact)62.dp else 76.dp),primary=true,active=state.playbackRequested,
            containerColor=if(c==Color.White)Color(0xFFD3BFE9) else Color(0xFFAFBDE0)) {
            if(state.buffering)CircularProgressIndicator(Modifier.size(28.dp),color=Color.Black)
            else Icon(if(state.playbackRequested)Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if(state.playbackRequested)"Pause" else "Play",Modifier.size(38.dp),tint=Color.Black)
        }
        PlayerIconButton(actions.next,Modifier.size(48.dp),variant=3) {Icon(Icons.Rounded.SkipNext,"Next track",Modifier.size(29.dp))}
        PlayerIconButton(actions.repeat,Modifier.size(44.dp),variant=5,active=state.repeat!=0) {
            Icon(if(state.repeat==1)Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                when(state.repeat){1->"Repeat one";2->"Repeat all";else->"Repeat off"},Modifier.size(21.dp))
        }
    }
}
