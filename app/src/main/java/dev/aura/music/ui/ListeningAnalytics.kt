package dev.aura.music.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.ContextCompat
import dev.aura.music.MainViewModel
import dev.aura.music.analytics.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AnalyticsSettings(vm: MainViewModel, enabled: Boolean, appearance: InterfaceStyle) {
    val store = vm.graph.listeningHistory
    val revision by store.revision.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext
    var instant by remember { mutableStateOf(Instant.now()) }
    val zone = ZoneId.systemDefault()
    val today = instant.atZone(zone).toLocalDate()
    DisposableEffect(context) {
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { instant = Instant.now() }
        }
        val dates = IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, changes, dates, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(changes) }
    }
    var days by rememberSaveable { mutableIntStateOf(7) }
    var section by rememberSaveable { mutableStateOf("History") }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var recapDate by rememberSaveable { mutableStateOf<String?>(null) }
    var showTrends by rememberSaveable { mutableStateOf(false) }
    val history by produceState<List<Listen>?>(null, today, zone, revision) {
        value = store.history(today.minusDays(90).atStartOfDay(zone).toInstant().toEpochMilli(), Long.MAX_VALUE)
    }
    val current = history
    val cutoff = if (days == 0) 0L else today.minusDays(days - 1L).atStartOfDay(zone).toInstant().toEpochMilli()
    val summary by produceState<ListeningSummary?>(null, current, cutoff, zone, revision) {
        value = if (current == null) null else {
            val selected = if (days == 0) store.history(0L, Long.MAX_VALUE) else current.filter { it.startedAt >= cutoff }
            withContext(Dispatchers.Default) { summarizeListening(selected, zone) }
        }
    }

    val latest = lastCompletedWeek(instant, zone)
    val weeks = remember(current, latest, zone) {
        (0L..11).map { ListeningWeek(latest.monday.minusWeeks(it)) }.filter { week ->
            current.orEmpty().any { it.startedAt >= week.start(zone) && it.startedAt < week.end(zone) }
        }
    }
    AnalyticsOverview(summary, days, section, onDays = { days = it }, onSection = { section = it },
        onPlay = { listen ->
            vm.task {
                vm.dao.track(listen.track.id)?.let { vm.play(it) } ?: vm.notify("This recording is no longer in the library")
            }
        }, recap = weeks.firstOrNull(), onRecap = { recapDate = it.monday.toString() },
        appearance = appearance, onTrends = { showTrends = true })
    if (weeks.size > 1) SettingsPanel {
        Text("Past recaps", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        weeks.drop(1).forEach { week ->
            TextButton(onClick = { recapDate = week.monday.toString() }) { Text(weekLabel(week)) }
        }
    }
    SettingsPanel {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Save listening history", fontWeight = FontWeight.SemiBold)
                Text("Listens are recorded on this device after five seconds of playback.",
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = enabled, onCheckedChange = { vm.set(LISTENING_HISTORY, it.toString()) })
        }
        if (current != null) TextButton(onClick = { confirmClear = true }) { Text("Clear listening history") }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear listening history?") },
        text = { Text("This removes recorded plays and their weekly recaps from this device.") },
        confirmButton = { TextButton(onClick = { store.clear(); confirmClear = false }) { Text("Clear history") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
    val requested = recapDate?.let { ListeningWeek(LocalDate.parse(it)) }
    if (showTrends) ListeningTrendsDialog(store, today, zone, revision) { showTrends = false }
    if (requested != null && requested in weeks) {
        val recap = remember(requested, current, zone) {
            summarizeListening(current.orEmpty().filter {
                it.startedAt >= requested.start(zone) && it.startedAt < requested.end(zone)
            }, zone)
        }
        var shareRecap by rememberSaveable(requested) { mutableStateOf(false) }
        var requestYears by rememberSaveable(requested) { mutableStateOf(false) }
        val years by produceState<Map<String, Int>?>(null, requestYears, requested) {
            if (requestYears) value = vm.graph.recapReleaseYears(recap.songs)
        }
        Dialog(onDismissRequest = { recapDate = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            WeeklyRecap(recap, requested, years.orEmpty(), yearsLoading = requestYears && years == null,
                canLoadYears = !requestYears, onLoadYears = { requestYears = true }, onClose = { recapDate = null },
                appearance = appearance, onShare = { shareRecap = true })
        }
        if (shareRecap) RecapShareDialog(recap, requested, years.orEmpty(), appearance,
            onClose = { shareRecap = false }, onError = { vm.notify("Couldn’t share the recap image.") })
    }
}

@Composable
internal fun AnalyticsOverview(
    summary: ListeningSummary?, days: Int, section: String, onDays: (Int) -> Unit, onSection: (String) -> Unit,
    onPlay: (Listen) -> Unit, recap: ListeningWeek?, onRecap: (ListeningWeek) -> Unit,
    appearance: InterfaceStyle = InterfaceStyle.Pulse,
    onTrends: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val design = recapDesign(appearance)
    val recapShape = RoundedCornerShape(design.corner)
    val (card, accent) = design.tones.first()
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(recapShape).background(
            Brush.linearGradient(listOf(card, lerp(card, accent, .29f)))
        ).padding(19.dp),
    ) {
        val showBadge = maxWidth >= 248.dp && LocalDensity.current.fontScale <= 1.25f
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Icon(Icons.Rounded.CalendarMonth, null, tint = accent)
                Spacer(Modifier.height(6.dp))
                Text("Weekly recap", color = design.ink, style = MaterialTheme.typography.headlineSmall,
                    fontWeight = design.weight, fontFamily = design.display)
                Text(recap?.let(::weekLabel) ?: "New recaps arrive after Sunday.",
                    color = design.ink.copy(alpha = .85f), style = MaterialTheme.typography.bodyMedium)
                if (recap != null) Button(
                    onClick = { onRecap(recap) }, modifier = Modifier.padding(top = 6.dp).pulseSectionButton(),
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = card),
                ) { ActionLabel("Open recap", fontWeight = FontWeight.Bold) }
            }
            if (showBadge) Box(Modifier.size(72.dp)
                .graphicsLayer { if (appearance == InterfaceStyle.Pulse) rotationZ = 9f }
                .clip(recapShape).background(accent), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Headphones, null, Modifier.size(35.dp), tint = card)
            }
        }
    }
    BrowseButton("Listening trends", onTrends, style = BrowseButtonStyle.Outlined)
    val dateRanges = listOf(7, 30, 90, 0)
    AnalyticsFilterRow(appearance, "Listening period", dateRanges.map { if (it == 0) "All time" else "$it days" }, dateRanges.indexOf(days)) {
        onDays(dateRanges[it])
    }
    if (summary == null) {
        Loading()
        return
    }
    AnalyticsSummary(summary.totalMillis, summary.history.size, summary.repeatPlays)
    val sections = listOf("History", "Songs", "Artists", "Albums")
    AnalyticsFilterRow(appearance, "Show", sections, sections.indexOf(section)) {
        onSection(sections[it])
    }
    if (summary.history.isEmpty()) {
        SettingsPanel { Text("No listens in this period.", Modifier.padding(vertical = 12.dp)) }
        return
    }
    var shown by rememberSaveable(section, days) { mutableIntStateOf(20) }
    if (section == "History") {
        val zone = ZoneId.systemDefault()
        summary.history.take(shown).groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            .forEach { (date, plays) ->
                Text(date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                    color = scheme.onSurface, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                plays.forEach { listen ->
                    val time = Instant.ofEpochMilli(listen.startedAt).atZone(zone)
                        .format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
                    AnalyticsRankRow(listen.track.title, listen.track.artist, time, listen.track.artwork, listen.id) { onPlay(listen) }
                }
            }
        if (summary.history.size > shown) TextButton(onClick = { shown += 20 }) { Text("Show older plays") }
    } else when (section) {
        "Songs" -> {
            val latest = summary.history.distinctBy { it.track.id }.associateBy { it.track.id }
            summary.songs.take(shown).forEach { item ->
                val repeats = (item.plays - 1).takeIf { it > 0 }?.let { if (it == 1) "1 repeat" else "$it repeats" }
                val details = listOfNotNull(item.track.artist, listeningDuration(item.millis), repeats).joinToString(" · ")
                AnalyticsRankRow(item.track.title, details, playCount(item.plays), item.track.artwork, item.track.id) {
                    latest[item.track.id]?.let(onPlay)
                }
            }
            if (summary.songs.size > shown) TextButton(onClick = { shown += 20 }) { Text("Show more songs") }
        }
        else -> {
            val ranking = if (section == "Artists") summary.artists else summary.albums
            if (ranking.isEmpty()) SettingsPanel { Text("No ${section.lowercase()} identified in this period.") }
            ranking.take(shown).forEachIndexed { index, (name, plays) ->
                AnalyticsRankRow(name, "No. ${index + 1}", playCount(plays), null)
            }
            if (ranking.size > shown) TextButton(onClick = { shown += 20 }) { Text("Show more") }
        }
    }
}

