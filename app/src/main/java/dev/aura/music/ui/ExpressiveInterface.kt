package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.search.ON_DEVICE_SEARCH

internal enum class InterfaceStyle(val label:String) {
    Pulse("Pulse"), Expressive("Expressive"), Classic("Classic"), Unique("Unique"), Spotify("Spotify"), Ember("Ember");
    companion object {
        val available = listOf(Pulse, Classic, Spotify, Ember)
        fun from(value: String?) = available.firstOrNull { it.label == value } ?: Pulse
    }
}
internal val LocalExpressiveInterface=staticCompositionLocalOf{false}
internal val LocalInterfaceMotion=staticCompositionLocalOf{false}
@Composable internal fun expressiveAccent():Color =
    if(LocalSpotifyStyle.current) spotifyAccent() else if(LocalUniqueInterface.current)uniqueColors().blue else if(LocalContentColor.current.luminance()>.5f)Color(0xFFD3BFE9) else Color(0xFFADC5DF)

internal fun expressiveBrowsingLook(cover:PlayerLook?,light:Boolean):PlayerLook {
    val base=if(light)Color(0xFFF0EDF4) else Color(0xFF27262F)
    val accents=(cover?.accents ?: listOf(Color(0xFF9683A7),Color(0xFF8398B6))).map {
        val muted=lerp(Color(it.luminance(),it.luminance(),it.luminance()),it,if(light).7f else .2f)
        lerp(base,muted,if(light).65f else .14f)
    }
    return playerLook(base,accents)
}

@Composable
internal fun ExpressiveAction(icon:ImageVector,label:String,modifier:Modifier=Modifier,onClick:()->Unit) {
    if (LocalPulseInterface.current) {
        PulseIconButton(icon, label, onClick, modifier.size(48.dp))
        return
    }
    if(LocalSpotifyStyle.current){SpotifyIconAction(icon,label,onClick,modifier);return}
    if(LocalUniqueInterface.current){UniqueIconAction(icon,label,onClick,modifier);return}
    val ink=LocalContentColor.current
    val interaction=remember{MutableInteractionSource()}
    val pressed by interaction.collectIsPressedAsState()
    val seed=LocalControlShapeSeed.current
    val variant=rememberSaveable(label,seed){expressiveShapeVariant(label.hashCode(),seed)}
    val phase by animateFloatAsState(if(pressed)1f else 0f,
        if(LocalInterfaceMotion.current)spring(dampingRatio=.62f,stiffness=520f) else snap(),label="interface-action-shape")
    val shape=remember(variant,phase){MorphingPlayerShape(variant,phase)}
    IconButton(onClick,Modifier.expressivePressMotion(interaction).clip(shape).then(modifier).size(48.dp).background(ink.copy(.065f)),
        interactionSource=interaction) {Icon(icon,label,Modifier.size(23.dp),tint=ink)}
}

@Composable
internal fun ExpressivePlayButton(onClick:()->Unit,label:String="Play",modifier:Modifier=Modifier) {
    val interaction=remember{MutableInteractionSource()};val pressed by interaction.collectIsPressedAsState()
    val radius by animateDpAsState(if(pressed)16.dp else 25.dp,
        if(LocalInterfaceMotion.current)spring(stiffness=650f) else snap(),label="interface-play-shape")
    FilledIconButton(onClick,modifier.expressivePressMotion(interaction).size(width=76.dp,height=58.dp),shape=RoundedCornerShape(radius),
        colors=IconButtonDefaults.filledIconButtonColors(containerColor=expressiveAccent(),contentColor=Color.Black),
        interactionSource=interaction) {Icon(Icons.Rounded.PlayArrow,label,Modifier.size(32.dp))}
}

@Composable
internal fun ExpressiveSurface(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    val ink=LocalContentColor.current
    Column(if(LocalUniqueInterface.current)modifier.uniqueGlass(ink).padding(20.dp) else modifier.clip(RoundedCornerShape(24.dp)).background(ink.copy(.055f))
        .border(1.dp,ink.copy(.06f),RoundedCornerShape(24.dp)).padding(18.dp),content=content)
}

