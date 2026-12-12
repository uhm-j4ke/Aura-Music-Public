package dev.aura.music.playback

import androidx.media3.common.PlaybackException
import dev.aura.music.data.Track
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiException
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiFailureKind

internal data class PlaybackRecoveryOffer(
    val attempt: Long,
    val entryId: String,
    val title: String,
    val reason: String,
    val download: Track?,
    val canSkip: Boolean,
)

internal enum class PlaybackRecoveryAction { Retry, Download, Skip, Dismiss }

internal data class PlaybackRecoveryDecision(val offer: PlaybackRecoveryOffer, val action: PlaybackRecoveryAction)

internal fun playbackRecoveryReason(error: PlaybackException, audioStatus: Int?): String {
    val provider = generateSequence(error.cause) { it.cause }.filterIsInstance<YoutubeiException>().firstOrNull()
    return when {
        generateSequence(error.cause) { it.cause }.any { it is ExperimentalFormatChanged } ->
            "The audio format changed. Retry to reopen the song."
        audioStatus == 403 -> "The audio server refused this song."
        audioStatus == 429 || provider?.httpStatus == 429 -> "The audio service is receiving too many requests. Try again shortly."
        provider?.kind == YoutubeiFailureKind.LOGIN_REQUIRED -> "YouTube requires sign-in to play this song."
        provider?.kind == YoutubeiFailureKind.UNAVAILABLE -> "The provider says this recording is unavailable."
        provider?.httpStatus == 403 -> "The provider denied the request for this recording."
        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "Aura couldn’t reach the audio source. Check your connection."
        else -> "Aura couldn’t play this audio source."
    }
}