@Composable
private fun AnalyticsFilterRow(
    appearance: InterfaceStyle, label: String, labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
) {
    CompositionLocalProvider(
        LocalPulseInterface provides (appearance == InterfaceStyle.Pulse),
        LocalClassicInterface provides (appearance == InterfaceStyle.Classic),
        LocalSpotifyStyle provides (appearance == InterfaceStyle.Spotify),
        LocalEmberInterface provides (appearance == InterfaceStyle.Ember),
    ) {
        ChoiceStrip(label, labels, labels.getOrElse(selected) { labels.first() }, onSelect = { onSelect(labels.indexOf(it)) })
    }
}

@Composable
internal fun AnalyticsSummary(totalMillis: Long, playCount: Int, repeatCount: Int) {
    val readouts = listOf("Time" to listeningDuration(totalMillis), "Plays" to playCount.toString(),
        "Repeats" to repeatCount.toString())
    val title = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold)
    val caption = MaterialTheme.typography.bodySmall
    val measure = rememberTextMeasurer()
    val widths = remember(readouts, title, caption, measure) {
        readouts.map { (name, value) ->
            maxOf(measure.measure(value, style = title, maxLines = 1, softWrap = false).size.width,
                measure.measure(name, style = caption, maxLines = 1, softWrap = false).size.width)
        }
    }
    SettingsPanel {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            val gap = 10.dp
            val available = constraints.maxWidth - with(LocalDensity.current) { (gap * 2).roundToPx() }
            val fits = widths.withIndex().all { (index, width) -> width + 1 <= available * (if (index == 0) 1.2f else 1f) / 3.2f }
            if (!fits || maxWidth < 258.dp || LocalDensity.current.fontScale > 1.25f) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    readouts.forEach { (name, value) -> AnalyticsSummaryLine(name, value) }
                }
            } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                readouts.forEachIndexed { index, (name, value) ->
                    AnalyticsStat(name, value, Modifier.weight(if (index == 0) 1.2f else 1f))
                }
            }
        }
    }
}

