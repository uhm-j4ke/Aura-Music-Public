package dev.aura.music.data

import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val PLAYLIST_FOLDERS = "playlistFolders"

@Serializable
internal data class PlaylistFolder(val id: String, val title: String, val playlists: Set<String> = emptySet())

internal fun playlistFolders(value: String?): List<PlaylistFolder> =
    value?.let { runCatching { Json.decodeFromString<List<PlaylistFolder>>(it) }.getOrNull() }.orEmpty()

internal suspend fun Preferences.savePlaylistFolder(id: String?, name: String) {
    val title = name.trim().take(70)
    if (title.isEmpty()) return
    update(PLAYLIST_FOLDERS) { raw ->
        val folders = playlistFolders(raw)
        require(folders.none { it.id != id && it.title.equals(title, ignoreCase = true) }) {
            "A folder with this name already exists."
        }
        Json.encodeToString(if (id == null) folders + PlaylistFolder(UUID.randomUUID().toString(), title)
            else folders.map { if (it.id == id) it.copy(title = title) else it })
    }
}

internal suspend fun Preferences.removePlaylistFolder(id: String) {
    update(PLAYLIST_FOLDERS) { raw -> Json.encodeToString(playlistFolders(raw).filterNot { it.id == id }) }
}

internal fun placeInPlaylistFolder(folders: List<PlaylistFolder>, ids: Set<String>, folder: String?): List<PlaylistFolder> {
    // A destination removed during selection leaves the existing assignments untouched.
    if (folder != null && folders.none { it.id == folder }) return folders
    val eligible = ids - LIKED_PLAYLIST_ID
    return folders.map { it.copy(playlists = if (it.id == folder) it.playlists + eligible else it.playlists - eligible) }
}

internal suspend fun Preferences.movePlaylistsToFolder(ids: Set<String>, folder: String?) {
    update(PLAYLIST_FOLDERS) { raw -> Json.encodeToString(placeInPlaylistFolder(playlistFolders(raw), ids, folder)) }
}
