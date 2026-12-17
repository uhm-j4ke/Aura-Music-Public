@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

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
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.*
import dev.aura.music.R
import dev.aura.music.data.Track
import kotlin.math.*

internal val LocalUniqueInterface=staticCompositionLocalOf{false}
internal data class UniqueColors(val plum:Color,val blue:Color,val peach:Color,val lilac:Color,val glass:Color)
@Composable internal fun uniqueColors():UniqueColors {
    val dark=LocalContentColor.current==Color.White
    if(LocalSpotifyStyle.current) return if(dark) spotifyDarkColors else spotifyLightColors
    return if(dark)uniqueDarkColors else uniqueLightColors
}
private val uniqueDarkColors=UniqueColors(Color(0xFF936182),Color(0xFFA9C3DE),Color(0xFFECC0B6),Color(0xFFD2BDDF),Color(0xFF302936))
private val uniqueLightColors=UniqueColors(Color(0xFF936182),Color(0xFFA9C3DE),Color(0xFFF3C6BB),Color(0xFFE1CDDE),Color(0xFFF8F1F5))
internal fun uniqueBrowsingLook(cover:PlayerLook?,light:Boolean):PlayerLook {
    val base=if(light)Color(0xFFF2EBF2) else Color(0xFF201D28)
    val tones=if(light)listOf(Color(0xFFD3E1EE),Color(0xFFE9C9DD),Color(0xFFF6D8CA))
        else listOf(Color(0xFF374052),Color(0xFF4A3249),Color(0xFF493638))
    return PlayerLook(base,if(light)Color.Black else Color.White,tones.mapIndexed{i,t->
        cover?.accents?.getOrNull(i%cover.accents.size.coerceAtLeast(1))?.let{lerp(t,it,if(light).16f else .12f)} ?: t})
}
internal fun dockLayoutPreference(style: InterfaceStyle): String = when (style) {
    InterfaceStyle.Pulse -> "pulseDockLayout"
    InterfaceStyle.Unique -> "uniqueDockLayout"
    InterfaceStyle.Spotify -> "spotifyDockLayout"
    InterfaceStyle.Ember -> "emberDockLayout"
    else -> "dockLayout"
}

internal const val DOCK_STYLE = "dockStyle"
internal const val PILL_PLAYER = "pillMiniPlayer"

internal enum class DockStyle {
    Theme, Rounded, Standard;

    fun rounded(style: InterfaceStyle) = when (this) {
        Theme -> style == InterfaceStyle.Pulse || style == InterfaceStyle.Spotify || style == InterfaceStyle.Unique
        Rounded -> true
        Standard -> false
    }

    companion object {
        fun from(prefs: Map<String, String>) = entries.firstOrNull { it.name == prefs[DOCK_STYLE] } ?: Theme
    }
}

internal const val DOCK_LAYOUT_OVERRIDE = "dockLayoutOverride"

internal fun fixedDockLayout(prefs: Map<String, String>): DockLayout? =
    DockLayout.entries.firstOrNull { it.name == prefs[DOCK_LAYOUT_OVERRIDE] }

internal fun effectiveDockLayout(prefs: Map<String, String>, landscape: Boolean = false): DockLayout {
    if (prefs[PILL_PLAYER] == "true") return DockLayout.Split
    fixedDockLayout(prefs)?.let { return it }
    // Auto preserves each existing portrait choice and the original single landscape dock.
    if (landscape) return DockLayout.Unified
    val style = InterfaceStyle.from(prefs["interfaceStyle"])
    val default = if (style == InterfaceStyle.Pulse || style == InterfaceStyle.Unique || style == InterfaceStyle.Spotify ||
        style == InterfaceStyle.Ember) DockLayout.Split else DockLayout.Unified
    return prefs[dockLayoutPreference(style)]?.let(DockLayout::from) ?: default
}

