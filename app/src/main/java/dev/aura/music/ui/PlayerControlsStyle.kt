package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import kotlin.math.*

internal enum class PlayerLayout(val label:String) {
    Classic("Classic"), Pulse("Pulse"), Expressive("Material expressive"), Unique("Unique"), Spotify("Spotify"), Ember("Ember");

    val usesUniqueLayout: Boolean get() = this == Unique || this == Pulse

    companion object {
        val available = listOf(Classic, Pulse, Spotify, Ember)
        fun from(value: String?): PlayerLayout = when (value) {
            "Expressive", Expressive.label, Unique.label -> Pulse
            else -> available.firstOrNull { it.label == value } ?: Classic
        }
    }
}
internal data class PlayerControlsStyle(
    val materialWave:Boolean=false,
    val expressiveButtons:Boolean=false,
    val layout:PlayerLayout=PlayerLayout.Classic,
    val classicSlider:Boolean=false,
    val motion:Boolean=true,
    val randomShapes:Boolean=false,
    val classicShroud: ClassicShroud = ClassicShroud.White,
)
internal fun playerControlsStyle(prefs: Map<String, String>, motion: Boolean = true): PlayerControlsStyle =
    playerControlsStyle(PlayerLayout.from(prefs["playerLayout"]), motion && prefs["reducedMotion"] != "true",
        ClassicShroud.from(prefs[ClassicShroud.preferenceKey]))

internal fun playerControlsStyle(layout: PlayerLayout, motion: Boolean = true, shroud: ClassicShroud = ClassicShroud.White): PlayerControlsStyle =
    PlayerControlsStyle(
        materialWave = layout != PlayerLayout.Classic,
        expressiveButtons = true,
        randomShapes = layout == PlayerLayout.Expressive,
        layout = layout,
        classicShroud = shroud,
        motion = motion,
    )
internal fun playerLayoutPreset(layout:PlayerLayout)=mapOf("playerLayout" to layout.label)

internal fun playerUsesLightTheme(prefs: Map<String, String>): Boolean =
    if (PlayerLayout.from(prefs["playerLayout"]) == PlayerLayout.Ember) prefs["theme"] == "Light"
    else usesLightTheme(prefs)

internal const val SOLID_BLACK_BACKGROUND = "solidBlackBackground"
internal val LocalSolidBlackBackground = staticCompositionLocalOf { false }
internal val solidBlackLook = playerLook(Color.Black)

internal data class PlayerBackdropMode(
    val fullCover: Boolean,
    val blurredCover: Boolean,
    val spotifyLiveBlur: Boolean = false,
    val solid: Boolean = false,
)
internal const val EMBER_PLAYER_BACKGROUND = "emberPlayerBackground"
internal fun playerBackdropMode(prefs:Map<String,String>, landscape: Boolean = false):PlayerBackdropMode {
    val layout = PlayerLayout.from(prefs["playerLayout"])
    if (landscape) return PlayerBackdropMode(fullCover = false, blurredCover = false, solid = layout == PlayerLayout.Ember)
    if (layout == PlayerLayout.Ember) {
        val choice = PlayerBackground.ember(prefs[EMBER_PLAYER_BACKGROUND])
        return PlayerBackdropMode(choice == PlayerBackground.FullCover, choice == PlayerBackground.Blur,
            solid = choice == PlayerBackground.Solid)
    }
    val full=prefs["fullCoverBackground"]?.let{it=="true"}
        ?: (prefs["backdropVersion"] != "3" && legacyExpressivePlayer(prefs["playerLayout"]))
    val liveBlur = !full && layout == PlayerLayout.Spotify &&
        prefs["spotifyLiveBlur"] == "true"
    return PlayerBackdropMode(full, !full && !liveBlur && prefs["coverPhotoBackground"] == "true", liveBlur)
}

internal enum class PlayerBackground(val label: String) {
    Colours("Colour gradient"), Blur("Blurred cover"), FullCover("Full-screen cover"), LiveBlur("Spotify live blur"), Solid("Style colour");

    companion object {
        fun options(layout: PlayerLayout) = when (layout) {
            PlayerLayout.Ember -> listOf(Solid, Blur, FullCover, Colours)
            PlayerLayout.Spotify -> listOf(Colours, Blur, FullCover, LiveBlur)
            else -> listOf(Colours, Blur, FullCover)
        }

        fun ember(value: String?) = options(PlayerLayout.Ember).firstOrNull { it.name == value } ?: Solid

        fun selected(prefs: Map<String, String>): PlayerBackground {
            val mode = playerBackdropMode(prefs)
            return when {
                mode.fullCover -> FullCover
                mode.spotifyLiveBlur -> LiveBlur
                mode.blurredCover -> Blur
                mode.solid -> Solid
                else -> Colours
            }
        }
    }

