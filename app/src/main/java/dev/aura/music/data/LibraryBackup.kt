package dev.aura.music.data

import androidx.room.withTransaction
import dev.aura.music.LOW_ENERGY_CROSSFADE
import dev.aura.music.LOW_ENERGY_DISCOVERY
import dev.aura.music.LOW_ENERGY_PROGRESS
import dev.aura.music.LOW_ENERGY_SEARCH
import dev.aura.music.LOW_ENERGY_SMART_DOWNLOADS
import dev.aura.music.LOW_ENERGY_STREAMING
import dev.aura.music.LOW_ENERGY_USAGE
import dev.aura.music.LOW_ENERGY_VIDEO
import dev.aura.music.LOW_ENERGY_VISUALS
import dev.aura.music.playback.AudioQualitySetting
import dev.aura.music.playback.CROSSFADE_SECONDS
import dev.aura.music.playback.DATA_SAVER
import dev.aura.music.playback.PlaylistMix
import dev.aura.music.playback.MixTransition
import dev.aura.music.playback.playlistMixKey
import dev.aura.music.playback.audioQualityChoices
import dev.aura.music.playback.crossfadeChoices
import dev.aura.music.ui.OFFLINE_BACKUP_ID
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.Locale
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

@Serializable
internal data class BackupTrack(val track: Track, val local: Boolean)

@Serializable
internal data class LibraryBackup(
    @Required val format: String = "dev.aura.music.library",
    @Required val version: Int = 1,
    val playlists: List<Playlist>,
    val entries: List<Entry>,
    val likes: List<String>,
    val tracks: List<BackupTrack>,
    val settings: Map<String, String>,
)

