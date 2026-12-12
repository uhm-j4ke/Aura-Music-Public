package dev.aura.music.importing

import java.net.URI
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

data class Recording(
    val title: String,
    val artist: String,
    val album: String = "",
    val duration: Long = 0,
    val isrc: String? = null,
)

data class Match(val index: Int?, val confidence: Double, val status: String)

object ImportRules {
    fun playlistId(text: String): String? {
        val s = text.trim()
        if (Regex("spotify:playlist:[A-Za-z0-9]{22}").matches(s)) return s.substringAfterLast(':')
        return runCatching {
            val u = URI(s)
            if (
                u.scheme != "https" ||
                    u.host?.lowercase(Locale.ROOT) != "open.spotify.com" ||
                    u.userInfo != null ||
                    u.port != -1
            )
                return null
            Regex("/(?:intl-[A-Za-z-]+/)?playlist/([A-Za-z0-9]{22})/?")
                .matchEntire(u.path)
                ?.groupValues
                ?.get(1)
        }
            .getOrNull()
    }

    private fun norm(s: String) =
        Normalizer.normalize(s, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

    private fun words(s: String) = norm(s).split(' ').filter { it.isNotBlank() }.toSet()

    private fun similarity(a: String, b: String): Double {
        val x = words(a)
        val y = words(b)
        return if (x.isEmpty() || y.isEmpty()) 0.0
        else x.intersect(y).size.toDouble() / x.union(y).size
    }

    private fun versions(s: String) =
        setOf(
                "live",
                "remix",
                "cover",
                "acoustic",
                "instrumental",
                "karaoke",
                "sped",
                "slowed",
                "remastered",
            )
            .filter { it in words(s) }
            .toSet()

    fun match(source: Recording, candidates: List<Recording>): Match {
        val scores =
            candidates
                .mapIndexed { i, c ->
                    val exactId = !source.isrc.isNullOrBlank() && source.isrc.equals(c.isrc, true)
                    val score =
                        if (exactId) 1.0
                        else if (versions(source.title) != versions(c.title)) 0.0
                        else {
                            val title = similarity(source.title, c.title)
                            val artist = similarity(source.artist, c.artist)
                            if (
                                title < 0.6 ||
                                    artist < 0.45 ||
                                    (source.duration > 0 &&
                                        c.duration > 0 &&
                                        abs(source.duration - c.duration) > 15000)
                            )
                                0.0
                            else
                                0.55 * title +
                                    0.35 * artist +
                                    0.05 *
                                        (if (
                                            source.album.isNotBlank() &&
                                                norm(source.album) == norm(c.album)
                                        )
                                            1.0
                                        else 0.0) +
                                    0.05 *
                                        (if (
                                            source.duration > 0 &&
                                                c.duration > 0 &&
                                                abs(source.duration - c.duration) <= 4000
                                        )
                                            1.0
                                        else 0.0)
                        }
                    i to score
                }
                .sortedByDescending { it.second }
        val best = scores.firstOrNull() ?: return Match(null, 0.0, "Not Found")
        val gap = best.second - (scores.getOrNull(1)?.second ?: 0.0)
        return when {
            best.second < .65 -> Match(null, best.second, "Not Found")
            best.second >= .89 && gap >= .08 -> Match(best.first, best.second, "Matched")
            else -> Match(best.first, best.second, "Needs Review")
        }
    }

    /** RFC-style quoted CSV fields, including embedded commas, quotes and line breaks. */
    fun csv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() {
            row.add(cell.toString().trim())
            cell.setLength(0)
        }
        fun endRow() {
            endCell()
            if (row.any { it.isNotBlank() }) rows.add(row.toList())
            row = mutableListOf()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' ->
                    if (quoted && i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else quoted = !quoted
                c == ',' && !quoted -> endCell()
                (c == '\n' || c == '\r') && !quoted -> {
                    endRow()
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                }
                else -> cell.append(c)
            }
            i++
        }
        require(!quoted) { "Unclosed quote in CSV." }
        endRow()
        return rows
    }