@Composable
private fun AnalyticsStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AnalyticsSummaryLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.ExtraBold,
            maxLines = 1, softWrap = false)
    }
}

@Composable
private fun AnalyticsRankRow(title: String, detail: String, amount: String, artwork: String?,
    entranceKey: Any? = null, onClick: (() -> Unit)? = null) {
    val click = if (onClick == null) Modifier else Modifier.styledClickable(onClick)
    val row: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).then(click)
            .heightIn(min = 52.dp).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (artwork != null || onClick != null) Artwork(artwork, 39.dp, radius = 10.dp)
            Column(Modifier.weight(1f)) {
                SingleLineLabel(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                SingleLineLabel(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Text(amount, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelMedium)
        }
    }
    if (entranceKey != null) SongEntranceItem(entranceKey) { row() } else row()
}

internal fun weekLabel(week: ListeningWeek): String {
    val format = DateTimeFormatter.ofPattern("d MMM")
    return "${week.monday.format(format)} – ${week.monday.plusDays(6).format(format)}"
}

internal fun playCount(count: Int) = if (count == 1) "1 play" else "$count plays"

internal fun listeningDuration(millis: Long): String {
    val minutes = millis / 60_000
    val hours = minutes / 60
    return when {
        millis == 0L -> "0 min"
        minutes == 0L -> "<1 min"
        hours == 0L -> "$minutes min"
        minutes % 60 == 0L -> "$hours hr"
        else -> "$hours hr ${minutes % 60} min"
    }
}
