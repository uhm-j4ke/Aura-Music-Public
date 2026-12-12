package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*

internal const val SPOTIFY_PLAYLIST_VIEW = "spotifyPlaylistView"
internal const val CLASSIC_PLAYLIST_VIEW = "classicPlaylistView"
internal const val EXPRESSIVE_PLAYLIST_VIEW = "expressivePlaylistView"
internal const val UNIQUE_PLAYLIST_VIEW = "uniquePlaylistView"

internal fun libraryViewPreference(style: InterfaceStyle): String = when (style) {
    InterfaceStyle.Pulse -> "pulsePlaylistView"
    InterfaceStyle.Classic -> CLASSIC_PLAYLIST_VIEW
    InterfaceStyle.Expressive -> EXPRESSIVE_PLAYLIST_VIEW
    InterfaceStyle.Unique -> UNIQUE_PLAYLIST_VIEW
    InterfaceStyle.Spotify -> SPOTIFY_PLAYLIST_VIEW
    InterfaceStyle.Ember -> "emberPlaylistView"
}

internal enum class SpotifyPlaylistView {
    Grid, List;

    companion object {
        fun from(value: String?): SpotifyPlaylistView = entries.firstOrNull { it.name == value } ?: Grid
    }
}

@Composable
internal fun SpotifyPlaylistCover(artwork: String?, size: Dp, liked: Boolean, offline: Boolean = false, radius: Dp = 8.dp) {
    if (!artwork.isNullOrBlank()) {
        Artwork(artwork, size, radius = radius)
        return
    }
    val ink = LocalContentColor.current
    val light = ink == Color.Black
    val palette = if (light) spotifyLightColors else spotifyDarkColors
    val colors = when {
        liked -> listOf(palette.plum, palette.blue)
        offline -> listOf(palette.lilac, palette.glass)
        else -> listOf(palette.peach, palette.glass)
    }
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center) {
        Icon(when {
            liked -> Icons.Rounded.Favorite
            offline -> Icons.Rounded.OfflinePin
            else -> Icons.AutoMirrored.Rounded.PlaylistPlay
        }, contentDescription = null, modifier = Modifier.size((size * .36f).coerceIn(20.dp, 48.dp)),
            tint = if (liked) Color(0xFF182519) else ink)
    }
}