internal const val MISSING_LOCAL_STATUS = "Local file missing"
internal const val LOCAL_LIKES_ID = "aura-restored-local-favourites"
internal const val LIBRARY_PIN_SETTING = "libraryPins"
private const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
private val backupJson = Json { encodeDefaults = true }
private val videoId = Regex("[A-Za-z0-9_-]{11}")
private val portableColours = setOf(dev.aura.music.ui.BROWSE_COLOUR, dev.aura.music.ui.DOCK_COLOUR, dev.aura.music.ui.BUTTON_COLOUR)
// Ultra low power is device-specific: the receiving device may have no downloaded music.
private val portableBooleans = setOf(
    DATA_SAVER, LOW_ENERGY_USAGE, LOW_ENERGY_VISUALS, LOW_ENERGY_PROGRESS, LOW_ENERGY_STREAMING,
    LOW_ENERGY_VIDEO, LOW_ENERGY_CROSSFADE, LOW_ENERGY_SMART_DOWNLOADS, LOW_ENERGY_DISCOVERY, LOW_ENERGY_SEARCH,
    dev.aura.music.ui.SIMPLE_INTERFACE, dev.aura.music.ui.LANDSCAPE_MINIMISE, dev.aura.music.ui.PILL_PLAYER, dev.aura.music.ui.LIQUID_GLASS,
    "coverPhotoBackground", "fullCoverBackground", "spotifyLiveBlur", "dockMinimised", "vibrantDockBlur",
    "solidBlackBackground", "reducedMotion", "predictedSwipe", "infinitePlayback", "offlineOnly", "wifiOnly", "smartDownloads",
    dev.aura.music.ui.STAGGERED_ENTRANCES, dev.aura.music.ui.SCROLL_STAGGERED_ENTRANCES,
) + dev.aura.music.ui.InterfaceStyle.available.map { dev.aura.music.ui.songOutlineKey(it) }
private val portableChoices = mapOf(
    CROSSFADE_SECONDS to crossfadeChoices.map { it.toString() }.toSet(),
    "theme" to setOf("Light", "Dark"),
    "interfaceStyle" to setOf("Classic", "Pulse", "Expressive", "Unique", "Spotify", "Ember"),
    "playerLayout" to setOf("Classic", "Pulse", "Original", "Apple inspired", "Expressive", "Material expressive", "Unique", "Spotify", "Ember"),
    dev.aura.music.ui.EMBER_PLAYER_BACKGROUND to setOf("Solid", "Blur", "FullCover", "Colours"),
    "classicShroud" to setOf("White", "Black"),
    "effects" to setOf("Full", "Balanced", "Lite"),
    dev.aura.music.ui.MOTION_STYLE to (dev.aura.music.ui.MotionStyle.entries.map { it.name }.toSet() + "Uniform"),
    "backdropVersion" to setOf("3"),
    "appearanceVersion" to setOf("2"),
    dev.aura.music.ui.DOCK_STYLE to dev.aura.music.ui.DockStyle.entries.map { it.name }.toSet(),
    dev.aura.music.ui.DOCK_LAYOUT_OVERRIDE to (dev.aura.music.ui.DockLayout.entries.map { it.name }.toSet() + "Auto"),
    "dockLayout" to setOf("Unified", "Split"),
    "uniqueDockLayout" to setOf("Unified", "Split"),
    "pulseDockLayout" to setOf("Unified", "Split"),
    "pulsePlaylistView" to setOf("List", "Grid"),
    "spotifyDockLayout" to setOf("Unified", "Split"),
    "emberDockLayout" to setOf("Unified", "Split"),
    "emberPlaylistView" to setOf("List", "Grid"),
    "classicPlaylistView" to setOf("Grid", "List"),
    "expressivePlaylistView" to setOf("Grid", "List"),
    "uniquePlaylistView" to setOf("Grid", "List"),
    "spotifyPlaylistView" to setOf("Grid", "List"),
    "libraryPlaylistSort" to setOf("Recent", "Title", "ReverseTitle"),
    "libraryLocalSort" to setOf("Recent", "Title", "ReverseTitle"),
) + dev.aura.music.ui.InterfaceStyle.available.associate { style ->
    dev.aura.music.ui.appBackgroundKey(style) to dev.aura.music.ui.AppBackground.entries
        .filterNot { it == dev.aura.music.ui.AppBackground.Black }.map { it.name }.toSet()
} + AudioQualitySetting.entries.associate { setting ->
    setting.key to audioQualityChoices.values.map { it.name }.toSet()
} + dev.aura.music.ui.InterfaceStyle.available.associate {
    "landscape:${dev.aura.music.ui.libraryViewPreference(it)}" to setOf("Grid", "List")
}
private val portableNumbers = mapOf(
    "cacheLimit" to 0..8192, "concurrentDownloads" to 1..8,
    "smartDownloadLimit" to 0..8192, "smartDownloadPlays" to 1..10, "lyricOffset" to -15000..15000,
    "lyricSize" to 12..48,
)

internal fun portableLibrarySettings(values: Map<String, String>, playlistIds: Set<String> = emptySet()): Map<String, String> =
    values.filter { (key, value) ->
        when {
            key in portableColours -> value.isEmpty() || (value.length == 6 && dev.aura.music.ui.parseColour(value) != null)
            key == dev.aura.music.ui.SAVED_COLOURS ->
                value.length <= dev.aura.music.ui.PALETTE_LIMIT * 7 &&
                    dev.aura.music.ui.savedColours(value).joinToString(",") == value
            key in portableBooleans -> value == "true" || value == "false"
            key in portableChoices -> value in portableChoices.getValue(key)
            key in portableNumbers -> value.toIntOrNull()?.let { it in portableNumbers.getValue(key) } == true
            else -> false
        }
    }.mapValues { (key, value) ->
        if (key == dev.aura.music.ui.MOTION_STYLE) dev.aura.music.ui.MotionStyle.from(value).name else value
    } + values[LIBRARY_PIN_SETTING]?.lineSequence()?.filter(playlistIds::contains)?.distinct()
        ?.joinToString("\n")?.let { mapOf(LIBRARY_PIN_SETTING to it) }.orEmpty()

