package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track

@Composable
internal fun HomeFilters(selected:String,onSelect:(String)->Unit) {
    val ink=LocalContentColor.current
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf("All","Songs","Albums","Playlists").forEachIndexed {index,name->
            val active=(if(selected=="For you")"All" else selected)==name
            val shape=when(index){0,3->RoundedCornerShape(28.dp);1->RoundedCornerShape(16.dp);else->RoundedCornerShape(topStart=22.dp,topEnd=12.dp,bottomEnd=22.dp,bottomStart=12.dp)}
            FilterChip(active,onClick={onSelect(name)},label={Text(if(LocalUniqueInterface.current && name=="All")"For you" else name,fontWeight=FontWeight.SemiBold)},shape=shape,
                colors=FilterChipDefaults.filterChipColors(containerColor=ink.copy(.06f),labelColor=ink,
                    selectedContainerColor=Color(0xFFB7C9E1),selectedLabelColor=Color.Black),border=null)
        }
    }
}

@Composable
internal fun HomeMixFeature(songs:List<Track>,personalised:Boolean,recommended:Int,loading:Boolean,
    onPlay:()->Unit,onRetry:()->Unit) {
    if(LocalUniqueInterface.current) {UniqueMixFeature(songs,personalised,loading,onPlay,onRetry);return}
    val ink=LocalContentColor.current
    val dark=ink==Color.White
    val panel=if(dark)Color(0xFF343E30) else Color(0xFFE2DEED)
    val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f,1.6f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp*scale)
        .clip(RoundedCornerShape(topStart=38.dp,topEnd=28.dp,bottomEnd=38.dp,bottomStart=28.dp))) {
        Artwork(songs.firstOrNull()?.artwork,maxWidth,Modifier.matchParentSize(),radius=0.dp)
        Canvas(Modifier.matchParentSize()) {
            val w=size.width;val h=size.height
            val field=Path().apply {
                moveTo(0f,0f);lineTo(w*.54f,0f)
                cubicTo(w*.46f,h*.15f,w*.77f,h*.24f,w*.64f,h*.48f)
                cubicTo(w*.47f,h*.68f,w*.61f,h*.85f,w*.5f,h)
                lineTo(0f,h);close()
            }
            drawPath(field,panel)
        }
        Column(Modifier.width(maxWidth*.61f).fillMaxHeight().padding(start=20.dp,end=8.dp,top=20.dp,bottom=20.dp),
            verticalArrangement=Arrangement.SpaceBetween) {
            Column {
                Text(if(personalised)"Made\nfor your\nlistening" else "Find your\nnext listen",fontSize=32.sp,lineHeight=32.sp,
                    fontWeight=FontWeight.Black,letterSpacing=(-1).sp,maxLines=4)
                Text(if(personalised) {
                    if(recommended>0)"Your favourites and related discoveries." else "Built from your likes and listening."
                } else "Listen to songs you love to build your personal mix.",fontSize=14.sp,lineHeight=18.sp,
                    modifier=Modifier.padding(top=10.dp),maxLines=4)
            }
            val source=remember{MutableInteractionSource()};val pressed by source.collectIsPressedAsState()
            val morph by animateFloatAsState(if(pressed)1f else 0f,
                if(LocalInterfaceMotion.current)spring(dampingRatio=.62f,stiffness=520f) else snap(),label="home-mix-play-shape")
            val shape=remember(morph){MorphingPlayerShape(0,morph)}
            Row(Modifier.expressivePressMotion(source).clip(RoundedCornerShape(26.dp)).background(if(dark)Color.Black.copy(.42f) else Color.White.copy(.92f))
                .clickable(interactionSource=source,indication=null,role=Role.Button,onClick=if(songs.isNotEmpty())onPlay else onRetry)
                .padding(end=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(50.dp).clip(shape).background(Color(0xFFD8C4E8)),contentAlignment=Alignment.Center) {
                    if(loading && songs.isEmpty())CircularProgressIndicator(Modifier.size(22.dp),color=Color.Black,strokeWidth=2.dp)
                    else Icon(if(songs.isNotEmpty())Icons.Rounded.PlayArrow else Icons.Rounded.Refresh,null,tint=Color.Black)
                }
                Text(if(songs.isNotEmpty())"Play your mix" else "Refresh",Modifier.padding(start=6.dp),fontWeight=FontWeight.Bold,fontSize=13.sp)
            }
        }
    }
}
