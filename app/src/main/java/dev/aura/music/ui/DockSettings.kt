package dev.aura.music.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track

// Keep the original keys so existing installations and backups retain their choices.
internal fun dockChoice(prefs: Map<String, String>, wide: Boolean = false) =
    if (prefs[PILL_PLAYER] == "true") "Pill" else effectiveDockLayout(prefs, wide).name

internal fun dockIconChoice(prefs: Map<String, String>) =
    if (DockStyle.from(prefs).rounded(InterfaceStyle.from(prefs["interfaceStyle"]))) DockStyle.Rounded else DockStyle.Standard

internal fun dockChoiceSettings(choice: String) = if (choice == "Pill") mapOf(PILL_PLAYER to "true")
    else mapOf(PILL_PLAYER to "false", DOCK_LAYOUT_OVERRIDE to choice)

internal fun restoreDockChoice(settings: Map<String, String>) =
    if (DOCK_LAYOUT_OVERRIDE in settings && PILL_PLAYER !in settings) settings + (PILL_PLAYER to "false")
    else settings

internal fun minimiseDock(prefs: Map<String, String>, wide: Boolean) =
    if (wide) prefs[LANDSCAPE_MINIMISE] != "false" else
        prefs["dockMinimised"]?.let { it == "true" } ?: (effectiveDockLayout(prefs) == DockLayout.Floating)

@Composable
internal fun DockSettings(
    prefs: Map<String, String>, track: Track?, set: (Map<String, String>) -> Unit,
) {
    val window = LocalConfiguration.current
    val choice = dockChoice(prefs, wideBrowseWindow(window.screenWidthDp, window.screenHeightDp))
    val style = dockIconChoice(prefs)
    val inactive = when {
        !liveDockBlurSupported() -> "Android 12+ required"
        glassEnabled(prefs, true) -> "Liquid Glass active"
        parseColour(prefs[DOCK_COLOUR]) != null -> "Solid dock colour"
        prefs["effects"] == "Lite" || LocalAppMotion.current?.dockFrost == false ->
            "Paused by motion or power settings"
        else -> null
    }
    SettingsPair(first = {
        SettingsHeading("Layout")
        SettingsOptions(listOf("Unified", "Split", "Pill", "Floating"), choice) { set(dockChoiceSettings(it)) }
        DockPreview(prefs, track)
        SettingsHeading("Navigation icons")
        SettingsOptions(listOf(DockStyle.Rounded.name, DockStyle.Standard.name), style.name) {
            set(mapOf(DOCK_STYLE to it))
        }
    }, second = {
        SettingsGroup("Minimise after 10 seconds") {
            SettingToggle("Phone portrait", minimiseDock(prefs, false), icon = Icons.Rounded.PhoneAndroid) {
                set(mapOf("dockMinimised" to it.toString()))
            }
            SettingToggle("Landscape and tablets", minimiseDock(prefs, true), icon = Icons.Rounded.TabletMac) {
                set(mapOf(LANDSCAPE_MINIMISE to it.toString()))
            }
        }
        SettingsGroup {
            SettingToggle("Vibrant dock blur", prefs[VIBRANT_DOCK_BLUR] == "true",
                summary = inactive, enabled = inactive == null, icon = Icons.Rounded.BlurOn) {
                set(mapOf(VIBRANT_DOCK_BLUR to it.toString()))
            }
        }
    })
}

/** Render the same controls at a fixed scale, so layout changes never move the settings below. */
@Composable
private fun DockPreview(prefs: Map<String, String>, current: Track?) {
    val config = LocalConfiguration.current
    val wide = wideBrowseWindow(config.screenWidthDp, config.screenHeightDp)
    val style = InterfaceStyle.from(prefs["interfaceStyle"])
    val palette = DockColours(parseColour(prefs[DOCK_COLOUR]), parseColour(prefs[BUTTON_COLOUR]))
    val look = appInterfaceLook(style, null, usesLightTheme(prefs), appBackground(prefs, style) == AppBackground.Black)
        .withBackground(parseColour(prefs[BROWSE_COLOUR])).withBackground(palette.background)
    val unique = DockStyle.Theme.rounded(style)
    var tab by remember { mutableStateOf("Home") }
    var playing by remember { mutableStateOf(false) }
    var second by remember { mutableStateOf(false) }
    val sample = if (second) Track("preview-2", "Night Drive", "Aura") else current ?: Track("preview", "Radio", "Aura")
    val change = { second = !second }
    CompositionLocalProvider(
        LocalDockColours provides palette, LocalContentColor provides look.foreground,
        LocalClassicInterface provides (style == InterfaceStyle.Classic),
        LocalEmberInterface provides (style == InterfaceStyle.Ember),
        LocalPulseInterface provides (style == InterfaceStyle.Pulse),
        LocalExpressiveInterface provides unique, LocalUniqueInterface provides unique,
        LocalSpotifyStyle provides (style == InterfaceStyle.Spotify),
        LocalLandscapeBrowse provides wide, LocalTabletBrowse provides false,
        LocalInterfaceMotion provides false,
    ) {
        val backdrop = remember(look.background) {
            val ink = look.foreground
            Brush.linearGradient(listOf(ink.copy(.08f), ink.copy(.20f), ink.copy(.11f)))
        }
        Box(Modifier.fillMaxWidth().background(look.background, RoundedCornerShape(18.dp))
            .background(backdrop, RoundedCornerShape(18.dp)), contentAlignment = Alignment.Center) {
            val width = if (wide) 590.dp else 390.dp
            val height = if (effectiveDockLayout(prefs, wide) == DockLayout.Floating) 200.dp else if (wide) 90.dp else 184.dp
            Layout(content = {
                FloatingPlaybackDock(sample, playing, if (second) 100_000L else 28_000L, 220_000L,
                    tab, look, false, { tab = it }, { playing = !playing }, { playing = !playing }, change,
                    Modifier.consumeWindowInsets(WindowInsets.safeDrawing), onPrevious = change,
                    minimise = minimiseDock(prefs, wide),
                    layout = effectiveDockLayout(prefs, wide), pill = prefs[PILL_PLAYER] == "true",
                    rounded = DockStyle.from(prefs).rounded(style), controlsStyle = playerControlsStyle(prefs, false))
            }, modifier = Modifier.widthIn(max = width).fillMaxWidth()) { children, constraints ->
                val w = width.roundToPx()
                val h = height.roundToPx()
                val dock = children.single().measure(Constraints(maxWidth = w, maxHeight = h))
                val scale = constraints.maxWidth.toFloat() / w
                val frame = (h * scale).toInt()
                layout(constraints.maxWidth, frame) {
                    dock.placeWithLayer(0, ((frame - dock.height * scale) / 2).toInt()) {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0f)
                    }
                }
            }
        }
    }
}