private fun MixTransition.validForRestore() =
    seconds in -1..12 && midpoint in 10..90 && bars in 0..8 && bpm in 60..200 &&
        beatShiftMs in -450..450 && (tempoRatio == 0f || tempoRatio in .92f..1.08f)

// Mix keys refer to playlist entries, not recordings. Keep repeats and non-adjacent
// pairs after reordering, but never import settings for unrelated playlists.
private fun portableMixSettings(
    settings: Map<String, String>, playlistIds: Set<String>, entries: List<Entry>,
): Map<String, String> {
    val ids = entries.groupBy({ it.playlistId }, { it.id })
    return buildMap {
        for (playlist in playlistIds) {
            val key = playlistMixKey(playlist)
            val raw = settings[key]?.takeIf { it.isNotBlank() } ?: continue
            val mix = try {
                Json.decodeFromString<PlaylistMix>(raw)
            } catch (_: IllegalArgumentException) {
                continue
            }
            if (!mix.default.validForRestore()) continue
            val allowed = ids[playlist].orEmpty().toHashSet()
            val pairs = mix.overrides.filter { (pair, transition) ->
                if (!transition.validForRestore()) return@filter false
                val length = pair.substringBefore(':').toIntOrNull() ?: return@filter false
                val joined = pair.substringAfter(':', "")
                length in 1 until joined.length && joined.take(length) in allowed && joined.drop(length) in allowed
            }
            put(key, mix.copy(overrides = pairs).encode())
        }
    }
}

private fun LibraryBackup.portableSettings(): Map<String, String> {
    val ids = playlists.mapTo(hashSetOf()) { it.id }
    return portableLibrarySettings(settings, ids) + portableMixSettings(settings, ids, entries)
}

// Restore missing transitions while keeping newer edits already on this device.
internal fun LibraryBackup.mergeSettings(current: Map<String, String>): Map<String, String> {
    val values = (settings - LIBRARY_PIN_SETTING).toMutableMap()
    for (playlist in playlists) {
        val key = playlistMixKey(playlist.id)
        val incoming = values[key] ?: continue
        val saved = current[key]?.takeIf { it.isNotBlank() } ?: continue
        val local = PlaylistMix.read(saved)
        values[key] = local.copy(overrides = PlaylistMix.read(incoming).overrides + local.overrides).encode()
    }
    return values
}

// These hosts serve public catalogue thumbnails. Reject query strings, credentials and device paths.
private fun portableArtwork(source: String?): String? {
    val uri = source?.let { runCatching { URI(it) }.getOrNull() } ?: return null
    return source.takeIf {
        uri.scheme == "https" && uri.host in setOf("i.ytimg.com", "lh3.googleusercontent.com", "yt3.ggpht.com") &&
            uri.userInfo == null && uri.port == -1 && uri.rawQuery == null && uri.rawFragment == null
    }
}

private fun BackupTrack.portable() = copy(track = track.copy(source = null, artwork = portableArtwork(track.artwork),
    downloadAllowed = !local && track.downloadAllowed))

private fun Playlist.portable() = copy(artwork = portableArtwork(artwork), sourceLink = null)

// Encode and validate before opening a document in truncate mode.
internal fun LibraryBackup.exportBytes(): ByteArray {
    val portable = copy(
        playlists = playlists.map { it.portable() },
        tracks = tracks.map { it.portable() },
        settings = portableSettings(),
    )
    val bytes = backupJson.encodeToString(portable).encodeToByteArray()
    require(bytes.size <= MAX_BACKUP_BYTES) { "This library is too large for an Aura backup file." }
    return bytes
}

internal fun LibraryBackup.writeTo(output: OutputStream) = output.write(exportBytes())

