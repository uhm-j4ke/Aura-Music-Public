@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.aura.music.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aura.music.BuildConfig
import dev.aura.music.MainViewModel
import dev.aura.music.lowEnergyUsageEnabled
import dev.aura.music.analytics.LISTENING_HISTORY
import dev.aura.music.diagnostics.saveTo
import dev.aura.music.offline.SmartDownloadStatus
import dev.aura.music.playback.AudioQualitySetting
import dev.aura.music.playback.audioQualityChoices
import dev.aura.music.playback.CROSSFADE_SECONDS
import dev.aura.music.playback.DATA_SAVER
import dev.aura.music.playback.dataSaverEnabled
import dev.aura.music.playback.EXPERIMENTAL_PLAYBACK_FIRST
import dev.aura.music.playback.crossfadeChoices
import dev.aura.music.playback.crossfadeSeconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal enum class SettingsPage(val title: String, val icon: ImageVector) {
    Home("Settings", Icons.Rounded.Settings),
    Appearance("Appearance", Icons.Rounded.Palette),
    Playback("Playback", Icons.Rounded.PlayArrow),
    Downloads("Downloads & storage", Icons.Rounded.Download),
    Lyrics("Lyrics", Icons.Rounded.Lyrics),
    Accounts("Profile", Icons.Rounded.PersonOutline),
    Analytics("Analytics", Icons.Rounded.BarChart),
    Sources("Library & sources", Icons.Rounded.FolderOpen),
    Backup("Library backup", Icons.Rounded.Save),
    Management("Management", Icons.Rounded.Tune),
    About("About Aura", Icons.Rounded.Info),
    Interface("App interface", Icons.Rounded.Dashboard),
    Player("Player layout", Icons.Rounded.Album),
    Theme("Light or dark", Icons.Rounded.DarkMode),
    AppIcon("App icon", Icons.Rounded.Apps),
    Background("Background", Icons.Rounded.Image),
    Dock("Dock", Icons.Rounded.Dock),
    Motion("Motion", Icons.Rounded.MotionPhotosOn),
    YouTube("YouTube Music", Icons.Rounded.PlayCircle),
    LowEnergy("Low energy usage", Icons.Rounded.BatterySaver),
}
@Composable
internal fun SettingsScreen(
    vm: MainViewModel,
    onBack: () -> Unit,
    onLocal: () -> Unit,
    onSource: () -> Unit,
    stack: List<String>,
    onStackChange: (ArrayList<String>) -> Unit,
) {
    val exportContext = LocalContext.current
    val export =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) { uri ->
            if (uri != null)
                vm.task {
                    vm.graph.diagnostics.saveTo(exportContext, uri)
                    vm.notify("Diagnostics saved.")
                }
        }
    val p by vm.settings.collectAsStateWithLifecycle()
    var confirmRemoval by remember { mutableStateOf(false) }
    val page = settingsPageForKey(stack.lastOrNull()) ?: SettingsPage.Home
    val pages = rememberSaveableStateHolder()
    val config = LocalConfiguration.current
    val previous = settingsParent(stack, wideBrowseWindow(config.screenWidthDp, config.screenHeightDp))
    val back = {
        if (previous == null) onBack()
        else {
            pages.removeState(stack.last())
            onStackChange(ArrayList(stack.dropLast(1)))
        }
    }
    val open: (SettingsPage) -> Unit = { target ->
        if (page != target) onStackChange(ArrayList(stack + target.name))
    }
    val set: (Map<String, String>) -> Unit = { values -> vm.task { vm.graph.preferences.setAppearanceChoices(values) } }
    val lowPower = LocalUltraPower.current
    val artwork = if (lowPower) null else vm.current?.artwork
    val motion = LocalInterfaceMotion.current
    val light = usesLightTheme(p)
    val solidBlack = p[SOLID_BLACK_BACKGROUND] == "true"
    val style = InterfaceStyle.from(p["interfaceStyle"])
    val neutralControls = style == InterfaceStyle.Spotify
    SettingsWindow(page, artwork, light, motion, back, pages, previous, stack.size,
        solidBlack = solidBlack, neutralControls = neutralControls, appStyle = style,
        background = if (lowPower) AppBackground.Solid else appBackground(p, style),
        openPage = { target ->
            val entry = settingsPageForKey(stack.firstOrNull()) ?: SettingsPage.Home
            val next = settingsRailPath(entry, target)
            if (next != stack) onStackChange(next)
        }) { shown ->
        when (shown) {
            SettingsPage.Home -> SettingsHub(open)
            SettingsPage.Appearance, SettingsPage.Interface, SettingsPage.Player, SettingsPage.Theme,
            SettingsPage.Background, SettingsPage.Dock, SettingsPage.Motion, SettingsPage.AppIcon ->
                AppearanceSettings(shown, p, vm.current, set, open)
            SettingsPage.Playback -> PlaybackSettings(p, vm::set)
            SettingsPage.Accounts -> {
                AuraProfileSettings(vm, LocalAuraProfile.current)
                if (!LocalSettingsSplit.current) {
                    val account by vm.graph.youtube.account.collectAsStateWithLifecycle()
                    SettingsLinks(
                        SettingsPage.YouTube to account.name.takeIf { account.connected && it.isNotBlank() },
                        SettingsPage.Analytics to null,
                        open = open,
                    )
                }
            }
            SettingsPage.Analytics -> if (LocalNavigationActive.current) {
                AnalyticsSettings(vm, p[LISTENING_HISTORY] != "false", style)
            }
            SettingsPage.Management -> ManagementSettings(
                enabled = dev.aura.music.ultraLowPowerEnabled(p),
                onPower = { vm.set(dev.aura.music.ULTRA_LOW_POWER, it.toString()) },
                onExport = { export.launch("Aura-diagnostics-${BuildConfig.VERSION_NAME}.json") },
                onClear = {
                    vm.task {
                        withContext(Dispatchers.IO) { vm.graph.diagnostics.clear() }
                        vm.notify("Diagnostics cleared.")
                    }
                },
            ) {
                if (!LocalSettingsSplit.current) {
                    SettingsLinks(SettingsPage.LowEnergy to if (lowEnergyUsageEnabled(p)) "On" else "Off", open = open)
                }
                val powerSave = dev.aura.music.ultraLowPowerEnabled(p)
                PlaybackEngineSettings(p[EXPERIMENTAL_PLAYBACK_FIRST] == "true", powerSave) {
                    vm.set(EXPERIMENTAL_PLAYBACK_FIRST, it.toString())
                }
                MoriUpdateSettings(vm, p, powerSave)
            }
            SettingsPage.LowEnergy -> LowEnergySettings(p, vm::set)
            SettingsPage.Downloads -> {
                val smart by vm.graph.offline.smart.status.collectAsStateWithLifecycle()
                DownloadSettings(p, smart, vm::set,
                    setAll = { values -> vm.task { vm.graph.preferences.setAll(values) } },
                    clearAutomatic = { vm.graph.offline.smart.clearAutomatic() }) {
                    val ds by vm.downloads.collectAsStateWithLifecycle()
                    SettingsPanel {
                        Text("${ds.sumOf { it.bytes } / 1024 / 1024} MB downloaded · Cache limit applies after restart",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    SettingsGroupRow(Icons.Rounded.CleaningServices, "Clear temporary cache") {
                        vm.task {
                            vm.graph.offline.clearStreaming()
                            vm.notify("Cache cleared. Downloads kept.")
                        }
                    }
                    if (ds.isNotEmpty()) SettingsGroupRow(Icons.Rounded.DeleteOutline, "Remove downloaded music",
                        destructive = true) { confirmRemoval = true }
                    if (ds.any { it.status == "Failed" }) SettingsGroupRow(Icons.Rounded.Refresh, "Retry failed downloads") {
                        ds.filter { it.status == "Failed" }.forEach { vm.graph.offline.retry(it.id) }
                    }
                }
            }
            SettingsPage.Lyrics -> LyricsSettings(p, vm::set)
            SettingsPage.Sources -> SourcesSettings(onLocal, onSource, open)
            SettingsPage.Backup -> LibraryBackupSettings(vm)
            SettingsPage.YouTube -> {
                val account by vm.graph.youtube.account.collectAsStateWithLifecycle()
                val notice by vm.graph.youtube.notice.collectAsStateWithLifecycle()
                val context = LocalContext.current
                YouTubeSettings(account.connected, account.name, account.email, notice, connect = {
                    context.startActivity(Intent(context, dev.aura.music.auth.YouTubeLoginActivity::class.java))
                }, disconnect = {
                    vm.task {
                        vm.graph.youtube.disconnect()
                        vm.controller?.stop()
                        vm.refreshHome()
                        vm.notify("YouTube disconnected. Local playlists kept.")
                    }
                })
            }
            SettingsPage.About -> AboutSettings(vm.queue.size, vm.tracks.collectAsStateWithLifecycle().value.size)
        }
    }
    if (confirmRemoval) MaterialTheme(
        colorScheme = if (neutralControls) neutralSettingsControls(MaterialTheme.colorScheme, light && !solidBlack)
            else MaterialTheme.colorScheme,
    ) {
        AuraDialog(
            onDismissRequest = { confirmRemoval = false },
            title = { Text("Remove all offline downloads?") },
            text = {
                Text(
                    "You’ll need to download the music again. Playlists and local files are kept."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.downloads.value.forEach { vm.graph.offline.remove(it.id) }
                        confirmRemoval = false
                    }
                ) {
                    Text("Remove downloads")
                }
            },
            dismissButton = { TextButton(onClick = { confirmRemoval = false }) { Text("Cancel") } },
        )
    }
}


