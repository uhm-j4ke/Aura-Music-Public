package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalSettingsSplit = staticCompositionLocalOf { false }

internal val settingsSections = listOf(
    SettingsPage.Appearance, SettingsPage.Playback, SettingsPage.Downloads, SettingsPage.Lyrics,
    SettingsPage.Accounts, SettingsPage.Sources, SettingsPage.Management, SettingsPage.About,
)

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
    val visibleRows = ((height - 112) / (51 * fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(1)
    val state = rememberLazyListState(initialFirstVisibleItemIndex =
        if (index < visibleRows) 0 else (index - minOf(2, visibleRows - 1)).coerceAtLeast(0))
    LaunchedEffect(items, selected, height, width, fontScale) {
        val info = state.layoutInfo
        if (index >= 0 && info.visibleItemsInfo.none {
                it.index == index && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset
            }) state.scrollToItem((index - 1).coerceAtLeast(0))
    }
    val ink = LocalContentColor.current
    val compact = width.value < 208 * fontScale
    Column(Modifier.width(width).fillMaxHeight().background(ink.copy(alpha = .035f))) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Settings", Modifier.weight(1f).semantics { heading() },
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = state,
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            items(items, key = { it.name }) { item ->
                val current = item == selected
                val parent = item in settingsChildren
                val child = item !in settingsSections
                val scheme = MaterialTheme.colorScheme
                val tint = if (current) scheme.onPrimary else ink
                Row(Modifier.fillMaxWidth().padding(start = if (child) 14.dp else 0.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (current) scheme.primary else Color.Transparent)
                    .selectable(current, role = Role.Tab, onClick = {
                        if (current && parent) collapsed = !collapsed
                        else if (!current) open(item)
                    })
                    .heightIn(min = 48.dp).padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (!compact) Icon(item.icon, null, Modifier.size(19.dp), tint = tint)
                    val type = if (compact || child) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge
                    val weight = if (current || item == section) FontWeight.Bold else FontWeight.Medium
                    Box(Modifier.weight(1f)) {
                        if (compact) ProvideTextStyle(type.copy(color = tint)) { ActionLabel(item.title, weight) }
                        else Text(item.title, style = type, color = tint, fontWeight = weight)
                    }
                    if (parent) Icon(if (item == section && !collapsed) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null, Modifier.size(17.dp), tint = tint)
                }
            }
        }
    }
}
