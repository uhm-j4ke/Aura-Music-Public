@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music.playback

import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

internal data class AudioDeliveryFailure(val status: Int, val read: DataSpec? = null, val offset: Long? = read?.position)

internal fun audioDeliveryFailure(error: Throwable): AudioDeliveryFailure? =
    generateSequence(error) { it.cause }.firstNotNullOfOrNull {
        when (it) {
            is RejectedAudioStream -> AudioDeliveryFailure(it.status, offset = it.byteOffset)
            is HttpDataSource.InvalidResponseCodeException -> AudioDeliveryFailure(it.responseCode, it.dataSpec)
            else -> null
        }
    }

internal fun streamRejectionMustSurface(error: Throwable): Boolean =
    audioDeliveryFailure(error)?.let { it.read == null || it.status in setOf(401, 403, 410, 429) } == true

/** Resolver/session recovery owns access failures; Media3 must not multiply that retry budget. */
class StreamLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (streamRejectionMustSurface(loadErrorInfo.exception)) C.TIME_UNSET
        else super.getRetryDelayMsFor(loadErrorInfo)
}