private data class SettingsDestination(val page: SettingsPage, val depth: Int)
private fun settingsPageForKey(key: String?): SettingsPage? =
    if (key == "Diagnostics") SettingsPage.Management else SettingsPage.entries.firstOrNull { it.name == key }

// Rotating a phone with Playback open makes Home display the same detail. Back must
// leave Settings in that case, including the predictive gesture's preview target.
internal fun settingsParent(stack: List<String>, split: Boolean): SettingsPage? {
    val parent = settingsPageForKey(stack.getOrNull(stack.lastIndex - 1))
    if (split && parent == SettingsPage.Home && stack.lastOrNull() == SettingsPage.Playback.name) return null
    return parent
}


internal val LocalNeutralSettingsControls = staticCompositionLocalOf { false }

private fun neutralSettingsControls(scheme: ColorScheme, light: Boolean): ColorScheme = scheme.copy(
    primary = if (light) Color(0xFF444444) else Color(0xFFF0F0F0),
    onPrimary = if (light) Color.White else Color(0xFF202020),
    secondaryContainer = if (light) Color(0xFF444444) else Color(0xFFD8D8D8),
    onSecondaryContainer = if (light) Color.White else Color(0xFF202020),
    surfaceVariant = if (light) Color(0xFFE5E5E5) else Color(0xFF383838),
    surfaceContainer = if (light) Color(0xFFECECEC) else Color(0xFF272727),
    surfaceContainerHighest = if (light) Color(0xFFE0E0E0) else Color(0xFF424242),
    outline = if (light) Color(0xFF727272) else Color(0xFFA8A8A8),
)

