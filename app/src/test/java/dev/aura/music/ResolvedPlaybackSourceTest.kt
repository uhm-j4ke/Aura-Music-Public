package dev.aura.music

import dev.aura.music.playback.ResolvedPlaybackSource
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class ResolvedPlaybackSourceTest {
    @Test
    fun streamHeadersArePerSourceAndCredentialsAreNeverForwarded() {
        val source =
            ResolvedPlaybackSource.youtube(
                "https://r1.googlevideo.com/videoplayback?n=bound",
                mapOf(
                    "User-Agent" to "playback-client",
                    "Referer" to "https://www.youtube.com/",
                    "Cookie" to "secret",
                    "Authorization" to "secret",
                    "Origin" to "https://www.youtube.com/\r\nCookie: secret",
                ),
            )
        assertEquals(
            mapOf(
                "User-Agent" to "playback-client",
                "Referer" to "https://www.youtube.com/",
                "Accept-Encoding" to "identity",
            ),
            source.requestHeaders,
        )
        assertTrue(ResolvedPlaybackSource("content://local/audio").requestHeaders.isEmpty())
    }

    @Test
    fun lookalikeAndInsecureStreamHostsAreRejected() {
        for (url in
            listOf(
                "https://googlevideo.com.evil.test/audio",
                "http://r1.googlevideo.com/audio",
                "https://credentials@r1.googlevideo.com/audio",
                "file:///private",
            )) {
            try {
                ResolvedPlaybackSource.youtube(url, emptyMap())
                fail(url)
            } catch (expected: IOException) {}
        }
    }
}
