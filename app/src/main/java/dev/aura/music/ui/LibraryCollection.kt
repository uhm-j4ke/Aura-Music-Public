@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.aura.music.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
    val simple = LocalSimpleInterface.current
    val ember = LocalEmberInterface.current
    val grid = !simple && playlistView == SpotifyPlaylistView.Grid
    val entrance = if (playlists) rememberListEntrance(playlistView, cards.isNotEmpty()) else null
    val clearance = LocalDockClearance.current
    var toolbarHeight by remember(selection != null) { mutableIntStateOf(0) }
    val toolbarInset = with(LocalDensity.current) { toolbarHeight.toDp() }
    var sortMenu by remember { mutableStateOf(false) }
    val gutter = pageInset()
    var searching by rememberSaveable(section) { mutableStateOf(false) }
    val searchVisible = searching || query.isNotEmpty()
    val searchFocus = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    var focusOnOpen by remember(section) { mutableStateOf(false) }
    fun closeSearch() {
        focus.clearFocus()
        focusOnOpen = false
        searching = false
        onQuery("")
        state.requestScrollToItem(0)
    }
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = LocalNavigationActive.current && selection == null && searchVisible, onBack = ::closeSearch)
    }
    val gap = 12.dp
    PulseSectionButtons(section) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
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
                    BrowseHeader(if (selection == null) "Library" else section) {
                        BrowseAction(if (searchVisible) Icons.Rounded.Close else Icons.Rounded.Search,
                            if (searchVisible) "Close search" else "Search library", {
                                if (searchVisible) closeSearch() else {
                                    searching = true
                                    focusOnOpen = true
                                    state.requestScrollToItem(0)
                                }
                            })
                        // Keep search available so the selection can span multiple queries.
                        if (selection != null) return@BrowseHeader
                        BrowseAction(Icons.Rounded.Add, "Add to your library", onAdd, primary = true)
                        Box {
                            BrowseAction(Icons.Rounded.MoreVert, "Library options", { sortMenu = true })
                            AuraPopup(sortMenu, onDismissRequest = { sortMenu = false }) {
                                fun runAction(action: () -> Unit) { sortMenu = false; action() }
                                if (simple) onDownloads?.let { open ->
                                    AuraMenuItem(text = { Text("Downloads") }, onClick = { runAction(open) })
                                }
                                if (!simple) {
                                    onSmartPlaylists?.let { open ->
                                        AuraMenuItem(text = { Text("Smart playlists") }, onClick = { runAction(open) })
                                    }
                                    onSelect?.let { start ->
                                        AuraMenuItem(text = { Text("Select items") }, onClick = { runAction { start(null) } })
                                    }
                                    if (playlists) AuraMenuItem(text = { Text(if (grid) "List view" else "Grid view") },
                                        onClick = { runAction { onPlaylistView(if (grid) SpotifyPlaylistView.List else SpotifyPlaylistView.Grid) } })
                                    HorizontalDivider()
                                    LibrarySort.entries.forEach { option ->
                                        AuraMenuItem(text = { Text(option.label) }, onClick = { runAction { onSort(option) } },
                                            trailingIcon = { if (sort == option) Icon(Icons.Rounded.Check, "Selected") })
                                    }
                                    HorizontalDivider()
                                }
                                onAccount?.let { open ->
                                    AuraMenuItem(text = { SingleLineLabel(accountName?.ifBlank { "Account" } ?: "Account") },
                                        onClick = { runAction(open) })
                                }
                                onSettings?.let { open -> AuraMenuItem(text = { Text("Settings") }, onClick = { runAction(open) }) }
                            }
                        }
                    }
                    if (searchVisible) {
                        BrowseSearchField(query, if (playlists) "Search playlists" else "Search local audio", {
                            searching = true
                            onQuery(it)
                            state.requestScrollToItem(0)
                        }, Modifier.focusRequester(searchFocus).padding(bottom = 10.dp))
                        // Restoring the header after scrolling must not open the keyboard again.
                        if (focusOnOpen) LaunchedEffect(Unit) {
                            searchFocus.requestFocus()
                            focusOnOpen = false
                        }
                    }
                    // Switching sections would discard all selected items.
                    if (selection != null) return@item
                    val sections = listOfNotNull("Playlists", "Local audio", "Downloads".takeIf { !simple && onDownloads != null })
                    Box(Modifier.padding(bottom = 12.dp)) {
                        ChoiceStrip("Library section", sections, section, onSelect = { label ->
                            if (label == "Downloads") onDownloads?.invoke() else onSection(label)
                        })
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
                                    LibraryCardItem(card, Modifier.weight(1f).scrollEntrance(card.id).listEntrance(entrance, slot),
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
                                    .scrollEntrance(card.id).listEntrance(entrance, slot).then(chrome), if (ember) 66.dp else 56.dp,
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
    val ember = LocalEmberInterface.current
    val classic = LocalClassicInterface.current
    val spotify = LocalSpotifyStyle.current
    val shape = RoundedCornerShape(when {
        pulse -> 24.dp
        spotify -> 4.dp
        ember -> 16.dp
        else -> 10.dp
    })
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
                    radius = if (spotify) 4.dp else if (expressive) 12.dp else 8.dp)
            } else {
                Artwork(card.artwork, coverSize, shape = when {
                    pulse && !grid -> RoundedCornerShape(20.dp, 8.dp, 20.dp, 8.dp)
                    ember && !grid -> CircleShape
                    else -> shape
                })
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
    if (grid && ember && LocalDensity.current.fontScale <= 1.25f && coverSize >= 148.dp) {
        Box(content) {
            cover()
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                0f to Color.Transparent, .38f to Color.Black.copy(.08f), .67f to Color.Black.copy(.78f), 1f to Color.Black.copy(.95f))))
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                LibraryCardText(card, Modifier.align(Alignment.BottomStart).padding(12.dp))
            }
        }
    } else if (grid) {
        val panel = if (pulse) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh) else Modifier
        Column(content.then(panel)) {
            cover()
            LibraryCardText(card, Modifier.padding(horizontal = if (pulse) 12.dp else 2.dp, vertical = if (pulse) 10.dp else 6.dp),
                grid = true)
        }
    } else {
        val panel = if (pulse) Modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(8.dp) else Modifier
        Row(content.then(panel).heightIn(min = 56.dp).padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            cover()
            LibraryCardText(card, Modifier.weight(1f).padding(horizontal = 12.dp))
            if (checked != null) Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(48.dp))
            else if (classic) Icon(Icons.Rounded.ChevronRight, null, tint = Muted, modifier = Modifier.size(20.dp))
        }
        if (classic) HorizontalDivider(Modifier.padding(start = 68.dp, bottom = 6.dp), color = LocalContentColor.current.copy(.12f))
    }
}

