package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track
import dev.aura.music.provider.CatalogueItem

/** Keep Home at four columns. Library uses the space opposite its rail for another cover. */
internal class LandscapeShelves(width: Dp, fontScale: Float, rail: Dp = 0.dp, tablet: Boolean = false) {
    private val library = rail > 0.dp
    private val edge = if (tablet) (width * .03f).coerceIn(20.dp, 52.dp)
        else if (library) 12.dp else maxOf((width - (width * .78f).coerceIn(640.dp, 960.dp)) / 2, 12.dp)
    val gutter = maxOf(edge, rail)
    val endGutter = if (tablet || library) edge else (width - gutter - 456.dp).coerceIn(12.dp, gutter)
    private val body = (width - gutter - endGutter).coerceAtLeast(0.dp)
    val gap = when {
        tablet -> (width * .014f).coerceIn(12.dp, 20.dp)
        width >= 680.dp -> 14.dp
        else -> 10.dp
    }
    private val scale = fontScale.coerceAtLeast(1f)
    private val minCover = if (tablet) 104.dp + width * .032f + 84.dp * (scale - 1f)
        else 104.dp * scale
    val columns = ((body + gap) / (minCover + gap)).toInt().coerceIn(2, if (tablet) 10 else if (library) 5 else 4)
    val cover = (body - gap * (columns - 1)).coerceAtLeast(0.dp) / columns
    val top = if (tablet) 12.dp else 4.dp
}

@Composable
internal fun LandscapeShelfHeader(
    title: String, leading: @Composable RowScope.() -> Unit, trailing: @Composable RowScope.() -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, content = leading)
        SingleLineLabel(title, Modifier.widthIn(max = 170.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically,
            content = trailing)
    }
}

@Composable
internal fun HomeViewport(
    state: LazyListState, inset: Dp,
    content: LazyListScope.(LandscapeShelves?) -> Unit,
) {
    if (!LocalLandscapeBrowse.current) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = browsingPadding(inset)) { content(null) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val grid = LandscapeShelves(maxWidth, LocalDensity.current.fontScale, tablet = LocalTabletBrowse.current)
        LazyColumn(Modifier.fillMaxSize(), state = state,
            contentPadding = PaddingValues(start = grid.gutter, end = grid.endGutter, top = grid.top,
                bottom = LocalDockClearance.current + 16.dp)) { content(grid) }
    }
}

@Composable
internal fun LandscapeHomeHeader(
    onAccount: () -> Unit, onSettings: () -> Unit, onCustomise: (() -> Unit)? = null,
    recent: (() -> Unit)? = null, filters: List<String> = emptyList(), selected: String = "",
    onFilter: (String) -> Unit = {},
) {
    LandscapeShelfHeader("Home", leading = {
        val photo = LocalAuraProfile.current.photo
        if (photo != null) IconButton(onAccount, Modifier.semantics { contentDescription = "Account" }) {
            AuraAvatar(photo, Modifier.size(34.dp))
        }
        else BrowseAction(Icons.Rounded.PersonOutline, "Account", onAccount)
        recent?.let { BrowseAction(Icons.Rounded.History, "All recently played songs", it) }
    }, trailing = {
        if (filters.isNotEmpty()) {
            var expanded by remember { mutableStateOf(false) }
            Box {
                BrowseAction(Icons.Rounded.FilterList, "Filter Home, $selected", { expanded = true }, primary = selected != filters.first())
                AuraPopup(expanded, { expanded = false }) {
                    filters.forEach { name ->
                        AuraMenuItem({ Text(name) }, { expanded = false; onFilter(name) },
                            trailingIcon = { if (name == selected) Icon(Icons.Rounded.Check, "Selected") })
                    }
                }
            }
        }
        onCustomise?.let { BrowseAction(Icons.Rounded.Tune, "Customise Home", it) }
        BrowseAction(Icons.Rounded.Settings, "Settings", onSettings)
    })
}

internal val landscapeCoverShade = Brush.verticalGradient(
    0f to Color.Transparent, .30f to Color.Black.copy(.04f), .58f to Color.Black.copy(.62f),
    1f to Color.Black.copy(.88f),
)

internal fun LazyListScope.homeCoverRows(
    key: String, grid: LandscapeShelves, entries: List<CatalogueItem>, onOpen: (CatalogueItem) -> Unit,
    onMenu: (Track) -> Unit, entrance: ListEntrance? = null,
) {
    itemsIndexed(entries.chunked(grid.columns), key = { _, row -> "$key:${row.first().kind}:${row.first().id}" }) { index, row ->
        Row(Modifier.fillMaxWidth().padding(bottom = grid.gap), horizontalArrangement = Arrangement.spacedBy(grid.gap)) {
            row.forEachIndexed { column, entry ->
                val song = entry.track
                val menu = song?.let { { onMenu(it) } }
                val shape = RoundedCornerShape(when {
                    LocalPulseInterface.current -> 22.dp
                    LocalEmberInterface.current -> 16.dp
                    LocalSpotifyStyle.current -> 6.dp
                    else -> 10.dp
                })
                Box(Modifier.weight(1f).aspectRatio(1f)
                    .scrollEntrance("$key:${entry.id}").listEntrance(entrance, index * grid.columns + column)
                    .clip(shape).combinedClickable(role = Role.Button, onClick = { onOpen(entry) },
                        onLongClickLabel = if (song == null) null else "Song options", onLongClick = menu)) {
                    Artwork(entry.artwork, grid.cover, Modifier.matchParentSize(), radius = 0.dp)
                    Box(Modifier.matchParentSize().background(landscapeCoverShade))
                    Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp)) {
                        SingleLineLabel(entry.title, style = MaterialTheme.typography.labelLarge, color = Color.White,
                            fontWeight = if (LocalPulseInterface.current) FontWeight.ExtraBold else FontWeight.Bold)
                        if (entry.subtitle.isNotBlank()) SingleLineLabel(entry.subtitle,
                            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(.87f))
                    }
                    if (menu != null) IconButton(menu, Modifier.align(Alignment.TopEnd).size(48.dp)) {
                        Icon(Icons.Rounded.MoreHoriz, "More options for ${entry.title}",
                            Modifier.size(28.dp).background(Color.Black.copy(.59f), CircleShape).padding(4.dp), tint = Color.White)
                    }
                }
            }
            repeat(grid.columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}