    fun trackList(input: String): List<Recording> {
        require(input.length <= 2_000_000) { "Track list is too large." }
        val text = input.removePrefix("\uFEFF")
        val lines = text.lineSequence().filter { it.isNotBlank() }.toList()
        val separator = Regex("""\s+[–—-]\s+""")
        if (!text.contains(',') || lines.all { !it.startsWith('"') && separator.containsMatchIn(it) }) {
            return lines.map { line ->
                val parts = separator.split(line, limit = 2).map(String::trim)
                require(parts.size == 2 && parts.none(String::isBlank)) {
                    "Use one Title — Artist per line, or CSV with title,artist columns."
                }
                Recording(parts[0], parts[1])
            }
        }
        val rows = csv(text)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.lowercase(Locale.ROOT) }
        val title = header.indexOfFirst { it in setOf("title", "track name", "track", "song") }
        val artist = header.indexOfFirst { it in setOf("artist", "artist name", "artist name(s)", "artists") }
        val album = header.indexOfFirst { it in setOf("album", "album name") }
        val duration = header.indexOfFirst { it in setOf("duration (ms)", "duration_ms", "duration ms") }
        val isrc = header.indexOf("isrc")
        val auraCsv = header.indexOf("aura_csv")
        val hasHeader = title >= 0 && artist >= 0
        return (if (hasHeader) rows.drop(1) else rows).map { row ->
            val escaped = hasHeader && row.getOrNull(auraCsv) == "1"
            fun field(index: Int): String {
                val value = row.getOrNull(index).orEmpty()
                return if (escaped) value.removePrefix("'") else value
            }
            val t = field(if (hasHeader) title else 0)
            val a = field(if (hasHeader) artist else 1)
            require(t.isNotBlank() && a.isNotBlank()) { "Each entry needs a title and artist." }
            Recording(t, a, field(if (hasHeader) album else 2),
                field(duration).toLongOrNull()?.coerceAtLeast(0) ?: 0,
                field(isrc).takeIf(String::isNotBlank))
        }
    }
}

data class LyricWord(val time: Long, val text: String)

data class LyricLine(val time: Long?, val text: String, val words: List<LyricWord> = emptyList())

object LyricsParser {
    fun parse(text: String): List<LyricLine> =
        text
            .lines()
            .flatMap { line ->
                val stamps = Regex("\\[(\\d+):(\\d{2})(?:[.:](\\d{1,3}))?]").findAll(line).toList()
                if (stamps.isEmpty()) {
                    if (line.isBlank() || line.startsWith("[")) emptyList()
                    else listOf(LyricLine(null, line))
                } else
                    stamps.map { m ->
                        val raw = line.substring(stamps.last().range.last + 1).trim()
                        val tags =
                            Regex("<([0-9]+):([0-9]{2})(?:[.:]([0-9]{1,3}))?>")
                                .findAll(raw)
                                .toList()
                        val words = tags.mapIndexed { i, t ->
                            val time =
                                t.groupValues[1].toLong() * 60000 +
                                    t.groupValues[2].toLong() * 1000 +
                                    t.groupValues[3].padEnd(3, '0').take(3).toLong()
                            LyricWord(
                                time,
                                raw.substring(
                                    t.range.last + 1,
                                    tags.getOrNull(i + 1)?.range?.first ?: raw.length,
                                ),
                            )
                        }
                        LyricLine(
                            m.groupValues[1].toLong() * 60000 +
                                m.groupValues[2].toLong() * 1000 +
                                m.groupValues[3].padEnd(3, '0').take(3).toLong(),
                            if (words.isEmpty()) raw else words.joinToString("") { it.text },
                            words,
                        )
                    }
            }
            .let { lines ->
                if (lines.any { it.time != null })
                    lines.filter { it.time != null }.sortedBy { it.time }
                else lines
            }
}
