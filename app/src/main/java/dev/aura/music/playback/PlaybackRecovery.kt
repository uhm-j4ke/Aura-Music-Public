package dev.aura.music.playback

/**
 * Two automatic steps per failure episode; a new entry or sustained playback starts a fresh budget.
 */
class PlaybackRecoveryBudget {
    data class Step(val attempt: Int, val excludeRejectedFormat: Boolean)

    private var entry: String? = null
    private var attempts = 0

    fun next(id: String, status: Int?): Step? {
        if (status !in setOf(401, 403, 410)) return null
        if (entry != id) {
            entry = id
            attempts = 0
        }
        if (attempts >= 2) return null
        attempts++
        return Step(attempts, attempts == 2)
    }

    fun reset() {
        entry = null
        attempts = 0
    }
}

/**
 * Brief, account-scoped exclusion of formats that failed during actual playback, not just probes.
 */
class RejectedStreamFormats(private val now: () -> Long = System::currentTimeMillis) {
    private val values = LinkedHashMap<String, Pair<Long, Set<Int>>>()

    fun get(id: String): Set<Int> {
        val value = values[id] ?: return emptySet()
        if (value.first <= now()) {
            values.remove(id)
            return emptySet()
        }
        return value.second
    }

    fun reject(id: String, format: Int) {
        if (format <= 0) return
        val rejected = get(id) + format
        values.remove(id)
        values[id] = (now() + 5 * 60000) to rejected
        while (values.size > 8) values.remove(values.keys.first())
    }

    fun clear() = values.clear()
}

fun playbackFormatFromKey(key: String?): Int? =
    key?.substringAfter(":itag:", "")?.substringBefore(':')?.toIntOrNull()
