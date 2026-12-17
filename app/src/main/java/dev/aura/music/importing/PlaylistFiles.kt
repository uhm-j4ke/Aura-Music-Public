package dev.aura.music.importing

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.nio.charset.CharacterCodingException
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal data class PlaylistImportPreview(
    val name: String,
    val recordings: List<Recording>,
    val skipped: Int = 0,
)

internal object PlaylistFiles {
    private const val MAX_FILE_BYTES = 8 * 1024 * 1024
    private const val MAX_ARCHIVE_BYTES = 64 * 1024 * 1024
    private val exportFilename = Regex("""Playlist\d*\.json""", RegexOption.IGNORE_CASE)
    private val sharedUrl = Regex("""(?:https://[^\s<>"]+|spotify:playlist:[A-Za-z0-9]+)""")

    fun containsSpotifyLink(value: String): Boolean = sharedUrl.findAll(value).any { match ->
        val target = match.value.trimEnd('.', ',', ')', ']', '}', ';')
        if (ImportRules.playlistId(target) != null) return@any true
        val url = runCatching { URI(target) }.getOrNull() ?: return@any false
        url.scheme == "https" && url.userInfo == null && url.port == -1 &&
            url.host?.lowercase(Locale.ROOT) in setOf("spotify.link", "spoti.fi") &&
            !url.path.isNullOrBlank() && url.path != "/"
    }

    fun pasted(text: String, title: String = "Imported playlist"): PlaylistImportPreview {
        val tracks = ImportRules.trackList(text)
        require(tracks.isNotEmpty()) { "Add at least one track." }
        return PlaylistImportPreview(title.ifBlank { "Imported playlist" }, tracks)
    }

    fun read(input: InputStream, filename: String, checkCancelled: () -> Unit = {}): List<PlaylistImportPreview> {
        val source = BufferedInputStream(input)
        source.mark(4)
        // Match the complete ZIP signature. A plain song title can also begin with “PK”.
        val zipped = source.read() == 0x50 && source.read() == 0x4b &&
            ((source.read() shl 8) or source.read()) in setOf(0x0304, 0x0506, 0x0708)
        source.reset()
        if (zipped) return archive(source, checkCancelled)
        val text = decode(readEntry(source, MAX_FILE_BYTES, checkCancelled)!!)
        return if (text.trimStart().startsWith("{") || filename.endsWith(".json", true)) {
            spotifyExport(text)
        } else {
            listOf(pasted(text, filename.substringBeforeLast('.')))
        }
    }

    private fun archive(source: InputStream, checkCancelled: () -> Unit): List<PlaylistImportPreview> {
        val playlists = mutableListOf<PlaylistImportPreview>()
        var remaining = MAX_ARCHIVE_BYTES
        var count = 0
        ZipInputStream(source).use { zip ->
            while (true) {
                checkCancelled()
                val entry = zip.nextEntry ?: break
                require(++count <= 2000) { "This archive has too many files. Choose its Playlist JSON instead." }
                val playlistFile = !entry.isDirectory && exportFilename.matches(entry.name.substringAfterLast('/'))
                val bytes = readEntry(zip, if (playlistFile) minOf(remaining, MAX_FILE_BYTES) else remaining,
                    checkCancelled, keep = playlistFile) { remaining -= it }
                if (bytes != null) playlists += spotifyExport(decode(bytes), requireTracks = false)
                zip.closeEntry()
            }
        }
        require(playlists.any { it.recordings.isNotEmpty() }) {
            "No importable playlists found. Choose the Spotify account-data ZIP or its Playlist JSON files."
        }
        return playlists
    }

    private fun readEntry(
        source: InputStream,
        limit: Int,
        checkCancelled: () -> Unit,
        keep: Boolean = true,
        onRead: (Int) -> Unit = {},
    ): ByteArray? {
        val output = if (keep) ByteArrayOutputStream() else null
        val buffer = ByteArray(8192)
        var consumed = 0
        while (true) {
            checkCancelled()
            val count = source.read(buffer)
            if (count < 0) break
            consumed += count
            require(consumed <= limit) { "This import is too large. Choose an individual Playlist JSON or a smaller file." }
            onRead(count)
            output?.write(buffer, 0, count)
        }
        return output?.toByteArray()
    }

    private fun decode(bytes: ByteArray): String {
        return try {
            bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
        } catch (_: CharacterCodingException) {
            throw IllegalArgumentException("Save the file as UTF-8 and try again.")
        }
    }

    private fun spotifyExport(text: String, requireTracks: Boolean = true): List<PlaylistImportPreview> {
        val document = try {
            Json.parseToJsonElement(text)
        } catch (_: SerializationException) {
            throw IllegalArgumentException("This file isn't valid Spotify Playlist JSON.")
        }
        val root = (document as? JsonObject)?.get("playlists") as? JsonArray
        require(root != null) { "Choose a Spotify Playlist JSON file containing your exported playlists." }
        val playlists = root.map { element ->
            val playlist = element as? JsonObject
                ?: throw IllegalArgumentException("This Spotify playlist export is malformed.")
            val items = playlist["items"] as? JsonArray
                ?: throw IllegalArgumentException("This Spotify playlist export is missing its track list.")
            val tracks = items.mapNotNull { item ->
                val data = item as? JsonObject ?: return@mapNotNull null
                val track = (data["track"] as? JsonObject) ?: (data["localTrack"] as? JsonObject)
                    ?: return@mapNotNull null
                val title = track.text("trackName")
                val artist = track.text("artistName")
                if (title.isBlank() || artist.isBlank()) null
                else Recording(title, artist, track.text("albumName"))
            }
            PlaylistImportPreview(
                playlist.text("name").ifBlank { "Imported Spotify playlist" }, tracks, items.size - tracks.size,
            )
        }
        require(!requireTracks || playlists.any { it.recordings.isNotEmpty() }) { "This export has no importable tracks." }
        return playlists
    }

    private fun JsonObject.text(key: String): String = (get(key) as? JsonPrimitive)?.contentOrNull.orEmpty().trim()
}
