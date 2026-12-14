package dev.aura.music.analytics

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.database.sqlite.transaction
import dev.aura.music.Graph
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

internal const val LISTENING_HISTORY = "listeningHistory"
internal const val MINIMUM_LISTEN_MILLIS = 5_000L

internal data class ListeningTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val artwork: String?,
)

internal data class Listen(
    val id: String,
    val track: ListeningTrack,
    val startedAt: Long,
    val playedMillis: Long,
)

/** Counts elapsed audible time. Pauses, buffering, and changes to the seek position add no time. */
internal class ListenRecorder {
    private var entry: String? = null
    private var listen: Listen? = null
    private var started: Long? = null
    private var lastRecorded = 0L

    fun update(
        entryId: String?,
        track: ListeningTrack?,
        playing: Boolean,
        elapsed: Long,
        wallTime: Long,
        newCycle: Boolean = false,
    ): Listen? {
        val lap = started?.let { (elapsed - it).coerceAtLeast(0) } ?: 0L
        listen = listen?.let { it.copy(playedMillis = it.playedMillis + lap) }
        val candidate = listen
        val ready = candidate?.takeIf { it.playedMillis >= MINIMUM_LISTEN_MILLIS && it.playedMillis != lastRecorded }
        if (ready != null) lastRecorded = ready.playedMillis
        if (entry != entryId || newCycle) {
            entry = entryId
            listen = null
            lastRecorded = 0L
        }
        if (playing && track != null && listen == null) listen = Listen(UUID.randomUUID().toString(), track, wallTime, 0L)
        started = elapsed.takeIf { playing && listen != null }
        return ready
    }

    fun reset() {
        entry = null
        listen = null
        started = null
        lastRecorded = 0L
    }
}

internal data class ListeningWeek(val monday: LocalDate) {
    fun start(zone: ZoneId) = monday.atStartOfDay(zone).toInstant().toEpochMilli()
    fun end(zone: ZoneId) = monday.plusWeeks(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

internal fun lastCompletedWeek(now: Instant, zone: ZoneId) = ListeningWeek(
    now.atZone(zone).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
)

internal data class RankedListen(val track: ListeningTrack, val plays: Int, val millis: Long)
internal data class ListeningSummary(
    val history: List<Listen>,
    val songs: List<RankedListen>,
    val artists: List<Pair<String, Int>>,
    val albums: List<Pair<String, Int>>,
    val totalMillis: Long,
    val byDay: Map<LocalDate, Long>,
    val eveningPlays: Int,
) {
    val repeatPlays get() = history.size - songs.size

    val animal: Pair<String, String>
        get() = when {
            songs.isEmpty() -> "Quiet week" to "Play some music to meet your next listening animal."
            eveningPlays * 2 > history.size -> "Night owl" to "Most of your plays started between 9 pm and 5 am."
            repeatPlays * 2 >= history.size -> "Bowerbird" to
                ("Bowerbirds collect colourful objects. You collect favourites. " +
                    if (repeatPlays == 1) "One of your two plays was a repeat."
                    else "$repeatPlays of your ${history.size} plays were repeats.")
            songs.size >= 8 && songs.size * 4 >= history.size * 3 -> "Wandering fox" to "Your week stretched across lots of different songs."
            else -> "Songbird" to "You found a rhythm with a mix of favourites and variety."
        }
}

internal fun summarizeListening(history: List<Listen>, zone: ZoneId): ListeningSummary {
    val songs = history.groupBy { it.track.id }.values.map { plays ->
        RankedListen(plays.first().track, plays.size, plays.sumOf { it.playedMillis })
    }.sortedWith(compareByDescending<RankedListen> { it.plays }.thenByDescending { it.millis }.thenBy { it.track.title })
    fun ranked(key: (Listen) -> String) = history.groupingBy { key(it).trim() }.eachCount()
        .filterKeys { it.isNotBlank() }.toList()
        .sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first })
    val dated = history.map { it to Instant.ofEpochMilli(it.startedAt).atZone(zone) }
    val dayTotals = dated.groupingBy { it.second.toLocalDate() }.fold(0L) { sum, row -> sum + row.first.playedMillis }
    return ListeningSummary(history, songs, ranked { it.track.artist }, ranked { it.track.album },
        history.sumOf { it.playedMillis }, dayTotals, dated.count { it.second.hour >= 21 || it.second.hour < 5 })
}

