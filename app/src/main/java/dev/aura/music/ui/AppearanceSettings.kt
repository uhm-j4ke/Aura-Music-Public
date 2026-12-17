package dev.aura.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import dev.aura.music.data.Track

@Composable
internal fun AppearanceSettings(
    page: SettingsPage,
    prefs: Map<String, String>,
    currentTrack: Track?,
    set: (Map<String, String>) -> Unit,
    open: (SettingsPage) -> Unit,
) {
    val interfaceStyle = InterfaceStyle.from(prefs["interfaceStyle"])
    val playerLayout = PlayerLayout.from(prefs["playerLayout"])
    val dark = !usesLightTheme(prefs)
    val playerBackground = PlayerBackground.selected(prefs)
    val interfaceBackground = if (parseColour(prefs[BROWSE_COLOUR]) == null) appBackground(prefs, interfaceStyle).label else "Custom"
    val motion = LocalInterfaceMotion.current
    val appMotion = LocalAppMotion.current
    val reducedMotion = prefs["reducedMotion"] == "true"
    val motionStyle = MotionStyle.from(prefs[MOTION_STYLE])
    val track = currentTrack ?: Track("appearance-preview", "Track title", "Artist")
    when (page) {
        SettingsPage.Appearance -> {
            SettingsPanel {
                SettingToggle("Simple interface", prefs[SIMPLE_INTERFACE] == "true",
                    summary = "Focus on music with fewer shortcuts, a simpler Home and roomier lists.") {
                    set(mapOf(SIMPLE_INTERFACE to it.toString()))
                }
            }
            SettingsPanel {
                val available = android.os.Build.VERSION.SDK_INT >= 33
                val enabled = prefs[LIQUID_GLASS] == "true"
                SettingToggle("Liquid Glass", enabled, summary = when {
                    !available -> "Live refraction needs Android 13 or newer. Your normal colours stay active."
                    enabled && appMotion?.dockFrost == false -> "Paused by power or motion settings."
                    else -> "Bend the background through the dock, playback button and menus. Keep your colour tints."
                }) { set(mapOf(LIQUID_GLASS to it.toString())) }
            }
            if (LocalSettingsSplit.current) return
            SettingsPanel(spacing = 0.dp) {
                SettingsLink(SettingsPage.Interface, "Home, Search and Library · ${interfaceStyle.label}", open)
                HorizontalDivider()
                SettingsLink(SettingsPage.Player, "Now Playing controls · ${playerLayout.label}", open)
            }
            SettingsPanel(spacing = 0.dp) {
                val motionLabel = when {
                    reducedMotion -> "Reduced motion"
                    appMotion?.systemAnimations == false -> "Android animations off"
                    appMotion?.batterySaver == true -> "Battery Saver"
                    motionStyle != MotionStyle.MatchAppearance -> motionStyle.label
                    else -> "Animations on"
                }
                SettingsLink(SettingsPage.Dock, if (prefs[PILL_PLAYER] == "true") "Pill mini-player"
                    else "${DockStyle.from(prefs).name} · ${effectiveDockLayout(prefs).label}", open)
                HorizontalDivider()
                SettingsLink(SettingsPage.Motion, motionLabel, open)
            }
            SettingsPanel(spacing = 0.dp) {
                SettingsLink(SettingsPage.Theme, if (dark) "Dark" else "Light", open)
                HorizontalDivider()
                SettingsLink(SettingsPage.Background, "App colours, dock and Now Playing", open)
                HorizontalDivider()
                SettingsLink(SettingsPage.AppIcon, "Home screen and app drawer", open)
            }
        }
        SettingsPage.Interface -> {
            AppearanceOptions(InterfaceStyle.available.map { it.label }, interfaceStyle.label) {
                set(mapOf("interfaceStyle" to it))
            }
            SettingsPanel {
                SettingToggle("Blurred song outlines", songOutlinePreference(prefs, interfaceStyle),
                    summary = "Show artwork-tinted song tiles in ${interfaceStyle.label}.") { enabled ->
                    set(mapOf(songOutlineKey(interfaceStyle) to enabled.toString()))
                }
            }
            Text("Preview", style = MaterialTheme.typography.titleMedium)
            Crossfade(interfaceStyle, animationSpec = tween(if (motion) 180 else 0), label = "interface-preview") { style ->
                PreviewPhone("${style.label} app interface") { InterfacePreview(style, track, prefs) }
            }
            if (!LocalSettingsSplit.current) SettingsPanel { SettingsLink(SettingsPage.Background, interfaceBackground, open) }
        }
        SettingsPage.Player -> {
            AppearanceOptions(PlayerLayout.available.map { it.label }, playerLayout.label) {
                set(playerLayoutPreset(PlayerLayout.from(it)))
            }
            if (playerLayout == PlayerLayout.Classic) {
                Text("Classic shroud", style = MaterialTheme.typography.titleMedium)
                AppearanceDescription("White uses red controls. Black uses blue.")
                AppearanceOptions(ClassicShroud.entries.map { it.name }, ClassicShroud.from(prefs[ClassicShroud.preferenceKey]).name) {
                    set(mapOf(ClassicShroud.preferenceKey to it))
                }
            }
            Text("Preview", style = MaterialTheme.typography.titleMedium)
            Crossfade(playerLayout, animationSpec = tween(if (motion) 180 else 0), label = "player-preview") { layout ->
                PreviewPhone("${layout.label} player layout") { PlayerPreview(layout, track, prefs) }
            }
            if (!LocalSettingsSplit.current) SettingsPanel { SettingsLink(SettingsPage.Background, playerBackground.label, open) }
        }
        SettingsPage.Theme -> SettingsPanel {
            AppearanceOptions(listOf("Dark", "Light"), if (dark) "Dark" else "Light") { set(mapOf("theme" to it)) }
        }
        SettingsPage.AppIcon -> LauncherIconSettings()
        SettingsPage.Background -> {
            ColourPanel(prefs, set)
            SettingsPanel {
                Text("App background", style = MaterialTheme.typography.titleMedium)
                AppearanceDescription(if (parseColour(prefs[BROWSE_COLOUR]) != null) "Custom colour active. Pick a background below to replace it." else "Solid black applies to browsing and Settings across appearances.")
                AppearanceOptions(AppBackground.entries.map { it.label }, interfaceBackground) { label ->
                    set(appBackgroundSettings(interfaceStyle, AppBackground.entries.first { it.label == label }) + (BROWSE_COLOUR to ""))
                }
            }
            SettingsPanel {
                Text("Now Playing background", style = MaterialTheme.typography.titleMedium)
                val options = PlayerBackground.options(playerLayout)
                AppearanceOptions(options.map { it.label }, playerBackground.label) { label ->
                    set(options.first { it.label == label }.settings(playerLayout))
                }
                val explanation = when (playerBackground) {
                    PlayerBackground.Colours -> "An abstract gradient sampled from the cover."
                    PlayerBackground.Blur -> "The cover itself, softened behind the controls."
                    PlayerBackground.FullCover, PlayerBackground.LiveBlur, PlayerBackground.Solid -> null
                }
                explanation?.let { AppearanceDescription(it) }
                if (currentTrack?.artwork != null && playerBackground in setOf(PlayerBackground.Colours, PlayerBackground.Blur)) {
                    val look = rememberPlayerLook(currentTrack.artwork)
                    Box(Modifier.fillMaxWidth().height(66.dp).clip(RoundedCornerShape(12.dp))) {
                        ArtworkBackdrop(look, moving = false)
                        if (playerBackground == PlayerBackground.Blur) PlayerSoftCover(currentTrack.artwork, look.foreground)
                    }
                }
            }
        }
        SettingsPage.Dock -> {
            val pill = prefs[PILL_PLAYER] == "true"
            val style = DockStyle.from(prefs)
            SettingsPanel {
                SettingToggle("Pill mini-player", pill, summary = if (pill)
                    "Turn off to restore your saved dock layout and shape."
                    else "Split the player and tabs into two rounded bars.") {
                    set(mapOf(PILL_PLAYER to it.toString()))
                }
                DockStylePreview(interfaceStyle, prefs, style.rounded(interfaceStyle), pill)
                Text(if (pill) "Dock icons" else "Dock style", style = MaterialTheme.typography.titleMedium)
                ChoiceStrip(if (pill) "Dock icons" else "Dock style", DockStyle.entries.map { it.name }, style.name,
                    { set(mapOf(DOCK_STYLE to it)) })
                AppearanceDescription(when (style) {
                    DockStyle.Theme -> if (pill) "Match icons to your app appearance." else "Match the dock to your app appearance."
                    DockStyle.Rounded -> if (pill) "Use Pulse and Spotify icons." else "Use Pulse and Spotify tabs and icons."
                    DockStyle.Standard -> if (pill) "Use Classic and Ember icons." else "Use Classic and Ember tabs and icons."
                })
            }
            if (!pill) SettingsPanel {
                Text("Dock layout", style = MaterialTheme.typography.titleMedium)
                val fixed = fixedDockLayout(prefs)
                ChoiceStrip("Dock layout", listOf("Auto") + DockLayout.entries.map { it.name },
                    fixed?.name ?: "Auto", { set(mapOf(DOCK_LAYOUT_OVERRIDE to it)) })
                AppearanceDescription(when (fixed) {
                    null -> "Use saved layouts on phones and a unified dock in landscape and tablet mode."
                    DockLayout.Unified -> "Keep the player and tabs together."
                    DockLayout.Split -> "Separate the player and tabs."
                })
            }
            SettingsPanel {
                Text("Behaviour", style = MaterialTheme.typography.titleMedium)
                AppearanceSwitch("Minimise in phone portrait", "Show the cover alone after 10 seconds of inactivity.",
                    prefs["dockMinimised"] == "true") { set(mapOf("dockMinimised" to it.toString())) }
                AppearanceSwitch("Minimise in landscape and tablet mode", "Shrink the player to its cover after 10 seconds and keep the dock centred.",
                    prefs[LANDSCAPE_MINIMISE] != "false") { set(mapOf(LANDSCAPE_MINIMISE to it.toString())) }
                if (liveDockBlurSupported() && prefs["effects"] != "Lite" && !glassEnabled(prefs, true)) {
                    HorizontalDivider()
                    AppearanceSwitch("Vibrant dock blur", "Bring out the colours in the live blur.",
                        prefs[VIBRANT_DOCK_BLUR] == "true") {
                        set(mapOf(VIBRANT_DOCK_BLUR to it.toString()))
                    }
                }
            }
        }
        SettingsPage.Motion -> {
            SettingsPanel {
                Text("Motion style", style = MaterialTheme.typography.titleMedium)
                AppearanceOptions(MotionStyle.entries.map { it.label }, motionStyle.label) { label ->
                    set(mapOf(MOTION_STYLE to MotionStyle.entries.first { it.label == label }.name))
                }
                HorizontalDivider()
                AppearanceSwitch("Staggered entrances", "Bring rows in one by one when a section opens.",
                    prefs[STAGGERED_ENTRANCES] != "false") {
                    set(mapOf(STAGGERED_ENTRANCES to it.toString()))
                }
                HorizontalDivider()
                AppearanceSwitch("Stagger on scroll", "Bring songs, playlists and cards into view as you scroll.",
                    scrollStaggerEnabled(prefs)) {
                    set(mapOf(SCROLL_STAGGERED_ENTRANCES to it.toString()))
                }
            }
            SettingsPanel {
                AppearanceSwitch("Reduce motion", "Use fewer transitions and keep artwork still.",
                    reducedMotion) {
                    set(mapOf("reducedMotion" to it.toString()))
                }
                if (!reducedMotion) {
                    when {
                        appMotion?.systemAnimations == false -> AppearanceDescription(
                            "Android animations are off. Turn them on in Android settings to restore motion in Aura.")
                        appMotion?.batterySaver == true -> AppearanceDescription(
                            "Battery Saver pauses artwork motion, seek waves and live dock blur. Tabs and buttons still animate.")
                        else -> Unit
                    }
                }
                HorizontalDivider()
                AppearanceSwitch("Predicted swipe", "Preview the previous screen as you swipe back.",
                    prefs[PREDICTED_SWIPE] != "false") {
                    set(mapOf(PREDICTED_SWIPE to it.toString()))
                }
                HorizontalDivider()
                AppearanceSwitch("Lightweight effects", "Use a static dock surface and stop animated background colours.",
                    prefs["effects"] == "Lite") {
                    set(mapOf("effects" to if (it) "Lite" else "Balanced"))
                }
            }
        }
        else -> Unit
    }
}

