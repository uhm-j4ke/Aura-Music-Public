package dev.aura.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val LocalPulseInterface = staticCompositionLocalOf { false }
internal val PulsePlum = Color(0xFF601B58)
internal val PulseViolet = Color(0xFF6427A9)
internal val PulseCitron = Color(0xFFE3F642)
internal val PulsePeriwinkle = Color(0xFFAFB7FD)
internal val PulseCoral = Color(0xFFFFA69F)
internal val PulsePeach = Color(0xFFFFC6B2)
internal val PulseDockColors = listOf(PulseCitron, PulsePeriwinkle, PulseCoral)

internal fun migratePulsePreferences(prefs: Map<String, String>): Map<String, String> = buildMap {
    val legacy = when (prefs["interfaceStyle"]) {
        InterfaceStyle.Expressive.label -> InterfaceStyle.Expressive
        InterfaceStyle.Unique.label -> InterfaceStyle.Unique
        else -> null
    }
    if (legacy != null) {
        put("interfaceStyle", InterfaceStyle.Pulse.label)
        val pulseDock = dockLayoutPreference(InterfaceStyle.Pulse)
        val pulseView = libraryViewPreference(InterfaceStyle.Pulse)
        if (prefs[pulseDock] == null) prefs[dockLayoutPreference(legacy)]?.let { put(pulseDock, it) }
        if (prefs[pulseView] == null) prefs[libraryViewPreference(legacy)]?.let { put(pulseView, it) }
    }
    val oldPlayer = prefs["playerLayout"]
    if (oldPlayer != PlayerLayout.Pulse.label && PlayerLayout.from(oldPlayer) == PlayerLayout.Pulse)
        put("playerLayout", PlayerLayout.Pulse.label)
}

internal fun pulseLook(cover: PlayerLook?, light: Boolean): PlayerLook {
    val base = if (light) Color(0xFFF4EAF9) else Color(0xFF201726)
    val tones = if (light) listOf(Color(0xFFEDE0F6), Color(0xFFF5E5F0))
        else listOf(Color(0xFF2E233C), Color(0xFF362436))
    return PlayerLook(base, if (light) Color.Black else Color.White, tones.mapIndexed { index, tone ->
        cover?.accents?.getOrNull(index)?.let { lerp(tone, it, .09f) } ?: tone
    })
}

internal fun pulseColorScheme(look: PlayerLook): ColorScheme {
    val light = look.foreground == Color.Black
    return browsingColorScheme(look).copy(
        primary = if (light) PulseViolet else Color(0xFFE0C2FF),
        onPrimary = if (light) Color.White else Color(0xFF37134F),
        primaryContainer = if (light) Color(0xFFE9D6FA) else Color(0xFF4F2B6A),
        onPrimaryContainer = if (light) Color(0xFF32144B) else Color(0xFFF5E6FF),
        secondaryContainer = if (light) Color(0xFFE7DCF4) else Color(0xFF3D304B),
        onSecondaryContainer = look.foreground,
        surfaceContainerLow = if (light) Color(0xFFF1E5F8) else Color(0xFF2B2033),
        surfaceContainerHigh = if (light) Color(0xFFEBDCFA) else Color(0xFF3D2D48),
        outline = if (light) Color(0xFF786584) else Color(0xFFC7AECF),
    )
}

@Composable
internal fun PulseIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.size(48.dp),
    container: Color = LocalContentColor.current.copy(alpha = .09f),
    ink: Color = LocalContentColor.current,
    size: Dp = 23.dp,
    corner: Dp = 18.dp,
    selected: Boolean? = null,
    motion: Boolean = LocalInterfaceMotion.current,
    loading: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val preference = LocalMotionStyle.current
    // Material 3 Expressive prioritises the pressed outline over the resting or selected outline.
    val radius by animateDpAsState(when { pressed -> 10.dp; selected == true -> minOf(corner, 13.dp); else -> corner },
        if (motion) preference.spec(spring(dampingRatio = .70f, stiffness = 540f)) else snap(),
        label = "Pulse icon corners")
    val tone by animateColorAsState(container, if (motion) spring(stiffness = 650f) else snap(), label = "Pulse icon colour")
    val semantics = if (selected == null) Modifier else Modifier.semantics { this.selected = selected }
    FilledIconButton(onClick, modifier.then(semantics).expressivePressMotion(interaction, motion),
        shape = RoundedCornerShape(radius), interactionSource = interaction,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = tone, contentColor = ink)) {
        if (loading) PulseLoadingGlyph(Modifier.size(24.dp), ink)
        else Icon(icon, label, Modifier.size(size))
    }
}

@Composable
internal fun PulseAction(label: String, icon: ImageVector, tone: Color, onClick: () -> Unit, ink: Color = Color.Black, enabled: Boolean = true) {
    PulseButton(label, onClick, icon = icon, enabled = enabled, tone = tone, ink = ink)
}

internal enum class BrowseButtonStyle { Filled, Tonal, Outlined, Text }

