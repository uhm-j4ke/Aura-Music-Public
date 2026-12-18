package dev.aura.music.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.luminance
import dev.aura.music.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal enum class AppBackground(val label: String, val wallpaper: Int? = null) {
    Solid("Style colour"), ArtworkBlur("Blurred artwork"), Black("Solid black"),
    Drift("Drift", R.drawable.prism_drift),
    Halo("Halo", R.drawable.prism_halo),
    Aurora("Aurora", R.drawable.prism_aurora),
    Flare("Flare", R.drawable.prism_flare);
}
internal val LocalBrowsingBackground = staticCompositionLocalOf { AppBackground.Solid }

internal fun appBackgroundKey(style: InterfaceStyle): String = "appBackground:${style.label}"

internal fun appBackground(
    prefs: Map<String, String>,
    style: InterfaceStyle = InterfaceStyle.from(prefs["interfaceStyle"]),
): AppBackground = if (prefs[SOLID_BLACK_BACKGROUND] == "true") AppBackground.Black
    else AppBackground.entries.firstOrNull { it != AppBackground.Black && it.name == prefs[appBackgroundKey(style)] }
    ?: if (style == InterfaceStyle.Spotify) legacySpotifyAppBackground(prefs["spotifyLiveBlur"]) else AppBackground.Solid

internal fun legacySpotifyAppBackground(liveBlur: String?): AppBackground =
    if (liveBlur == "true") AppBackground.ArtworkBlur else AppBackground.Solid

internal fun appBackgroundSettings(style: InterfaceStyle, choice: AppBackground): Map<String, String> =
    if (choice == AppBackground.Black) mapOf(SOLID_BLACK_BACKGROUND to "true")
    else mapOf(SOLID_BLACK_BACKGROUND to "false", appBackgroundKey(style) to choice.name)

internal fun usesLightTheme(prefs: Map<String, String>, style: InterfaceStyle = InterfaceStyle.from(prefs["interfaceStyle"])) =
    when (prefs["theme"]) {
        "Light" -> true
        "Dark" -> false
        else -> style != InterfaceStyle.Spotify && style != InterfaceStyle.Ember
    }

internal fun appInterfaceLook(style: InterfaceStyle, cover: PlayerLook?, light: Boolean, solidBlack: Boolean): PlayerLook {
    if (solidBlack) return solidBlackLook
    return when (style) {
        InterfaceStyle.Classic -> classicBrowsingLook(cover, light)
        InterfaceStyle.Pulse -> pulseLook(cover, light)
        InterfaceStyle.Spotify -> spotifyLook(cover, light).copy(background = if (light) Color(0xFFF3F5EE) else Color(0xFF131415))
        InterfaceStyle.Ember -> emberLook(cover, light)
        InterfaceStyle.Expressive -> expressiveBrowsingLook(cover, light)
        InterfaceStyle.Unique -> uniqueBrowsingLook(cover, light)
    }
}

@Composable
internal fun AppBackgroundSurface(
    look: PlayerLook, mode: AppBackground, artwork: String?, motion: Boolean, solidBlack: Boolean, strong: Boolean = false,
) {
    if (LocalBrowseColour.current == null && !solidBlack && mode.wallpaper != null) {
        // Soft-focus assets need no blur pass. Let the same composition fill wide windows.
        val dark = look.foreground.luminance() > .5f
        val veil = if (dark) Color.Black.copy(if (strong) .56f else .40f)
            else Color.White.copy(if (strong) .78f else .67f)
        Box(Modifier.fillMaxSize()) {
            Image(painterResource(mode.wallpaper), null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
            Box(Modifier.matchParentSize().background(veil))
        }
    } else if (LocalBrowseColour.current != null || solidBlack || mode != AppBackground.ArtworkBlur || artwork.isNullOrBlank()) {
        Box(Modifier.fillMaxSize().background(look.background))
    } else {
        SpotifyLiveBackdrop(look, artwork, motion,
            blurRadius = if (strong) 68.dp else 54.dp, extraScrim = if (strong) .19f else .13f)
    }
}
