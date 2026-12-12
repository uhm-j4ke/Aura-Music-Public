package dev.aura.music.auth

import java.io.FileNotFoundException
import java.net.SocketTimeoutException
import moe.rukamori.archivetune.utils.potoken.BrokenWebViewException

/** Keep remote JavaScript and account data out of user-visible diagnostics. */
internal fun playbackVerificationNotice(failure: Exception): String =
    when (failure) {
        is FileNotFoundException ->
            "Playback verification files are missing. Install the latest Aura update."
        is BrokenWebViewException ->
            "Playback verification could not run. Update Android System WebView and Chrome, then restart Aura."
        is SocketTimeoutException ->
            "YouTube playback verification timed out. Check your connection and retry the song."
        else ->
            "YouTube playback verification failed. Retry the song; reconnecting your Google account may not help."
    }
