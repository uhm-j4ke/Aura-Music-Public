package dev.aura.music

import dev.aura.music.provider.audiusTrackLink
import dev.aura.music.provider.audiusTrackMetadata
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class AudiusSourceTest {
    private val publicLink = "https://audius.co/artist/song"
    private val metadata = """{"data":{"id":"o7skL","title":"Song","permalink":"/artist/song","duration":152,"is_streamable":true,"stream_conditions":null,"user":{"name":"Artist"}}}"""

    @Test fun onlyExactOfficialTrackLinksAreAccepted() {
        assertEquals(publicLink, audiusTrackLink("https://www.audius.co/artist/song/?ref=tracking")?.toString())
        assertNull(audiusTrackLink("https://audius.co.evil.example/artist/song"))
        assertNull(audiusTrackLink("https://user:pass@audius.co/artist/song"))
        assertNull(audiusTrackLink("https://audius.co/artist"))
        assertNull(audiusTrackLink("https://audius.co/artist/%2Fwrong"))
    }

    @Test fun publicRecordingIsSavedUnderItsStableProviderIdWithoutDownloadPermission() {
        val track = audiusTrackMetadata(metadata, requireNotNull(audiusTrackLink(publicLink)))
        assertEquals("audius:o7skL", track.id)
        assertEquals("Song", track.title)
        assertEquals("Artist", track.artist)
        assertEquals(152000L, track.duration)
        assertEquals("https://api.audius.co/v1/tracks/o7skL/stream?app_name=Aura", track.source)
        assertFalse(track.downloadAllowed)
    }

    @Test fun restrictedOrDifferentRecordingIsNeverImportedAsTheRequestedSong() {
        val link = requireNotNull(audiusTrackLink(publicLink))
        assertThrows(IOException::class.java) { audiusTrackMetadata(metadata.replace("true", "false"), link) }
        assertThrows(IOException::class.java) { audiusTrackMetadata(metadata.replace("null", """{"requires_access":true}"""), link) }
        assertThrows(IOException::class.java) { audiusTrackMetadata(metadata.replace("/artist/song", "/artist/remix"), link) }
    }
}
