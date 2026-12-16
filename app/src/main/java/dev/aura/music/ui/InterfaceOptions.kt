package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

internal const val SIMPLE_INTERFACE = "simpleInterface"
internal const val BROWSE_COLOUR = "browseColour"
internal const val DOCK_COLOUR = "dockColour"
internal const val BUTTON_COLOUR = "dockButtonColour"
internal val LocalSimpleInterface = staticCompositionLocalOf { false }
internal val LocalBrowseColour = staticCompositionLocalOf<Color?> { null }
internal data class DockColours(val background: Color? = null, val button: Color? = null)
internal val LocalDockColours = staticCompositionLocalOf { DockColours() }

internal fun parseColour(value: String?): Color? = value?.removePrefix("#")
    ?.takeIf { it.length == 6 && it.all { c -> c.digitToIntOrNull(16) != null } }
    ?.toIntOrNull(16)?.let { Color(0xff000000.toInt() or it) }

internal fun Color.readableInk() = if (luminance() > .179f) Color.Black else Color.White
internal fun PlayerLook.withBackground(colour: Color?) =
    if (colour == null) this else copy(background = colour, foreground = colour.readableInk())

@Composable internal fun pageInset() = when (LocalConfiguration.current.screenWidthDp) {
    in 0..359 -> 10.dp
    in 360..479 -> 12.dp
    in 480..599 -> 16.dp
    else -> 24.dp
}

private val colourNames = mapOf(BROWSE_COLOUR to "App background", DOCK_COLOUR to "Dock background",
    BUTTON_COLOUR to "Dock buttons")
internal val swatches = listOf("141418", "FFFFFF", "343341", "FF876F", "FFCA64", "55E6A5", "74C1FF", "BB99FF", "FF92BB")

@Composable
internal fun ColourPanel(prefs: Map<String, String>, set: (Map<String, String>) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    SettingsPanel(spacing = 0.dp) {
        Text("Custom colours", style = MaterialTheme.typography.titleMedium)
        Text("Keep these colours across all app appearances.", style = MaterialTheme.typography.bodySmall, color = Muted)
        colourNames.forEach { (key, title) ->
            val colour = parseColour(prefs[key])
            Row(Modifier.fillMaxWidth().clickable { editing = key }.heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(28.dp).border(1.dp, LocalContentColor.current.copy(.4f), CircleShape)
                    .background(colour ?: Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                    if (colour == null) Icon(Icons.Rounded.Palette, null, Modifier.size(18.dp))
                }
                Text(title, Modifier.weight(1f))
                Text(colour?.let { "#" + prefs[key] } ?: "Auto", style = MaterialTheme.typography.labelMedium)
                Icon(Icons.Rounded.ChevronRight, null)
            }
        }
    }
    editing?.let { key ->
        ColourEditor(
            title = colourNames.getValue(key), initial = prefs[key], saved = savedColours(prefs[SAVED_COLOURS]),
            savePalette = { set(mapOf(SAVED_COLOURS to it.joinToString(","))) },
            apply = { value ->
                val choices = if (key == BROWSE_COLOUR && value.isNotEmpty())
                    mapOf(key to value, SOLID_BLACK_BACKGROUND to "false") else mapOf(key to value)
                set(choices)
                editing = null
            },
            close = { editing = null },
        )
    }
}

internal fun Color.needsDockOutline(background: Color): Boolean {
    val a = luminance() + .05f
    val b = background.luminance() + .05f
    return maxOf(a, b) < 3f * minOf(a, b)
}

@Composable
internal fun DockPlayButton(colour: Color, playing: Boolean, onClick: () -> Unit) {
    val fill = LocalDockColours.current.background
    val edge = if (fill != null && colour.needsDockOutline(fill))
        Modifier.border(1.5.dp, fill.readableInk().copy(alpha = .8f), CircleShape) else Modifier
    val glass = LocalDockFrost.current?.takeIf { it.liquid }
    FilledIconButton(onClick, Modifier.size(48.dp).liquidSurface(glass, CircleShape, 24.dp, colour, colour.readableInk())
        .then(edge), shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = if (glass != null) Color.Transparent else colour, contentColor = colour.readableInk())) {
        Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Play")
    }
}
