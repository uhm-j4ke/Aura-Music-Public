package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalSettingsSplit = staticCompositionLocalOf { false }

internal val settingsNavigationGroups = listOf(
    listOf(SettingsPage.Appearance, SettingsPage.Playback, SettingsPage.Downloads, SettingsPage.Lyrics),
    listOf(SettingsPage.Accounts, SettingsPage.Sources),
    listOf(SettingsPage.Management, SettingsPage.About),
)
internal val settingsSections = settingsNavigationGroups.flatten()

internal fun settingsLinkShape(first: Boolean, last: Boolean): RoundedCornerShape {
    val top = if (first) 24.dp else 6.dp
    val bottom = if (last) 24.dp else 6.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

@Composable
internal fun SettingsBackButton(back: () -> Unit) {
    val container = MaterialTheme.colorScheme.surfaceContainer
    PulseIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", back,
        modifier = Modifier.size(48.dp).padding(3.dp), container = container,
        ink = container.readableInk(), corner = 17.dp)
}

internal val settingsChildren = mapOf(
    SettingsPage.Appearance to listOf(SettingsPage.Interface, SettingsPage.Player, SettingsPage.Dock,
        SettingsPage.Motion, SettingsPage.Theme, SettingsPage.Background, SettingsPage.AppIcon),
    SettingsPage.Accounts to listOf(SettingsPage.YouTube, SettingsPage.Analytics),
    SettingsPage.Sources to listOf(SettingsPage.Backup),
    SettingsPage.Management to listOf(SettingsPage.LowEnergy),
)

private fun SettingsPage.section() = settingsChildren.entries.firstOrNull { this in it.value }?.key ?: this

// The root shows useful controls immediately. Keep the actual stack intact when the device rotates.
internal fun SettingsPage.detail() = if (this == SettingsPage.Home) SettingsPage.Playback else this

// Switching siblings should not turn Back into a history of every row tapped. Preserve the
// original entry point for direct links from Now Playing, the profile button or power mode.
internal fun settingsRailPath(entry: SettingsPage, target: SettingsPage): ArrayList<String> {
    val path = arrayListOf(entry.name)
    if (target == entry.detail()) return path
    val section = target.section()
    if (section != entry && section != target) path.add(section.name)
    path.add(target.name)
    return path
}

@Composable
internal fun SettingsRail(page: SettingsPage, width: Dp, back: () -> Unit, open: (SettingsPage) -> Unit) {
    val power = LocalUltraPower.current
    val selected = page.detail()
    val section = selected.section()
    var collapsed by remember(page) { mutableStateOf(false) }
    val items = remember(section, power, collapsed) {
        val sections = if (power) listOf(SettingsPage.Management) else settingsSections
        sections.flatMap { parent ->
            if (parent == section && !collapsed) listOf(parent) + settingsChildren[parent].orEmpty() else listOf(parent)
        }
    }
    // Position deep links on the first frame, then use measured rows for font scaling and resizes.
    val height = LocalConfiguration.current.screenHeightDp
    val index = items.indexOf(selected)
    val fontScale = LocalDensity.current.fontScale
    val visibleRows = ((height - 112) / (55 * fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(1)
    val state = rememberLazyListState(initialFirstVisibleItemIndex =
        if (index < visibleRows) 0 else (index - minOf(2, visibleRows - 1)).coerceAtLeast(0))
    LaunchedEffect(items, selected, height, width, fontScale) {
        fun visible() = state.layoutInfo.run {
            visibleItemsInfo.any { it.index == index && it.offset >= 0 && it.offset + it.size <= viewportEndOffset }
        }
        if (index >= 0 && !visible()) {
            state.scrollToItem((index - 1).coerceAtLeast(0))
            // On a short display the previous, wrapped label can occupy most of the rail.
            if (!visible()) state.scrollToItem(index)
        }
    }
    val compact = width.value < 225 * fontScale
    val showIcons = width.value >= 172 * fontScale.coerceAtLeast(1f)
    val gutter = if (compact) 6.dp else 10.dp
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(width).fillMaxHeight()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = gutter),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SettingsBackButton(back)
            Box(Modifier.weight(1f).semantics { heading() }) {
                if (compact) ProvideTextStyle(MaterialTheme.typography.titleMedium) {
                    ActionLabel("Settings", FontWeight.ExtraBold)
                } else Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().selectableGroup(), state = state,
            contentPadding = PaddingValues(start = gutter, end = gutter, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            itemsIndexed(items, key = { _, item -> item.name }) { position, item ->
                val current = item == selected
                val parent = item in settingsChildren
                val child = item !in settingsSections
                val expanded = item == section && !collapsed && parent
                val group = if (child) settingsChildren.getValue(section) else settingsNavigationGroups.first { item in it }
                val previous = items.getOrNull(position - 1)
                val next = items.getOrNull(position + 1)
                val shape = if (current) RoundedCornerShape(24.dp) else settingsLinkShape(
                    previous == null || previous == selected || previous !in group,
                    next == null || next == selected || next !in group,
                )
                val fill = when {
                    current -> scheme.primary
                    expanded -> lerp(scheme.surfaceContainer, scheme.primary, .15f)
                    child -> lerp(scheme.surfaceContainer, scheme.primary, .055f)
                    else -> scheme.surfaceContainer
                }
                val tint = fill.readableInk()
                Row(Modifier.fillMaxWidth().padding(start = if (child) gutter + 5.dp else 0.dp,
                    top = if (!child && item == group.first() && position > 0) 9.dp else 0.dp)
                    .clip(shape).background(fill)
                    .semantics { if (parent) stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .selectable(current, role = Role.Tab, onClick = {
                        if (current && parent) collapsed = !collapsed
                        else if (!current) open(item)
                    })
                    .heightIn(min = 48.dp).padding(horizontal = if (compact) 8.dp else 13.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (showIcons) Icon(item.icon, null, Modifier.size(if (child) 18.dp else 21.dp), tint = tint)
                    val type = if (compact || child) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge
                    val weight = if (current || item == section) FontWeight.Bold else FontWeight.Medium
                    Box(Modifier.weight(1f)) {
                        if (compact) ProvideTextStyle(type.copy(color = tint)) { ActionLabel(item.title, weight) }
                        else Text(item.title, style = type, color = tint, fontWeight = weight)
                    }
                    if (parent) Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null, Modifier.size(17.dp), tint = tint)
                }
            }
        }
    }
}
