package dev.aura.music.data

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json

internal const val MUSIC_FOLDER_URI = "musicFolderUri"
internal const val MUSIC_FOLDER_PATHS = "musicFolderPaths"

internal data class LocalAudioFile(val track: Track, val folder: String? = null)

internal fun audioDocumentKey(uri: Uri): String {
    val id = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
    return if (id == null) uri.toString() else "${uri.authority}:$id"
}

internal fun readFolderPaths(value: String?): Map<String, String> =
    value?.let { runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull() }.orEmpty()

internal fun Context.keepReadAccess(uri: Uri) {
    contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

private val audioExtensions = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "alac", "wma", "aiff", "amr", "mka", "ape")

internal fun Context.readLocalFile(uri: Uri, name: String? = null, folder: String? = null): LocalAudioFile {
    val label = name ?: contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    var title = label?.substringBeforeLast('.')?.ifBlank { null } ?: "Local audio"
    var artist = "Local music"
    var album = ""
    var duration = 0L
    val metadata = MediaMetadataRetriever()
    try {
        metadata.setDataSource(this, uri)
        title = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() } ?: title
        artist = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() } ?: artist
        album = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
        duration = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
    } catch (_: RuntimeException) {
        // Metadata is optional. The filename is still a useful label for a playable document.
    } finally {
        runCatching { metadata.release() }
    }
    val id = UUID.nameUUIDFromBytes("aura-local:${audioDocumentKey(uri)}".encodeToByteArray()).toString()
    return LocalAudioFile(Track(id, title, artist, album, duration, source = uri.toString()), folder)
}

private data class AudioFolder(val id: String, val path: String)

internal suspend fun Context.scanAudioFolder(tree: Uri, previous: Map<String, Track>): List<LocalAudioFile> {
    val root = DocumentsContract.getTreeDocumentId(tree)
    val resolver = contentResolver
    val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, root)
    val rootName = resolver.query(rootUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Music"
    val pending = ArrayDeque(listOf(AudioFolder(root, rootName)))
    val visited = mutableSetOf<String>()
    val files = linkedMapOf<String, LocalAudioFile>()
    val columns = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    var visitedDocuments = 0
    while (pending.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val folder = pending.removeFirst()
        if (!visited.add(folder.id)) continue
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, folder.id)
        val cursor = resolver.query(children, columns, null, null, null)
            ?: error("Android could not read this music folder.")
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                require(++visitedDocuments <= 50_000) { "Choose a smaller music folder to scan." }
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: "Local audio"
                val mime = it.getString(2).orEmpty()
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (id !in visited) pending.add(AudioFolder(id, "${folder.path}/$name"))
                } else if (mime.startsWith("audio/") || name.substringAfterLast('.', "").lowercase() in audioExtensions) {
                    if (id in files) continue
                    val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                    val existing = previous[audioDocumentKey(uri)]
                    files[id] = if (existing != null && existing.duration > 0)
                        LocalAudioFile(existing.copy(source = uri.toString()), folder.path)
                    else readLocalFile(uri, name, folder.path)
                }
            }
        }
    }
    return files.values.toList()
}

internal fun indexLocalAudio(files: List<LocalAudioFile>, previous: List<Track>): List<LocalAudioFile> {
    val byDocument = previous.filter { it.source?.startsWith("content:") == true }
        .associateBy { audioDocumentKey(Uri.parse(it.source)) }
    return files.distinctBy { audioDocumentKey(Uri.parse(it.track.source)) }.map { file ->
        val old = byDocument[audioDocumentKey(Uri.parse(file.track.source))]
        if (old == null) file
        else file.copy(track = file.track.copy(id = old.id, artwork = old.artwork))
    }
}
