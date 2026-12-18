package dev.aura.music.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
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
            SettingsGroup {
                SettingToggle("Simple interface", prefs[SIMPLE_INTERFACE] == "true", icon = Icons.Rounded.Dashboard) {
                    set(mapOf(SIMPLE_INTERFACE to it.toString()))
                }
                val available = android.os.Build.VERSION.SDK_INT >= 33
                val enabled = prefs[LIQUID_GLASS] == "true"
                SettingToggle("Liquid Glass", enabled, icon = Icons.Rounded.BlurOn, summary = when {
                    !available -> "Requires Android 13 or later."
                    enabled && appMotion?.dockFrost == false -> "Paused by power or motion settings."
                    else -> null
                }) { set(mapOf(LIQUID_GLASS to it.toString())) }
            }
            if (LocalSettingsSplit.current) return
            SettingsLinks(SettingsPage.Interface to interfaceStyle.label, SettingsPage.Player to playerLayout.label, open = open)
            SettingsLinks(SettingsPage.Dock to dockChoice(prefs), SettingsPage.Motion to if (reducedMotion) "Reduced" else null, open = open)
            SettingsLinks(SettingsPage.Theme to if (dark) "Dark" else "Light",
                SettingsPage.Background to interfaceBackground, SettingsPage.AppIcon to null, open = open)
        }
        SettingsPage.Interface -> {
            SettingsPair(first = {
                SettingsOptions(InterfaceStyle.available.map { it.label }, interfaceStyle.label) {
                    set(mapOf("interfaceStyle" to it))
                }
                SettingsGroup {
                    SettingToggle("Blurred song outlines", songOutlinePreference(prefs, interfaceStyle),
                        icon = Icons.Rounded.BlurOn) { enabled ->
                        set(mapOf(songOutlineKey(interfaceStyle) to enabled.toString()))
                    }
                }
            }, second = {
                Crossfade(interfaceStyle, animationSpec = tween(if (motion) 180 else 0), label = "interface-preview") { style ->
                    PreviewPhone("${style.label} app interface") { InterfacePreview(style, track, prefs) }
                }
            })
            if (!LocalSettingsSplit.current) SettingsLinks(SettingsPage.Background to interfaceBackground, open = open)
        }
        SettingsPage.Player -> {
            SettingsPair(first = {
                SettingsOptions(PlayerLayout.available.map { it.label }, playerLayout.label) {
                    set(playerLayoutPreset(PlayerLayout.from(it)))
                }
                if (playerLayout == PlayerLayout.Classic) {
                    SettingsHeading("Classic shroud")
                    SettingsOptions(ClassicShroud.entries.map { it.name }, ClassicShroud.from(prefs[ClassicShroud.preferenceKey]).name) {
                        set(mapOf(ClassicShroud.preferenceKey to it))
                    }
                }
            }, second = {
                Crossfade(playerLayout, animationSpec = tween(if (motion) 180 else 0), label = "player-preview") { layout ->
                    PreviewPhone("${layout.label} player layout") { PlayerPreview(layout, track, prefs) }
                }
            })
            if (!LocalSettingsSplit.current) SettingsLinks(SettingsPage.Background to playerBackground.label, open = open)
        }
        SettingsPage.Theme -> SettingsPair(first = {
            ThemeTile(true, dark) { set(mapOf("theme" to "Dark")) }
        }, second = {
            ThemeTile(false, !dark) { set(mapOf("theme" to "Light")) }
        }, minimum = 132.dp)
        SettingsPage.AppIcon -> LauncherIconSettings()
        SettingsPage.Background -> BackgroundSettings(prefs, currentTrack, set)
        SettingsPage.Dock -> DockSettings(prefs, currentTrack, set)
        SettingsPage.Motion -> {
            SettingsHeading("Motion style")
            SettingsOptions(MotionStyle.entries.map { it.label }, motionStyle.label) { label ->
                set(mapOf(MOTION_STYLE to MotionStyle.entries.first { it.label == label }.name))
            }
            SettingsPair(first = {
                SettingsGroup {
                    SettingToggle("Staggered entrances", prefs[STAGGERED_ENTRANCES] != "false", icon = Icons.Rounded.Layers) {
                        set(mapOf(STAGGERED_ENTRANCES to it.toString()))
                    }
                    SettingToggle("Stagger on scroll", scrollStaggerEnabled(prefs), icon = Icons.Rounded.SwipeVertical) {
                        set(mapOf(SCROLL_STAGGERED_ENTRANCES to it.toString()))
                    }
                    SettingToggle("Preview back swipe", prefs[PREDICTED_SWIPE] != "false", icon = Icons.Rounded.Swipe) {
                        set(mapOf(PREDICTED_SWIPE to it.toString()))
                    }
                }
            }, second = {
                SettingsGroup {
                    SettingToggle("Reduce motion", reducedMotion, icon = Icons.Rounded.MotionPhotosOff,
                        summary = when {
                            reducedMotion -> null
                            appMotion?.systemAnimations == false -> "Android animations are off."
                            appMotion?.batterySaver == true -> "Battery Saver limits animations and blur."
                            else -> null
                        }) { set(mapOf("reducedMotion" to it.toString())) }
                    SettingToggle("Lightweight effects", prefs["effects"] == "Lite", icon = Icons.Rounded.Bolt) {
                        set(mapOf("effects" to if (it) "Lite" else "Balanced"))
                    }
                }
            })
        }
        else -> Unit
    }
}

@Composable
private fun ThemeTile(dark: Boolean, active: Boolean, choose: () -> Unit) {
    val fill = if (dark) Color(0xFF191824) else Color(0xFFF6F5FF)
    val ink = fill.readableInk()
    val outline = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().clip(outline).background(fill)
        .then(if (active) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, outline) else Modifier)
        .selectable(active, role = Role.RadioButton, onClick = choose).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Icon(if (dark) Icons.Rounded.DarkMode else Icons.Rounded.LightMode, null, Modifier.size(32.dp), tint = ink)
            if (active) Icon(Icons.Rounded.CheckCircle, null, tint = ink)
        }
        Text(if (dark) "Dark" else "Light", color = ink, style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PreviewPhone(label: String, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val config = LocalConfiguration.current
        val landscape = config.screenWidthDp > config.screenHeightDp
        val sourceWidth = if (landscape) 772.dp else 390.dp
        val sourceHeight = if (landscape) 390.dp else 772.dp
        val width = minOf(if (landscape) 440.dp else 220.dp, maxWidth)
        val outline = RoundedCornerShape(if (landscape) 15.dp else 20.dp)
        Layout(
            content = {
                CompositionLocalProvider(LocalLandscapeBrowse provides landscape, LocalTabletBrowse provides false) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            },
            modifier = Modifier.width(width).height(width * (if (landscape) 390f / 772f else 1.98f)).clip(outline)
                .background(Color(0xFF161C17)).border(1.dp, LocalContentColor.current.copy(alpha = .4f), outline)
                .clearAndSetSemantics { contentDescription = label },
        ) { children, constraints ->
            val phoneWidth = sourceWidth.roundToPx()
            val phoneHeight = sourceHeight.roundToPx()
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
                        modifier, layout = effectiveDockLayout(prefs + ("interfaceStyle" to style.label), LocalLandscapeBrowse.current),
                        rounded = DockStyle.from(prefs).rounded(style), pill = prefs[PILL_PLAYER] == "true",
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
