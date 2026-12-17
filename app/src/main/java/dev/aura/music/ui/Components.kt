@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

package dev.aura.music.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import coil.compose.AsyncImage
import coil.imageLoader
import dev.aura.music.*
import dev.aura.music.data.*
import dev.aura.music.importing.*
import dev.aura.music.provider.*
import kotlin.math.*
import kotlinx.coroutines.*

internal val LocalArtworkPreview =
    staticCompositionLocalOf<(@Composable (String?, Modifier) -> Unit)?> { null }

internal val LocalPlaylistPosition = compositionLocalOf<Int?> { null }
internal val Ink = Color(0xFF000000)
internal val Panel = Color(0xFF141414)
internal val Muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurface.copy(.8f)
internal val Soft = Color.White.copy(.07f)
internal val Ease = CubicBezierEasing(.22f, 1f, .36f, 1f)

@Composable
internal fun Action(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    if (LocalPulseInterface.current) PulseIconButton(icon, label, onClick, modifier.size(48.dp))
    else if (LocalExpressiveInterface.current) ExpressiveAction(icon,label,modifier,onClick)
    else if (LocalClassicInterface.current) {
        val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
        IconButton(onClick, modifier.expressivePressMotion(interaction), interactionSource = interaction) { Icon(icon, label) }
    } else PlayerIconButton(onClick=onClick,modifier=modifier,variant=label.hashCode()){Icon(icon,label)}
}

@Composable
internal fun MenuAction(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().styledClickable(onClick).heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(22.dp))
        Spacer(Modifier.width(20.dp))
        Box(Modifier.weight(1f)) { ActionLabel(title) }
    }
}

@Composable
internal fun Heading(
    title: String,
    subtitle: String? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = if(LocalUniqueInterface.current)34.sp else 30.sp, fontWeight = if(LocalUniqueInterface.current)FontWeight.ExtraBold else FontWeight.Bold, letterSpacing = (-1).sp)
            if (subtitle != null)
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurface.copy(.8f),
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
        }
        trailing()
    }
}

