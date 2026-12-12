package dev.aura.music

import dev.aura.music.provider.ArchiveTuneProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ArchiveTuneSmokeTest {
    @Test
    fun realSearchReturnsCatalogueItems() = runBlocking {
        assumeTrue(System.getProperty("aura.live") == "true")
        System.getenv("HTTPS_PROXY")?.let { value ->
            val uri = java.net.URI(value)
            moe.rukamori.archivetune.innertube.YouTube.proxy =
                java.net.Proxy(
                    java.net.Proxy.Type.HTTP,
                    java.net.InetSocketAddress(uri.host, uri.port),
                )
        }
        val results = ArchiveTuneProvider().search("Beethoven Moonlight Sonata")
        assertTrue("Live catalogue returned no songs", results.any { it.track != null })
        println("Live ArchiveTune search returned ${results.size} actual catalogue items")
    }
}
