@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)

package dev.aura.music.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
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
import androidx.compose.ui.semantics.Role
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
    Theme("Theme", Icons.Rounded.DarkMode),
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
                    vm.notify("Diagnostics saved. You can attach the file in chat.")
                }
        }
    val p by vm.settings.collectAsStateWithLifecycle()
    var confirmRemoval by remember { mutableStateOf(false) }
    val page = settingsPageForKey(stack.lastOrNull()) ?: SettingsPage.Home
    val pages = rememberSaveableStateHolder()
    val back = {
        if (stack.size <= 1) onBack()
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
    val previous = settingsPageForKey(stack.getOrNull(stack.lastIndex - 1))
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
                if (!LocalSettingsSplit.current) SettingsPanel(spacing = 0.dp) {
                    val account by vm.graph.youtube.account.collectAsStateWithLifecycle()
                    SettingsLink(SettingsPage.YouTube, account.name.takeIf { account.connected && it.isNotBlank() }, open)
                    HorizontalDivider(color = LocalContentColor.current.copy(alpha = .12f))
                    SettingsLink(SettingsPage.Analytics, null, open)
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
                if (!LocalSettingsSplit.current) SettingsPanel {
                    SettingsLink(SettingsPage.LowEnergy, if (lowEnergyUsageEnabled(p)) "On" else "Off", open)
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
                    Text(
                        "${ds.sumOf {it.bytes}/1024/1024} MB downloaded · Cache limit applies after restart",
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    TextButton(
                        onClick = {
                            vm.task {
                                vm.graph.offline.clearStreaming()
                                vm.notify("Temporary cache cleared. Offline downloads kept.")
                            }
                        }
                    ) {
                        Text("Clear temporary cache")
                    }
                    if (ds.isNotEmpty()) TextButton(onClick = { confirmRemoval = true }) { Text("Remove downloaded music") }
                    if (ds.any { it.status == "Failed" }) TextButton(
                        onClick = {
                            ds.filter { it.status == "Failed" }
                                .forEach { vm.graph.offline.retry(it.id) }
                        }
                    ) {
                        Text("Retry failed downloads")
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
                        vm.notify("YouTube account disconnected. Local playlists are kept.")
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
                    "Your playlists and local files are kept. Downloaded audio will need to be downloaded again."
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
private val LocalSettingsAppearance = staticCompositionLocalOf<InterfaceStyle?> { null }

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
            LocalSettingsAppearance provides appStyle,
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
                        SettingsRail(page, (window.screenWidthDp * .31f).dp.coerceIn(146.dp, 330.dp), onBack, openPage)
                        VerticalDivider(color = look.foreground.copy(alpha = .12f))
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
                                val spacing = if (appStyle == InterfaceStyle.Classic) 17.dp else 14.dp
                                val inset = if (split && window.screenWidthDp < 760) 10.dp else pageInset()
                                Column(Modifier.fillMaxSize().padding(horizontal = inset)) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        if (!split) {
                                            if (pulse || ember) BrowseAction(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onBack)
                                            else IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                                        }
                                        Text(shown.title, Modifier.weight(1f).semantics { heading() },
                                            style = if (split) MaterialTheme.typography.titleLarge
                                                else if (pulse || ember) MaterialTheme.typography.headlineMedium
                                                else MaterialTheme.typography.headlineSmall,
                                            fontWeight = if (appStyle == InterfaceStyle.Classic) FontWeight.Bold else FontWeight.ExtraBold)
                                    }
                                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(top = 4.dp, bottom = 24.dp),
                                        verticalArrangement = Arrangement.spacedBy(spacing)) {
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
    SettingsPanel(spacing = 0.dp) {
        settingsSections.take(4)
            .forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = LocalContentColor.current.copy(alpha = .12f))
                SettingsLink(entry, null, open)
            }
    }
    SettingsPanel(spacing = 0.dp) {
        settingsSections.drop(4)
            .forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = LocalContentColor.current.copy(alpha = .12f))
                val detail = when (entry) {
                    SettingsPage.Accounts -> "YouTube Music and listening history"
                    SettingsPage.Sources -> "Local music, links and backups"
                    SettingsPage.Management -> "Battery use, engines and diagnostics"
                    else -> null
                }
                SettingsLink(entry, detail, open)
            }
    }
}

