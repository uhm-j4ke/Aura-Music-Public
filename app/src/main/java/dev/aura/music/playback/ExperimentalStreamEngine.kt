package dev.aura.music.playback

import java.io.IOException

internal class ExperimentalFormatChanged(val formatId: Int, cause: Throwable? = null) :
    IOException("The audio format changed. Retry playback to open the song again.", cause)

/** Chooses a verified encoding of the requested recording. The provider supplies the URLs. */
internal class ExperimentalStreamEngine(
    private val verify: suspend (StreamCandidate, Long?) -> Unit,
    private val isUnavailableFormat: (Exception) -> Boolean,
) {
    private data class Binding(val recordingId: String, val account: String, val formatId: Int)
    private val bindings = mutableMapOf<String, Binding>()
    private var queueEntries: Set<String> = emptySet()

    fun keepQueueEntries(entries: Set<String>) = synchronized(bindings) {
        queueEntries = entries
        bindings.keys.retainAll(entries)
    }

    fun boundFormat(entryId: String?, recordingId: String, account: String): Int? = synchronized(bindings) {
        entryId?.let(bindings::get)?.takeIf { it.recordingId == recordingId && it.account == account }?.formatId
    }

    fun bind(entryId: String?, recordingId: String, account: String, formatId: Int) = synchronized(bindings) {
        if (entryId != null && entryId in queueEntries) bindings[entryId] = Binding(recordingId, account, formatId)
    }

    fun release(recordingId: String) = synchronized(bindings) {
        bindings.values.removeAll { it.recordingId == recordingId }
    }

    fun clear() = synchronized(bindings) { bindings.clear() }

    suspend fun resolve(
        pinnedFormat: Int?,
        failedRead: Long?,
        initiallyExcluded: Set<Int>,
        source: suspend (pinnedFormat: Int?, excludedFormats: Set<Int>) -> StreamCandidate,
        refresh: suspend (failedAttempt: Int) -> Unit,
        onRejected: (StreamCandidate, RejectedAudioStream, Int) -> Unit,
    ): StreamCandidate {
        val excluded = if (pinnedFormat == null) initiallyExcluded.toMutableSet() else mutableSetOf()
        var refreshed = false
        var lastRejection: RejectedAudioStream? = null
        for (attempt in 0..2) {
            val candidate = try {
                source(pinnedFormat, excluded.toSet())
            } catch (error: Exception) {
                if (pinnedFormat != null && isUnavailableFormat(error)) throw ExperimentalFormatChanged(pinnedFormat, error)
                val rejection = lastRejection
                if (rejection == null || !isUnavailableFormat(error)) throw error
                if (refreshed || attempt == 2) throw rejection

                // A recording with only one encoding can still succeed after a fresh session.
                excluded.retainAll(initiallyExcluded)
                refresh(attempt)
                refreshed = true
                continue
            }
            if (pinnedFormat != null && candidate.formatId != pinnedFormat)
                throw ExperimentalFormatChanged(pinnedFormat)

            try {
                verify(candidate, failedRead)
                return candidate
            } catch (error: RejectedAudioStream) {
                lastRejection = error
                onRejected(candidate, error, attempt)
                if (error.status !in setOf(401, 403, 410) || attempt == 2) throw error

                val rejectedLaterRead = error.status == 403 && (error.byteOffset ?: 0) > 0
                if (pinnedFormat == null && (refreshed || attempt == 0 && rejectedLaterRead)) {
                    excluded += candidate.formatId
                } else if (!refreshed) {
                    refresh(attempt)
                    refreshed = true
                } else {
                    throw error
                }
            }
        }
        error("Playback exhausted its resolution attempts")
    }
}