@Composable
private fun AppearanceDescription(text: String) {
    Text(text, color = Muted, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun DockStylePreview(style: InterfaceStyle, prefs: Map<String, String>, rounded: Boolean, pill: Boolean) {
    var tab by remember { mutableStateOf("Search") }
    val palette = DockColours(parseColour(prefs[DOCK_COLOUR]), parseColour(prefs[BUTTON_COLOUR]))
    val look = appInterfaceLook(style, null, usesLightTheme(prefs), appBackground(prefs, style) == AppBackground.Black)
        .withBackground(parseColour(prefs[BROWSE_COLOUR])).withBackground(palette.background)
    val shape = if (pill) RoundedCornerShape(50) else RoundedCornerShape(if (rounded) 32.dp else 28.dp)
    CompositionLocalProvider(
        LocalDockColours provides palette, LocalContentColor provides look.foreground,
        LocalClassicInterface provides (style == InterfaceStyle.Classic),
        LocalEmberInterface provides (style == InterfaceStyle.Ember),
        LocalPulseInterface provides (style == InterfaceStyle.Pulse),
        LocalExpressiveInterface provides DockStyle.Theme.rounded(style), LocalSpotifyStyle provides false,
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.widthIn(max = 400.dp).fillMaxWidth().clip(shape).background(look.background)
                .border(1.dp, look.foreground.copy(alpha = .14f), shape)) {
                DockNavigation(tab, LocalInterfaceMotion.current, { tab = it }, Modifier.fillMaxWidth(), rounded)
            }
        }
    }
}

