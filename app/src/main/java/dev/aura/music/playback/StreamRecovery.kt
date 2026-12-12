package dev.aura.music.playback

import java.io.IOException
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiAudioQuality
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiException
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiFailureKind

data class StreamCandidate(
    val source: ResolvedPlaybackSource,
    val formatId: Int,
    val expiresAtMs: Long,
)

class RejectedAudioStream(val status: Int, val byteOffset: Long? = null) :
    IOException(
        "Audio server rejected this recording (HTTP $status). Export diagnostics if this continues."
    )

/** Three attempts, one session refresh, then a different format of the same recording. */
class StreamRecovery(
    private val resolve: suspend (Set<Int>) -> StreamCandidate,
    private val verify: suspend (StreamCandidate) -> Unit,
    private val refresh: suspend () -> Unit,
    private val rejected: (StreamCandidate, RejectedAudioStream, Int) -> Unit = { _, _, _ -> },
) {
    suspend fun verified(initialExcluded: Set<Int> = emptySet()): StreamCandidate {
        val excluded = initialExcluded.toMutableSet()
        var lastRejection: RejectedAudioStream? = null
        for (attempt in 0..2) {
            val candidate = try {
                resolve(excluded.toSet())
            } catch (failure: YoutubeiException) {
                // When the last rejected format is excluded, there may be nothing left to probe.
                if (failure.kind == YoutubeiFailureKind.NO_FORMAT) lastRejection?.let { throw it }
                throw failure
            }
            try {
                verify(candidate)
                return candidate
            } catch (failure: RejectedAudioStream) {
                lastRejection = failure
                rejected(candidate, failure, attempt)
                if (failure.status !in setOf(401, 403, 410) || attempt == 2) throw failure
                if (attempt == 0) refresh() else excluded += candidate.formatId
            }
        }
        error("Unreachable stream recovery state")
    }
}

/** A URL is reusable only while verified, unexpired, and bound to the same account snapshot. */
class VerifiedStreamCache(private val now: () -> Long = System::currentTimeMillis) {
    private data class Key(
        val id: String, val account: String, val quality: YoutubeiAudioQuality, val network: Long, val forDownload: Boolean,
    )
    private val values = LinkedHashMap<Key, StreamCandidate>()

    fun get(id: String, account: String, quality: YoutubeiAudioQuality = YoutubeiAudioQuality.HIGH,
        network: Long = 0, forDownload: Boolean = false): StreamCandidate? {
        val key = Key(id, account, quality, network, forDownload)
        return values[key]?.takeIf { it.expiresAtMs > now() + 60000 }
            ?: run {
                values.remove(key)
                null
            }
    }

    fun put(id: String, account: String, candidate: StreamCandidate, quality: YoutubeiAudioQuality = YoutubeiAudioQuality.HIGH,
        network: Long = 0, forDownload: Boolean = false) {
        values[Key(id, account, quality, network, forDownload)] = candidate
        while (values.size > 8) values.remove(values.keys.first())
    }

    fun lastFormat(id: String, forDownload: Boolean): Int? =
        values.entries.lastOrNull { it.key.id == id && it.key.forDownload == forDownload }?.value?.formatId

    fun remove(id: String, forDownload: Boolean? = null) {
        values.keys.removeAll { it.id == id && (forDownload == null || it.forDownload == forDownload) }
    }

    fun clear() = values.clear()
}
