package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.home.FOLLOWED_ARTISTS
import dev.aura.music.home.FollowedArtist
import dev.aura.music.home.followedArtists
import dev.aura.music.home.setArtistFollowed
import dev.aura.music.MainViewModel
import dev.aura.music.BrowsingPage
import dev.aura.music.data.Track
import dev.aura.music.provider.*

private data class ArtistDestination(val expanded: Shelf? = null)

@Composable
internal fun ArtistScreen(vm: MainViewModel, page: BrowsingPage.Artist, state: LazyListState,
    onBack: () -> Unit, onMenu: (Track) -> Unit, onOpen: (CatalogueItem) -> Unit) {
    val prefs by vm.settings.collectAsStateWithLifecycle()
    val following = remember(prefs[FOLLOWED_ARTISTS]) { followedArtists(prefs[FOLLOWED_ARTISTS]).mapTo(hashSetOf()) { it.id } }
    val back = { if (page.expanded != null) { page.expanded = null; page.sectionError = null } else onBack() }
    val portraitBackdrop = page.profile?.photo?.takeIf {
        LocalEmberInterface.current && LocalBrowsingBackground.current == AppBackground.ArtworkBlur
    }
    val portraitLook = if (portraitBackdrop == null) null else emberLook(rememberPlayerLook(portraitBackdrop),
        LocalContentColor.current == Color.Black)
    NavigationPages(
        page = ArtistDestination(page.expanded),
        previous = ArtistDestination().takeIf { page.expanded != null },
        onBack = back,
        motion = LocalInterfaceMotion.current,
        surface = MaterialTheme.colorScheme.background,
        backdrop = portraitLook?.let { look ->
            @Composable { AppBackgroundSurface(look, AppBackground.ArtworkBlur, portraitBackdrop, false, solidBlack = false) }
        },
        direction = { _, to -> if (to.expanded == null) -1 else 1 },
        modifier = Modifier.fillMaxSize(),
    ) { destination ->
        val expanded = destination.expanded
        val listState = if (expanded == null) state else rememberLazyListState()
        val entrance = rememberListEntrance(destination, expanded?.items?.isNotEmpty()
            ?: (page.profile?.shelves?.any { it.items.isNotEmpty() } == true))
        LazyColumn(Modifier.fillMaxSize(), state = listState,
            contentPadding = PaddingValues(bottom = 32.dp + LocalDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (expanded != null || page.profile == null) item(key = "artist-navigation") {
                Column(Modifier.padding(horizontal = pageInset()).padding(top = 12.dp)) {
                    BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", back)
                    if (expanded != null) Heading(expanded.title)
                }
            }
            if (expanded != null) {
                artistShelf(expanded, "expanded", vm, onMenu, onOpen, entrance, 0)
                return@LazyColumn
            }
            if (page.loading) item { Box(Modifier.padding(horizontal = pageInset())) { AuraProgressBar(Modifier.fillMaxWidth()) } }
            page.error?.let { error -> item {
                Box(Modifier.padding(horizontal = pageInset())) { Empty("Artist information", error, "Retry", { vm.loadBrowsingPage(page) }) }
            } }
            if (page.choices.isNotEmpty()) {
                item { Box(Modifier.padding(horizontal = pageInset())) {
                    Heading("Artists", "Choose a credited artist or a matching search result.")
                } }
                items(page.choices.distinctBy { it.id }, key = { it.id }) { choice ->
                    Box(Modifier.padding(horizontal = pageInset())) { EntityRow(choice) { onOpen(choice) } }
                }
            }
            page.profile?.let { profile ->
                item(key = "artist-hero") {
                    val songs = remember(profile) { profile.shelves.flatMap { shelf -> shelf.items.mapNotNull { it.track } }.distinctBy { it.id } }
                    val isFollowing = profile.id in following
                    ArtistPageHero(profile, songs.isNotEmpty(), isFollowing, onBack = back,
                        onPlay = { songs.firstOrNull()?.let { vm.play(it, songs) } },
                        onFollow = {
                            vm.task { vm.graph.preferences.setArtistFollowed(
                                FollowedArtist(profile.id, profile.name, profile.photo), !isFollowing) }
                        })
                }
                var nextSlot = 0
                profile.shelves.forEachIndexed { index, shelf ->
                    item(key = "heading:$index") {
                        Row(Modifier.fillMaxWidth().padding(horizontal = pageInset()), verticalAlignment = Alignment.CenterVertically) {
                            Text(shelf.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold)
                            if (shelf.more != null) TextButton(onClick = { vm.expandArtist(page, shelf) },
                                enabled = !page.sectionLoading) { Text("See all") }
                        }
                    }
                    artistShelf(Shelf(shelf.title, shelf.items), "artist:$index", vm, onMenu, onOpen, entrance, nextSlot)
                    nextSlot += shelf.items.size
                }
                page.sectionError?.let { error -> item { Text(error, Modifier.padding(horizontal = pageInset()), color = MaterialTheme.colorScheme.error) } }
                if (page.sectionLoading) item { AuraProgressBar(Modifier.fillMaxWidth().padding(horizontal = pageInset())) }
                if (profile.shelves.isEmpty() && !page.loading) item { Text("No songs or albums were supplied by this source.", Modifier.padding(horizontal = pageInset())) }
                item {
                    Box(Modifier.padding(horizontal = pageInset())) { ArtistAbout(profile) { vm.notify("Couldn't open the artist source.") } }
                }
            }
        }
    }
}

private fun LazyListScope.artistShelf(
    shelf: Shelf, key: String, vm: MainViewModel, onMenu: (Track) -> Unit, onOpen: (CatalogueItem) -> Unit,
    entrance: ListEntrance?, firstSlot: Int,
) {
    val songs = shelf.items.mapNotNull { it.track }
    itemsIndexed(shelf.items, key = { index, item -> "$key:$index:${item.id}" }) { slot, item ->
        Box(Modifier.padding(horizontal = pageInset())) {
            val track = item.track
            if (track != null) TrackRow(track, vm, onMenu, onPlay = { vm.play(track, songs) },
                entranceKey = key to slot)
            else ListEntranceItem(entrance, firstSlot + slot) { EntityRow(item) { onOpen(item) } }
        }
    }
}

@Composable
private fun ArtistAbout(profile: ArtistProfile, onOpenFailure: () -> Unit) {
    val uri = LocalUriHandler.current
    val shape = RoundedCornerShape(22.dp)
    val fill = if (LocalPulseInterface.current) Modifier.clip(shape).background(LocalContentColor.current.copy(.06f))
        .padding(15.dp) else Modifier
    Column(Modifier.fillMaxWidth().then(fill), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("About", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        profile.description?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        TextButton(onClick = {
            val link = android.net.Uri.Builder().scheme("https").authority("music.youtube.com")
                .appendPath("browse").appendPath(profile.id).build().toString()
            runCatching { uri.openUri(link) }.onFailure { onOpenFailure() }
        }) { Text("Artist information · ${profile.attribution}") }
    }
}

@Composable
internal fun ArtistProfileHeader(profile:ArtistProfile) {
    if (LocalClassicInterface.current) {
        val uri = LocalUriHandler.current
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MinimalEntityHeader(profile.name, profile.monthlyListeners, profile.photo)
            profile.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Muted) }
            TextButton(onClick = { uri.openUri("https://music.youtube.com/browse/${profile.id}") }) {
                Text("Artist information · ${profile.attribution}")
            }
        }
        return
    }
    if(LocalUniqueInterface.current) {UniqueArtistHeader(profile);return}
    if(LocalExpressiveInterface.current) {ExpressiveArtistHeader(profile);return}
    val uri=LocalUriHandler.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide=maxWidth>600.dp
        val details:@Composable ()->Unit = {
            Text(profile.name,fontSize=34.sp,fontWeight=FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Text(profile.monthlyListeners ?: "Monthly listeners not provided",fontSize=16.sp,
                color=LocalContentColor.current.copy(.78f))
            if(profile.monthlyListeners!=null && !profile.monthlyListeners.contains("monthly",true))
                Text("Monthly listeners",fontSize=12.sp,color=Muted)
            Spacer(Modifier.height(16.dp))
            Text(profile.description ?: "No artist description was supplied by the source.",fontSize=15.sp,lineHeight=23.sp)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick={uri.openUri("https://music.youtube.com/browse/${profile.id}")}) {
                Text("Artist information · ${profile.attribution}")
            }
        }
        if(wide) Row(horizontalArrangement=Arrangement.spacedBy(28.dp)) {
            Artwork(profile.photo,160.dp,radius=80.dp)
            Column(Modifier.weight(1f)) {details()}
        } else Column {
            Artwork(profile.photo,180.dp,radius=90.dp)
            Spacer(Modifier.height(20.dp));details()
        }
    }
}