internal fun readLibraryBackup(input: InputStream, checkCancelled: () -> Unit = {}): LibraryBackup {
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        checkCancelled()
        val count = input.read(buffer)
        if (count < 0) break
        require(bytes.size() + count <= MAX_BACKUP_BYTES) { "This backup file is too large." }
        bytes.write(buffer, 0, count)
    }
    val data = bytes.toByteArray()
    val backup = try {
        backupJson.decodeFromString<LibraryBackup>(data.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
    } catch (_: SerializationException) {
        throw IllegalArgumentException("Choose a library backup made in Aura.")
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw IllegalArgumentException("The backup is not valid UTF-8.")
    }
    require(backup.format == "dev.aura.music.library" && backup.version == 1) { "This Aura backup format is unsupported." }
    val playlistIds = backup.playlists.map { it.id }.toSet()
    val trackIds = backup.tracks.map { it.track.id }.toSet()
    require(playlistIds.size == backup.playlists.size &&
        LIKED_PLAYLIST_ID !in playlistIds && OFFLINE_BACKUP_ID !in playlistIds &&
        trackIds.size == backup.tracks.size && backup.entries.distinctBy { it.id }.size == backup.entries.size &&
        backup.playlists.all { it.id.isNotBlank() && it.title.isNotBlank() } &&
        backup.tracks.all { it.track.id.isNotBlank() && (it.local || videoId.matches(it.track.id)) } &&
        backup.entries.all { it.id.isNotBlank() && it.playlistId in playlistIds && it.position >= 0 &&
            (it.trackId == null || it.trackId in trackIds) } &&
        backup.likes.all { it in trackIds }
    ) { "This backup contains invalid playlist or song data." }
    return backup.copy(
        playlists = backup.playlists.map { it.portable() },
        tracks = backup.tracks.map { it.portable() },
        settings = backup.portableSettings(),
    )
}

internal suspend fun LibraryDb.captureLibraryBackup(settings: Map<String, String>): LibraryBackup = withTransaction {
    val dao = library()
    val playlists = dao.allPlaylists().filter { it.id != LIKED_PLAYLIST_ID }
    val playlistIds = playlists.mapTo(hashSetOf()) { it.id }
    val entries = dao.allEntries().filter { it.playlistId in playlistIds }
    val likes = dao.likedRecords().map { it.trackId }
    val wanted = entries.mapNotNullTo(likes.toHashSet()) { it.trackId }
    val tracks = dao.allTracks().filter { it.id in wanted && (it.source != null || videoId.matches(it.id)) }
        .map { BackupTrack(it, it.source != null).portable() }
    val trackIds = tracks.mapTo(hashSetOf()) { it.track.id }
    LibraryBackup(playlists = playlists.map { it.portable() },
        entries = entries.map { row ->
            if (row.trackId == null || row.trackId in trackIds) row
            else row.copy(trackId = null, status = "Pending", confidence = 0.0)
        }, likes = likes.filter { it in trackIds }, tracks = tracks,
        settings = portableLibrarySettings(settings, playlistIds) + portableMixSettings(settings, playlistIds, entries))
}

private fun localTags(title: String, artist: String, album: String) =
    listOf(title, artist, album).map { it.trim().lowercase(Locale.ROOT) }

internal class LocalTrackMatches(tracks: List<Track>) {
    private val local = tracks.filter { it.source != null }
    private val byId = local.associateBy { it.id }
    private val byTags = local.groupBy { localTags(it.title, it.artist, it.album) }

    fun find(title: String, artist: String, album: String, duration: Long, id: String? = null): Track? =
        id?.let(byId::get) ?: byTags[localTags(title, artist, album)]?.filter {
            duration <= 0 || it.duration <= 0 || kotlin.math.abs(it.duration - duration) <= 2000
        }?.singleOrNull()
}

