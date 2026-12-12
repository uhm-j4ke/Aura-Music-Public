package dev.aura.music.lyrics

// Cancellation propagates through both provider requests.
import dev.aura.music.data.Track
import dev.aura.music.importing.LyricLine
import dev.aura.music.importing.LyricsParser
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.coroutines.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*

data class LyricsDocument(
    val lines: List<LyricLine>,
    val source: String,
    val instrumental: Boolean = false,
) {
    val synced
        get() = lines.any { it.time != null }

    val wordSynced
        get() = lines.any { it.words.isNotEmpty() }
}

data class LyricsRecord(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Double,
    val instrumental: Boolean,
    val synced: String?,
    val plain: String?,
)

internal object LyricsMatching {
    fun title(value: String): String =
        value
            .replace(
                Regex(
                    "(?i)\\s*[\\[(](?:official(?: music)? (?:video|audio)|lyrics?|audio|video)[\\])]"
                ),
                "",
            )
            .trim()

    fun searchTitle(value: String) = featured.replace(title(value), "").trim()

    fun artist(value: String) = value.removeSuffix(" - Topic").trim()

    private val collaboration =
        Regex("(?i)\\s*[,;]\\s*|\\s+(?:&|and|feat\\.?|ft\\.?|featuring)\\s+")
    private val featured = Regex("(?i)[\\[(](?:feat\\.?|ft\\.?|featuring)\\s+([^\\])]+)[\\])]")

    private fun creditNames(artistText: String, title: String, album: String): List<String> {
        val extra = featured.findAll("$title $album").map { it.groupValues[1] }.toList()
        return (listOf(artist(artistText)) + extra)
            .flatMap { it.split(collaboration) }
            .map(String::trim)
            .filter { it.isNotBlank() }
            .distinctBy(::key)
    }

    private fun credits(artistText: String, title: String, album: String) =
        creditNames(artistText, title, album).map(::key).toSet()

    fun searchArtists(track: Track) =
        creditNames(track.artist, track.title, track.album).joinToString(" ")

    private fun artistsMatch(track: Track, record: LyricsRecord): Boolean {
        val left = credits(track.artist, track.title, track.album)
        val right = credits(record.artist, record.title, record.album)
        return left == right && left.isNotEmpty()
    }