private val uniqueFont=FontFamily(listOf(400,500,600,700,800).map { weight->
    Font(R.font.manrope,FontWeight(weight),variationSettings=FontVariation.Settings(FontVariation.weight(weight)))
})
internal fun buildUniqueTypography(base:Typography):Typography=base.copy(
    displayLarge=base.displayLarge.copy(fontFamily=uniqueFont),displayMedium=base.displayMedium.copy(fontFamily=uniqueFont),displaySmall=base.displaySmall.copy(fontFamily=uniqueFont),
    headlineLarge=base.headlineLarge.copy(fontFamily=uniqueFont,fontWeight=FontWeight.ExtraBold),headlineMedium=base.headlineMedium.copy(fontFamily=uniqueFont,fontWeight=FontWeight.ExtraBold),headlineSmall=base.headlineSmall.copy(fontFamily=uniqueFont),
    titleLarge=base.titleLarge.copy(fontFamily=uniqueFont),titleMedium=base.titleMedium.copy(fontFamily=uniqueFont),titleSmall=base.titleSmall.copy(fontFamily=uniqueFont),
    bodyLarge=base.bodyLarge.copy(fontFamily=uniqueFont),bodyMedium=base.bodyMedium.copy(fontFamily=uniqueFont),bodySmall=base.bodySmall.copy(fontFamily=uniqueFont),
    labelLarge=base.labelLarge.copy(fontFamily=uniqueFont),labelMedium=base.labelMedium.copy(fontFamily=uniqueFont),labelSmall=base.labelSmall.copy(fontFamily=uniqueFont))

private val defaultUniqueTypography by lazy {buildUniqueTypography(Typography())}
internal fun uniqueTypography():Typography=defaultUniqueTypography

@Composable internal fun UniqueBackdrop(look:PlayerLook,moving:Boolean=false) {
    ArtworkBackdrop(look,moving,soften=false)
    Canvas(Modifier.fillMaxSize()) {
        val dark=look.foreground==Color.White
        val blue=if(dark)Color(0xFF677D9B) else Color(0xFFA9C3DE)
        val mauve=if(dark)Color(0xFF8A5D85) else Color(0xFFD5B7CE)
        drawOval(blue.copy(if(dark).10f else .14f),topLeft=androidx.compose.ui.geometry.Offset(size.width*.42f,-size.height*.16f),size=Size(size.width*.95f,size.height*.45f))
        drawOval(mauve.copy(if(dark).12f else .12f),topLeft=androidx.compose.ui.geometry.Offset(-size.width*.55f,size.height*.53f),size=Size(size.width*1.3f,size.height*.65f))
    }
}

/** A consistent six-petal family; the icon and the measured touch target never morph. */
internal class UniquePetalShape(private val phase:Float=0f,private val petals:Int=8):Shape {
    override fun createOutline(size:Size,layoutDirection:LayoutDirection,density:Density):Outline {
        val path=Path();val amplitude=.045f*(1-phase.coerceIn(0f,1f)*.65f)
        for(i in 0..144) {
            val a=i*2*PI/144-PI/2;val radius=.445f+amplitude*cos(a*petals).toFloat()
            val x=size.width*(.5f+radius*cos(a).toFloat());val y=size.height*(.5f+radius*sin(a).toFloat())
            if(i==0)path.moveTo(x,y) else path.lineTo(x,y)
        }
        path.close();return Outline.Generic(path)
    }
}

@Composable internal fun UniqueIconAction(icon:ImageVector,label:String,onClick:()->Unit,
    modifier:Modifier=Modifier,size:Dp=48.dp,flower:Boolean=false,container:Color?=null,tint:Color=LocalContentColor.current,
    selected:Boolean=false,enabled:Boolean=true,content:(@Composable ()->Unit)?=null) {
    val ink=LocalContentColor.current
    val source=remember{MutableInteractionSource()};val pressed by source.collectIsPressedAsState()
    val phase by animateFloatAsState(if(pressed)1f else 0f,if(LocalInterfaceMotion.current)spring(dampingRatio=.68f,stiffness=480f) else snap(),label="unique-shape")
    val shape=if(flower)remember(phase){UniquePetalShape(phase)} else RoundedCornerShape(if(pressed)16.dp else 22.dp)
    IconButton(onClick,Modifier.expressivePressMotion(source,LocalInterfaceMotion.current).clip(shape).then(modifier)
        .size(size).semantics{contentDescription=label}.background(container ?: ink.copy(if(selected).16f else .06f),shape),enabled=enabled,interactionSource=source) {
        if(content!=null)content() else Icon(icon,label,Modifier.size(if(size>=64.dp)36.dp else 23.dp),tint=tint)
    }
}

internal fun Modifier.uniqueGlass(ink:Color,radius:Dp=28.dp):Modifier {
    val shape=RoundedCornerShape(radius)
    val light=ink==Color.Black
    val tone=if(light)Color(0xFFF8F0F6) else Color(0xFF302936)
    return shadow(10.dp,shape,spotColor=Color.Black.copy(.13f)).clip(shape)
        .background(Brush.linearGradient(listOf(tone.copy(.97f),tone.copy(.92f),tone.copy(.96f))))
        .border(1.dp,if(light)Color.White.copy(.8f) else Color.White.copy(.15f),shape)
}

