@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

data class LibraryCard(
    val id: String,
    val title: String,
    val subtitle: String,
    val artwork: String?,
    val liked: Boolean = false,
    val pinned: Boolean = liked || id == OFFLINE_BACKUP_ID,
)

internal data class LibrarySelection(
    val ids: Set<String>,
    val onToggle: (String) -> Unit,
    val onClose: () -> Unit,
    val onPlay: (() -> Unit)?,
    val onDownload: (() -> Unit)?,
    val pinLabel: String,
    val onPin: (() -> Unit)?,
    val onMoveFolder: (() -> Unit)? = null,
)

@Composable
internal fun LibraryCollection(
    cards: List<LibraryCard>,
    section: String,
    query: String,
    state: LazyListState = rememberLazyListState(),
    onSection: (String) -> Unit,
    onQuery: (String) -> Unit,
    onOpen: (String) -> Unit,
    onAdd: () -> Unit,
    onDownloads: (() -> Unit)? = null,
    onSmartPlaylists: (() -> Unit)? = null,
    accountName: String? = null,
    onSettings: (() -> Unit)? = null,
    onAccount: (() -> Unit)? = null,
    playlistView: SpotifyPlaylistView = SpotifyPlaylistView.Grid,
    onPlaylistView: (SpotifyPlaylistView) -> Unit = {},
    sort: LibrarySort = LibrarySort.Recent,
    onSort: (LibrarySort) -> Unit = {},
    selection: LibrarySelection? = null,
    onSelect: ((String?) -> Unit)? = null,
    playlistContent: LazyListScope.() -> Unit = {},
    localContent: LazyListScope.() -> Unit = {},
) {
    val playlists = section == "Playlists"
    val pulse = LocalPulseInterface.current
    val ember = LocalEmberInterface.current
    val grid = playlistView == SpotifyPlaylistView.Grid
    val entrance = if (playlists) rememberListEntrance(playlistView, cards.isNotEmpty()) else null
    val clearance = LocalDockClearance.current
    var toolbarHeight by remember(selection != null) { mutableIntStateOf(0) }
    val toolbarInset = with(LocalDensity.current) { toolbarHeight.toDp() }
    var sortMenu by remember { mutableStateOf(false) }
    val gutter = 20.dp
    val gap = 12.dp
    PulseSectionButtons(section) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wideHeader = maxWidth >= 390.dp
            val columns = when {
                maxWidth >= 760.dp -> 4
                maxWidth >= 560.dp -> 3
                maxWidth >= 300.dp -> 2
                else -> 1
            }
            val coverSize = (maxWidth - gutter * 2 - gap * (columns - 1)) / columns
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = gutter, end = gutter, top = gutter,
                    bottom = 20.dp + clearance + toolbarInset),
            ) {
                item(key = "library-header") {
                    BrowseHeader("Library", accountName) {
                        onAccount?.let { BrowseAction(Icons.Rounded.PersonOutline, "Account", it) }
                        onSettings?.let { BrowseAction(Icons.Rounded.Settings, "Settings", it) }
                        if (pulse && wideHeader && LocalDensity.current.fontScale <= 1.2f)
                            PulseAction("Create", Icons.Rounded.Add, PulseCitron, onAdd)
                        else BrowseAction(Icons.Rounded.Add, "Add to your library", onAdd, primary = true)
                    }
                    val sections = buildList {
                        add("Playlists")
                        add("Local audio")
                        if (onDownloads != null) add("Downloads")
                        if (onSmartPlaylists != null) add("Smart playlists")
                    }
                    if (ember) {
                        ChoiceStrip("Library section", listOf("Playlists", "Local audio"), section, onSelect = onSection)
                        if (onDownloads != null || onSmartPlaylists != null) {
                            ChoiceRow(2, Modifier.padding(vertical = 5.dp)) {
                                onDownloads?.let { open -> BrowseButton("Downloads", open, Modifier.weight(1f),
                                    style = BrowseButtonStyle.Outlined, compact = true) }
                                onSmartPlaylists?.let { open -> BrowseButton("Smart playlists", open, Modifier.weight(1f),
                                    style = BrowseButtonStyle.Outlined, compact = true) }
                            }
                        } else Spacer(Modifier.height(7.dp))
                    } else Box(Modifier.padding(bottom = 7.dp)) {
                        ChoiceStrip("Library section", sections, section, onSelect = { label ->
                            when (label) {
                                "Downloads" -> onDownloads?.invoke()
                                "Smart playlists" -> onSmartPlaylists?.invoke()
                                else -> onSection(label)
                            }
                        }) { label ->
                            when (label) {
                                "Local audio" -> "Local"
                                "Smart playlists" -> "Smart"
                                else -> label
                            }
                        }
                    }
                    BrowseSearchField(query, if (playlists) "Search playlists" else "Search local audio", onQuery)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            if (pulse) BrowseButton(sort.label, { sortMenu = true }, style = BrowseButtonStyle.Tonal, icon = Icons.Rounded.Sort)
                            else TextButton(onClick = { sortMenu = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                                Icon(Icons.Rounded.Sort, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                SingleLineLabel(sort.label)
                            }
                            AuraPopup(sortMenu, onDismissRequest = { sortMenu = false }) {
                                LibrarySort.entries.forEach { option ->
                                    AuraMenuItem(text = { SingleLineLabel(option.label) }, onClick = {
                                        sortMenu = false
                                        onSort(option)
                                    }, trailingIcon = {
                                        if (sort == option) Icon(Icons.Rounded.Check, "Selected")
                                    })
                                }
                            }
                        }
                        if (selection == null) onSelect?.let { start ->
                            BrowseAction(Icons.Rounded.Checklist, "Select items", { start(null) })
                        }
                        if (playlists) BrowseAction(
                            if (grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                            if (grid) "List view" else "Grid view",
                            { onPlaylistView(if (grid) SpotifyPlaylistView.List else SpotifyPlaylistView.Grid) },
                        )
                    }
                }
                if (playlists) {
                    playlistContent()
                    if (cards.isEmpty()) item(key = "empty-playlists") { Text("No playlists found", color = Muted) }
                    if (ember && cards.isNotEmpty()) item(key = "ember-library-heading") {
                        HomeSectionHeading(if (!grid && cards.first().pinned) "Pinned" else "Your playlists")
                    }
                    if (grid) {
                        itemsIndexed(cards.chunked(columns), key = { _, row -> "grid:${row.first().id}" }) { rowIndex, row ->
                            Row(Modifier.padding(bottom = gap), horizontalArrangement = Arrangement.spacedBy(gap)) {
                                row.forEachIndexed { columnIndex, card ->
                                    val slot = rowIndex * columns + columnIndex
                                    LibraryCardItem(card, Modifier.weight(1f).listEntrance(entrance, slot),
                                        coverSize, true, selection, onOpen, onSelect)
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    } else {
                        itemsIndexed(cards, key = { _, card -> "list:${card.id}" }) { slot, card ->
                            Column {
                                if (ember && !card.pinned && cards.getOrNull(slot - 1)?.pinned == true)
                                    HomeSectionHeading("Your playlists")
                                val inset = if (ember) 8.dp else 0.dp
                                val chrome = if (ember) Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(inset) else Modifier
                                LibraryCardItem(card, Modifier.fillMaxWidth().padding(bottom = 6.dp)
                                    .listEntrance(entrance, slot).then(chrome), if (ember) 66.dp else 56.dp,
                                    false, selection, onOpen, onSelect)
                            }
                        }
                    }
                } else {
                    localContent()
                }
            }

            if (selection != null) {
                LibrarySelectionBar(selection, Modifier.align(Alignment.BottomCenter)
                    .padding(start = gutter, end = gutter, bottom = clearance)
                    .onSizeChanged { toolbarHeight = it.height })
            }
        }
    }
}

@Composable
private fun LibraryCardItem(
    card: LibraryCard,
    modifier: Modifier,
    coverSize: Dp,
    grid: Boolean,
    selection: LibrarySelection?,
    onOpen: (String) -> Unit,
    onSelect: ((String?) -> Unit)?,
) {
    val unique = LocalUniqueInterface.current && !LocalSpotifyStyle.current
    val pulse = LocalPulseInterface.current
    val expressive = LocalExpressiveInterface.current
    val checked = selection?.ids?.contains(card.id)
    val shape = RoundedCornerShape(if (unique) 18.dp else 10.dp)
    val content = modifier.clip(shape)
        .then(if (checked == null) Modifier else Modifier.semantics { selected = checked })
        .then(if (checked == true) Modifier.background(LocalContentColor.current.copy(alpha = .13f))
            .border(2.dp, LocalContentColor.current.copy(alpha = .55f), shape) else Modifier)
        .combinedClickable(onClick = {
            if (selection == null) onOpen(card.id) else selection.onToggle(card.id)
        }, onLongClick = onSelect?.let { start ->
            { if (selection == null) start(card.id) else selection.onToggle(card.id) }
        })
    val cover: @Composable () -> Unit = {
        Box {
            if (pulse && card.artwork.isNullOrBlank() && (card.liked || card.id == OFFLINE_BACKUP_ID)) {
                PulsePinnedCover(card.id == OFFLINE_BACKUP_ID, coverSize)
            } else if (unique && card.artwork.isNullOrBlank() && (card.liked || card.id == OFFLINE_BACKUP_ID)) {
                UniquePlaylistPlaceholder(card.id == OFFLINE_BACKUP_ID, coverSize)
            } else if (LocalSpotifyStyle.current || card.liked || card.id == OFFLINE_BACKUP_ID) {
                SpotifyPlaylistCover(card.artwork, coverSize, card.liked, card.id == OFFLINE_BACKUP_ID,
                    radius = if (expressive) 12.dp else 8.dp)
            } else {
                Artwork(card.artwork, coverSize, radius = if (unique) 18.dp else 10.dp)
            }
            if (grid && checked != null) Surface(
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(32.dp))
            }
        }
    }
    if (grid) {
        Column(content) {
            cover()
            LibraryCardText(card, Modifier.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp))
        }
    } else {
        Row(content.heightIn(min = 56.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            cover()
            LibraryCardText(card, Modifier.weight(1f).padding(horizontal = 12.dp))
            if (checked != null) Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(48.dp))
        }
    }
}

