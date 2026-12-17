package dev.aura.music.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Track

@Composable
internal fun WidePlaylistHeader(
    title: String, subtitle: String, artwork: String?, count: Int, controls: MixControls,
    play: () -> Unit, shuffle: () -> Unit,
) {
    WideCollectionHeading(title, subtitle, artwork) {
        if (count > 0) {
            BrowseAction(Icons.Rounded.PlayArrow, "Play playlist", play, primary = true)
            BrowseAction(Icons.Rounded.Shuffle, "Shuffle playlist", shuffle)
            if (count > 1) {
                MixToggle(controls.mix.enabled, controls.toggle)
                if (controls.mix.enabled) BrowseAction(Icons.Rounded.Tune, "Edit mix", controls.defaults)
                FlowButton(controls.flow)
            }
        }
    }
    if (count > 1 && controls.paused && controls.mix.enabled)
        Text("Mix is paused by your power settings.", style = MaterialTheme.typography.bodySmall, color = Muted)
}

@Composable
internal fun WideCollectionHeading(
    title: String, subtitle: String, artwork: String?, actions: @Composable RowScope.() -> Unit,
) {
    // Leave one 48dp target on the leading side and three at the end, plus pill padding.
    val frame = if (LocalInlinePlaylistHeader.current) Modifier.padding(start = 64.dp, end = 160.dp) else Modifier
    BoxWithConstraints(frame.fillMaxWidth().padding(vertical = 4.dp)) {
        val actionWidth = maxWidth * .68f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Artwork(artwork, 54.dp, radius = if (LocalSpotifyStyle.current) 5.dp else 15.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                val type = if (LocalInlinePlaylistHeader.current) MaterialTheme.typography.titleMedium
                    else MaterialTheme.typography.titleLarge
                SingleLineLabel(title, style = type, fontWeight = FontWeight.Bold)
                SingleLineLabel(subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            Row(Modifier.widthIn(max = actionWidth).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
                content = actions)
        }
    }
}

// Keep the transition keyed to the playable pair, even when unresolved entries separate them.
@Composable
internal fun PlaylistTrackLine(
    controls: MixControls, songs: List<Pair<String, Track>>, index: Int, showLinks: Boolean,
    song: @Composable () -> Unit,
) {
    if (showLinks && controls.mix.enabled && index in 0 until songs.lastIndex && widePlaylist()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { song() }
            controls.Link(songs, index)
        }
    } else {
        song()
        if (showLinks) controls.Link(songs, index)
    }
}
