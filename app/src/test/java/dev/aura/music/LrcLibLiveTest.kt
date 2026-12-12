package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.importing.LyricsParser
import dev.aura.music.lyrics.LrcLibClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class LrcLibLiveTest {
    @Test
    fun actualServiceReturnsMatchedTimedLyrics() = runBlocking {
        assumeTrue(System.getProperty("aura.live") == "true")
        val client = LrcLibClient { url ->
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val proxy =
                    System.getenv("HTTPS_PROXY")?.let {
                        val u = java.net.URI(it)
                        java.net.Proxy(
                            java.net.Proxy.Type.HTTP,
                            java.net.InetSocketAddress(u.host, u.port),
                        )
                    } ?: java.net.Proxy.NO_PROXY
                val connection =
                    java.net.URI(url.toString()).toURL().openConnection(proxy)
                        as java.net.HttpURLConnection
                connection.setRequestProperty("User-Agent", LrcLibClient.userAgent)
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                try {
                    if (connection.responseCode == 404) null
                    else {
                        check(connection.responseCode == 200)
                        connection.inputStream.bufferedReader().use {
                            kotlinx.serialization.json.Json.parseToJsonElement(it.readText())
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }
        }
        val record =
            client.find(
                Track(
                    "live-check",
                    "Never Gonna Give You Up",
                    "Rick Astley",
                    "Whenever You Need Somebody",
                    213000,
                )
            )
        assertNotNull(record)
        assertTrue(LyricsParser.parse(record!!.synced.orEmpty()).count { it.time != null } > 10)
        println(
            "LRCLIB live lookup returned a metadata-matched record with timed lyrics; no lyrics text or account data logged."
        )
    }
}
