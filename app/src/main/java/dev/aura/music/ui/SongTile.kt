package dev.aura.music.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

internal val LocalSongOutlinePreference = staticCompositionLocalOf<Boolean?> { null }

internal fun songOutlineKey(style: InterfaceStyle): String = "songOutlines:${style.label}"

internal fun songOutlinePreference(prefs: Map<String, String>, style: InterfaceStyle): Boolean =
    prefs[songOutlineKey(style)]?.toBooleanStrictOrNull() ?: (style != InterfaceStyle.Spotify && style != InterfaceStyle.Ember)

@Composable
internal fun SongTile(artwork: String?, modifier: Modifier, selected: Boolean, content: @Composable () -> Unit) {
    val preference = if (LocalSimpleInterface.current) false else LocalSongOutlinePreference.current
    if (preference == null && LocalFlatHomeRows.current && !selected) {
        Box(modifier) { content() }
        return
    }
    val ember = LocalEmberInterface.current
    val spotify = LocalSpotifyStyle.current
    if (preference == false || (preference == null && (spotify || ember))) {
        val shape = RoundedCornerShape(8.dp)
        val selection = if (selected) {
            val tint = if (spotify) spotifyAccent() else MaterialTheme.colorScheme.primary
            modifier.clip(shape).background(tint.copy(alpha = .18f))
        } else modifier
        Box(selection) {
            content()
        }
        return
    }

    val ink = LocalContentColor.current
    val light = ink.luminance() < .5f
    val pulse = LocalPulseInterface.current
    val unique = LocalUniqueInterface.current
    val expressive = LocalExpressiveInterface.current && !unique
    val shape = when {
        pulse -> RoundedCornerShape(25.dp)
        unique -> RoundedCornerShape(22.dp)
        expressive -> RoundedCornerShape(topStart = 24.dp, topEnd = 14.dp, bottomEnd = 24.dp, bottomStart = 14.dp)
        else -> RoundedCornerShape(12.dp)
    }
    val neutral = if (light) Color(0xFFF0F0ED) else Color(0xFF262729)
    val base = when {
        pulse -> if (light) Color(0xFFF5E4F7) else Color(0xFF322439)
        ember || spotify -> MaterialTheme.colorScheme.surfaceContainer
        unique -> lerp(neutral, if (light) Color(0xFFEFE8F4) else Color(0xFF322B3D), .4f)
        expressive -> lerp(neutral, if (light) Color(0xFFEBEDF5) else Color(0xFF292E3B), .4f)
        else -> neutral
    }
    val accent = when {
        pulse -> PulseViolet
        ember -> MaterialTheme.colorScheme.primary
        spotify -> spotifyAccent()
        unique -> uniqueColors().plum
        expressive -> expressiveAccent()
        else -> ink
    }
    val source = downloadedArtwork(artwork?.takeIf(String::isNotBlank))
    val cached = source?.let(::cachedCoverAccents)?.takeIf(List<Color>::isNotEmpty)
    val softened = rememberSoftenedCover(if (cached == null) source else null)
    val samples = cached ?: remember(softened) { softened?.let(::sampleSoftenedCover) }
    val strength = when {
        pulse -> if (light) .70f else .55f
        unique -> .68f
        expressive -> .75f
        else -> .35f
    }
    val fill = remember(samples, base, light, strength, selected, accent) {
        val backdrop = if (selected) lerp(base, accent, if (light) .10f else .17f) else base
        val colors = samples.orEmpty().map { songTileTone(it, backdrop, light, strength) }
        Brush.linearGradient(if (colors.isEmpty()) listOf(backdrop, backdrop) else colors + backdrop)
    }
    val edge = when {
        selected -> accent.copy(alpha = .65f)
        unique -> Color.White.copy(alpha = if (light) .65f else .13f)
        expressive -> accent.copy(alpha = if (light) .18f else .22f)
        else -> ink.copy(alpha = .07f)
    }
    Box(modifier.fillMaxWidth().padding(vertical = 3.dp).clip(shape)
        .background(fill).border(1.dp, edge, shape)) {
        content()
    }
}

private fun sampleSoftenedCover(bitmap: Bitmap): List<Color> = listOf(
    Color(bitmap.getPixel(bitmap.width / 5, bitmap.height / 4)),
    Color(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)),
    Color(bitmap.getPixel(bitmap.width * 4 / 5, bitmap.height * 3 / 4)),
)

internal fun songTileTone(sample: Color, neutral: Color, light: Boolean, strength: Float): Color =
    lerp(neutral, contrastSafeArtworkTone(sample, if (light) Color.Black else Color.White), strength)
