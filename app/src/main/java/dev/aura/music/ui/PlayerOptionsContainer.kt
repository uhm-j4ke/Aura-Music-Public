@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Short windows get a full-height bounded dialog, not a partially collapsed bottom sheet. */
@Composable
internal fun PlayerOptionsContainer(title:String,background:Color,ink:Color,onDismiss:()->Unit,content:@Composable ()->Unit) {
    val config=LocalConfiguration.current
    val layout = LocalPlayerControlsStyle.current.layout
    if(config.screenWidthDp>config.screenHeightDp) {
        Dialog(onDismissRequest=onDismiss,properties=DialogProperties(usePlatformDefaultWidth=false,decorFitsSystemWindows=false)) {
            LandscapeOptionsFrame(title,background,ink,onDismiss,content)
        }
    } else {
        val radius = if (layout == PlayerLayout.Pulse) 32.dp else 18.dp
        val shape = RoundedCornerShape(topStart = radius, topEnd = radius)
        ModalBottomSheet(onDismissRequest = onDismiss, contentColor = ink,
        modifier = Modifier.liquidMenu(shape, radius, background, ink),
        containerColor = if (LocalGlassWindow.current == null) background else Color.Transparent,
        shape = shape,
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true)) {
            Box(Modifier.fillMaxWidth().heightIn(max=(config.screenHeightDp*.85f).dp)) {content()}
        }
    }
}

@Composable
internal fun LandscapeOptionsFrame(title:String,background:Color,ink:Color,onDismiss:()->Unit,content:@Composable ()->Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp),contentAlignment=Alignment.Center) {
        val shape = RoundedCornerShape(26.dp)
        Surface(Modifier.width(minOf(maxWidth,680.dp)).height(maxHeight)
            .liquidMenu(shape, 26.dp, background, ink), shape = shape,
            color = if (LocalGlassWindow.current == null) background else Color.Transparent, contentColor = ink) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().height(44.dp).padding(start=24.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), fontFamily = if (LocalPlayerControlsStyle.current.layout == PlayerLayout.Classic) FontFamily.Serif else null,
                        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    PlayerControlButton(Icons.Rounded.Close, "Close $title", onDismiss, PlayerGesture.Close)
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {content()}
            }
        }
    }
}
