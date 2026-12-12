package dev.aura.music.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val SMART_PLAYLISTS = "smartPlaylists"

@Serializable
internal enum class SmartSource(val label: String) {
    Library("Library"), Liked("Liked Songs"), Downloads("Downloads");
}

@Serializable
internal enum class SmartRule(val label: String, val days: Long? = null) {
    Recent("Recently played"),
    Unplayed("Never played"),
    Week("Not played in 7 days", 7),
    Month("Not played in 30 days", 30),
    Quarter("Not played in 90 days", 90),
    Repeats("Played at least twice");
}

@Serializable
internal data class SmartPlaylist(val id: String, val title: String, val source: SmartSource, val rule: SmartRule)

internal fun smartPlaylists(value: String?): List<SmartPlaylist> =
    value?.let { runCatching { Json.decodeFromString<List<SmartPlaylist>>(it) }.getOrNull() }.orEmpty()

internal suspend fun Preferences.updateSmartPlaylists(edit: (List<SmartPlaylist>) -> List<SmartPlaylist>) {
    update(SMART_PLAYLISTS) { Json.encodeToString(edit(smartPlaylists(it))) }
}

internal fun smartPlaylistTracks(
    rule: SmartPlaylist, tracks: List<Track>, saved: List<SavedTrack>, entries: List<Entry>,
    downloads: Set<String>, prefs: Map<String, String>, now: Long,
): List<Track> {
    val records = saved.associateBy { it.trackId }
    val playlistIds = entries.mapNotNullTo(hashSetOf()) { it.trackId }
    fun playedAt(track: Track) = records[track.id]?.playedAt ?: 0L
    fun count(track: Track) = trackListenCount(prefs, track)
    val deadline = rule.rule.days?.let { now - it * 86_400_000L }
    return tracks.asSequence().filter { track ->
        val fromSource = when (rule.source) {
            SmartSource.Library -> track.source != null || track.id in records || track.id in playlistIds || track.id in downloads
            SmartSource.Liked -> records[track.id]?.liked == true
            SmartSource.Downloads -> track.id in downloads
        }
        fromSource && (prefs["offlineOnly"] != "true" || track.isOnDevice(downloads)) &&
            when (rule.rule) {
                SmartRule.Repeats -> count(track) >= 2
                SmartRule.Unplayed -> playedAt(track) == 0L && count(track) == 0L
                SmartRule.Recent -> playedAt(track) > 0L
                else -> playedAt(track) < requireNotNull(deadline)
            }
    }.sortedWith(
        (if (rule.rule == SmartRule.Repeats) compareByDescending<Track>(::count).thenByDescending(::playedAt)
        else if (rule.rule == SmartRule.Recent) compareByDescending(::playedAt) else compareBy(::playedAt))
            .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }.thenBy { it.id },
    ).toList()
}

internal fun trackListenCount(prefs: Map<String, String>, track: Track): Long =
    prefs["listenCount:${track.id}"]?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

internal fun Track.isOnDevice(downloads: Set<String>): Boolean =
    id in downloads || source?.startsWith("content:") == true || source?.startsWith("file:") == true