@Composable
private fun PulseButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BrowseButtonStyle = BrowseButtonStyle.Filled,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    tone: Color = when (style) {
        BrowseButtonStyle.Filled -> MaterialTheme.colorScheme.primary
        BrowseButtonStyle.Tonal -> MaterialTheme.colorScheme.secondaryContainer
        else -> Color.Transparent
    },
    ink: Color = if (style == BrowseButtonStyle.Filled) MaterialTheme.colorScheme.onPrimary
        else LocalContentColor.current,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalInterfaceMotion.current
    val preference = LocalMotionStyle.current
    val radius by animateDpAsState(if (pressed) 13.dp else 28.dp,
        if (motion) preference.spec(spring(dampingRatio = .70f, stiffness = 540f)) else snap(),
        label = "Pulse action corners")
    Button(onClick, modifier.heightIn(min = 48.dp).pulseSectionButton().expressivePressMotion(interaction, motion),
        enabled = enabled, shape = RoundedCornerShape(radius), interactionSource = interaction,
        elevation = null,
        border = if (style == BrowseButtonStyle.Outlined)
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 1f else .35f)) else null,
        colors = ButtonDefaults.buttonColors(containerColor = tone, contentColor = ink,
            disabledContainerColor = tone.copy(alpha = tone.alpha * .33f)),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp)) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        ActionLabel(label, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun BrowseButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: BrowseButtonStyle = BrowseButtonStyle.Filled,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    compact: Boolean = false,
) {
    if (LocalPulseInterface.current) PulseButton(label, onClick, modifier, style, enabled, icon)
    else {
        val content: @Composable RowScope.() -> Unit = {
            if (icon != null) {
                Icon(icon, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            ActionLabel(label)
        }
        val padding = if (compact) PaddingValues(horizontal = 8.dp, vertical = 8.dp) else ButtonDefaults.ContentPadding
        when (style) {
            BrowseButtonStyle.Filled -> Button(onClick, modifier, enabled, contentPadding = padding, content = content)
            BrowseButtonStyle.Tonal -> FilledTonalButton(onClick, modifier, enabled, contentPadding = padding, content = content)
            BrowseButtonStyle.Outlined -> OutlinedButton(onClick, modifier, enabled, contentPadding = padding, content = content)
            BrowseButtonStyle.Text -> TextButton(onClick, modifier, enabled,
                contentPadding = if (compact) padding else ButtonDefaults.TextButtonContentPadding, content = content)
        }
    }
}

@Composable
internal fun PulseFilter(label: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null,
    modifier: Modifier = Modifier, showCheck: Boolean = false) {
    val ink = LocalContentColor.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalInterfaceMotion.current
    val preference = LocalMotionStyle.current
    val radius by animateDpAsState(when { pressed -> 11.dp; selected -> 16.dp; else -> 24.dp },
        if (motion) preference.spec(spring(dampingRatio = .70f, stiffness = 540f)) else snap(),
        label = "Pulse filter corners")
    FilterChip(selected, onClick, label = { ActionLabel(label, FontWeight.Bold) },
        modifier = modifier.expressivePressMotion(interaction, motion), interactionSource = interaction,
        leadingIcon = icon?.let { leading -> { Icon(leading, null, Modifier.size(17.dp)) } },
        trailingIcon = if (showCheck && selected) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
        shape = RoundedCornerShape(radius), border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = if (ink == Color.Black) Color(0xFFE9DAF4) else Color(0xFF3E3048),
            labelColor = ink, selectedContainerColor = PulseViolet, selectedLabelColor = Color.White,
            selectedTrailingIconColor = Color.White,
        ))
}

@Composable
internal fun PulsePinnedCover(offline: Boolean, size: Dp) {
    val base = if (offline) Color(0xFFFF805F) else Color(0xFF9CAAF9)
    val wave = if (offline) Color(0xFFF0454B) else Color(0xFF7958E0)
    val circle = if (offline) Color(0xFFFFCB44) else Color(0xFFB4C1FF)
    Box(Modifier.size(size).clip(RoundedCornerShape(20.dp)).background(base)) {
        Canvas(Modifier.matchParentSize()) {
            val w = this.size.width
            val h = this.size.height
            val path = Path().apply {
                moveTo(0f, .43f * h)
                cubicTo(.32f * w, -.12f * h, .57f * w, .92f * h, w, .38f * h)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(path, wave)
            drawCircle(circle, .33f * w, Offset(.22f * w, .98f * h))
        }
        val badgeSize = (size * .23f).coerceIn(20.dp, 44.dp)
        Box(Modifier.align(Alignment.BottomEnd).padding(size * .06f).size(badgeSize)
            .clip(RoundedCornerShape(50)).background(Color(0xFFF9F1FC)), contentAlignment = Alignment.Center) {
            Icon(if (offline) Icons.Rounded.Download else Icons.Rounded.Favorite, null,
                Modifier.size(badgeSize * .52f), tint = PulsePlum)
        }
    }
}
