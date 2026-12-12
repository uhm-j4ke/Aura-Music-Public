package dev.aura.music.provider

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class MusicVideoMatchCache {
    data class Match(val videoId: String?, val expiresAt: Long)

    private val recent = LinkedHashMap<Set<String>, Match>(24, .75f, true)
    private val groups = MutableStateFlow<List<Set<String>>>(emptyList())
    val catalogueGroups = groups.asStateFlow()

    @Synchronized
    fun rememberCatalogueGroups(recordings: List<Set<String>>) {
        if (recordings.isEmpty()) return
        val known = groups.value.toMutableList()
        for (recording in recordings) {
            if (known.any { it.containsAll(recording) }) continue
            val overlapping = known.filter { group -> group.any(recording::contains) }
            known.removeAll(overlapping.toSet())
            known.add(recording)
            val affected = recording + overlapping.flatten()
            recent.keys.removeAll { group -> group.any(affected::contains) }
        }
        groups.value = known.takeLast(80)
    }

    @Synchronized
    fun recordingIds(trackId: String): Set<String> =
        groups.value.firstOrNull { trackId in it } ?: setOf(trackId)

    @Synchronized
    fun get(recordingIds: Set<String>, now: Long): Match? =
        recent[recordingIds]?.takeIf { it.expiresAt > now }

    @Synchronized
    fun put(trackId: String, recordingIds: Set<String>, match: Match): Boolean {
        if (recordingIds(trackId) != recordingIds) return false
        recent[recordingIds] = match
        if (recent.size > 40) recent.remove(recent.keys.first())
        return true
    }

    @Synchronized
    fun reject(trackId: String, videoId: String, expiresAt: Long) {
        val recording = recordingIds(trackId)
        if (recent[recording]?.videoId == videoId) recent[recording] = Match(null, expiresAt)
    }
}
