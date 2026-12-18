package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import dev.aura.music.data.Track

@Composable
internal fun BackgroundSettings(
    prefs: Map<String, String>, currentTrack: Track?, set: (Map<String, String>) -> Unit,
) {
    val style = InterfaceStyle.from(prefs["interfaceStyle"])
    val custom = parseColour(prefs[BROWSE_COLOUR])
    val active = appBackground(prefs, style).takeIf { custom == null }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val choose: (AppBackground) -> Unit = { mode ->
        set(appBackgroundSettings(style, mode) + (BROWSE_COLOUR to ""))
    }

    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Prism")
        PrismWallpapers(active, choose)
    }
    val app: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SectionTitle("App background")
            val modes = AppBackground.entries.filter { it.wallpaper == null }
            modes.forEachIndexed { index, mode ->
                val icon = when (mode) {
                    AppBackground.Black -> Icons.Rounded.DarkMode
                    AppBackground.ArtworkBlur -> Icons.Rounded.BlurOn
                    else -> Icons.Rounded.Palette
                }
                BackgroundRow(mode.label, icon, first = index == 0, selected = active == mode) { choose(mode) }
            }
            BackgroundRow("Custom colour", Icons.Rounded.ColorLens, last = true,
                selected = custom != null, edit = true, colour = prefs[BROWSE_COLOUR]) { editing = BROWSE_COLOUR }
        }
    }
    val player: @Composable () -> Unit = {
        val layout = PlayerLayout.from(prefs["playerLayout"])
        val selected = PlayerBackground.selected(prefs)
        val options = PlayerBackground.options(layout)
        Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            SectionTitle("Now Playing")
            options.forEachIndexed { index, mode ->
                val icon = when (mode) {
                    PlayerBackground.Colours -> Icons.Rounded.Gradient
                    PlayerBackground.Blur -> Icons.Rounded.BlurOn
                    PlayerBackground.FullCover -> Icons.Rounded.Fullscreen
                    PlayerBackground.LiveBlur -> Icons.Rounded.Waves
                    PlayerBackground.Solid -> Icons.Rounded.Palette
                }
                BackgroundRow(mode.label, icon, first = index == 0, last = index == options.lastIndex,
                    selected = selected == mode) { set(mode.settings(layout)) }
            }
            if (currentTrack?.artwork != null && selected in setOf(PlayerBackground.Colours, PlayerBackground.Blur)) {
                val look = rememberPlayerLook(currentTrack.artwork)
                Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(66.dp).clip(RoundedCornerShape(20.dp))) {
                    ArtworkBackdrop(look, moving = false)
                    if (selected == PlayerBackground.Blur) PlayerSoftCover(currentTrack.artwork, look.foreground)
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 560.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f)) { app() }
                Box(Modifier.weight(1f)) { player() }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            app()
            player()
        }
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        SectionTitle("Dock colours")
        BackgroundRow("Dock background", Icons.Rounded.ViewAgenda, first = true,
            edit = true, colour = prefs[DOCK_COLOUR]) { editing = DOCK_COLOUR }
        BackgroundRow("Dock buttons", Icons.Rounded.PlayCircle, last = true,
            edit = true, colour = prefs[BUTTON_COLOUR]) { editing = BUTTON_COLOUR }
    }
    editing?.let { key -> BackgroundColourEditor(key, prefs, set) { editing = null } }
}

@Composable
private fun SectionTitle(title: String) {
    Text(title, Modifier.padding(start = 6.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun PrismWallpapers(selected: AppBackground?, choose: (AppBackground) -> Unit) {
    val modes = AppBackground.entries.filter { it.wallpaper != null }
    val type = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelWidth = modes.maxOf { measure.measure(it.label, type, softWrap = false).size.width }
    val minimum = maxOf(114.dp, with(density) { labelWidth.toDp() } + 34.dp)
    val gap = 8.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= maxOf(520.dp, minimum * 4 + gap * 3) -> 4
            maxWidth >= minimum * 2 + gap -> 2
            else -> 1
        }
        val height = (maxWidth / columns * .68f).coerceIn(104.dp, 172.dp)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            modes.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { mode ->
                        val checked = selected == mode
                        val shape = RoundedCornerShape(if (checked) 16.dp else 28.dp)
                        val outline = if (checked) Modifier.border(3.dp, LocalContentColor.current, shape)
                            .padding(5.dp) else Modifier
                        Box(Modifier.weight(1f).heightIn(min = height).clip(shape)
                            .selectable(checked, role = Role.RadioButton) { choose(mode) }
                            .then(outline).clip(if (checked) RoundedCornerShape(12.dp) else shape)) {
                            Image(painterResource(requireNotNull(mode.wallpaper)), null,
                                Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
                            Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                                0f to Color.Transparent, .32f to Color.Transparent, 1f to Color.Black.copy(.85f))))
                            if (checked) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(28.dp)
                                .background(Color.White, CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Check, null, Modifier.size(20.dp), tint = Color.Black)
                            }
                            Text(mode.label, Modifier.align(Alignment.BottomStart)
                                .padding(start = 14.dp, end = 8.dp, top = 42.dp, bottom = 10.dp),
                                style = type, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BackgroundRow(
    title: String, icon: ImageVector, first: Boolean = false, last: Boolean = false,
    selected: Boolean = false, edit: Boolean = false, colour: String? = null, click: () -> Unit,
) {
    val top = if (first) 24.dp else 6.dp
    val bottom = if (last) 24.dp else 6.dp
    val shape = if (selected) RoundedCornerShape(25.dp) else RoundedCornerShape(top, top, bottom, bottom)
    val scheme = MaterialTheme.colorScheme
    val fill = if (selected) scheme.primary else scheme.surfaceContainer
    val ink = fill.readableInk()
    val swatch = parseColour(colour)
    val action = if (edit) Modifier.clickable(role = Role.Button, onClick = click)
        .semantics { if (selected) this.selected = true }
        else Modifier.selectable(selected, role = Role.RadioButton, onClick = click)
    Row(Modifier.fillMaxWidth().clip(shape).background(fill).then(action)
        .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (swatch == null) Icon(icon, null, Modifier.size(23.dp), tint = ink)
        else Box(Modifier.size(23.dp).background(swatch, CircleShape).border(1.dp, ink.copy(.55f), CircleShape))
        Column(Modifier.weight(1f)) {
            Text(title, color = ink, style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
            if (swatch != null) Text("#" + colour.orEmpty().removePrefix("#"),
                color = ink, style = MaterialTheme.typography.labelMedium)
        }
        if (edit) Icon(Icons.Rounded.Edit, null, Modifier.size(19.dp), tint = ink)
        else if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(22.dp), tint = ink)
    }
}
