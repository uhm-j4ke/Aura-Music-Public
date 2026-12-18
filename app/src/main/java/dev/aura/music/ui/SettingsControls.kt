package dev.aura.music.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

/** Use the space left after the navigation rail and system insets, including in split screen.
 * Keep both slots composed when crossing the breakpoint so edits survive a resize. */
@Composable
internal fun SettingsPair(
    first: @Composable ColumnScope.() -> Unit, second: @Composable ColumnScope.() -> Unit,
    minimum: Dp = 252.dp,
) {
    val threshold = minimum * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Layout(content = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = first)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = second)
    }, modifier = Modifier.fillMaxWidth()) { slots, constraints ->
        val gap = 14.dp.roundToPx()
        val width = constraints.maxWidth
        val wide = width >= 2 * threshold.roundToPx() + gap
        val left = if (wide) (width - gap) / 2 else width
        val a = slots[0].measure(Constraints.fixedWidth(left))
        val b = slots[1].measure(Constraints.fixedWidth(if (wide) width - gap - left else width))
        val space = if (a.height == 0 || b.height == 0) 0 else gap
        layout(width, if (wide) maxOf(a.height, b.height) else a.height + space + b.height) {
            a.placeRelative(0, 0)
            b.placeRelative(if (wide) left + gap else 0, if (wide) 0 else a.height + space)
        }
    }
}

@Composable
internal fun SettingsHeading(title: String) {
    Text(title, Modifier.padding(start = 6.dp, bottom = 4.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

private val LocalStackValues = staticCompositionLocalOf { false }
private object ControlRow
internal fun Modifier.settingsRow() = layoutId(ControlRow)

/** Size peers in a single layout pass. A slider, chart or help panel keeps its natural height.
 * A wrapped label grows the entire button group without shrinking the font or clipping text. */
@Composable
internal fun SettingsRows(
    modifier: Modifier = Modifier, columns: Int = 1, gap: Dp = 3.dp,
    content: @Composable () -> Unit,
) {
    Layout(content, modifier.fillMaxWidth()) { children, constraints ->
        val width = constraints.maxWidth
        val spacing = gap.roundToPx()
        val cell = (width - (columns - 1) * spacing) / columns
        val peers = children.filter { it.layoutId == ControlRow }
        val height = if (peers.size > 1) peers.maxOf { it.minIntrinsicHeight(cell) } else 0
        val items = children.mapIndexed { index, child ->
            val extra = if (index % columns == columns - 1) width - (cell + spacing) * columns + spacing else 0
            val w = cell + extra
            child.measure(Constraints(minWidth = w, maxWidth = w,
                minHeight = if (child.layoutId == ControlRow) height else 0))
        }
        val rows = items.chunked(columns)
        val heights = rows.map { row -> row.maxOf { it.height } }
        val total = heights.sum() + (rows.size - 1).coerceAtLeast(0) * spacing
        layout(width, total) {
            var y = 0
            rows.forEachIndexed { index, row ->
                row.forEachIndexed { col, item -> item.placeRelative(col * (cell + spacing), y) }
                y += heights[index] + spacing
            }
        }
    }
}

@Composable
internal fun SettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title != null) SettingsHeading(title)
        val scope = this
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            CompositionLocalProvider(LocalStackValues provides (maxWidth < 302.dp * LocalDensity.current.fontScale)) {
                SettingsRows(Modifier.clip(RoundedCornerShape(24.dp))) { scope.content() }
            }
        }
    }
}

@Composable
internal fun SettingsPanel(spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    val fill = MaterialTheme.colorScheme.surfaceContainer
    CompositionLocalProvider(LocalContentColor provides fill.readableInk()) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(fill)
            .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
}

