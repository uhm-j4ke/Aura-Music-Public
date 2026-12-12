package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

internal val LocalClassicInterface = staticCompositionLocalOf { false }

internal fun classicBrowsingLook(cover: PlayerLook?, light: Boolean): PlayerLook {
    val base = if (light) Color(0xFFFAF4EE) else Color(0xFF171514)
    val tones = if (light) listOf(Color(0xFFDDE7D8), Color(0xFFEAE2D5))
        else listOf(Color(0xFF202B21), Color(0xFF23201C))
    return PlayerLook(base, if (light) Color.Black else Color.White, tones.mapIndexed { index, tone ->
        cover?.accents?.getOrNull(index)?.let { lerp(tone, it, .12f) } ?: tone
    })
}

internal fun classicBrowsingTypography(base: Typography): Typography = base.copy(
    headlineLarge = base.headlineLarge.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold),
)

@Composable
internal fun MinimalEntityHeader(title: String, subtitle: String?, artwork: String?) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Artwork(artwork, 96.dp, radius = 12.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium,
                    color = LocalContentColor.current.copy(alpha = .75f))
            }
        }
    }
}
