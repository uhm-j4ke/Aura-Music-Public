package dev.aura.music

import dev.aura.music.importing.*
import org.junit.Assert.*
import org.junit.Test

class ImportRulesTest {
    private val id = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun acceptsPlaylistUrlsAndUris() {
        assertEquals(id, ImportRules.playlistId("https://open.spotify.com/playlist/$id?si=abc"))
        assertEquals(id, ImportRules.playlistId("spotify:playlist:$id"))
        assertEquals(id, ImportRules.playlistId("https://open.spotify.com/intl-en/playlist/$id"))
    }

    @Test
    fun rejectsLookalikesOtherContentAndCredentials() {
        listOf(
                "https://open.spotify.com.evil.test/playlist/$id",
                "https://open.spotify.com/track/$id",
                "https://user@open.spotify.com/playlist/$id",
                "http://open.spotify.com/playlist/$id",
                "https://open.spotify.com:444/playlist/$id",
            )
            .forEach { assertNull(it, ImportRules.playlistId(it)) }
    }

    @Test
    fun preservesCsvOrderDuplicatesQuotesAndNewlines() {
        val result =
            ImportRules.trackList(
                "title,artist,album\r\n\"Song, One\",Artist,Album\r\n\"Song, One\",Artist,Album\r\n\"Say \"\"Hello\"\"\",Artist,Album"
            )
        assertEquals(3, result.size)
        assertEquals("Song, One", result[0].title)
        assertEquals(result[0], result[1])
        assertEquals("Say \"Hello\"", result[2].title)
    }

    @Test
    fun understandsTrackList() {
        assertEquals(Recording("Title", "Artist"), ImportRules.trackList("Title — Artist").single())
    }

    @Test
    fun rejectsBrokenCsv() {
        try {
            ImportRules.trackList("title,artist\n\"unfinished,Artist")
            fail()
        } catch (_: IllegalArgumentException) {}
    }

    @Test
    fun rejectsWrongArtistAndVersions() {
        val s = Recording("Song", "Original Artist", duration = 180000)
        assertEquals(
            "Not Found",
            ImportRules.match(
                    s,
                    listOf(
                        Recording("Song live", "Original Artist", duration = 180000),
                        Recording("Song", "Someone else", duration = 180000),
                    ),
                )
                .status,
        )
    }

    @Test
    fun flagsAmbiguityInsteadOfChoosing() {
        val s = Recording("Song", "Artist", "Album", 180000)
        assertEquals("Needs Review", ImportRules.match(s, listOf(s, s)).status)
    }

    @Test
    fun durationMismatchCannotAutoMatch() {
        assertEquals(
            "Not Found",
            ImportRules.match(
                    Recording("Song", "Artist", duration = 180000),
                    listOf(Recording("Song", "Artist", duration = 250000)),
                )
                .status,
        )
    }

    @Test
    fun exactIsrcWins() {
        assertEquals(
            0,
            ImportRules.match(
                    Recording("Title", "Artist", isrc = "GB1234567890"),
                    listOf(Recording("Renamed", "Someone", isrc = "GB1234567890")),
                )
                .index,
        )
    }

    @Test
    fun exactMetadataMatches() {
        val s = Recording("Song", "Artist", "Album", 180000)
        assertEquals("Matched", ImportRules.match(s, listOf(s)).status)
    }

    @Test
    fun plainLyricsHaveNoInventedTiming() {
        assertTrue(LyricsParser.parse("A line\nAnother line").all { it.time == null })
    }

    @Test
    fun lrcTimestampsHaveCorrectPrecisionAndOrder() {
        val lines = LyricsParser.parse("[01:02.3]Later\n[00:12.45][00:23.456]Repeated")
        assertEquals(listOf(12450L, 23456L, 62300L), lines.map { it.time })
        assertEquals("Repeated", lines[1].text)
    }

    @Test fun plainTextBeginningWithPkIsNotAnArchive() {
        val text = "PK Song — First Artist\nSecond — Other Artist"
        assertEquals(ImportRules.trackList(text), PlaylistFiles.read(text.byteInputStream(), "music.txt").single().recordings)
        val csv = "PK,Artist\nSecond,Other"
        assertEquals(ImportRules.trackList(csv), PlaylistFiles.read(csv.byteInputStream(), "music.csv").single().recordings)
    }
}