@Composable
internal fun SettingsPanel(spacing: Dp = 8.dp, content: @Composable ColumnScope.() -> Unit) {
    val pulse = LocalPulseInterface.current
    val appearance = LocalSettingsAppearance.current
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    val panel = when (appearance) {
        InterfaceStyle.Classic -> {
            val corners = RoundedCornerShape(10.dp)
            Modifier.clip(corners).background(lerp(scheme.background, ink, .035f))
                .border(1.dp, ink.copy(.13f), corners)
        }
        InterfaceStyle.Ember -> {
            val corners = RoundedCornerShape(16.dp)
            Modifier.clip(corners).background(scheme.surfaceContainerHigh.copy(alpha = .88f))
                .border(1.dp, scheme.primary.copy(alpha = .22f), corners)
        }
        InterfaceStyle.Spotify -> Modifier.clip(RoundedCornerShape(19.dp)).background(scheme.surfaceContainer)
        else -> if (pulse) Modifier.clip(RoundedCornerShape(topStart = 29.dp, topEnd = 19.dp, bottomEnd = 29.dp, bottomStart = 19.dp))
            .background(scheme.surfaceContainerLow) else Modifier.spotifyPanel(17.dp)
    }
    Column(Modifier.fillMaxWidth().then(panel).padding(horizontal = 14.dp, vertical = if (pulse) 9.dp else 5.dp),
        verticalArrangement = Arrangement.spacedBy(spacing), content = content)
}

@Composable
internal fun SettingsLink(page: SettingsPage, summary: String?, open: (SettingsPage) -> Unit) {
    val ink = LocalContentColor.current
    val pulse = LocalPulseInterface.current
    val appearance = LocalSettingsAppearance.current
    val ember = appearance == InterfaceStyle.Ember
    val scheme = MaterialTheme.colorScheme
    val action = { open(page) }
    val click = if (pulse) Modifier.styledClickable(action) else Modifier.clickable(onClick = action)
    Row(
        Modifier.fillMaxWidth().scrollEntrance(page.name).pulseSectionButton(page.ordinal.coerceAtMost(LIST_ENTRANCE_SLOTS - 1))
            .clip(RoundedCornerShape(12.dp)).then(click)
            .heightIn(min = 51.dp).padding(vertical = 9.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        if (pulse) Box(Modifier.size(36.dp).clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(page.icon, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        } else if (ember) Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
            .background(scheme.primary.copy(.14f)), contentAlignment = Alignment.Center) {
            Icon(page.icon, null, Modifier.size(20.dp), tint = scheme.primary)
        } else Icon(page.icon, null, Modifier.size(22.dp), tint = when {
            appearance == InterfaceStyle.Classic -> homeActionInk()
            page == SettingsPage.Appearance && !LocalNeutralSettingsControls.current -> spotifyAccent()
            else -> ink
        })
        Column(Modifier.weight(1f)) {
            Text(page.title, style = MaterialTheme.typography.titleMedium)
            if (!summary.isNullOrBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = .73f))
        }
        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(19.dp), tint = ink.copy(alpha = .78f))
    }
}

@Composable
internal fun SettingSection(title: String) {
    Text(
        title,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 28.dp, bottom = 14.dp),
    )
}

@Composable
internal fun SettingToggle(
    title: String, checked: Boolean, summary: String? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit,
) {
    val appearance = LocalSettingsAppearance.current
    val scheme = MaterialTheme.colorScheme
    val accent = if (appearance == InterfaceStyle.Classic) homeActionInk() else scheme.primary
    val onAccent = if (appearance == InterfaceStyle.Classic) Color.White else scheme.onPrimary
    Row(
        Modifier.fillMaxWidth().scrollEntrance(title).heightIn(min = 52.dp).pulseSectionButton().clip(RoundedCornerShape(13.dp))
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            summary?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium) }
        }
        Switch(checked, onCheckedChange = null, enabled = enabled, colors = SwitchDefaults.colors(
            checkedTrackColor = accent, checkedThumbColor = onAccent,
            uncheckedBorderColor = scheme.outline,
        ), thumbContent = if (appearance == InterfaceStyle.Pulse || appearance == InterfaceStyle.Ember) {
            { Icon(if (checked) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(13.dp)) }
        } else null)
    }
}