@Composable
private fun SettingsControl(
    title: String, summary: String?, icon: ImageVector?, modifier: Modifier,
    highlighted: Boolean = false, enabled: Boolean = true, destructive: Boolean = false,
    trailing: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val fill = if (highlighted) lerp(scheme.surfaceContainer, scheme.primary, .12f) else scheme.surfaceContainer
    val ink = fill.readableInk()
    val text = if (destructive && !scheme.error.needsDockOutline(fill)) scheme.error else ink
    val visible = if (enabled) 1f else .62f
    CompositionLocalProvider(LocalContentColor provides ink.copy(alpha = visible)) {
        Row(Modifier.settingsRow().fillMaxWidth().scrollEntrance(title).pulseSectionButton()
            .clip(RoundedCornerShape(if (highlighted) 26.dp else 6.dp)).background(fill)
            .then(modifier).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = text.copy(alpha = visible))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, color = text.copy(alpha = visible),
                    fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium)
                if (!summary.isNullOrBlank()) Text(summary, color = ink.copy(alpha = if (enabled) .76f else .64f),
                    style = MaterialTheme.typography.bodyMedium)
            }
            trailing()
        }
    }
}

@Composable
internal fun SettingsGroupRow(
    icon: ImageVector, title: String, summary: String? = null, enabled: Boolean = true,
    destructive: Boolean = false, onClick: () -> Unit,
) {
    SettingsControl(title, summary, icon, Modifier.clickable(enabled, role = Role.Button, onClick = onClick),
        enabled = enabled, destructive = destructive) {
        if (!destructive) Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp))
    }
}

@Composable
internal fun SettingToggle(
    title: String, checked: Boolean, summary: String? = null, enabled: Boolean = true,
    icon: ImageVector? = null, onChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    SettingsControl(title, summary, icon, Modifier.toggleable(checked, enabled, Role.Switch, onChange),
        highlighted = checked && enabled, enabled = enabled) {
        Switch(checked, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(
            checkedTrackColor = scheme.primary, checkedThumbColor = scheme.primary.readableInk(),
            checkedIconColor = scheme.primary, uncheckedBorderColor = scheme.outline,
        ), thumbContent = if (checked) ({ Icon(Icons.Rounded.Check, null, Modifier.size(15.dp)) }) else null)
    }
}

@Composable
internal fun SettingChoice(
    label: String, options: List<String>, selected: String, icon: ImageVector,
    format: (String) -> String = { it }, change: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.settingsRow(), propagateMinConstraints = true) {
        val stack = LocalStackValues.current
        val value = format(selected)
        SettingsControl(label, value.takeIf { stack }, icon, Modifier.clickable(role = Role.Button) { open = true }) {
            if (!stack) Text(value, Modifier.background(LocalContentColor.current.copy(.08f), CircleShape)
                .padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(20.dp))
        }
        AuraPopup(open, { open = false }) {
            options.forEach { value ->
                AuraMenuItem(text = { Text(format(value)) }, onClick = { open = false; change(value) },
                    trailingIcon = if (value == selected) ({ Icon(Icons.Rounded.Check, "Selected") }) else null)
            }
        }
    }
}

/** Two rows of joined buttons when a narrow display or large type makes a single strip cramped. */
@Composable
internal fun SettingsOptions(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val oneLine = maxWidth >= (options.size * 76).dp * LocalDensity.current.fontScale
        val count = if (oneLine) options.size else if (maxWidth >= 184.dp * LocalDensity.current.fontScale) 2 else 1
        SettingsRows(columns = count, gap = 4.dp) {
            options.forEachIndexed { index, choice ->
                val active = selected == choice
                val fill = if (active) scheme.primary else scheme.surfaceContainer
                val start = if (index % count == 0 || active) 26.dp else 7.dp
                val end = if ((index + 1) % count == 0 || index == options.lastIndex || active) 26.dp else 7.dp
                Box(Modifier.settingsRow().clip(RoundedCornerShape(start, end, end, start)).background(fill)
                    .selectable(active, role = Role.RadioButton) { onSelect(choice) }
                    .heightIn(min = 50.dp).padding(horizontal = 5.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center) {
                    Text(choice, color = fill.readableInk(), style = MaterialTheme.typography.labelLarge,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