@Composable
private fun AppearanceSwitch(
    label: String,
    summary: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    SettingToggle(label, checked, summary, onChange)
}

@Composable
private fun AppearanceOptions(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    ChoiceStrip("Options", options, selected, onSelect)
}

@Composable
private fun PreviewPhone(label: String, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = minOf(220.dp, maxWidth)
        val outline = RoundedCornerShape(20.dp)
        Layout(
            content = { Box(Modifier.fillMaxSize()) { content() } },
            modifier = Modifier.width(width).height(width * 1.98f).clip(outline)
                .background(Color(0xFF161C17)).border(1.dp, LocalContentColor.current.copy(alpha = .4f), outline)
                .clearAndSetSemantics { contentDescription = label },
        ) { children, constraints ->
            val phoneWidth = 390.dp.roundToPx()
            val phoneHeight = 772.dp.roundToPx()
            val phone = children.single().measure(Constraints.fixed(phoneWidth, phoneHeight))
            val scale = constraints.maxWidth.toFloat() / phoneWidth
            layout(constraints.maxWidth, constraints.maxHeight) {
                phone.placeWithLayer(0, 0) {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                }
            }
        }
    }
}

@Composable
private fun InterfacePreview(style: InterfaceStyle, track: Track, prefs: Map<String, String>) {
    val light = usesLightTheme(prefs, style)
    val solidBlack = prefs[SOLID_BLACK_BACKGROUND] == "true"
    val cover = rememberPlayerLook(track.artwork.takeUnless { solidBlack })
    val look = remember(style, cover, light, solidBlack) { appInterfaceLook(style, cover, light, solidBlack) }.withBackground(LocalBrowseColour.current)
    val unique = style == InterfaceStyle.Pulse || style == InterfaceStyle.Unique || style == InterfaceStyle.Spotify
    val spotify = style == InterfaceStyle.Spotify
    val ember = style == InterfaceStyle.Ember
    val recent = remember(track) { listOf(track, Track("appearance-secondary", "Another track", "Artist")) }
    val theme = remember(look, style) {
        when (style) {
            InterfaceStyle.Pulse -> pulseColorScheme(look)
            InterfaceStyle.Spotify -> spotifyColorScheme(look)
            InterfaceStyle.Ember -> emberColorScheme(look)
            else -> browsingColorScheme(look)
        }
    }
    val typography = when {
        unique -> uniqueTypography()
        ember -> Typography()
        else -> classicBrowsingTypography(Typography())
    }
    MaterialTheme(colorScheme = theme, typography = typography) {
        CompositionLocalProvider(
            LocalContentColor provides look.foreground,
            LocalNeutralSettingsControls provides false,
            LocalClassicInterface provides (style == InterfaceStyle.Classic),
            LocalExpressiveInterface provides (style != InterfaceStyle.Classic && !ember),
            LocalUniqueInterface provides unique,
            LocalPulseInterface provides (style == InterfaceStyle.Pulse),
            LocalSpotifyStyle provides spotify,
            LocalEmberInterface provides ember,
            LocalSongOutlinePreference provides songOutlinePreference(prefs, style),
            LocalInterfaceMotion provides false,
        ) {
            BrowsingDockLayout(
                dock = { modifier ->
                    FloatingPlaybackDock(track, true, 84_000L, 240_000L, "Home", look.withBackground(LocalDockColours.current.background), false, {}, {}, {}, {},
                        modifier, layout = effectiveDockLayout(prefs + ("interfaceStyle" to style.label)),
                        rounded = DockStyle.from(prefs).rounded(style),
                        controlsStyle = playerControlsStyle(prefs, false), navigationMotion = false)
                },
                backdrop = { AppBackgroundSurface(look, appBackground(prefs, style), track.artwork, false, solidBlack) },
            ) {
                HomeContent(recent, emptyList(), "All", false, null, personalMix = recent)
            }
        }
    }
}

