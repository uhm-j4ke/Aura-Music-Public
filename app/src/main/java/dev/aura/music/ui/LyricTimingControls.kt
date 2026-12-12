package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import java.util.Locale
import kotlin.math.abs

@Composable
internal fun LyricTimingControls(offset:Long,foreground:Color,earlier:()->Unit,later:()->Unit,reset:()->Unit) {
    val value=String.format(Locale.ROOT,"%.2f s",abs(offset)/1000.0)
    val label=if(offset==0L)"Original timing" else "$value ${if(offset>0)"earlier" else "later"}"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if(maxWidth<320.dp) Column(Modifier.fillMaxWidth()) {
            Text("This song · $label",color=foreground.copy(.8f),fontSize=12.sp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,
                verticalAlignment=Alignment.CenterVertically) {
                TextButton(earlier) {Text("Earlier",color=foreground)}
                PlayerControlButton(Icons.Rounded.Restore, "Reset lyric timing", reset, PlayerGesture.Timer,
                    Modifier.size(48.dp), ink = foreground, enabled = offset != 0L)
                TextButton(later) {Text("Later",color=foreground)}
            }
        } else Row(Modifier.fillMaxWidth().heightIn(min=52.dp),verticalAlignment=Alignment.CenterVertically) {
            TextButton(earlier) {Text("Earlier",color=foreground)}
            Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally) {
                Text("This song",color=foreground.copy(.6f),fontSize=10.sp)
                Text(label,color=foreground,fontSize=12.sp)
            }
            TextButton(later) {Text("Later",color=foreground)}
            PlayerControlButton(Icons.Rounded.Restore, "Reset timing for this song", reset, PlayerGesture.Timer,
                Modifier.size(48.dp), ink = foreground, enabled = offset != 0L)
        }
    }
}
