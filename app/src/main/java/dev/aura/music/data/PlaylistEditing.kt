package dev.aura.music.data

import java.io.OutputStream
import java.util.Locale

internal fun placePlaylistEntry(entries: List<Entry>, id: String, target: String, after: Boolean): List<Entry> {
    if (id == target) return entries
    val entry = entries.firstOrNull { it.id == id } ?: return entries
    val remaining = entries.filterNot { it.id == id }.toMutableList()
    val anchor = remaining.indexOfFirst { it.id == target }
    if (anchor < 0) return entries
    remaining.add(anchor + if (after) 1 else 0, entry)
    return remaining
}

internal fun duplicatePlaylistEntries(entries: List<Entry>): List<Entry> {
    val seen = mutableSetOf<String>()
    return entries.sortedBy { it.position }.filter { entry ->
        val identity = entry.trackId?.let { "track:$it" }
            ?: entry.isrc?.takeIf(String::isNotBlank)?.let { "isrc:${it.uppercase(Locale.ROOT)}" }
        identity != null && !seen.add(identity)
    }
}

internal fun writePlaylistCsv(rows: List<Entry>, tracks: Map<String, Track>, output: OutputStream) {
    fun quoted(value: String): String {
        val safe = if (value.startsWith("'") || value.trimStart().firstOrNull() in listOf('=', '+', '-', '@')) {
            "'$value"
        } else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
    output.writer(Charsets.UTF_8).buffered().use { out ->
        out.append("title,artist,album,duration_ms,isrc,aura_csv\r\n")
        for (entry in rows.sortedBy { it.position }) {
            val track = entry.trackId?.let(tracks::get)
            val values = listOf(
                track?.title?.ifBlank { null } ?: entry.title.ifBlank { "Unknown title" },
                track?.artist?.ifBlank { null } ?: entry.artist.ifBlank { "Unknown artist" },
                track?.album?.ifBlank { null } ?: entry.album,
                (track?.duration?.takeIf { it > 0 } ?: entry.duration).toString(),
                track?.isrc ?: entry.isrc.orEmpty(),
            )
            out.append(values.joinToString(",") { quoted(it) }).append(",1\r\n")
        }
    }
}