@Composable
internal fun ExpressiveArtistHeader(profile:ArtistProfile) {
    val uri=LocalUriHandler.current
    ExpressiveSurface(Modifier.fillMaxWidth()) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Artwork(profile.photo,112.dp,radius=56.dp)
            Column(Modifier.weight(1f).padding(start=18.dp)) {
                Text("ARTIST",fontSize=11.sp,letterSpacing=1.5.sp,color=Muted)
                Text(profile.name,fontSize=29.sp,lineHeight=32.sp,fontWeight=FontWeight.Bold)
                Text(profile.monthlyListeners ?: "Monthly listeners not provided",fontSize=13.sp,
                    color=Muted,modifier=Modifier.padding(top=8.dp))
                if(profile.monthlyListeners!=null && !profile.monthlyListeners.contains("monthly",true))Text("Monthly listeners",fontSize=12.sp,color=Muted)
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(profile.description ?: "No artist description was supplied by the source.",fontSize=15.sp,lineHeight=23.sp)
        TextButton(onClick={uri.openUri("https://music.youtube.com/browse/${profile.id}")}) {
            Text("Artist information · ${profile.attribution}")
        }
    }
}

@Composable internal fun UniqueArtistHeader(profile:ArtistProfile) {
    val uri=LocalUriHandler.current
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide=maxWidth>560.dp;val frameWidth=maxWidth
            val details:@Composable ()->Unit={
                Text("ARTIST",fontSize=11.sp,letterSpacing=2.sp,color=Muted)
                Text(profile.name,fontSize=36.sp,lineHeight=40.sp,fontWeight=FontWeight.ExtraBold,modifier=Modifier.padding(top=6.dp))
                Text(profile.monthlyListeners ?: "Monthly listeners not provided",fontSize=13.sp,color=Muted,modifier=Modifier.padding(top=10.dp))
                if(profile.monthlyListeners!=null && !profile.monthlyListeners.contains("monthly",true))Text("Monthly listeners",fontSize=12.sp,color=Muted)
            }
            if(wide)Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(24.dp)) {
                Artwork(profile.photo,190.dp,radius=44.dp);Column(Modifier.weight(1f)){details()}
            } else Column {
                Artwork(profile.photo,minOf(frameWidth,280.dp),Modifier.align(Alignment.CenterHorizontally).padding(bottom=24.dp),radius=44.dp)
                details()
            }
        }
        ExpressiveSurface(Modifier.fillMaxWidth()) {
            Text("About the artist",fontSize=19.sp,fontWeight=FontWeight.Bold)
            Text(profile.description ?: "No artist description was supplied by the source.",fontSize=15.sp,lineHeight=23.sp,modifier=Modifier.padding(top=12.dp))
            TextButton(onClick={uri.openUri("https://music.youtube.com/browse/${profile.id}")}) {Text("Artist information · ${profile.attribution}")}
        }
    }
}
