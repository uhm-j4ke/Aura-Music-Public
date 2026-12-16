package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.provider.CatalogueItem
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.round
import kotlin.math.sqrt

internal val LocalFlatHomeRows = staticCompositionLocalOf { false }

@Composable
internal fun homeActionInk(): Color = when {
    LocalEmberInterface.current -> MaterialTheme.colorScheme.primary
    LocalSpotifyStyle.current -> if (LocalContentColor.current.luminance() > .5f) spotifyAccent() else spotifyLightColors.plum
    LocalPulseInterface.current || LocalClassicInterface.current ->
        if (LocalContentColor.current.luminance() > .5f) Color(0xFFFFAA9D) else Color(0xFFA3352A)
    else -> LocalContentColor.current
}

internal fun Playlist.homeItem() = CatalogueItem(id, title, "Playlist", artwork, "Playlists")
internal fun Track.homeItem() = CatalogueItem(id, title, artist, artwork, "Songs", track = this)

@Composable
internal fun HomeRule() {
    HorizontalDivider(Modifier.padding(top = 14.dp), color = LocalContentColor.current.copy(.16f))
}

@Composable
internal fun HomeCoverShelf(
    items: List<CatalogueItem>,
    onOpen: (CatalogueItem) -> Unit,
    rounded: Dp,
    entrance: ListEntrance? = null,
    firstSlot: Int = 0,
) {
    val cover = 128.dp * LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(items, key = { _, entry -> "${entry.kind}:${entry.id}" }) { index, entry ->
            Column(Modifier.width(cover).scrollEntrance(entry.id).listEntrance(entrance, firstSlot + index)
                .clip(RoundedCornerShape(rounded)).styledClickable { onOpen(entry) }) {
                Artwork(entry.artwork, cover, radius = rounded)
                HomeCardText(entry.title, entry.subtitle, Modifier.padding(top = 7.dp, bottom = 4.dp), song = entry.kind == "Songs")
            }
        }
    }
}