    fun settings(layout: PlayerLayout? = null): Map<String, String> = if (layout == PlayerLayout.Ember) {
        mapOf(EMBER_PLAYER_BACKGROUND to name)
    } else mapOf(
        "fullCoverBackground" to (this == FullCover).toString(),
        "coverPhotoBackground" to (this == Blur).toString(),
        "spotifyLiveBlur" to (this == LiveBlur).toString(),
        "backdropVersion" to "3",
    )
}
internal enum class DockLayout(val label:String) {
    Unified("Unified"), Split("Split"), Floating("Floating");
    companion object {fun from(value:String?)=entries.firstOrNull{it.label==value} ?: Unified}
}
internal fun migrateBackdropPreferences(prefs:Map<String,String>):Map<String,String> =
    if(prefs["backdropVersion"]=="3")emptyMap() else mapOf(
        "fullCoverBackground" to (prefs["fullCoverBackground"] ?: legacyExpressivePlayer(prefs["playerLayout"]).toString()),
        "backdropVersion" to "3")

private fun legacyExpressivePlayer(value: String?): Boolean = value == "Expressive" || value == PlayerLayout.Expressive.label
internal val LocalControlShapeSeed=staticCompositionLocalOf{0}
internal fun expressiveShapeVariant(key:Int,seed:Int,primary:Boolean=false)=kotlin.random.Random(key xor seed).nextInt(if(primary)2 else 6)
internal val LocalPlayerControlsStyle=staticCompositionLocalOf {PlayerControlsStyle()}

/** Smooth radial interpolation: outline changes, while hit targets/icons remain still. */
internal class MorphingPlayerShape(private val variant:Int,private val morph:Float):Shape {
    override fun createOutline(size:Size,layoutDirection:LayoutDirection,density:Density):Outline {
        val path=Path();val v=variant.mod(6);val mix=morph.coerceIn(0f,1f)
        for(i in 0..144) {
            val angle=i*2.0*PI/144-PI/2
            val square=.44f*(abs(cos(angle)).pow(4)+abs(sin(angle)).pow(4)).pow(-.25).toFloat()
            val petals=when(v){0->8;1->4;2->6;3->5;4->9;else->3}
            val bloom=.455f+.035f*cos(angle*petals+v*.3).toFloat()
            val diamond=(.44/(abs(cos(angle))+abs(sin(angle)))).toFloat()*.8f+.43f*.2f
            val start=when(v){1,3->square;2->diamond;else->bloom}
            val end=if(v.mod(2)==0) square else .455f+.025f*cos(angle*(petals+1)+.7).toFloat()
            val radius=start+(end-start)*mix
            val x=size.width*(.5f+radius*cos(angle).toFloat())
            val y=size.height*(.5f+radius*sin(angle).toFloat())
            if(i==0)path.moveTo(x,y) else path.lineTo(x,y)
        }
        path.close();return Outline.Generic(path)
    }
}

@Composable
internal fun PlayerIconButton(
    onClick:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,
    primary:Boolean=false,active:Boolean=false,variant:Int=1,
    interactionSource:MutableInteractionSource?=null,containerColor:Color?=null,content:@Composable ()->Unit,
) {
    val style=LocalPlayerControlsStyle.current
    val ink=LocalContentColor.current
    val interaction=interactionSource ?: remember {MutableInteractionSource()}
    val pressed by interaction.collectIsPressedAsState()
    val phase by animateFloatAsState(if(pressed)1f else if(active){if(primary && !style.randomShapes).15f else .72f} else 0f,
        if(style.motion) spring(dampingRatio=.62f,stiffness=520f) else snap(),label="player-button-morph")
    val seed=LocalControlShapeSeed.current
    val chosen=rememberSaveable(variant,primary,style.randomShapes,seed){if(style.randomShapes) expressiveShapeVariant(variant,seed,primary) else if(primary)0 else variant}
    val shape=remember(chosen,phase){MorphingPlayerShape(chosen,phase)}
    val chrome=if(style.expressiveButtons) Modifier.expressivePressMotion(interaction,style.motion).clip(shape).then(modifier)
        .background(containerColor ?: if(primary&&enabled)ink else ink.copy(if(enabled).14f else .04f),shape) else modifier
    IconButton(onClick=onClick,modifier=chrome,enabled=enabled,interactionSource=interaction,content=content)
}