@Composable internal fun UniqueMixFeature(songs:List<Track>,personalised:Boolean,loading:Boolean,onPlay:()->Unit,onRetry:()->Unit) {
    val colors=uniqueColors();val ink=LocalContentColor.current
    val pulse = LocalPulseInterface.current
    val panel=if(ink==Color.Black)Color(0xFFE5D5E4) else Color(0xFF403043)
    val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceIn(1f,1.6f)
    val outline=if (pulse) RoundedCornerShape(topStart = 36.dp, topEnd = 27.dp, bottomStart = 27.dp, bottomEnd = 46.dp)
        else RoundedCornerShape(30.dp)
    val sheen=if(ink==Color.Black)Color.White.copy(.50f) else Color.White.copy(.08f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(292.dp*scale).shadow(10.dp,outline,spotColor=paletteShadow(ink))
        .clip(outline).then(if (pulse) Modifier.background(PulseCitron)
            else Modifier.background(Brush.linearGradient(listOf(lerp(panel,if(ink==Color.Black)Color.White else Color.Black,.18f),panel,lerp(panel,colors.peach,.16f)))))
        .border(1.dp,sheen,outline)) {
        val w=maxWidth
        Box(Modifier.align(Alignment.TopEnd).padding(top=18.dp,end=12.dp).width(w*.53f).fillMaxHeight(.82f)
            .shadow(12.dp,RoundedCornerShape(topStart=54.dp,topEnd=24.dp,bottomStart=24.dp,bottomEnd=52.dp))
            .clip(RoundedCornerShape(topStart=54.dp,topEnd=24.dp,bottomStart=24.dp,bottomEnd=52.dp))) {
            Artwork(songs.firstOrNull()?.artwork,w*.65f,Modifier.fillMaxSize(),radius=0.dp)
        }
        CompositionLocalProvider(LocalContentColor provides (if (pulse) Color.Black else ink)) {
        Column(Modifier.width(w*(if(pulse) .53f else .51f)).fillMaxHeight().padding(start=20.dp,top=20.dp,bottom=18.dp,end=4.dp),verticalArrangement=Arrangement.SpaceBetween) {
            Column {
                Text(if(personalised)"Your\ndaily\nmix" else "Your\nnext\nlisten",fontSize=if(pulse) 37.sp else 33.sp,
                    lineHeight=if(pulse) 37.sp else 34.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=(-1).sp)
                Text(if (personalised && pulse) "Made from your\nfavourites"
                    else if (personalised) "Made from your favourites" else "Start listening to build your mix",fontSize=13.sp,lineHeight=18.sp,
                    modifier=Modifier.padding(top=12.dp),maxLines=4)
            }
            if (pulse && loading && songs.isEmpty()) {
                PulseLoadingGlyph(Modifier.size(26.dp), PulsePlum)
            } else if (pulse) {
                PulseAction(if (songs.isEmpty()) "Discover" else "Play mix",
                    if (songs.isEmpty()) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                    PulseViolet, if (songs.isEmpty()) onRetry else onPlay, Color.White)
            } else Row(verticalAlignment=Alignment.CenterVertically) {
                UniqueIconAction(if(songs.isEmpty())Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                    if(songs.isEmpty())"Refresh mix" else "Play your mix",if(songs.isEmpty())onRetry else onPlay,
                    size=60.dp,flower=true,container=colors.plum,tint=Color.White,
                    content=if(loading && songs.isEmpty()){{CircularProgressIndicator(Modifier.size(22.dp),color=ink)}} else null)
                if(!loading)Text(if(songs.isEmpty())"Discover" else "Play mix",fontSize=12.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(start=5.dp))
            }
        }
        }
    }
}

@Composable internal fun UniqueEntityHero(title:String,subtitle:String,art:String?) {
    val ink=LocalContentColor.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical=8.dp).uniqueGlass(ink,30.dp)) {
        val wide=maxWidth>560.dp;val frameWidth=maxWidth
        if(wide) Row(Modifier.padding(22.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(24.dp)) {
            Artwork(art,180.dp,radius=24.dp);Column(Modifier.weight(1f)) {UniqueEntityTitle(title,subtitle)}
        } else Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Artwork(art,minOf(frameWidth-32.dp,188.dp),Modifier.align(Alignment.CenterHorizontally).padding(bottom=12.dp),radius=24.dp)
            UniqueEntityTitle(title,subtitle)
        }
    }
}
@Composable private fun UniqueEntityTitle(title:String,subtitle:String) {
    Text(title,fontSize=32.sp,lineHeight=36.sp,fontWeight=FontWeight.ExtraBold,letterSpacing=(-.8).sp,maxLines=3,overflow=TextOverflow.Ellipsis)
    Text(subtitle,color=LocalContentColor.current.copy(.76f),fontSize=14.sp,modifier=Modifier.padding(top=8.dp))
}

