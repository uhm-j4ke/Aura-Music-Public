package dev.aura.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.aura.music.analytics.ListeningStore
import dev.aura.music.analytics.ListeningTrends
import dev.aura.music.analytics.listeningTrends
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListeningTrendsDialog(store: ListeningStore, today: LocalDate, zone: ZoneId, revision: Long, onClose: () -> Unit) {
    val result by produceState<ListeningTrends?>(null, today, zone, revision) {
        val history = store.history(0L, Long.MAX_VALUE)
        value = withContext(Dispatchers.Default) { listeningTrends(history, today, zone) }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 670.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { Text("Listening trends", style = MaterialTheme.typography.headlineSmall) }
            val trends = result
            when {
                trends == null -> item { Loading() }
                trends.days.isEmpty() -> item { Text("Play music with listening history enabled to see your trends.") }
                else -> {
                    item {
                        SettingsPanel {
                            Text("This week vs last week", style = MaterialTheme.typography.titleMedium)
                            Text("Both weeks through the same day.")
                            Text("This week · ${listeningDuration(trends.thisWeekMillis)}")
                            Text("Last week · ${listeningDuration(trends.previousWeekMillis)}")
                        }
                    }
                    item { ListeningCalendar(trends.days, today) }
                    item {
                        SettingsPanel {
                            Text("When you first heard an artist", style = MaterialTheme.typography.titleMedium)
                            Text("Based on the first recorded play in Aura.")
                            var query by rememberSaveable { mutableStateOf("") }
                            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Find an artist") }, singleLine = true)
                            val matches = remember(query, trends.artistFirstPlays) {
                                trends.artistFirstPlays.asSequence().filter { it.first.contains(query.trim(), ignoreCase = true) }
                                    .take(6).toList()
                            }
                            if (matches.isEmpty()) Text("No recorded artists match.")
                            matches.forEach { (artist, day) -> Text("$artist · ${day.shortDisplay()}") }
                        }
                    }
                    item {
                        SettingsPanel {
                            Text("Albums you return to", style = MaterialTheme.typography.titleMedium)
                            if (trends.revisitedAlbums.isEmpty()) Text("Albums played on different days will appear here.")
                            trends.revisitedAlbums.forEach { album ->
                                Text(listOf(album.title, album.artist, "${album.days} listening days")
                                    .filter(String::isNotBlank).joinToString(" · "))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningCalendar(days: Map<LocalDate, Long>, today: LocalDate) {
    val current = YearMonth.from(today)
    val first = YearMonth.from(days.keys.minOrNull() ?: today)
    var monthKey by rememberSaveable { mutableStateOf(current.toString()) }
    var selected by rememberSaveable(monthKey) { mutableIntStateOf(0) }
    val month = YearMonth.parse(monthKey)
    val monthDays = remember(days, month) { days.filterKeys { YearMonth.from(it) == month } }
    val max = monthDays.values.maxOrNull()?.coerceAtLeast(1L) ?: 1L
    val best = monthDays.maxByOrNull { it.value }
    val scheme = MaterialTheme.colorScheme
    SettingsPanel {
        Text("All-time listening calendar", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(enabled = month > first, onClick = { monthKey = month.minusMonths(1).toString() }) {
                Text("‹", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { contentDescription = "Previous month" })
            }
            Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")))
            IconButton(enabled = month < current, onClick = { monthKey = month.plusMonths(1).toString() }) {
                Text("›", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { contentDescription = "Next month" })
            }
        }
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        val firstSlot = month.atDay(1).dayOfWeek.value - 1
        val rows = (firstSlot + month.lengthOfMonth() + 6) / 7
        repeat(rows) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(7) { col ->
                    val day = row * 7 + col - firstSlot + 1
                    if (day !in 1..month.lengthOfMonth()) Spacer(Modifier.weight(1f))
                    else {
                        val date = month.atDay(day)
                        val millis = monthDays[date] ?: 0L
                        val strength = if (millis > 0) .22f + .64f * (millis.toFloat() / max) else 0f
                        Box(Modifier.weight(1f).height(35.dp).clip(RoundedCornerShape(6.dp))
                            .background(if (selected == day) scheme.primary else lerp(scheme.surfaceVariant, scheme.primary, strength))
                            .semantics { contentDescription = "${date.shortDisplay()}, ${listeningDuration(millis)}" }
                            .clickable { selected = day }, contentAlignment = Alignment.Center) {
                            Text(day.toString(), color = if (selected == day || strength > .66f) scheme.onPrimary else scheme.onSurface,
                                style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
        val day = if (selected > 0) month.atDay(selected) else best?.key
        Text(if (day == null) "No listening recorded for this month."
            else "${if (selected == 0) "Biggest day · " else ""}${day.shortDisplay()} · ${listeningDuration(days[day] ?: 0L)}")
    }
}

private fun LocalDate.shortDisplay(): String = format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