@Composable
private fun LibraryCardText(card: LibraryCard, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (card.pinned) {
                Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(14.dp))
                Spacer(Modifier.width(5.dp))
            }
            SingleLineLabel(card.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
        }
        SingleLineLabel(card.subtitle, style = MaterialTheme.typography.bodySmall, color = Muted)
    }
}

@Composable
private fun LibrarySelectionBar(selection: LibrarySelection, modifier: Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 4.dp,
        shadowElevation = 4.dp,
    ) {
        Row(Modifier.padding(start = 4.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            BrowseAction(Icons.Rounded.Close, "Close selection", selection.onClose)
            SingleLineLabel("${selection.ids.size} selected", Modifier.weight(1f).padding(horizontal = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelLarge)
            selection.onPlay?.let { BrowseAction(Icons.Rounded.PlayArrow, "Play selected", it) }
            selection.onDownload?.let { BrowseAction(Icons.Rounded.Download, "Download selected", it) }
            if (selection.onMoveFolder == null) {
                selection.onPin?.let { BrowseAction(Icons.Rounded.PushPin, selection.pinLabel, it) }
            } else {
                var menu by remember { mutableStateOf(false) }
                Box {
                    BrowseAction(Icons.Rounded.MoreVert, "Selected playlist options", { menu = true })
                    AuraPopup(menu, { menu = false }) {
                        AuraMenuItem(text = { Text("Move to folder") }, onClick = { menu = false; selection.onMoveFolder() })
                        selection.onPin?.let { pin ->
                            AuraMenuItem(text = { Text(selection.pinLabel) }, onClick = { menu = false; pin() })
                        }
                    }
                }
            }
        }
    }
}
