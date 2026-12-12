package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.MainViewModel
import dev.aura.music.home.*
import dev.aura.music.provider.CatalogueItem

internal const val FOLLOWED_RELEASES_ROUTE = "followed-releases"

@Composable
internal fun FollowedReleasesScreen(vm: MainViewModel, state: LazyListState, onBack: () -> Unit, onOpen: (CatalogueItem) -> Unit) {
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val artists = remember(prefs[FOLLOWED_ARTISTS]) { followedArtists(prefs[FOLLOWED_ARTISTS]) }
    val offline = prefs["offlineOnly"] == "true"
    val visible = LocalNavigationActive.current
    var limit by rememberSaveable { mutableIntStateOf(12) }
    var refresh by remember { mutableIntStateOf(0) }
    var appliedRefresh by remember { mutableIntStateOf(0) }
    val shown = remember(artists, limit) { artists.take(limit) }
    var groups by remember { mutableStateOf<List<FollowedReleaseGroup>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(shown, refresh, visible, offline) {
        if (!visible || offline) {
            loading = false
            return@LaunchedEffect
        }
        val force = refresh != appliedRefresh
        appliedRefresh = refresh
        loading = shown.isNotEmpty()
        groups = vm.followedReleases.feed(shown, force)
        loading = false
    }
    val byArtist = remember(groups) { groups.associateBy { it.artist.id } }
    CollectionViewport(state) {
        item(key = "followed-heading") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back to Home", onBack)
                if (artists.isNotEmpty() && !offline) BrowseAction(Icons.Rounded.Refresh, "Refresh releases", { refresh++ })
            }
            Heading("New releases")
            if (artists.isNotEmpty()) SettingsPanel {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Include new releases in Your Mix", Modifier.weight(1f).padding(end = 8.dp))
                    Switch(prefs[MIX_FOLLOWED_RELEASES] == "true", onCheckedChange = { vm.set(MIX_FOLLOWED_RELEASES, it.toString()) })
                }
            }
        }
        if (artists.isEmpty()) item {
            Empty("You aren’t following anyone yet", "Find an artist in Search, open their page and tap Follow.")
        } else if (offline) item { Text("Turn off Offline-only library to load catalogue releases.") }
        else if (loading) item { Loading() }
        items(shown, key = FollowedArtist::id) { artist ->
            val group = byArtist[artist.id]
            var menu by remember { mutableStateOf(false) }
            Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        val item = CatalogueItem(artist.id, artist.name, "Following", artist.photo, "Artists")
                        EntityRow(item) { onOpen(item) }
                    }
                    Box {
                        BrowseAction(Icons.Rounded.MoreVert, "Manage ${artist.name}", { menu = true })
                        AuraPopup(menu, onDismissRequest = { menu = false }) {
                            AuraMenuItem(text = { Text("Unfollow") }, onClick = {
                                menu = false
                                vm.task { vm.graph.preferences.setArtistFollowed(artist, false) }
                            })
                        }
                    }
                }
                if (!offline && group != null) when {
                    group.releases == null -> Text("Couldn’t load releases. Tap Refresh.")
                    group.releases.isEmpty() -> Text("No recent releases available from the catalogue.")
                    else -> group.releases.forEach { release ->
                        val detail = listOfNotNull(release.releaseKind, release.releaseYear?.toString() ?: "Date unavailable").joinToString(" · ")
                        EntityRow(release.copy(subtitle = detail)) { onOpen(release) }
                    }
                }
            }
        }
        if (shown.size < artists.size) item {
            TextButton(onClick = { limit += 12 }) { Text("Show more followed artists") }
        }
    }
}