@Composable
private fun PlayerPreview(layout: PlayerLayout, track: Track, prefs: Map<String, String>) {
    val previewPrefs = prefs + playerLayoutPreset(layout)
    val backdrop = playerBackdropMode(previewPrefs)
    val cover = rememberPlayerLook(track.artwork)
    val controlsStyle = playerControlsStyle(previewPrefs, false)
    val look = playerPresetLook(cover, layout, backdrop.fullCover, playerUsesLightTheme(previewPrefs),
        controlsStyle.classicShroud)
    val unique = layout.usesUniqueLayout
    val spotify = layout == PlayerLayout.Spotify
    val ember = layout == PlayerLayout.Ember
    val typography = if (spotify || unique) uniqueTypography() else Typography()
    val scheme = when {
        spotify -> spotifyColorScheme(look)
        ember -> emberColorScheme(look)
        else -> browsingColorScheme(look)
    }
    MaterialTheme(colorScheme = scheme, typography = typography) {
        CompositionLocalProvider(
            LocalContentColor provides look.foreground,
            LocalExpressiveInterface provides unique,
            LocalUniqueInterface provides unique,
            LocalSpotifyStyle provides spotify,
            LocalEmberInterface provides ember,
            LocalInterfaceMotion provides false,
            LocalPlayerControlsStyle provides controlsStyle,
        ) {
            Box(Modifier.fillMaxSize()) {
                if (ember) EmberPlayerBackdrop(look, track.artwork, backdrop, false)
                else if (backdrop.spotifyLiveBlur) SpotifyLiveBackdrop(look, track.artwork, false)
                else if ((spotify || layout == PlayerLayout.Pulse) && !backdrop.fullCover && !backdrop.blurredCover) SpotifyBackdrop(look)
                else {
                    val shroud = controlsStyle.classicShroud.takeIf { layout == PlayerLayout.Classic }
                    ArtworkBackdrop(look, false, artwork = track.artwork,
                        fullScreenCover = backdrop.fullCover, classicShroud = shroud)
                    if (backdrop.blurredCover) PlayerSoftCover(track.artwork, look.foreground, shroud)
                }
                PlayerMainScreen(PlayerViewState(track, playing = true, position = 84_000L, duration = 240_000L),
                    look, PlayerActions(), motion = false, fullScreenCover = backdrop.fullCover)
            }
        }
    }
}