@Composable
internal fun ManagementSettings(
    enabled: Boolean, onPower: (Boolean) -> Unit, onExport: () -> Unit, onClear: () -> Unit,
    engineSettings: @Composable () -> Unit = {},
) {
    SettingsPanel {
        SettingToggle("Ultra low power", enabled,
            summary = "Show only downloads in Library. Pause downloads and effects while music keeps playing.",
            onChange = onPower)
    }
    engineSettings()
    SettingsPanel {
        Text("Diagnostics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Playback logs include error codes and track IDs.", color = Muted, style = MaterialTheme.typography.bodyMedium)
        BrowseButton("Export diagnostics", onExport, style = BrowseButtonStyle.Tonal)
        BrowseButton("Clear diagnostics", onClear, style = BrowseButtonStyle.Text)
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
    SettingsPanel {
        SettingToggle("Download on Wi-Fi only", prefs["wifiOnly"] != "false") { set("wifiOnly", it.toString()) }
        SettingToggle("Offline-only library", prefs["offlineOnly"] == "true") { set("offlineOnly", it.toString()) }
        AudioQualityChoice(AudioQualitySetting.Download, prefs, set)
        DownloadCount(prefs, set)
    }
    SettingsPanel { SmartDownloadControls(prefs, status, setAll, clearAutomatic) }
    SettingsPanel {
        Text("Storage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        StreamingCacheChoice(prefs, set)
        storageActions()
    }
}

@Composable
internal fun SmartDownloadControls(p:Map<String,String>,status:SmartDownloadStatus,
    onChange:(Map<String,String>)->Unit,onClear:()->Unit) {
    SettingToggle("Smart downloads", p["smartDownloads"] == "true",
        summary = "Save songs you play often using your download settings.") {
        onChange(mapOf("smartDownloads" to it.toString()))
    }
    if (p["smartDownloads"] == "true") {
        var count by remember(p["smartDownloadPlays"]) {mutableFloatStateOf((p["smartDownloadPlays"]?.toIntOrNull() ?: 3).coerceIn(1,10).toFloat())}
        Text("Download after ${count.toInt()} ${if(count.toInt()==1)"listen" else "listens"}")
        Slider(value=count,onValueChange={count=it.roundToInt().toFloat()},valueRange=1f..10f,steps=8,
            onValueChangeFinished={onChange(mapOf("smartDownloadPlays" to count.toInt().toString()))})
        SettingChoice("Automatic storage", listOf("250","500","1024","2048"),
            p["smartDownloadLimit"] ?: "1024", { "$it MB" }) { onChange(mapOf("smartDownloadLimit" to it)) }
    }
    if (status.usedBytes > 0) Text("${status.usedBytes/1024/1024} MB saved automatically. Manual downloads and the current song are protected.",fontSize=14.sp,color=Muted)
    status.message?.let{Text(it,fontSize=14.sp,color=Muted)}
    if (status.usedBytes > 0) TextButton(onClick=onClear){Text("Clear automatic downloads")}
}

/** Keep the current choice visible without a row of buttons for every preference. */
@Composable
private fun SettingChoice(label: String, options: List<String>, selected: String,
    format: (String) -> String = { it }, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { open = true }.heightIn(min = 52.dp).padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(format(selected), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
        }
        AuraPopup(open, { open = false }) {
            options.forEach { value ->
                AuraMenuItem(text = { Text(format(value)) }, onClick = { open = false; change(value) },
                    trailingIcon = if (value == selected) ({ Icon(Icons.Rounded.Check, "Selected") }) else null)
            }
        }
    }
}

@Composable
private fun DownloadCount(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingChoice("Concurrent downloads", listOf("1", "2", "3", "4"), p["concurrentDownloads"] ?: "2") {
        set("concurrentDownloads", it)
    }
}

@Composable
private fun StreamingCacheChoice(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingChoice("Streaming cache", listOf("100", "256", "512", "1024", "2048"), p["cacheLimit"] ?: "256",
        { "$it MB" }) { set("cacheLimit", it) }
}

@Composable
private fun AudioQualityChoice(setting: AudioQualitySetting, preferences: Map<String, String>, change: (String, String) -> Unit) {
    val selected = setting.value(preferences)
    SettingChoice(setting.label, audioQualityChoices.keys.toList(), audioQualityChoices.entries.first { it.value == selected }.key) {
        change(setting.key, audioQualityChoices.getValue(it).name)
    }
}

@Composable
internal fun PlaybackSettings(p: Map<String, String>, set: (String, String) -> Unit) {
    SettingsPanel {
        Text("Streaming", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        SettingToggle("Data Saver", dataSaverEnabled(p),
            summary = "Use less data for new audio streams. Open videos only when you choose Video.") {
            set(DATA_SAVER, it.toString())
        }
        AudioQualityChoice(AudioQualitySetting.Wifi, p, set)
        AudioQualityChoice(AudioQualitySetting.Mobile, p, set)
    }
    SettingsPanel {
        Text("Between songs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        SettingToggle("Infinite playback", p["infinitePlayback"] == "true",
            summary = "Continue with related tracks when the queue ends.") {
            set("infinitePlayback", it.toString())
        }
        SettingChoice("Crossfade", crossfadeChoices.map(Int::toString), crossfadeSeconds(p).toString(),
            { if (it == "0") "Off" else "$it s" }) { set(CROSSFADE_SECONDS, it) }
        Text("Album tracks stay gapless unless you edit the transition in a playlist.",
            style = MaterialTheme.typography.bodyMedium, color = Muted)
    }
}

@Composable
internal fun LyricsSettings(p: Map<String, String>, set: (String, String) -> Unit) = SettingsPanel {
    SettingChoice("Text size", listOf("24", "30", "34"), p["lyricSize"] ?: "30") { set("lyricSize", it) }
    SettingChoice("Timing offset", listOf("-1000", "-500", "0", "500", "1000"), p["lyricOffset"] ?: "0",
        { "$it ms" }) { set("lyricOffset", it) }
    Text(
        "Synced lyrics from LRCLIB, with YouTube Music as a fallback. Highlighting uses only supplied timestamps; plain lyrics remain unsynchronised.",
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(.8f),
    )
}

@Composable
internal fun SourcesSettings(onLocal: () -> Unit, onSource: () -> Unit, open: (SettingsPage) -> Unit) = SettingsPanel {
    TextButton(onClick = onLocal) { Text("Open local music") }
    TextButton(onClick = onSource) { Text("Add Audius or HTTPS audio") }
    if (!LocalSettingsSplit.current) SettingsLink(SettingsPage.Backup, null, open)
}

@Composable
internal fun AboutSettings(queueSize: Int, trackCount: Int) = SettingsPanel {
    Text(
        "Version ${dev.aura.music.BuildConfig.VERSION_NAME} • Android native",
        fontWeight = FontWeight.Medium,
    )
    Text(
        "An independent, Liner-inspired music player. ArchiveTune Core: GPL-3.0. Media3 / Compose / Room: Apache-2.0. Coil: Apache-2.0. Full licence texts and source revisions are included in the project.",
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurface.copy(.8f),
        modifier = Modifier.padding(vertical = 12.dp),
    )
    Text(
        "Diagnostics: ${queueSize} queue entries • ${trackCount} cached tracks. Provider errors appear beside the affected feature.",
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(40.dp))
}

@Composable
internal fun YouTubeSettings(
    connected: Boolean, name: String, email: String, notice: String?, connect: () -> Unit, disconnect: () -> Unit,
) = SettingsPanel {
    Text(if (connected) name.ifBlank { "Connected" } else "Not connected")
    if (email.isNotBlank()) Text(email, fontSize = 12.sp)
    Text("Use Google sign-in to connect your YouTube Music session.", fontSize = 13.sp)
    TextButton(onClick = connect) { Text(if (connected) "Reconnect YouTube Music" else "Connect YouTube Music") }
    if (connected) TextButton(onClick = disconnect) { Text("Disconnect YouTube Music") }
    notice?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error) }
}
