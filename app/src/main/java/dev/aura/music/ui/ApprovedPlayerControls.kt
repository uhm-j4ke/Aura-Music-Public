@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*

internal fun playerPresetLook(
    cover: PlayerLook,
    layout: PlayerLayout,
    full: Boolean,
    light: Boolean = true,
    classicShroud: ClassicShroud = ClassicShroud.White,
): PlayerLook = when {
    layout==PlayerLayout.Spotify -> spotifyLook(cover, light && !full)
    layout==PlayerLayout.Ember -> emberLook(cover, light && !full)
    layout==PlayerLayout.Pulse -> if (full) PlayerLook(Color(0xFF211B2A), Color.White, cover.accents) else pulseLook(cover, light)
    layout==PlayerLayout.Unique -> if(full) PlayerLook(Color(0xFF211B2A),Color.White,cover.accents) else uniqueBrowsingLook(cover,light)
    layout==PlayerLayout.Classic -> classicShroud.look(cover)
    layout==PlayerLayout.Expressive && !full -> playerLook(lerp(Color(0xFFEBEAF5),cover.background,.08f),cover.accents)
    else -> cover
}

@Composable
internal fun OriginalPlayfulTransport(state:PlayerViewState,actions:PlayerActions) {
    val ink=LocalContentColor.current
    val lavender=Color(0xFFD3BFE9);val cream=Color(0xFFF5DEC2)
    Column(Modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically) {
            PlayerIconButton(actions.previous,Modifier.size(56.dp),variant=2,containerColor=cream) {
                Icon(Icons.Rounded.FastRewind,"Previous track",Modifier.size(29.dp),tint=Color.Black)
            }
            PlayerIconButton(actions.toggle,Modifier.size(72.dp),primary=true,active=state.playbackRequested,containerColor=lavender) {
                if(state.buffering)CircularProgressIndicator(Modifier.size(28.dp),color=Color.Black)
                else Icon(if(state.playbackRequested)Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    if(state.playbackRequested)"Pause" else "Play",Modifier.size(42.dp),tint=Color.Black)
            }
            PlayerIconButton(actions.next,Modifier.size(56.dp),variant=1,containerColor=cream) {
                Icon(Icons.Rounded.FastForward,"Next track",Modifier.size(29.dp),tint=Color.Black)
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(actions.shuffle,Modifier.heightIn(min=48.dp).glassPanel(ink,24)) {
                Icon(Icons.Rounded.Shuffle,null,Modifier.size(18.dp));Spacer(Modifier.width(7.dp))
                Text(if(state.shuffle)"Shuffle on" else "Shuffle")
            }
            TextButton(actions.repeat,Modifier.heightIn(min=48.dp).glassPanel(ink,24)) {
                Icon(if(state.repeat==1)Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,null,Modifier.size(18.dp))
                Spacer(Modifier.width(7.dp));Text(when(state.repeat){1->"Repeat one";2->"Repeat all";else->"Repeat"})
            }
        }
    }
}

@Composable
internal fun ApprovedPlayerFooter(state:PlayerViewState,actions:PlayerActions,expressive:Boolean,cover:Boolean,rose:Boolean=false) {
    val ink=LocalContentColor.current
    val tint=if(rose)Color(0xFFD12F61) else ink
    Row(Modifier.fillMaxWidth().height(56.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
        val icons=listOf(Icons.Rounded.Lyrics,Icons.Rounded.QueueMusic,Icons.Rounded.Timer)
        val labels=listOf("Lyrics","Up Next",if(state.sleepUntil>0)"Timer on" else "Timer")
        val clicks=listOf(actions.lyrics,actions.queue,actions.timer)
        icons.forEachIndexed {i,icon->
            if(expressive) TextButton(clicks[i],Modifier.weight(1f).padding(horizontal=3.dp).glassPanel(ink,24)) {
                Icon(icon,null,Modifier.size(18.dp));Spacer(Modifier.width(5.dp));Text(labels[i],fontSize=12.sp,maxLines=1)
            } else IconButton(clicks[i],Modifier.size(48.dp).coverControlSurface(cover,ink)) {
                Icon(icon,labels[i],Modifier.size(24.dp),tint=tint)
            }
        }
    }
}
