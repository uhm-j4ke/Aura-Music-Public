package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Track

internal val LocalEmberInterface = staticCompositionLocalOf { false }
internal val EmberOrange = Color(0xFFFF812D)
private val EmberEspresso = Color(0xFF181114)
private val EmberCream = Color(0xFFFFF4EA)
private val EmberText = Color(0xFF25171B)
private val EmberRust = Color(0xFF9D350F)

internal fun emberLook(cover: PlayerLook?, light: Boolean): PlayerLook {
    val base = if (light) EmberCream else EmberEspresso
    val tones = if (light) listOf(Color(0xFFFAD7BC), Color(0xFFF0CED3), Color(0xFFFADFD0))
        else listOf(Color(0xFF62311E), Color(0xFF442738), Color(0xFF382021))
    val accents = tones.mapIndexed { index, tone ->
        cover?.accents?.getOrNull(index)?.let { lerp(tone, it, if (light) .16f else .23f) } ?: tone
    }
    return PlayerLook(base, if (light) Color.Black else Color.White, accents)
}

internal fun emberColorScheme(look: PlayerLook): ColorScheme {
    val light = look.foreground == Color.Black
    val base = if (light) lightColorScheme() else darkColorScheme()
    val ink = if (light) EmberText else EmberCream
    val accent = if (light) EmberRust else EmberOrange
    return base.copy(
        primary = accent, onPrimary = if (light) Color.White else EmberEspresso,
        primaryContainer = if (light) Color(0xFFFFDCC4) else Color(0xFF593020),
        onPrimaryContainer = ink,
        secondary = if (light) Color(0xFF794634) else Color(0xFFF2AC8F),
        secondaryContainer = if (light) Color(0xFFF4DBCF) else Color(0xFF392728),
        onSecondaryContainer = ink,
        tertiary = if (light) EmberRust else Color(0xFFFFAE78),
        background = look.background, onBackground = ink,
        surface = look.background, onSurface = ink,
        surfaceContainerLow = lerp(look.background, ink, .055f),
        surfaceContainer = lerp(look.background, ink, .085f),
        surfaceContainerHigh = lerp(look.background, ink, .12f),
        onSurfaceVariant = lerp(look.background, ink, .75f),
        outline = lerp(look.background, ink, .47f),
        outlineVariant = lerp(look.background, ink, .20f),
    )
}

@Composable
internal fun EmberHomeFeature(songs: List<Track>, loading: Boolean, onPlay: () -> Unit, onRetry: () -> Unit) {
    val artwork = songs.firstOrNull { !it.artwork.isNullOrBlank() }?.artwork
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 192.dp).clip(shape)
        .background(MaterialTheme.colorScheme.primaryContainer)) {
        if (artwork != null) {
            Artwork(artwork, maxWidth, Modifier.matchParentSize(), shape = shape)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEB181114)))))
        }
        val ink = if (artwork != null) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp).heightIn(min = 52.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Your mix", Modifier.semantics { heading() }, color = ink,
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                if (loading) Text("Finding songs…", color = ink, style = MaterialTheme.typography.bodySmall)
                else if (songs.isEmpty()) Text("Play some music to start your mix.", color = ink,
                    style = MaterialTheme.typography.bodySmall)
            }
            if (!loading) FilledIconButton(if (songs.isEmpty()) onRetry else onPlay, Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = EmberOrange, contentColor = EmberEspresso)) {
                Icon(if (songs.isEmpty()) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                    if (songs.isEmpty()) "Refresh mix" else "Play your mix")
            }
        }
    }
}
