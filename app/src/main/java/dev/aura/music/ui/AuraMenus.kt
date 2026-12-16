package dev.aura.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

@Composable
internal fun auraMenuShape(sheet: Boolean = false): RoundedCornerShape = when {
    LocalPulseInterface.current -> if (sheet) RoundedCornerShape(topStart = 32.dp, topEnd = 24.dp)
        else RoundedCornerShape(topStart = 26.dp, topEnd = 16.dp, bottomEnd = 26.dp, bottomStart = 16.dp)
    LocalClassicInterface.current -> if (sheet) RoundedCornerShape(topStart = 21.dp, topEnd = 21.dp) else RoundedCornerShape(14.dp)
    LocalEmberInterface.current -> if (sheet) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(16.dp)
    else -> if (sheet) RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp) else RoundedCornerShape(11.dp)
}

@Composable
internal fun auraMenuSurface(): Color {
    // A menu can live outside the browsing MaterialTheme, including the song actions sheet.
    LocalDockColours.current.background?.let { return it }
    LocalBrowseColour.current?.let { return it }
    val surface = MaterialTheme.colorScheme.surface
    val light = surface.luminance() > .37f
    return when {
        LocalPulseInterface.current -> if (light) Color(0xffeedbf8) else lerp(surface, Color(0xff654079), .32f)
        LocalClassicInterface.current -> if (light) Color(0xfffffaf3) else Color(0xff292522)
        LocalEmberInterface.current -> if (light) Color(0xffffeee3) else Color(0xff332226)
        else -> if (light) Color(0xfff5f5f2) else Color(0xff26272a)
    }
}

@Composable
internal fun auraMenuInk(): Color {
    val fill = auraMenuSurface()
    if (LocalDockColours.current.background != null || LocalBrowseColour.current != null) return fill.readableInk()
    return if (fill.luminance() > .37f) Color(0xff201c23) else Color(0xfffbf7fc)
}

// A popup inside a dialog must sample that window, not the page behind the dialog.
@Composable
internal fun rememberChildGlassWindow(): DockFrostSource? =
    LocalGlassWindow.current?.let { rememberGlassWindow(true, it.look) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SheetWithMenus(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val window = rememberChildGlassWindow()
    ModalBottomSheet(onDismissRequest = onDismissRequest, modifier = Modifier.recordGlassWindow(window),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        CompositionLocalProvider(LocalGlassWindow provides window) { content() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackActionSheet(onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val fill = auraMenuSurface()
    val ink = auraMenuInk()
    val custom = LocalDockColours.current.background != null || LocalBrowseColour.current != null
    val shape = auraMenuShape(sheet = true)
    val scheme = MaterialTheme.colorScheme
    val colours = if (custom) scheme.copy(
        surface = fill, surfaceContainerLow = fill, onSurface = ink, onSurfaceVariant = ink,
        primary = ink, onPrimary = fill, secondaryContainer = lerp(fill, ink, .14f),
        onSecondaryContainer = ink, outline = ink.copy(.55f), outlineVariant = ink.copy(.25f),
    ) else scheme
    MaterialTheme(colorScheme = colours) {
        val glass = LocalGlassWindow.current != null
        ModalBottomSheet(onDismissRequest = onDismissRequest, shape = shape,
            containerColor = if (glass) Color.Transparent else fill, contentColor = ink,
            modifier = if (glass) Modifier.liquidMenu(shape, 24.dp, fill, ink)
                else if (custom) Modifier.border(auraMenuBorder(), shape) else Modifier,
            tonalElevation = 0.dp,
            scrimColor = if (custom) Color.Transparent else BottomSheetDefaults.ScrimColor,
            content = content)
    }
}

@Composable
internal fun auraMenuBorder() = BorderStroke(1.dp,
    auraMenuInk().copy(alpha = if (LocalClassicInterface.current) .16f else .12f))

@Composable
internal fun AuraPopup(
    expanded: Boolean, onDismissRequest: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val shape = auraMenuShape()
    val glass = LocalGlassWindow.current != null
    val fill = auraMenuSurface()
    // Material applies this modifier outside its padding and scroll viewport. Create
    // the lens in the popup window only while it exists, including its exit animation.
    val frame = Modifier.widthIn(min = 172.dp, max = 312.dp)
    val surface = if (glass) frame.composed {
        liquidMenu(shape, 18.dp, fill, auraMenuInk())
    } else frame
    DropdownMenu(expanded, onDismissRequest, modifier = surface,
        offset = DpOffset(0.dp, 5.dp), shape = shape, containerColor = if (glass) Color.Transparent else fill,
        tonalElevation = 0.dp, shadowElevation = if (LocalClassicInterface.current) 5.dp else 9.dp,
        border = if (glass) null else auraMenuBorder(), content = content)
}

@Composable
internal fun AuraMenuItem(
    text: @Composable () -> Unit, onClick: () -> Unit, enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null, trailingIcon: (@Composable () -> Unit)? = null,
) {
    val ink = auraMenuInk()
    DropdownMenuItem(text = text, onClick = onClick, enabled = enabled, leadingIcon = leadingIcon,
        trailingIcon = trailingIcon, contentPadding = PaddingValues(horizontal = 15.dp),
        colors = MenuDefaults.itemColors(textColor = ink, leadingIconColor = ink, trailingIconColor = ink))
}
