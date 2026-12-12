package dev.aura.music.analytics

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale

internal data class ListeningTrends(
    val days: Map<LocalDate, Long>,
    val thisWeekMillis: Long,
    val previousWeekMillis: Long,
    val artistFirstPlays: List<Pair<String, LocalDate>>,
    val revisitedAlbums: List<RevisitedAlbum>,
)

internal data class RevisitedAlbum(val title: String, val artist: String, val days: Int)

internal fun listeningTrends(history: List<Listen>, today: LocalDate, zone: ZoneId): ListeningTrends {
    val days = mutableMapOf<LocalDate, Long>()
    val discoveries = mutableMapOf<String, Pair<String, LocalDate>>()
    val albumDays = mutableMapOf<Pair<String, String>, MutableSet<LocalDate>>()
    for (listen in history) {
        val date = Instant.ofEpochMilli(listen.startedAt).atZone(zone).toLocalDate()
        if (date > today) continue
        days[date] = (days[date] ?: 0L) + listen.playedMillis
        val artist = listen.track.artist.trim()
        val album = listen.track.album.trim()
        if (artist.isNotEmpty()) {
            val identity = artist.lowercase(Locale.ROOT)
            if (discoveries[identity]?.second?.let { date < it } != false) discoveries[identity] = artist to date
        }
        if (album.isNotEmpty()) albumDays.getOrPut(artist to album) { mutableSetOf() }.add(date)
    }
    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val elapsedDays = today.dayOfWeek.value
    fun week(start: LocalDate) = (0 until elapsedDays).sumOf { days[start.plusDays(it.toLong())] ?: 0L }

    return ListeningTrends(days, week(monday), week(monday.minusWeeks(1)),
        discoveries.values.sortedWith(compareByDescending<Pair<String, LocalDate>> { it.second }.thenBy { it.first }),
        albumDays.mapNotNull { (identity, dates) ->
            if (dates.size > 1) RevisitedAlbum(identity.second, identity.first, dates.size) else null
        }.sortedWith(compareByDescending<RevisitedAlbum> { it.days }.thenBy { it.title }).take(6))
}
