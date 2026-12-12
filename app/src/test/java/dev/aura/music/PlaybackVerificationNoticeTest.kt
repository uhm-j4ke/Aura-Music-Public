package dev.aura.music

import dev.aura.music.auth.playbackVerificationNotice
import java.io.FileNotFoundException
import java.net.SocketTimeoutException
import moe.rukamori.archivetune.utils.potoken.BrokenWebViewException
import moe.rukamori.archivetune.utils.potoken.PoTokenException
import org.junit.Assert.*
import org.junit.Test

class PlaybackVerificationNoticeTest {
    @Test
    fun missingAssetPointsToAnAppUpdate() {
        assertTrue(
            playbackVerificationNotice(FileNotFoundException("po_token.html"))
                .contains("Aura update")
        )
    }

    @Test
    fun webViewFailurePointsToTheSystemComponent() {
        assertTrue(
            playbackVerificationNotice(BrokenWebViewException("SyntaxError"))
                .contains("Android System WebView")
        )
    }

    @Test
    fun timeoutCanBeRetriedWithoutSigningOut() {
        assertTrue(playbackVerificationNotice(SocketTimeoutException()).contains("retry the song"))
    }

    @Test
    fun remoteFailuresDoNotExposeRawPayloadsOrBlameLogin() {
        val notice = playbackVerificationNotice(PoTokenException("secret-session-value"))
        assertFalse(notice.contains("secret-session-value"))
        assertFalse(notice.contains("Try reconnecting"))
    }
}