@Composable
internal fun Artwork(
    url: String?, size: Dp, modifier: Modifier = Modifier, radius: Dp = 12.dp,
    shape: Shape = RoundedCornerShape(radius),
) {
    val image=downloadedArtwork(url)
    val context = LocalContext.current
    val pixels = with(LocalDensity.current) { size.roundToPx() }.coerceIn(1, 1600)
    val high = remember(image, pixels) { dev.aura.music.artwork.artworkAtSize(image, pixels) }
    var originalFallback by remember(image, pixels) { mutableStateOf(false) }
    val preview = LocalArtworkPreview.current
    val request =
        remember(image, high, originalFallback, pixels, preview) {
            if (preview != null || image.isNullOrBlank()) return@remember null
            val prefix = "aura-art:$image:"
            val previous =
                context.imageLoader.memoryCache
                    ?.keys
                    ?.filter { it.key.startsWith(prefix) }
                    ?.maxByOrNull { it.key.substringAfterLast(':').toIntOrNull() ?: 0 }
            coil.request.ImageRequest.Builder(context)
                .memoryCacheKey("$prefix$pixels")
                .placeholderMemoryCacheKey(previous)
                .data(if (originalFallback) image else high)
                .size(pixels)
                .precision(coil.size.Precision.EXACT)
                .crossfade(180)
                .build()
        }

    Box(
        modifier.size(size).clip(shape).background(Soft),
        contentAlignment = Alignment.Center,
    ) {
        if (preview != null) preview(image, Modifier.fillMaxSize())
        else if (image.isNullOrBlank())
            Icon(
                Icons.Rounded.MusicNote,
                "No artwork",
                tint = Color.Gray,
                modifier = Modifier.size(size * .35f),
            )
        else
            AsyncImage(
                model = request,
                onError = { if (high != image) originalFallback = true },
                filterQuality = FilterQuality.High,
                contentDescription = "Cover artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
    }
}

@Composable
internal fun Loading() {
    val pulse = LocalPulseInterface.current
    Box(Modifier.fillMaxWidth().height(if (pulse) 84.dp else 130.dp), contentAlignment = Alignment.Center) {
        if (pulse) PulseProgressBar(Modifier.fillMaxWidth(.68f))
        else CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
    }
}

@Composable
internal fun Empty(title: String, body: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        Text(body, color = MaterialTheme.colorScheme.onSurface.copy(.8f))
        if (action != null) {
            if (LocalPulseInterface.current) BrowseButton(action, onAction, style = BrowseButtonStyle.Outlined)
            else OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
internal fun Chips(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Box(Modifier.padding(vertical = 6.dp)) { ChoiceStrip("Options", options, selected, onSelect) }
}

@Composable
internal fun Tile(item: CatalogueItem, onClick: () -> Unit) {
    Column(Modifier.width(152.dp).styledClickable(onClick = onClick)) {
        Artwork(item.artwork, 152.dp, if(LocalUniqueInterface.current)Modifier.shadow(7.dp,RoundedCornerShape(if(item.kind=="Artists")76.dp else 16.dp),spotColor=paletteShadow(LocalContentColor.current))
            .border(1.dp,Color.White.copy(.45f),RoundedCornerShape(if(item.kind=="Artists")76.dp else 16.dp)) else Modifier, radius = if (item.kind == "Artists") 76.dp else if(LocalUniqueInterface.current)16.dp else 12.dp)
        val titleModifier = Modifier.padding(top = 10.dp).fillMaxWidth()
        if (item.kind == "Songs") SongTitle(item.title, titleModifier, fontWeight = FontWeight.SemiBold)
        else SingleLineLabel(item.title, titleModifier, fontWeight = FontWeight.SemiBold)
        Text(
            item.subtitle,
            color = MaterialTheme.colorScheme.onSurface.copy(.8f),
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun EntityRow(item: CatalogueItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().styledClickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(item.artwork,60.dp,radius=if(LocalExpressiveInterface.current && item.kind=="Artists")30.dp else 12.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            if (item.kind == "Songs") SongTitle(item.title, fontWeight = FontWeight.SemiBold)
            else SingleLineLabel(item.title, fontWeight = FontWeight.SemiBold)
            SingleLineLabel(item.subtitle, color = MaterialTheme.colorScheme.onSurface.copy(.8f), fontSize = 13.sp)
        }
        Icon(Icons.Rounded.ChevronRight,null,tint=if(LocalExpressiveInterface.current)LocalContentColor.current.copy(.7f) else Color.Gray)
    }
}

@Composable
internal fun TrackRow(
    track: Track,
    vm: MainViewModel,
    onMenu: (Track) -> Unit,
    onPlay: () -> Unit = { vm.play(track) },
    searchGlass:Boolean=false,
    checked: Boolean? = null,
    onLongPress: () -> Unit = { onMenu(track) },
    entranceKey: Any = track.id,
) {
    val downloaded=key(vm,track.id) {
        val selected=remember(vm,track.id){downloadedRowFlow(vm.downloads,track.id)}
        val value by selected.collectAsStateWithLifecycle(initialValue=(vm.downloads.value.firstOrNull{it.id==track.id}?.status=="Downloaded"))
        value
    }
    if (checked == null) {
        val remove = if (track.id in vm.upcomingTrackIds) ({ vm.removeUpcomingTrack(track.id) }) else null
        QueueSwipeRow(track.id, { vm.enqueue(track, next = true) }, motion = LocalInterfaceMotion.current,
            onRemove = remove) { translation ->
            SongRow(track, downloaded, translation, onPlay, { onMenu(track) },
                searchTreatment = searchGlass, onLongPress = onLongPress,
                queuedNext = track.id in vm.priorityTrackIds, entranceKey = entranceKey)
        }
    } else {
        SongRow(track, downloaded, onPlay = onPlay, checked = checked, onLongPress = onLongPress, entranceKey = entranceKey)
    }
}

/** Shared native row; data/actions stay owned by the screen/controller. */
@Composable
internal fun SongRow(
    track: Track,
    downloaded: Boolean = false,
    modifier: Modifier = Modifier,
    onPlay: () -> Unit = {},
    onMenu: () -> Unit = {},
    searchTreatment: Boolean = false,
    checked: Boolean? = null,
    onLongPress: () -> Unit = onMenu,
    queuedNext: Boolean = false,
    entranceKey: Any = track.id,
) {
    val content: @Composable (Modifier) -> Unit = { rowModifier ->
        SongRowContent(track.title, track.artist, track.artwork, rowModifier, downloaded, checked,
            onClick = onPlay, onLongPress = onLongPress, queuedNext = queuedNext, entranceKey = entranceKey,
            compactSearch = searchTreatment && LocalLandscapeBrowse.current && !LocalTabletBrowse.current,
            trailing = {
                if (LocalPlaylistPosition.current != null && LocalSpotifyStyle.current && !LocalSimpleInterface.current &&
                    track.duration > 0 && LocalDensity.current.fontScale <= 1.2f && LocalConfiguration.current.screenWidthDp >= 370) {
                    Text(clock(track.duration), color = Muted, style = MaterialTheme.typography.labelSmall)
                }
                Action(if (LocalSpotifyStyle.current && LocalPlaylistPosition.current != null) Icons.Rounded.MoreVert
                    else Icons.Rounded.MoreHoriz, "More options for ${track.title}", onClick = onMenu)
            })
    }
    if (searchTreatment && LocalSpotifyStyle.current && !LocalSimpleInterface.current) {
        UniqueSongGlass(track.artwork, modifier) { content(Modifier) }
    } else {
        content(modifier)
    }
}

@Composable
internal fun SongRowContent(
    title: String,
    artist: String,
    artwork: String?,
    modifier: Modifier = Modifier,
    downloaded: Boolean = false,
    checked: Boolean? = null,
    detail: (@Composable ColumnScope.() -> Unit)? = null,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    queuedNext: Boolean = false,
    entranceKey: Any = title to artist,
    compactSearch: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    val expressive = LocalExpressiveInterface.current
    val spotify = LocalSpotifyStyle.current
    val editorial = LocalFlatHomeRows.current
    val number = LocalPlaylistPosition.current
    val classicList = number != null && LocalClassicInterface.current && !LocalSimpleInterface.current
    val emberList = number != null && LocalEmberInterface.current
    val pulseList = number != null && LocalPulseInterface.current && !LocalSimpleInterface.current
    val compactRow = compactSearch || LocalPlaylistTopInset.current > 0.dp || LocalInlinePlaylistHeader.current
    val verticalInset = when {
        compactRow -> 2.dp
        LocalSimpleInterface.current -> 10.dp
        spotify -> 3.dp
        editorial -> 4.dp
        else -> 8.dp
    }
    val coverSize = when {
        compactRow -> 42.dp
        spotify -> 44.dp
        classicList -> 40.dp
        pulseList -> 54.dp
        editorial -> 48.dp
        else -> 52.dp
    }
    val selection = if (checked == null) Modifier else Modifier.semantics { selected = checked }
    SongEntranceItem(entranceKey, modifier) {
        SongTile(artwork, Modifier, checked == true) {
            Row(Modifier.fillMaxWidth().then(selection).combinedClickable(onClick = onClick, onLongClick = onLongPress)
                .heightIn(min = 48.dp)
                .padding(horizontal = if (editorial || spotify || LocalSimpleInterface.current) 0.dp else 6.dp, vertical = verticalInset),
                verticalAlignment = Alignment.CenterVertically) {
                if (classicList && LocalDensity.current.fontScale <= 1.25f) {
                    SingleLineLabel(number.toString(), Modifier.padding(end = 8.dp).widthIn(min = 20.dp),
                        style = MaterialTheme.typography.labelMedium, color = Muted)
                }
                val artShape = when {
                    emberList -> CircleShape
                    pulseList -> RoundedCornerShape(18.dp, 8.dp, 18.dp, 8.dp)
                    spotify -> RoundedCornerShape(5.dp)
                    else -> RoundedCornerShape(if (expressive) 12.dp else 8.dp)
                }
                Artwork(artwork, coverSize, shape = artShape)
                Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)) {
                    SongTitle(title, fontSize = 15.sp, fontWeight = when {
                        LocalPulseInterface.current || editorial -> FontWeight.Bold
                        expressive -> FontWeight.SemiBold
                        else -> FontWeight.Medium
                    },
                        lineHeight = if (spotify) TextUnit.Unspecified else 20.sp)
                    if (artist.isNotBlank() || downloaded) Row(verticalAlignment = Alignment.CenterVertically) {
                        if (spotify && downloaded) {
                            Icon(Icons.Rounded.DownloadDone, "Downloaded", Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(artist, color = Muted, fontSize = 13.sp, lineHeight = if (spotify) TextUnit.Unspecified else 17.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        if (!spotify && downloaded) {
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Rounded.DownloadDone, "Downloaded", Modifier.size(14.dp))
                        }
                    }
                    detail?.invoke(this)
                }
                if (queuedNext) QueuedNextIcon()
                if (checked == null) trailing()
                else Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(48.dp))
            }
        }
    }
}

@Composable
internal fun QueuedNextIcon() {
    Icon(Icons.Rounded.SkipNext, "Queued to play next", Modifier.size(16.dp), tint = LocalContentColor.current.copy(.8f))
}

@Composable
internal fun EntityHero(title: String, subtitle: String, art: String?) {
    val window = LocalConfiguration.current
    val compact = window.screenWidthDp < 360 || window.screenHeightDp < 600
    if (LocalClassicInterface.current || LocalSimpleInterface.current || compact) {
        MinimalEntityHeader(title, subtitle, art)
        return
    }
    if(LocalSpotifyStyle.current){SpotifyEntityHero(title,subtitle,art);return}
    if(LocalUniqueInterface.current){UniqueEntityHero(title,subtitle,art);return}
    if(LocalExpressiveInterface.current) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical=16.dp)) {
            val cover=if(maxWidth>600.dp)176.dp else 128.dp
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Artwork(art,cover,radius=16.dp)
                Column(Modifier.weight(1f).padding(start=20.dp)) {
                    Text(title,fontSize=28.sp,lineHeight=31.sp,fontWeight=FontWeight.Bold,
                        letterSpacing=(-.6).sp,maxLines=3,overflow=TextOverflow.Ellipsis)
                    Text(subtitle,color=Muted,fontSize=14.sp,modifier=Modifier.padding(top=10.dp))
                }
            }
        }
        return
    }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Artwork(art, 200.dp, radius = 16.dp)
        Text(
            title,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-.8).sp,
            modifier = Modifier.padding(top = 20.dp),
        )
        Text(
            subtitle,
            color = MaterialTheme.colorScheme.onSurface.copy(.8f),
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
internal fun NameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    extra: @Composable () -> Unit = {},
    onConfirm: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }
    AuraDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value,
                    { value = it },
                    label = { Text("Name") },
                    singleLine = true,
                )
                extra()
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(value) }, enabled = value.isNotBlank()) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