@Composable
internal fun CollectionActions(
    enabled: Boolean = true, onPlay: () -> Unit, onShuffle: () -> Unit,
    onPreview: (() -> Unit)? = null, trailing: @Composable RowScope.() -> Unit = {},
) {
    ChoiceRow(if (onPreview == null) 2 else 3, Modifier.padding(vertical = 8.dp)) { compact ->
        val weight = Modifier.weight(1f).heightIn(min = 48.dp)
        val showIcons = !compact && onPreview == null
        BrowseButton("Play", onPlay, weight, enabled = enabled,
            icon = Icons.Rounded.PlayArrow.takeIf { showIcons }, compact = compact)
        BrowseButton("Shuffle", onShuffle, weight, style = BrowseButtonStyle.Tonal, enabled = enabled,
            icon = Icons.Rounded.Shuffle.takeIf { showIcons }, compact = compact)
        onPreview?.let {
            BrowseButton("Sampler", it,
                weight.semantics { contentDescription = "Playlist sampler" }, style = BrowseButtonStyle.Outlined,
                enabled = enabled, compact = true)
        }
        trailing()
    }
}

@Composable
internal fun searchPagePadding(): PaddingValues {
    if (!LocalLandscapeBrowse.current) return browsingPadding(20.dp)
    val edge = if (LocalTabletBrowse.current) (LocalConfiguration.current.screenWidthDp.dp * .03f).coerceIn(20.dp, 52.dp)
        else minOf(pageInset(), 20.dp)
    return PaddingValues(start = edge, end = edge, bottom = LocalDockClearance.current + 16.dp)
}

@Composable
internal fun SearchHeader(
    query: String,
    filter: String,
    onQuery: (String) -> Unit,
    onFilter: (String) -> Unit,
    onImport: () -> Unit,
    includeDeviceSearch: Boolean = false,
    firstSection: String? = null,
    suggestions: List<String> = emptyList(),
) {
    if (LocalLandscapeBrowse.current) {
        // Keep the first section and suggestions reachable without pushing results down as they arrive.
        LandscapeShelfHeader("Search", leading = {
            if (firstSection != null) {
                TextButton({ onFilter(firstSection) },
                    modifier = Modifier.semantics { heading(); contentDescription = "See all ${firstSection.lowercase()}" },
                    colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    SingleLineLabel(firstSection, Modifier.weight(1f, fill = false),
                        fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
                }
            }
        }, trailing = {
            if (suggestions.isNotEmpty()) {
                var expanded by remember(query) { mutableStateOf(false) }
                Box {
                    BrowseAction(Icons.Rounded.ManageSearch, "Search suggestions", { expanded = true })
                    AuraPopup(expanded, { expanded = false }) {
                        suggestions.forEach { term ->
                            AuraMenuItem({ SingleLineLabel(term) }, { expanded = false; onQuery(term) })
                        }
                    }
                }
            }
            if (!LocalSimpleInterface.current) BrowseAction(Icons.Rounded.FileUpload, "Import playlist", onImport)
        })
        return
    }
    val onDevice = filter == ON_DEVICE_SEARCH
    val pulse = LocalPulseInterface.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val fullActionFits = maxWidth >= 300.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.3f
        BrowseHeader("Search") {
            if (LocalSimpleInterface.current) Unit
            else if (!fullActionFits) BrowseAction(Icons.Rounded.FileUpload, "Import playlist", onImport, primary = true)
            else if (pulse) PulseAction("Import playlist", Icons.Rounded.Download, PulseCoral, onImport)
            else TextButton(onClick = onImport, colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current)) {
                Icon(Icons.Rounded.FileUpload, null)
                Spacer(Modifier.width(6.dp))
                ActionLabel("Import playlist")
            }
        }
    }
    BrowseSearchField(query, if (onDevice) "Search on this device" else "Search music", onQuery)
    // "Blend" is the catalogue key for mixed search results. Keep it out of music-mixing controls.
    val filters = listOfNotNull("All", ON_DEVICE_SEARCH.takeIf { includeDeviceSearch }, "Songs", "Albums", "Artists", "Playlists")
    val selected = if (filter == "Blend") "All" else filter
    val choose: (String) -> Unit = { onFilter(if (it == "All") "Blend" else it) }
    if (LocalSimpleInterface.current) {
        Box(Modifier.padding(vertical = 8.dp)) { ActionSelector("Search in", selected, filters, choose) }
    } else BrowseFilters(filters, selected, choose)
}

@Composable
internal fun SearchSectionHeading(kind:String,onAll:()->Unit) {
    val landscape = LocalLandscapeBrowse.current
    val gap = if (landscape) Modifier.padding(top = 4.dp) else Modifier.padding(top = 18.dp, bottom = 8.dp)
    Row(Modifier.fillMaxWidth().then(gap), verticalAlignment = Alignment.CenterVertically) {
        SingleLineLabel(kind, Modifier.weight(1f).semantics { heading() }, fontSize = if (landscape) 18.sp else 23.sp, fontWeight = FontWeight.Bold)
        BrowseButton("See all", onAll, Modifier.semantics { contentDescription = "See all ${kind.lowercase()}" },
            style = BrowseButtonStyle.Text)
    }
}
