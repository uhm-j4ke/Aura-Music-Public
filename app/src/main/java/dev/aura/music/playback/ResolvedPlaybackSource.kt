package dev.aura.music.playback

import java.io.IOException
import java.net.URI

/** Request headers belong to this source, never a shared HTTP factory or another track. */
data class ResolvedPlaybackSource(
    val uri: String,
    val requestHeaders: Map<String, String> = emptyMap(),
    val contentLength: Long? = null,
    val audioFormatId: Int? = null,
    val alternateAudioRoute: Boolean = false,
) {
    companion object {
        fun youtube(
            uri: String,
            headers: Map<String, String>,
            contentLength: Long? = null,
            audioFormatId: Int? = null,
            alternateAudioRoute: Boolean = false,
        ): ResolvedPlaybackSource {
            val url = runCatching { URI(uri) }.getOrNull()
            val host = url?.host.orEmpty().lowercase()
            if (
                url?.scheme != "https" ||
                    url.userInfo != null ||
                    (host != "googlevideo.com" && !host.endsWith(".googlevideo.com"))
            ) {
                throw IOException("Playback resolver returned an unsupported audio host.")
            }
            val safe = headers.filter { (key, value) ->
                key.lowercase() in setOf("accept", "origin", "referer", "user-agent") &&
                    key.none { it == '\r' || it == '\n' } &&
                    value.none { it == '\r' || it == '\n' }
            }
            return ResolvedPlaybackSource(
                uri,
                safe + ("Accept-Encoding" to "identity"),
                contentLength?.takeIf { it > 0 },
                audioFormatId,
                alternateAudioRoute,
            )
        }
    }
}

fun playbackCacheKey(id: String, source: ResolvedPlaybackSource): String =
    source.audioFormatId?.let { playbackFormatCacheKey(id, it, source.alternateAudioRoute) } ?: id

internal fun playbackFormatCacheKey(id: String, format: Int, alternate: Boolean): String =
    if (alternate) "$id:itag:$format:visionos" else "$id:itag:$format"