@Composable
private fun LibraryCardText(card: LibraryCard, modifier: Modifier, grid: Boolean = false) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (card.pinned) {
                Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(14.dp),
                    tint = if (LocalSpotifyStyle.current) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                Spacer(Modifier.width(5.dp))
            }
            Text(card.title, maxLines = if (grid) 2 else 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (LocalPulseInterface.current) FontWeight.ExtraBold else FontWeight.SemiBold,
                style = if (LocalSpotifyStyle.current) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
        }
        val subtitle = if (grid && card.id == OFFLINE_BACKUP_ID) card.subtitle.substringBefore(" · ") else card.subtitle
        SingleLineLabel(subtitle, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(.78f))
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
            if (selection.onDownload != null || selection.onMoveFolder != null || selection.onPin != null) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    BrowseAction(Icons.Rounded.MoreVert, "Selection options", { menu = true })
                    AuraPopup(menu, { menu = false }) {
                        selection.onDownload?.let { download ->
                            AuraMenuItem(text = { Text("Download missing songs") }, onClick = { menu = false; download() })
                        }
                        selection.onMoveFolder?.let { move ->
                            AuraMenuItem(text = { Text("Move to folder") }, onClick = { menu = false; move() })
                        }
                        selection.onPin?.let { pin ->
                            AuraMenuItem(text = { Text(selection.pinLabel) }, onClick = { menu = false; pin() })
                        }
                    }
                }
            }
        }
    }
}