internal fun listeningAge(songs: List<RankedListen>, years: Map<String, Int>, currentYear: Int): Int? {
    val dated = songs.mapNotNull { song ->
        years[song.track.id]?.takeIf { it in 1900..currentYear }?.let { year -> year to song.millis }
    }.sortedBy { it.first }
    if (dated.isEmpty()) return null
    val midpoint = dated.sumOf { it.second } / 2
    var elapsed = 0L
    val median = dated.first { (_, millis) -> elapsed += millis; elapsed >= midpoint }.first
    return 18 + currentYear - median
}

/** Resolve a small sample on demand, using album or embedded release years only. */
internal suspend fun Graph.recapReleaseYears(songs: List<RankedListen>): Map<String, Int> = coroutineScope {
    songs.take(8).chunked(4).flatMap { batch ->
        batch.map { song ->
            async {
                val id = song.track.id
                val cached = listeningHistory.releaseYear(id)
                if (cached != null) return@async id to cached
                val track = dao.track(id) ?: return@async null
                val year = try {
                    withTimeoutOrNull(4_500) {
                        val source = track.source
                        when {
                            source == null -> provider.albumReleaseYear(track)
                            source.startsWith("content:") -> withContext(Dispatchers.IO) {
                                val metadata = MediaMetadataRetriever()
                                try {
                                    metadata.setDataSource(app, Uri.parse(source))
                                    metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                                        ?.take(4)?.toIntOrNull()
                                } finally {
                                    metadata.release()
                                }
                            }
                            else -> null
                        }
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
                year?.takeIf { it in 1900..LocalDate.now().year }?.let {
                    listeningHistory.saveReleaseYear(id, it)
                    id to it
                }
            }
        }.awaitAll().filterNotNull()
    }.toMap()
}

/** Private, on-device history. A separate database keeps the existing Library schema compatible. */
internal class ListeningStore(context: Context, scope: CoroutineScope) :
    SQLiteOpenHelper(context, "listening-history.db", null, 1) {

    private val updates = Channel<Listen?>(Channel.UNLIMITED)
    val revision = MutableStateFlow(0L)
    var generation = 0L
        private set

    init {
        scope.launch(Dispatchers.IO) {
            for (listen in updates) {
                try {
                    if (listen == null) writableDatabase.transaction {
                        delete("listens", null, null)
                        delete("release_years", null, null)
                    } else writeListen(listen)
                    revision.value++
                } catch (e: android.database.SQLException) {
                    android.util.Log.w("AuraHistory", "Could not update listening history", e)
                }
            }
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE listens (id TEXT PRIMARY KEY, track TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, album TEXT NOT NULL, artwork TEXT, at INTEGER NOT NULL, millis INTEGER NOT NULL)")
        db.execSQL("CREATE INDEX listen_time ON listens(at)")
        db.execSQL("CREATE TABLE release_years (track TEXT PRIMARY KEY, year INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun record(listen: Listen) { updates.trySend(listen) }

    fun clear() {
        generation++
        updates.trySend(null)
    }

    private fun writeListen(listen: Listen) {
        val values = ContentValues().apply {
            put("id", listen.id)
            put("track", listen.track.id)
            put("title", listen.track.title)
            put("artist", listen.track.artist)
            put("album", listen.track.album)
            put("artwork", listen.track.artwork)
            put("at", listen.startedAt)
            put("millis", listen.playedMillis)
        }
        writableDatabase.insertWithOnConflict("listens", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    suspend fun history(start: Long, end: Long): List<Listen> = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery(
            "SELECT id, track, title, artist, album, artwork, at, millis FROM listens WHERE at >= ? AND at < ? ORDER BY at DESC, id",
            arrayOf(start.toString(), end.toString()),
        ).use { rows ->
            buildList {
                while (rows.moveToNext()) add(
                    Listen(rows.getString(0),
                        ListeningTrack(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4), rows.getString(5)),
                        rows.getLong(6), rows.getLong(7))
                )
            }
        }
    }

    suspend fun releaseYear(track: String): Int? = withContext(Dispatchers.IO) {
        readableDatabase.rawQuery("SELECT year FROM release_years WHERE track = ?", arrayOf(track)).use {
            if (it.moveToFirst()) it.getInt(0) else null
        }
    }

    suspend fun saveReleaseYear(track: String, year: Int) = withContext(Dispatchers.IO) {
        val values = ContentValues().apply { put("track", track); put("year", year) }
        writableDatabase.insertWithOnConflict("release_years", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }
}
