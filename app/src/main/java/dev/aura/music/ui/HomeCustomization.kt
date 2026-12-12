package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Playlist
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal enum class HomeSection(val label: String) {
    Mix("Your Mix"),
    Recent("Continue listening"),
    Playlists("Library playlists"),
    Discover("Discover"),
    Releases("New releases"),
    Browse("Browse filters"),
}

@Serializable
internal data class HomeLayout(
    val order: List<HomeSection> = emptyList(),
    val hidden: Set<HomeSection> = emptySet(),
    val pinnedPlaylistId: String? = null,
)

internal fun homeLayoutKey(style: InterfaceStyle) = "homeLayout:${style.name}"

internal fun defaultHomeSections(style: InterfaceStyle): List<HomeSection> = when (style) {
    InterfaceStyle.Pulse, InterfaceStyle.Ember ->
        listOf(HomeSection.Mix, HomeSection.Recent, HomeSection.Releases, HomeSection.Playlists, HomeSection.Browse, HomeSection.Discover)
    InterfaceStyle.Spotify ->
        listOf(HomeSection.Recent, HomeSection.Discover, HomeSection.Mix, HomeSection.Releases, HomeSection.Playlists, HomeSection.Browse)
    else ->
        listOf(HomeSection.Recent, HomeSection.Mix, HomeSection.Releases, HomeSection.Playlists, HomeSection.Browse, HomeSection.Discover)
}.filter { it != HomeSection.Browse || style != InterfaceStyle.Ember }

internal fun readHomeLayout(raw: String?, style: InterfaceStyle): HomeLayout {
    val defaults = defaultHomeSections(style)
    val layout = raw?.let { runCatching { Json.decodeFromString<HomeLayout>(it) }.getOrNull() } ?: HomeLayout()
    return layout.copy(
        order = (layout.order + defaults).filter { it in defaults }.distinct(),
        hidden = layout.hidden.intersect(defaults.toSet()),
    )
}

internal fun HomeLayout.encode(): String = Json.encodeToString(this)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeLayoutEditor(style: InterfaceStyle, current: HomeLayout, playlists: List<Playlist>,
    onDismiss: () -> Unit, onSave: (HomeLayout) -> Unit,
) {
    var draft by rememberSaveable(style) { mutableStateOf(current.encode()) }
    var choosingPlaylist by rememberSaveable { mutableStateOf(false) }
    val layout = remember(draft, style) { readHomeLayout(draft, style) }
    fun update(next: HomeLayout) { draft = next.encode() }
    fun shift(index: Int, delta: Int) {
        val moved = layout.order.toMutableList()
        val section = moved.removeAt(index)
        moved.add(index + delta, section)
        update(layout.copy(order = moved))
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 620.dp).padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            if (choosingPlaylist) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Home layout", { choosingPlaylist = false })
                    Text("Pin a playlist", style = MaterialTheme.typography.titleLarge)
                }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item { TextButton(onClick = { update(layout.copy(pinnedPlaylistId = null)); choosingPlaylist = false }) { Text("None") } }
                    items(playlists, key = { it.id }) { playlist ->
                        TextButton(onClick = { update(layout.copy(pinnedPlaylistId = playlist.id)); choosingPlaylist = false },
                            modifier = Modifier.fillMaxWidth()) {
                            SingleLineLabel(playlist.title, Modifier.weight(1f))
                        }
                    }
                }
            } else {
                BrowseHeader("Customise Home") { TextButton(onClick = { onSave(layout) }) { Text("Save") } }
                LazyColumn(Modifier.weight(1f, fill = false)) {
                    item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { choosingPlaylist = true }, modifier = Modifier.weight(1f)) { Text("Pin playlist") }
                            TextButton(onClick = {
                                update(layout.copy(order = listOf(HomeSection.Mix) + layout.order.filter { it != HomeSection.Mix },
                                    hidden = layout.hidden - HomeSection.Mix))
                            }, modifier = Modifier.weight(1f)) { Text("Pin Your Mix") }
                        }
                        playlists.firstOrNull { it.id == layout.pinnedPlaylistId }?.let {
                            SingleLineLabel("Pinned · ${it.title}", Modifier.padding(horizontal = 6.dp), color = Muted)
                        }
                        HorizontalDivider()
                    }
                    items(layout.order, key = { it.name }) { section ->
                        val index = layout.order.indexOf(section)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            SingleLineLabel(section.label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                            IconButton(onClick = { shift(index, -1) }, enabled = index > 0) {
                                Icon(Icons.Rounded.ArrowUpward, "Move ${section.label} up")
                            }
                            IconButton(onClick = { shift(index, 1) }, enabled = index < layout.order.lastIndex) {
                                Icon(Icons.Rounded.ArrowDownward, "Move ${section.label} down")
                            }
                            Checkbox(checked = section !in layout.hidden, modifier = Modifier.semantics {
                                contentDescription = "Show ${section.label}"
                            }, onCheckedChange = { show ->
                                update(layout.copy(hidden = if (show) layout.hidden - section else layout.hidden + section))
                            })
                        }
                    }
                    item { TextButton(onClick = { update(readHomeLayout(null, style)) }) { Text("Reset this appearance") } }
                }
            }
        }
    }
}