// A playlist entry may only contain title/artist. If the file is missing at restore time,
// retain the full backup metadata so Retry can still distinguish albums and recordings later.
internal fun Entry.restoredRow(original: BackupTrack?, resolvedId: String?): Entry = when {
    resolvedId != null -> copy(trackId = resolvedId, status = "Matched")
    original?.local == true -> copy(
        trackId = null, status = MISSING_LOCAL_STATUS, confidence = 0.0,
        title = original.track.title, artist = original.track.artist, album = original.track.album,
        duration = original.track.duration, isrc = original.track.isrc ?: isrc,
    )
    status == "Matched" -> copy(trackId = null, status = "Pending", confidence = 0.0)
    else -> this
}

internal suspend fun LibraryDb.restoreLibrary(backup: LibraryBackup, merge: Boolean) = withTransaction {
    val dao = library()
    val matches = LocalTrackMatches(dao.allTracks())
    val original = backup.tracks.associateBy { it.track.id }
    val resolved = backup.tracks.associate { (track, local) ->
        track.id to if (local) matches.find(track.title, track.artist, track.album, track.duration, track.id)?.id else track.id
    }
    if (!merge) {
        dao.clearUserPlaylists(LIKED_PLAYLIST_ID)
        dao.clearPlaylistEntries(LIKED_PLAYLIST_ID)
        dao.clearLikes()
    }
    dao.insertMissingTracks(backup.tracks.filterNot { it.local }.map { it.track })
    val existing = dao.allPlaylists().mapTo(hashSetOf()) { it.id }
    val currentRows = dao.allEntries()
    val currentById = currentRows.associateBy { it.id }
    val currentByPlaylist = currentRows.groupBy { it.playlistId }
    val incomingByPlaylist = backup.entries.groupBy { it.playlistId }
    val newRows = mutableListOf<Entry>()
    for (playlist in backup.playlists) {
        if (playlist.id !in existing) dao.playlist(playlist)
        var position = (currentByPlaylist[playlist.id]?.maxOfOrNull { it.position } ?: -1) + 1
        for (row in incomingByPlaylist[playlist.id].orEmpty().sortedBy { it.position }) {
            val trackId = row.trackId?.let(resolved::get)
            val incoming = row.restoredRow(row.trackId?.let(original::get), trackId)
            val current = currentById[row.id]
            when {
                current == null -> newRows += incoming.copy(position = position++)
                current.playlistId == row.playlistId && current.status == MISSING_LOCAL_STATUS &&
                    (trackId != null || incoming.status == MISSING_LOCAL_STATUS) ->
                    newRows += incoming.copy(position = current.position)
            }
        }
    }
    dao.entries(newRows)
    val likes = backup.likes.mapNotNull(resolved::get).distinct()
    val saved = dao.allSaved().associateBy { it.trackId }
    dao.saveAll(likes.map { (saved[it] ?: SavedTrack(it)).copy(liked = true) })
    dao.ensureLikedPlaylist()

    // Local favourites whose audio has not been added on this device remain visible for review.
    val unresolved = backup.likes.filter { resolved[it] == null }.toSet()
    if (dao.findPlaylist(LOCAL_LIKES_ID) != null) {
        val available = backup.tracks.filter { it.local && resolved[it.track.id] in likes }
            .map { "local-like:${it.track.id}" }
        available.chunked(500).forEach { dao.removeEntries(LOCAL_LIKES_ID, it) }
    }
    if (unresolved.isNotEmpty()) {
        if (dao.findPlaylist(LOCAL_LIKES_ID) == null)
            dao.playlist(Playlist(id = LOCAL_LIKES_ID, title = "Restore local favourites"))
        val current = dao.playlistEntries(LOCAL_LIKES_ID)
        val ids = current.mapTo(hashSetOf()) { it.id }
        var position = (current.maxOfOrNull { it.position } ?: -1) + 1
        dao.entries(backup.tracks.filter { it.track.id in unresolved && "local-like:${it.track.id}" !in ids }.map { (track) ->
            Entry(id = "local-like:${track.id}", playlistId = LOCAL_LIKES_ID, position = position++,
                title = track.title, artist = track.artist, album = track.album, duration = track.duration, status = MISSING_LOCAL_STATUS)
        })
    }
}
