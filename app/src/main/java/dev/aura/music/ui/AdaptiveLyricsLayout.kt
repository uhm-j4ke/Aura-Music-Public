package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Landscape gives the lyric list full height instead of stacking fixed controls below it. */
@Composable
internal fun AdaptiveLyricsLayout(
    lyrics: @Composable (Modifier) -> Unit,
    timing: @Composable () -> Unit,
    controls: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight * 1.4f) {
            val sidebarWidth = minOf(maxWidth * .34f, 290.dp)
            Row(Modifier.fillMaxSize()) {
                val pulse = LocalPlayerControlsStyle.current.layout == PlayerLayout.Pulse
                Column(Modifier.width(sidebarWidth).fillMaxHeight()
                    .then(if (pulse) Modifier.glassPanel(LocalContentColor.current) else Modifier).padding(9.dp),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {timing()}
                    controls()
                }
                Spacer(Modifier.width(20.dp))
                lyrics(Modifier.weight(1f).fillMaxHeight())
            }
        } else Column(Modifier.fillMaxSize()) {
            lyrics(Modifier.weight(1f).fillMaxWidth())
            timing()
            controls()
        }
    }
}