@Composable
internal fun SettingsWindow(
    page: SettingsPage,
    artwork: String?,
    light: Boolean,
    motion: Boolean,
    onBack: () -> Unit,
    stateHolder: SaveableStateHolder = rememberSaveableStateHolder(),
    previous: SettingsPage? = null,
    depth: Int = 1,
    solidBlack: Boolean = LocalSolidBlackBackground.current,
    neutralControls: Boolean = false,
    appStyle: InterfaceStyle? = null,
    background: AppBackground = AppBackground.ArtworkBlur,
    openPage: (SettingsPage) -> Unit = {},
    content: @Composable (SettingsPage) -> Unit,
) {
    val window = LocalConfiguration.current
    val split = wideBrowseWindow(window.screenWidthDp, window.screenHeightDp)
    val cover = rememberPlayerLook(artwork.takeUnless { solidBlack })
    val profile = auraMotionProfile()
    val look = remember(cover, light, solidBlack, appStyle) {
        if (appStyle != null) appInterfaceLook(appStyle, cover, light, solidBlack)
        else if (solidBlack) solidBlackLook else spotifyLook(cover, light)
    }.withBackground(LocalBrowseColour.current)
    val pulse = appStyle == InterfaceStyle.Pulse
    val ember = appStyle == InterfaceStyle.Ember
    val scheme = when (appStyle) {
        InterfaceStyle.Pulse -> pulseColorScheme(look)
        InterfaceStyle.Classic -> browsingColorScheme(look)
        InterfaceStyle.Ember -> emberColorScheme(look)
        else -> spotifyColorScheme(look)
    }
    MaterialTheme(
        colorScheme = if (neutralControls) neutralSettingsControls(scheme, look.foreground == Color.Black) else scheme,
        typography = if (appStyle == InterfaceStyle.Classic) classicBrowsingTypography(MaterialTheme.typography) else uniqueTypography(),
    ) {
        CompositionLocalProvider(
            LocalContentColor provides look.foreground,
            LocalSettingsSplit provides split,
            LocalPlayerMotionProfile provides profile,
            LocalSpotifyStyle provides (appStyle == null || appStyle == InterfaceStyle.Spotify),
            LocalEmberInterface provides ember,
            LocalPulseInterface provides pulse,
            LocalNeutralSettingsControls provides neutralControls,
            LocalUniqueInterface provides false,
            LocalExpressiveInterface provides false,
            LocalClassicInterface provides (appStyle == InterfaceStyle.Classic),
        ) {
            Box(Modifier.fillMaxSize()) {
                val artworkMotion = LocalAppMotion.current?.artwork ?: motion
                val backdrop: @Composable () -> Unit = {
                    AppBackgroundSurface(look, background, artwork, artworkMotion, solidBlack, strong = true)
                }
                if (split) backdrop()
                Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                    if (split) {
                        SettingsRail(page, (window.screenWidthDp * .31f).dp.coerceIn(148.dp, 304.dp), onBack, openPage)
                    }
                    NavigationPages(
                        page = SettingsDestination(page, depth),
                        previous = previous?.let { SettingsDestination(it, depth - 1) },
                        onBack = onBack,
                        motion = motion,
                        surface = look.background,
                        backdrop = if (split) null else backdrop,
                        direction = { from, to -> if (to.depth < from.depth) -1 else 1 },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    ) { destination ->
                        val shown = if (split) destination.page.detail() else destination.page
                        val stateKey = if (destination.page == shown) shown.name else "wide-${shown.name}"
                        stateHolder.SaveableStateProvider(stateKey) {
                            PulseSectionButtons(shown) {
                                val scroll = rememberScrollState()
                                val inset = when {
                                    split && window.screenWidthDp < 760 -> 10.dp
                                    split -> 16.dp
                                    else -> pageInset()
                                }
                                Column(Modifier.fillMaxSize().padding(horizontal = inset)) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (!split) SettingsBackButton(onBack)
                                        Text(shown.title, Modifier.weight(1f).semantics { heading() },
                                            style = when {
                                                split -> MaterialTheme.typography.titleLarge
                                                shown == SettingsPage.Home -> MaterialTheme.typography.headlineMedium
                                                else -> MaterialTheme.typography.headlineSmall
                                            },
                                            fontWeight = FontWeight.ExtraBold)
                                    }
                                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(top = 4.dp, bottom = 24.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                        SongEntrances(shown, isScrolling = { scroll.isScrollInProgress }) { content(shown) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsHub(open: (SettingsPage) -> Unit) {
    settingsNavigationGroups.forEach { group ->
        SettingsLinks(*group.map { it to null }.toTypedArray(), open = open)
    }
}

@Composable
internal fun SettingsLinks(vararg pages: Pair<SettingsPage, String?>, open: (SettingsPage) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        pages.forEachIndexed { index, (page, summary) ->
            SettingsLinkRow(page, summary, open, settingsLinkShape(index == 0, index == pages.lastIndex))
        }
    }
}

@Composable
private fun SettingsLinkRow(
    page: SettingsPage, summary: String?, open: (SettingsPage) -> Unit, shape: RoundedCornerShape,
) {
    val scheme = MaterialTheme.colorScheme
    val ink = scheme.surfaceContainer.readableInk()
    val tile = Modifier.clip(shape).background(scheme.surfaceContainer)
    val iconFill = lerp(scheme.surfaceContainer, scheme.primary, .14f)
    Row(
        Modifier.fillMaxWidth().scrollEntrance(page.name).pulseSectionButton(page.ordinal.coerceAtMost(LIST_ENTRANCE_SLOTS - 1))
            .then(tile).styledClickable { open(page) }
            .heightIn(min = 60.dp)
            .padding(vertical = 9.dp, horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(36.dp).background(iconFill, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
            Icon(page.icon, null, Modifier.size(21.dp), tint = iconFill.readableInk())
        }
        Column(Modifier.weight(1f)) {
            Text(page.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = ink)
            if (!summary.isNullOrBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .73f))
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(21.dp), tint = ink.copy(alpha = .78f))
    }
}

@Composable
internal fun ManagementSettings(
    enabled: Boolean, onPower: (Boolean) -> Unit, onExport: () -> Unit, onClear: () -> Unit,
    engineSettings: @Composable () -> Unit = {},
) {
    SettingsGroup {
        SettingToggle("Ultra low power", enabled,
            summary = "Downloads-only library. Pauses downloads and effects.",
            icon = Icons.Rounded.BatterySaver, onChange = onPower)
    }
    engineSettings()
    SettingsGroup("Diagnostics") {
        SettingsGroupRow(Icons.Rounded.FileDownload, "Export diagnostics",
            "Logs include error codes and track IDs.", onClick = onExport)
        SettingsGroupRow(Icons.Rounded.DeleteOutline, "Clear diagnostics", destructive = true, onClick = onClear)
    }
}

@Composable
internal fun DownloadSettings(
    prefs: Map<String, String>,
    status: SmartDownloadStatus,
    set: (String, String) -> Unit,
    setAll: (Map<String, String>) -> Unit,
    clearAutomatic: () -> Unit,
    storageActions: @Composable ColumnScope.() -> Unit = {},
) {
    SettingsPair(first = {
        SettingsGroup {
            SettingToggle("Download on Wi-Fi only", prefs["wifiOnly"] != "false", icon = Icons.Rounded.Wifi) {
                set("wifiOnly", it.toString())
            }
            SettingToggle("Offline-only library", prefs["offlineOnly"] == "true", icon = Icons.Rounded.OfflinePin) {
                set("offlineOnly", it.toString())
            }
            AudioQualityChoice(AudioQualitySetting.Download, prefs, set)
            DownloadCount(prefs, set)
        }
    }, second = {
        SettingsGroup { SmartDownloadControls(prefs, status, setAll, clearAutomatic) }
        SettingsGroup("Storage") {
            StreamingCacheChoice(prefs, set)
            storageActions()
        }
    })
}

@Composable
internal fun SmartDownloadControls(p:Map<String,String>,status:SmartDownloadStatus,
    onChange:(Map<String,String>)->Unit,onClear:()->Unit) {
    SettingToggle("Smart downloads", p["smartDownloads"] == "true", icon = Icons.Rounded.AutoAwesome) {
        onChange(mapOf("smartDownloads" to it.toString()))
    }
    if (p["smartDownloads"] == "true") {
        var count by remember(p["smartDownloadPlays"]) {mutableFloatStateOf((p["smartDownloadPlays"]?.toIntOrNull() ?: 3).coerceIn(1,10).toFloat())}
        SettingsPanel {
            Text("Download after ${count.toInt()} ${if(count.toInt()==1)"listen" else "listens"}")
            Slider(value = count, onValueChange = { count = it.roundToInt().toFloat() }, valueRange = 1f..10f,
                steps = 8, onValueChangeFinished = { onChange(mapOf("smartDownloadPlays" to count.toInt().toString())) })
        }
        SettingChoice("Automatic storage", listOf("250","500","1024","2048"),
            p["smartDownloadLimit"] ?: "1024", Icons.Rounded.Storage, { "$it MB" }) { onChange(mapOf("smartDownloadLimit" to it)) }
    }
    if (status.usedBytes > 0 || status.message != null) SettingsPanel {
        if (status.usedBytes > 0) Text("${status.usedBytes/1024/1024} MB auto-downloaded. Manual downloads and the current song are kept.", fontSize = 14.sp)
        status.message?.let { Text(it, fontSize = 14.sp) }
    }
    if (status.usedBytes > 0) SettingsGroupRow(Icons.Rounded.DeleteOutline,
        "Clear automatic downloads", destructive = true, onClick = onClear)
}

@Composable
private fun DownloadCount(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingChoice("Concurrent downloads", listOf("1", "2", "3", "4"), p["concurrentDownloads"] ?: "2", Icons.Rounded.Download) {
        set("concurrentDownloads", it)
    }
}

@Composable
private fun StreamingCacheChoice(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingChoice("Streaming cache", listOf("100", "256", "512", "1024", "2048"), p["cacheLimit"] ?: "256", Icons.Rounded.Storage,
        { "$it MB" }) { set("cacheLimit", it) }
}

@Composable
private fun AudioQualityChoice(setting: AudioQualitySetting, preferences: Map<String, String>, change: (String, String) -> Unit) {
    val selected = setting.value(preferences)
    SettingChoice(setting.label, audioQualityChoices.keys.toList(), audioQualityChoices.entries.first { it.value == selected }.key,
        when (setting) {
            AudioQualitySetting.Wifi -> Icons.Rounded.Wifi
            AudioQualitySetting.Mobile -> Icons.Rounded.SignalCellularAlt
            AudioQualitySetting.Download -> Icons.Rounded.GraphicEq
        }) {
        change(setting.key, audioQualityChoices.getValue(it).name)
    }
}

@Composable
internal fun PlaybackSettings(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingsPair(first = {
        SettingsGroup("Streaming") {
            SettingToggle("Data Saver", dataSaverEnabled(p), icon = Icons.Rounded.DataSaverOn,
                summary = if (dataSaverEnabled(p)) "Lower streaming quality. Videos start manually." else null) {
                set(DATA_SAVER, it.toString())
            }
            AudioQualityChoice(AudioQualitySetting.Wifi, p, set)
            AudioQualityChoice(AudioQualitySetting.Mobile, p, set)
        }
    }, second = {
        SettingsGroup("Between songs") {
            SettingToggle("Infinite playback", p["infinitePlayback"] == "true", icon = Icons.Rounded.AllInclusive) {
                set("infinitePlayback", it.toString())
            }
            SettingChoice("Crossfade", crossfadeChoices.map(Int::toString), crossfadeSeconds(p).toString(),
                Icons.Rounded.GraphicEq, { if (it == "0") "Off" else "$it s" }) { set(CROSSFADE_SECONDS, it) }
        }
        if (crossfadeSeconds(p) > 0) Text("Albums stay gapless unless a playlist transition overrides them.",
            style = MaterialTheme.typography.bodyMedium, color = Muted)
    })
}

@Composable
internal fun LyricsSettings(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingsGroup {
        SettingChoice("Text size", listOf("24", "30", "34"), p["lyricSize"] ?: "30", Icons.Rounded.FormatSize) {
            set("lyricSize", it)
        }
        SettingChoice("Timing offset", listOf("-1000", "-500", "0", "500", "1000"), p["lyricOffset"] ?: "0",
            Icons.Rounded.Timer, { "$it ms" }) { set("lyricOffset", it) }
    }
    Text("Timing applies to synced lyrics only.", style = MaterialTheme.typography.bodyMedium, color = Muted)
}

@Composable
internal fun SourcesSettings(onLocal: () -> Unit, onSource: () -> Unit, open: (SettingsPage) -> Unit) {
    SettingsGroup {
        SettingsGroupRow(Icons.Rounded.FolderOpen, "Open local music", onClick = onLocal)
        SettingsGroupRow(Icons.Rounded.Link, "Add Audius or HTTPS audio", onClick = onSource)
    }
    if (!LocalSettingsSplit.current) SettingsLinks(SettingsPage.Backup to null, open = open)
}

@Composable
internal fun AboutSettings(queueSize: Int, trackCount: Int) {
    SettingsPair(first = {
        SettingsPanel {
            Icon(Icons.Rounded.GraphicEq, null, Modifier.size(36.dp))
            Text("Aura", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
            Text("$queueSize in queue · $trackCount cached tracks", style = MaterialTheme.typography.bodyMedium)
        }
    }, second = {
        SettingsGroup("Licences") {
            SettingsPanel { Text("ArchiveTune Core · GPL-3.0", style = MaterialTheme.typography.bodyMedium) }
            SettingsPanel { Text("Media3, Compose, Room and Coil · Apache-2.0", style = MaterialTheme.typography.bodyMedium) }
        }
    })
}

@Composable
internal fun YouTubeSettings(
    connected: Boolean, name: String, email: String, notice: String?, connect: () -> Unit, disconnect: () -> Unit,
) {
    SettingsPair(first = {
        SettingsPanel {
            Icon(Icons.Rounded.AccountCircle, null, Modifier.size(38.dp))
            Text(if (connected) name.ifBlank { "Connected" } else "Not connected", style = MaterialTheme.typography.titleMedium)
            if (email.isNotBlank()) Text(email, style = MaterialTheme.typography.bodyMedium)
        }
    }, second = {
        SettingsGroup {
            SettingsGroupRow(Icons.Rounded.PlayCircle, if (connected) "Reconnect" else "Connect with Google", onClick = connect)
            if (connected) SettingsGroupRow(Icons.Rounded.LinkOff, "Disconnect", destructive = true, onClick = disconnect)
        }
        notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
    })
}