    fun key(value: String) =
        Normalizer.normalize(value.lowercase(java.util.Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .replace(Regex("[^\\p{L}\\p{N}]"), "")

    fun matches(track: Track, record: LyricsRecord): Boolean {
        if (
            key(featured.replace(title(track.title), "")) !=
                key(featured.replace(title(record.title), "")) || !artistsMatch(track, record)
        )
            return false
        if (track.duration > 0)
            return kotlin.math.abs(track.duration / 1000.0 - record.duration) <= 2.5
        return track.album.isNotBlank() && key(track.album) == key(record.album)
    }

    fun select(track: Track, records: List<LyricsRecord>): LyricsRecord? =
        records
            .filter { matches(track, it) }
            .sortedWith(
                compareByDescending<LyricsRecord> {
                        track.album.isNotBlank() && key(track.album) == key(it.album)
                    }
                    .thenByDescending { !it.synced.isNullOrBlank() }
                    .thenBy { kotlin.math.abs(track.duration / 1000.0 - it.duration) }
            )
            .firstOrNull()
}

internal fun parseLyricsRecord(json: JsonObject) =
    LyricsRecord(
        json["id"]?.jsonPrimitive?.longOrNull ?: 0,
        json["trackName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        json["artistName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        json["albumName"]?.jsonPrimitive?.contentOrNull.orEmpty(),
        json["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        json["instrumental"]?.jsonPrimitive?.booleanOrNull ?: false,
        json["syncedLyrics"]?.jsonPrimitive?.contentOrNull,
        json["plainLyrics"]?.jsonPrimitive?.contentOrNull,
    )

/** Cache lyrics only, never playback/account data. Requests remain independent of YouTube. */
interface LyricsLookup {
    suspend fun find(track: Track): LyricsRecord?
}

class LyricsRepository(
    private val directory: File,
    private val client: LyricsLookup,
    private val fallback: suspend (Track) -> String?,
) {
    private val mutex = Mutex()
    private val memory = LinkedHashMap<String, LyricsDocument>()

    private data class Outcome(val document: LyricsDocument? = null, val error: Exception? = null)

    private fun key(track: Track): String =
        MessageDigest.getInstance("SHA-256")
            .digest(
                listOf(track.id, track.title, track.artist, track.album, track.duration.toString())
                    .joinToString("\u0000")
                    .toByteArray()
            )
            .joinToString("") { "%02x".format(it) }

    private suspend fun remember(key: String, document: LyricsDocument) = mutex.withLock {
        memory.remove(key)
        memory[key] = document
        while (memory.size > 16) memory.remove(memory.keys.first())
    }

    private suspend fun cached(key: String): LyricsDocument? = mutex.withLock {
        memory[key]?.let {
            return@withLock it
        }
        val file = File(directory, "$key.json")
        runCatching {
            if (
                !file.isFile ||
                    file.length() > 512_000 ||
                    System.currentTimeMillis() - file.lastModified() > 7 * 86400000L
            )
                null
            else decode(Json.parseToJsonElement(file.readText()).jsonObject)
        }
            .getOrNull()
            ?.also { memory[key] = it }
    }

    private suspend fun persist(key: String, record: LyricsRecord) = mutex.withLock {
        directory.mkdirs()
        runCatching {
            File(directory, "$key.json").writeText(encode(record).toString())
            directory
                .listFiles()
                ?.filter { it.extension == "json" }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(64)
                ?.forEach(File::delete)
        }
        Unit
    }

    /**
     * Emit usable lyrics immediately, then upgrade plain/provider lyrics if a better timed match
     * arrives.
     */
    fun observe(track: Track): Flow<LyricsDocument> = flow {
        val signature = key(track)
        val available = cached(signature)
        available?.let {
            emit(it)
            if (it.synced || it.instrumental) return@flow
        }
        coroutineScope {
            val results = Channel<Outcome>(2)
            val primary = launch {
                try {
                    val record = withTimeout(8000) { client.find(track) }
                    val document = record?.let(::fromRecord)
                    results.send(Outcome(document))
                    if (record != null && document != null) persist(signature, record)
                } catch (timeout: TimeoutCancellationException) {
                    results.send(Outcome(error = IOException("Lyrics lookup timed out.", timeout)))
                } catch (cancel: CancellationException) {
                    results.trySend(Outcome(error = cancel))
                    throw cancel
                } catch (failure: Exception) {
                    results.send(Outcome(error = failure))
                }
            }
            val secondary =
                if (track.source == null)
                    launch {
                        // Give a fast exact LRCLIB match a head start; slow requests cannot block
                        // fallback.
                        delay(600)
                        try {
                            val lines =
                                withTimeout(6000) { fallback(track) }
                                    ?.let(LyricsParser::parse)
                                    .orEmpty()
                            results.send(
                                Outcome(
                                    lines
                                        .takeIf { it.isNotEmpty() }
                                        ?.let { LyricsDocument(it, "YouTube Music") }
                                )
                            )
                        } catch (timeout: TimeoutCancellationException) {
                            results.send(
                                Outcome(error = IOException("Lyrics fallback timed out.", timeout))
                            )
                        } catch (cancel: CancellationException) {
                            results.trySend(Outcome(error = cancel))
                            throw cancel
                        } catch (failure: Exception) {
                            results.send(Outcome(error = failure))
                        }
                    }
                else null
            var best: LyricsDocument? = available
            var failure: Exception? = null
            repeat(if (secondary == null) 1 else 2) {
                val result = results.receive()
                if (result.error is CancellationException) throw result.error
                if (result.error != null) failure = result.error
                val document = result.document
                if (
                    document != null &&
                        (best == null ||
                            quality(document) > quality(best!!) ||
                            (quality(document) == quality(best!!) &&
                                document.source == "LRCLIB" &&
                                best!!.source != "LRCLIB"))
                ) {
                    best = document
                    remember(signature, document)
                    emit(document)
                }
                if (best?.source == "LRCLIB" && (best!!.synced || best!!.instrumental)) {
                    secondary?.cancel()
                    primary.join()
                    return@coroutineScope
                }
            }
            if (best == null) {
                if (failure != null)
                    throw IOException(
                        "Lyrics service couldn't be reached. Retry when connected.",
                        failure,
                    )
                emit(LyricsDocument(emptyList(), ""))
            }
        }
    }
        .flowOn(Dispatchers.IO)

    private fun quality(document: LyricsDocument) =
        when {
            document.instrumental -> 4
            document.wordSynced -> 3
            document.synced -> 2
            else -> 1
        }

    suspend fun load(track: Track): LyricsDocument = observe(track).last()

    private fun fromRecord(record: LyricsRecord): LyricsDocument? {
        if (record.instrumental) return LyricsDocument(emptyList(), "LRCLIB", true)
        val synced =
            record.synced?.let(LyricsParser::parse)?.takeIf { lines ->
                lines.any { it.time != null }
            }
        val lines = synced ?: record.plain?.let(LyricsParser::parse).orEmpty()
        return lines.takeIf { it.isNotEmpty() }?.let { LyricsDocument(it, "LRCLIB") }
    }

    private fun encode(r: LyricsRecord) = buildJsonObject {
        put("id", r.id)
        put("trackName", r.title)
        put("artistName", r.artist)
        put("albumName", r.album)
        put("duration", r.duration)
        put("instrumental", r.instrumental)
        put("syncedLyrics", r.synced?.let(::JsonPrimitive) ?: JsonNull)
        put("plainLyrics", r.plain?.let(::JsonPrimitive) ?: JsonNull)
    }

    private fun decode(j: JsonObject) = fromRecord(parseLyricsRecord(j))
}
