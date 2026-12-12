package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.*
import app.cash.paparazzi.*
import dev.aura.music.ui.*
import dev.aura.music.data.Track
import kotlinx.coroutines.delay
import org.junit.*

class PlayerShapeAnimationScreenshots {
    @get:Rule val paparazzi=Paparazzi(theme="android:Theme.Material.NoActionBar.Fullscreen",appCompatEnabled=false)
    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun touchAndPlaybackStateMorphActualInteractionSource() {
        val view=ComposeView(paparazzi.context).apply {setContent {
            MaterialTheme(colorScheme=darkColorScheme()) {
                CompositionLocalProvider(
                    LocalPlayerControlsStyle provides PlayerControlsStyle(expressiveButtons = true),
                    LocalPlayerMotionProfile provides AuraMotion.Pulse,
                    LocalRippleConfiguration provides null,
                ) {
                    val interaction=remember{MutableInteractionSource()};var active by remember{mutableStateOf(false)}
                    LaunchedEffect(Unit) {
                        delay(150);val press=PressInteraction.Press(Offset(20f,20f));interaction.emit(press)
                        delay(350);active=true;interaction.emit(PressInteraction.Release(press));delay(500)
                        val second=PressInteraction.Press(Offset(20f,20f));interaction.emit(second)
                        delay(250);active=false;interaction.emit(PressInteraction.Release(second))
                    }
                    Row(Modifier.fillMaxSize().background(Color(0xFF262033)),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.SpaceEvenly) {
                        PlayerIconButton({},Modifier.size(64.dp),variant=2,interactionSource=interaction){Icon(Icons.Rounded.SkipPrevious,"Previous")}
                        PlayerIconButton({},Modifier.size(88.dp),primary=true,active=active,interactionSource=interaction) {
                            Icon(if(active)Icons.Rounded.Pause else Icons.Rounded.PlayArrow,"Play/Pause",tint=Color.Black,modifier=Modifier.size(48.dp))
                        }
                        PlayerIconButton({},Modifier.size(64.dp),variant=4,interactionSource=interaction){Icon(Icons.Rounded.Shuffle,"Shuffle")}
                    }
                }
            }
        }}
        paparazzi.gif(view,name="40-expressive-button-morph",start=0,end=1600,fps=20)
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun pulsePausePillContractsWhilePressedAndSettlesIntoPlay() {
        val view = ComposeView(paparazzi.context).apply {
            setContent {
                MaterialTheme(colorScheme = lightColorScheme()) {
                    CompositionLocalProvider(
                        LocalInterfaceMotion provides true, LocalRippleConfiguration provides null,
                        LocalPlayerMotionProfile provides AuraMotion.Pulse,
                    ) {
                        val interaction = remember { MutableInteractionSource() }
                        var playing by remember { mutableStateOf(true) }
                        LaunchedEffect(Unit) {
                            delay(200)
                            val press = PressInteraction.Press(Offset(20f, 20f))
                            interaction.emit(press)
                            delay(400)
                            playing = false
                            interaction.emit(PressInteraction.Release(press))
                        }
                        Box(Modifier.fillMaxSize().background(Color(0xFFF4EAF9)), contentAlignment = Alignment.Center) {
                            PulsePrimaryToggle(PlayerViewState(Track("pulse", "Afterglow", "Mira Vale"), playing),
                                {}, 112.dp, 68.dp, interaction)
                        }
                    }
                }
            }
        }
        paparazzi.gif(view, name = "131-pulse-playback-morph", start = 0, end = 1050, fps = 20)
    }
}