@Composable
internal fun SpotifyHomeShortcuts(
    recent: List<Track>,
    playlists: List<Playlist>,
    onPlay: (Track) -> Unit,
    onPlaylist: (Playlist) -> Unit,
    entrance: ListEntrance? = null,
) {
    val shortcuts = remember(recent, playlists) {
        (recent.take(4).map { it.homeItem() } + playlists.take(6).map { it.homeItem() }).take(6)
    }
    val ink = LocalContentColor.current
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        // Leave enough space for both the artist and title beside the fixed-size cover.
        val minCard = 68.dp + 96.dp * LocalDensity.current.fontScale
        val columns = if (maxWidth >= minCard * 2 + 8.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shortcuts.chunked(columns).forEachIndexed { rowIndex, group ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEachIndexed { columnIndex, entry ->
                        Row(
                            Modifier.weight(1f).heightIn(min = 56.dp)
                                .scrollEntrance(entry.id).listEntrance(entrance, rowIndex * columns + columnIndex)
                                .clip(RoundedCornerShape(8.dp)).background(ink.copy(.085f))
                                .styledClickable {
                                    val track = entry.track
                                    if (track != null) onPlay(track)
                                    else playlists.firstOrNull { it.id == entry.id }?.let(onPlaylist)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Artwork(entry.artwork, 52.dp, radius = 5.dp)
                            HomeCardText(entry.title, entry.subtitle, Modifier.weight(1f).padding(horizontal = 8.dp),
                                song = entry.track != null)
                        }
                    }
                    if (group.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun HomeMixRow(tracks: List<Track>, loading: Boolean, play: () -> Unit, refresh: () -> Unit, classic: Boolean) {
    val ink = LocalContentColor.current
    val accent = homeActionInk()
    val first = tracks.firstOrNull()
    val artwork = tracks.firstOrNull { !it.artwork.isNullOrBlank() }?.artwork
    val label = if (first == null) "Refresh mix" else "Play mix"
    val action = if (first == null) refresh else play
    val surface = if (classic) Modifier else Modifier.clip(RoundedCornerShape(9.dp)).background(ink.copy(.075f)).padding(8.dp)
    Row(Modifier.fillMaxWidth().then(surface), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Artwork(artwork, if (classic) 105.dp else 62.dp, radius = 9.dp)
        Column(Modifier.weight(1f)) {
            if (first == null) SingleLineLabel("Build your mix", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            else SongTitle("Inspired by ${first.title}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(if (tracks.isEmpty()) "Listen to songs you enjoy to start a mix." else "From favourites and new finds.",
                style = MaterialTheme.typography.bodySmall, color = ink.copy(.77f))
            if (classic && !loading) TextButton(onClick = action,
                colors = ButtonDefaults.textButtonColors(contentColor = accent), contentPadding = PaddingValues(end = 8.dp)) {
                Icon(if (first == null) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow, null, Modifier.size(19.dp))
                Spacer(Modifier.width(5.dp))
                SingleLineLabel(label, fontWeight = FontWeight.Bold)
            }
        }
        if (loading && tracks.isEmpty()) CircularProgressIndicator(Modifier.size(23.dp), color = accent, strokeWidth = 2.dp)
        else if (!classic) SpotifyIconAction(if (first == null) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
            label, action, size = 48.dp, tint = Color.Black, container = spotifyAccent())
    }
}

internal val PulseArtBloom: Shape = GenericShape { size, _ ->
    for (node in 0..144) {
        val turn = node / 144.0
        val petals = turn * 12
        val offset = (petals - round(petals)) * PI / 6
        val center = .36
        val petalRadius = .135
        val lateral = center * sin(offset)
        val radius = center * cos(offset) + sqrt(petalRadius * petalRadius - lateral * lateral)
        val angle = turn * 2 * PI - PI / 2
        val x = size.width * (.5 + radius * cos(angle)).toFloat()
        val y = size.height * (.5 + radius * sin(angle)).toFloat()
        if (node == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private val PulseArtArch = RoundedCornerShape(topStart = 70.dp, topEnd = 65.dp, bottomEnd = 18.dp, bottomStart = 18.dp)
private val PulseArtCapsule = RoundedCornerShape(topStart = 58.dp, topEnd = 27.dp, bottomEnd = 62.dp, bottomStart = 26.dp)

@Composable
internal fun PulseHomeMix(
    queue: List<Track>, loading: Boolean, play: (List<Track>) -> Unit, refresh: () -> Unit,
    entrance: ListEntrance? = null,
) {
    val ink = LocalContentColor.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale
        val wide = maxWidth >= 340.dp && maxWidth / scale >= 246.dp
        val headingSize = if (wide) 72.sp else 53.sp
        val buttonSize = if (wide) 96.dp else 72.dp
        val singleColumn = maxWidth / scale < 300.dp
        val mosaicHeight = minOf(maxWidth * .75f, 310.dp)
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your\nMix", Modifier.weight(1f).semantics { heading() }, fontSize = headingSize,
                    lineHeight = headingSize * .86f, letterSpacing = (-2).sp, fontWeight = FontWeight.Black)
                PulseIconButton(if (queue.isEmpty()) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                    if (queue.isEmpty()) "Refresh mix" else "Play mix",
                    { if (queue.isEmpty()) refresh() else play(queue) }, Modifier.size(buttonSize),
                    container = PulseCitron, ink = Color.Black, size = 29.dp, corner = buttonSize / 2,
                    loading = loading && queue.isEmpty())
            }
            if (queue.isEmpty()) Text("Play some music to start your mix.",
                style = MaterialTheme.typography.bodyMedium, color = ink.copy(.86f))
            if (queue.isNotEmpty()) {
                val tracks = remember(queue) { queue.distinctBy { it.id }.take(3) }
                val playTrack: (Track) -> Unit = { track ->
                    val index = queue.indexOfFirst { it.id == track.id }
                    if (index >= 0) play(queue.drop(index) + queue.take(index))
                }
                if (singleColumn) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tracks.forEachIndexed { index, track ->
                            PulsePictureCard(track, Modifier.fillMaxWidth().height(76.dp * scale.coerceIn(1f, 1.4f))
                                .scrollEntrance(track.id).listEntrance(entrance, index), RoundedCornerShape(20.dp),
                                when (index) { 0 -> PulseCoral; 1 -> PulsePeriwinkle; else -> PulsePeach },
                                { playTrack(track) }, null)
                        }
                    }
                } else Row(Modifier.fillMaxWidth().height(mosaicHeight).padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val first = tracks.first()
                    PulsePictureCard(first, Modifier.weight(1.55f).fillMaxHeight().scrollEntrance(first.id).listEntrance(entrance, 0), PulseArtBloom,
                        PulseCoral, { playTrack(first) }, null)
                    if (tracks.size > 1) Column(Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tracks.drop(1).forEachIndexed { index, track ->
                            PulsePictureCard(track, Modifier.weight(1f).fillMaxWidth().scrollEntrance(track.id).listEntrance(entrance, index + 1),
                                if (index == 0) PulseArtArch else PulseArtCapsule,
                                if (index == 0) PulsePeriwinkle else PulsePeach, { playTrack(track) }, null)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PulseRecentCards(
    recent: List<Track>, play: (Track) -> Unit, menu: (Track) -> Unit, entrance: ListEntrance? = null,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
        val columns = if (maxWidth / scale >= 300.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            recent.chunked(columns).forEachIndexed { row, group ->
                Row(Modifier.fillMaxWidth().height(83.dp * scale.coerceAtMost(1.4f)),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEachIndexed { column, track ->
                        val index = row * columns + column
                        PulsePictureCard(track, Modifier.weight(1f).fillMaxHeight().scrollEntrance(track.id).listEntrance(entrance, index),
                            RoundedCornerShape(16.dp), if (index == 0) PulseCoral else PulseCitron,
                            { play(track) }, { menu(track) }, tinted = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsePictureCard(
    track: Track, modifier: Modifier, shape: Shape, tone: Color, onPlay: () -> Unit, onMenu: (() -> Unit)?,
    tinted: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val hasArt = !track.artwork.isNullOrBlank()
    val ink = if (hasArt && !tinted) Color.White else Color.Black
    BoxWithConstraints(modifier.expressivePressMotion(interaction).clip(shape).background(tone)
        .combinedClickable(interactionSource = interaction, indication = ripple(), role = Role.Button,
            onClickLabel = "Play ${track.title}", onLongClickLabel = "Song options", onLongClick = onMenu, onClick = onPlay),
        contentAlignment = Alignment.BottomStart) {
        if (hasArt) {
            Artwork(track.artwork, maxOf(maxWidth, maxHeight), Modifier.matchParentSize(), radius = 0.dp)
            if (tinted) Box(Modifier.matchParentSize().background(tone.copy(.73f)))
            else {
                // Keep both lines readable on pale covers, including the short, wide cards at large font sizes.
                val titleStart = if (maxWidth > maxHeight * 2) .28f else .54f
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, titleStart to Color.Black.copy(.62f), 1f to Color(0xE60C0611))))
            }
        }
        val inset = if (shape == PulseArtBloom) maxWidth * .24f else 12.dp
        val baseline = if (shape == PulseArtBloom) maxHeight * .18f else 10.dp
        Row(Modifier.fillMaxWidth().padding(start = inset, end = inset, bottom = baseline),
            verticalAlignment = Alignment.CenterVertically) {
            HomeCardText(track.title, track.artist, Modifier.weight(1f), ink, song = true)
            if (tinted) {
                Spacer(Modifier.width(5.dp))
                Box(Modifier.size(26.dp).background(Color.White.copy(.54f), androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = Alignment.Center) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(16.dp), tint = ink) }
            }
        }
    }
}

@Composable
private fun HomeCardText(title: String, subtitle: String, modifier: Modifier, ink: Color = LocalContentColor.current, song: Boolean = false) {
    Column(modifier) {
        val titleStyle = MaterialTheme.typography.labelLarge
        if (song) SongTitle(title, color = ink, style = titleStyle, fontWeight = FontWeight.Bold)
        else SingleLineLabel(title, color = ink, style = titleStyle, fontWeight = FontWeight.Bold)
        if (subtitle.isNotBlank()) SingleLineLabel(subtitle, style = MaterialTheme.typography.bodySmall, color = ink.copy(.83f))
    }
}