/** Original generic playlist art, never presented as an artist's or provider's cover. */
@Composable internal fun UniquePlaylistPlaceholder(offline:Boolean,edge:Dp) {
    val palette=uniqueColors()
    Box(Modifier.size(edge).clip(RoundedCornerShape(22.dp)).background(if(offline)palette.peach else palette.lilac)) {
        Canvas(Modifier.fillMaxSize()) {
            val path=Path().apply {
                moveTo(0f,size.height*.2f)
                cubicTo(size.width*.4f,-size.height*.15f,size.width*.5f,size.height*.65f,size.width,size.height*.3f)
                lineTo(size.width,size.height);lineTo(0f,size.height);close()
            }
            drawPath(path,if(offline)palette.plum.copy(.32f) else palette.blue)
            drawCircle(Color.White.copy(.24f),size.width*.32f,androidx.compose.ui.geometry.Offset(size.width*.2f,size.height*.85f))
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(12.dp).size(40.dp).background(Color.White.copy(.88f),CircleShape),contentAlignment=Alignment.Center) {
            Icon(if(offline)Icons.Rounded.Download else Icons.Rounded.Favorite,null,Modifier.size(22.dp),tint=Color(0xFF413143))
        }
    }
}

@Composable internal fun UniqueLyricPreview(line:String?,onOpen:()->Unit,modifier:Modifier=Modifier,
    onTextLayout:(androidx.compose.ui.text.TextLayoutResult)->Unit={}) {
    val ink=LocalContentColor.current;val palette=uniqueColors()
    BoxWithConstraints(modifier.clip(RoundedCornerShape(28.dp)).background(palette.lilac.copy(if(ink==Color.Black).55f else .11f))
        .border(1.dp,Color.White.copy(.25f),RoundedCornerShape(28.dp)).clickable(onClick=onOpen)) {
        val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
        val small=maxHeight<(92f*scale).dp
        val label=maxHeight>=(92f*scale).dp
        val font=if(small)17.sp else 20.sp;val leading=if(small)22.sp else 26.sp
        val labelSpace=if(label)17f*scale else 0f
        val lines=((maxHeight.value-24f-labelSpace)/(leading.value*scale)).toInt().coerceIn(1,3)
        Column(Modifier.fillMaxSize().padding(horizontal=18.dp,vertical=12.dp),verticalArrangement=Arrangement.Center) {
            if(label)Text("LYRICS",fontSize=9.sp,lineHeight=11.sp,fontWeight=FontWeight.Bold,color=ink.copy(.78f),modifier=Modifier.padding(bottom=6.dp))
            Text(line ?: "Open lyrics",fontSize=font,lineHeight=leading,fontWeight=FontWeight.SemiBold,color=ink,
                maxLines=lines,overflow=TextOverflow.Ellipsis,onTextLayout=onTextLayout)
        }
    }
}

internal fun paletteShadow(ink:Color)=if(ink==Color.Black)Color(0xFF684460).copy(.19f) else Color.Black.copy(.22f)

/** A song's own cached low-resolution blur, with sharp content above the protected glass. */
@Composable internal fun UniqueSongGlass(artwork:String?,modifier:Modifier=Modifier,content:@Composable ()->Unit) {
    val ink=LocalContentColor.current
    val spotify=LocalSpotifyStyle.current
    val shape=RoundedCornerShape(if(spotify)12.dp else 24.dp)
    Box(modifier.fillMaxWidth().padding(vertical=if(spotify)3.dp else 6.dp)
        .then(if(spotify)Modifier else Modifier.shadow(6.dp,shape,spotColor=paletteShadow(ink))).clip(shape)
        .background(if(spotify)uniqueColors().glass else if(ink==Color.Black)Color(0xFFEFE8F1) else Color(0xFF302936))) {
        Box(Modifier.matchParentSize()){CoverPhotoBackdrop(artwork,ink)}
        Box(Modifier.matchParentSize().background(Brush.linearGradient(listOf(uniqueSongGlassWash(ink),Color.Transparent)))
            .border(1.dp,Color.White.copy(if(ink==Color.Black).55f else .18f),shape))
        content()
    }
}

internal fun uniqueSongGlassWash(ink:Color)=if(ink==Color.Black)Color.White.copy(.16f) else Color.Black.copy(.08f)
