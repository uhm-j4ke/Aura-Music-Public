package dev.aura.music

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import dev.aura.music.data.Track
import dev.aura.music.playback.AudioQualitySetting
import dev.aura.music.playback.MusicVideoSession
import dev.aura.music.playback.PlaybackEngine
import dev.aura.music.playback.PlaybackEngineOrder
import dev.aura.music.playback.dataSaverEnabled
import dev.aura.music.playback.effectiveAudioQuality
import dev.aura.music.playback.musicVideoStartPosition
import dev.aura.music.provider.ArtistCredit
import dev.aura.music.provider.CatalogueSongMetadata
import dev.aura.music.provider.MusicVideoCandidate
import dev.aura.music.provider.MusicVideoMatchCache
import dev.aura.music.provider.matchingMusicVideos
import dev.aura.music.provider.verifiesMusicVideoEmbed
import dev.aura.music.provider.hasCatalogueVideoIdentity
import java.lang.reflect.Proxy
import org.junit.Assert.*
import org.junit.Test
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiAudioQuality
import moe.rukamori.archivetune.innertube.models.WatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV

class MusicVideosTest {
    private val track = Track("bbbbbbbbbbb", "Afterglow", "Mira Vale", duration = 240_000L)

    private val credits = listOf(ArtistCredit("artist-canonical", "Mira Vale"))
    private val recording = CatalogueSongMetadata(credits, "release-canonical", track.id, null, false)

    private fun candidate(
        id: String,
        title: String,
        artists: List<ArtistCredit> = credits,
        type: String? = MUSIC_VIDEO_TYPE_OMV,
        duration: Long = track.duration,
        albumId: String? = null,
    ) = MusicVideoCandidate(id, title, artists, type, duration, albumId)

    @Test fun officialMusicVideoWinsOverOtherUploadsFromTheSameArtist() {
        val candidates = listOf(
            candidate(track.id, "Afterglow (Official Lyric Video)"),
            candidate("aaaaaaaaaaa", "Mira Vale - Afterglow (Official Music Video)", duration = 244_000),
            candidate("ccccccccccc", "Afterglow — Lyrics"),
            candidate("ddddddddddd", "Afterglow [Visualizer]"),
            candidate("eeeeeeeeeee", "Afterglow (Official Audio)"),
            candidate("fffffffffff", "Afterglow", type = "MUSIC_VIDEO_TYPE_ATV"),
            candidate("ggggggggggg", "Afterglow", type = "MUSIC_VIDEO_TYPE_UGC"),
            candidate("hhhhhhhhhhh", "Afterglow", type = null),
            candidate("bad?video=1", "Afterglow"),
        )
        assertEquals(listOf("aaaaaaaaaaa"), matchingMusicVideos(track, candidates, source = recording))
        assertTrue(matchingMusicVideos(track, candidates.filterNot { it.id == "aaaaaaaaaaa" },
            source = recording).isEmpty())
    }

    @Test fun audioOnlyAndLyricLabelsAreRejectedEvenWhenTheTrackHasThatExactTitle() {
        for (title in listOf("Afterglow (Audio)", "Afterglow - Animated Lyrics", "Afterglow Lyrics")) {
            val upload = candidate(track.id, title)
            assertTrue(matchingMusicVideos(track.copy(title = title), listOf(upload), source = recording).isEmpty())
        }
    }

    @Test fun rejectsUncorroboratedAndDifferentRecordingsEvenWithSimilarTitles() {
        val candidates = listOf(
            candidate("aaaaaaaaaaa", "Afterglow (Live)"),
            candidate("ccccccccccc", "Afterglow (Acoustic)"),
            candidate("ddddddddddd", "Afterglow (Club Remix)"),
            candidate("eeeeeeeeeee", "Afterglow (Re-recorded)"),
            candidate("fffffffffff", "Afterglow", artists = listOf(ArtistCredit("artist-other", "Mira Vale"))),
            candidate("ggggggggggg", "Afterglow", duration = 0),
            candidate("hhhhhhhhhhh", "Afterglow", duration = 260_000),
            candidate("iiiiiiiiiii", "Afterglow", artists = emptyList()),
            candidate("jjjjjjjjjjj", "Another Artist - Afterglow (Official Video)"),
            candidate(track.id, "Different Song"),
        )
        assertTrue(matchingMusicVideos(track, candidates, source = recording).isEmpty())
    }

    @Test fun selectsTheSameDefaultFromTwoVerifiedCutsOfGroupedListings() {
        val alternateId = "aaaaaaaaaaa"
        val ids = setOf(track.id, alternateId)
        val candidates = listOf(
            candidate(track.id, "Afterglow", duration = 0),
            candidate(alternateId, "Afterglow - Official Music Video", duration = 260_000),
        )
        val order = listOf(alternateId, track.id)
        assertEquals(order, matchingMusicVideos(track, candidates, ids, recording))
        assertEquals(order, matchingMusicVideos(track.copy(id = alternateId), candidates.reversed(), ids, recording))
        assertEquals(listOf(track.id), matchingMusicVideos(track, candidates, source = recording))
    }

    @Test fun groupedCacheRechecksOldMatchesAndSharesTheVerifiedResultAcrossAliases() {
        val cache = MusicVideoMatchCache()
        val alias = "aaaaaaaaaaa"
        val ids = setOf(track.id, alias)
        val stale = MusicVideoMatchCache.Match("oldoldoldxx", 100)
        assertTrue(cache.put(track.id, setOf(track.id), stale))
        assertTrue(cache.put(alias, setOf(alias), MusicVideoMatchCache.Match(null, 100)))

        cache.rememberCatalogueGroups(listOf(ids))
        assertNull(cache.get(setOf(track.id), 20))
        assertNull(cache.get(setOf(alias), 20))
        assertFalse(cache.put(track.id, setOf(track.id), stale))
        assertEquals(ids, cache.recordingIds(alias))
        assertNull(cache.get(ids, 20))

        val verified = MusicVideoMatchCache.Match("vvvvvvvvvvv", 200)
        assertTrue(cache.put(track.id, ids, verified))
        cache.rememberCatalogueGroups(listOf(ids))
        assertEquals(verified, cache.get(cache.recordingIds(alias), 20))
        assertNull(cache.get(ids, 200))
        cache.reject(alias, verified.videoId!!, 240)
        assertEquals(MusicVideoMatchCache.Match(null, 240), cache.get(cache.recordingIds(track.id), 20))
    }

    @Test fun embedMetadataMustPointToTheOfficialMatchedId() {
        fun response(url: String, type: String = "video", title: String = "Mira Vale - Afterglow (Official Video)") =
            """{"type":"$type","title":"$title","html":"<iframe src=\"$url\" allowfullscreen></iframe>"}"""
        val url = "https://www.youtube.com/embed/${track.id}"
        assertTrue(verifiesMusicVideoEmbed(track.id, response("$url?feature=oembed")))
        assertFalse(verifiesMusicVideoEmbed(track.id, response(url, "rich")))
        for (title in listOf("Afterglow (Official Lyric Video)", "Afterglow (Visualiser)", "Afterglow [Audio Only]")) {
            assertFalse(verifiesMusicVideoEmbed(track.id, response(url, title = title)))
        }
        assertFalse(verifiesMusicVideoEmbed(track.id, response("https://www.youtube.com/embed/aaaaaaaaaaa")))
        assertFalse(verifiesMusicVideoEmbed(track.id, response("https://www.youtube.com/watch?v=${track.id}")))
        assertFalse(verifiesMusicVideoEmbed(track.id, response(url.replace("www.youtube.com", "youtube.example"))))
        assertFalse(verifiesMusicVideoEmbed(track.id, """{"type":"video"}"""))
    }

    @Test fun bothVideoEditsStartAtTheCurrentMusicTimestamp() {
        assertEquals(82_000L, MusicVideoSession("entry", track.id, track.id, 82_000L, true).positionMs)
        assertEquals(82_000L, MusicVideoSession("entry", track.id, "aaaaaaaaaaa", 82_000L, true).positionMs)
    }

    @Test fun videoStartsAtTheRequestedTimeWithinItsAvailableDuration() {
        assertEquals(82_500L, musicVideoStartPosition(82_500L, 227_000L))
        assertEquals(82_500L, musicVideoStartPosition(82_500L, null))
        assertEquals(69_500L, musicVideoStartPosition(82_500L, 70_000L))
        assertEquals(0L, musicVideoStartPosition(-1L, 227_000L))
    }

    @Test fun switchBackReusesTheSameAudioQueueEntryInEitherEngineOrder() {
        for (engine in PlaybackEngine.entries) {
            val order = PlaybackEngineOrder()
            val route = PlaybackEngineOrder.Route(engine)
            order.keepQueueEntries(setOf("entry"))
            order.bind("entry", track.id, "anonymous", route)
            val session = MusicVideoSession("entry", track.id, track.id, 82_000L, resumeAudio = true).apply {
                videoStarted = true
                positionMs = 98_000L
            }
            val calls = mutableListOf<String>()
            var currentEntry = "entry"
            val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
                when (method.name) {
                    "getCurrentMediaItem" -> MediaItem.Builder().setMediaId(currentEntry).build()
                    "getPlayWhenReady" -> false
                    "getDuration" -> 240_000L
                    "getPlaybackState" -> Player.STATE_READY
                    "play" -> { calls += "play"; null }
                    "seekTo" -> { calls += "seekTo(${args.single()})"; null }
                    else -> error("Unexpected controller call ${method.name}")
                }
            } as Player

            session.restoreAudio(player, keepVideoPosition = false)
            assertEquals(listOf("play"), calls)
            calls.clear()
            session.restoreAudio(player, keepVideoPosition = true)
            assertEquals(listOf("seekTo(98000)", "play"), calls)
            calls.clear()
            val alternate = MusicVideoSession("entry", track.id, "aaaaaaaaaaa", 82_000L, resumeAudio = true).apply {
                videoStarted = true
                positionMs = 98_000L
                videoPlaybackRequested = false
            }
            alternate.restoreAudio(player, keepVideoPosition = true)
            assertEquals(listOf("seekTo(98000)"), calls)
            calls.clear()
            alternate.restoreAudio(player, keepVideoPosition = false)
            assertEquals(listOf("play"), calls)
            calls.clear()
            currentEntry = "duplicate"
            session.restoreAudio(player, keepVideoPosition = true)
            assertTrue(calls.isEmpty())
            assertEquals(route, order.route("entry", track.id, "anonymous"))
        }
    }

    @Test fun downloadedCatalogueAudioUsesItsOriginalTrackIdentity() {
        assertTrue(track.hasCatalogueVideoIdentity())
        assertFalse(track.copy(id = "local-audio", source = "content://device/song").hasCatalogueVideoIdentity())
        assertFalse(track.copy(source = "https://example.com/song.mp3").hasCatalogueVideoIdentity())
    }

    @Test fun dataSaverIsOptIn() {
        assertFalse(dataSaverEnabled(emptyMap()))
        assertFalse(dataSaverEnabled(mapOf("dataSaver" to "false")))
        assertTrue(dataSaverEnabled(mapOf("dataSaver" to "true")))
        val saved = mapOf("dataSaver" to "true", "wifiAudioQuality" to "HIGHEST", "downloadAudioQuality" to "HIGHEST")
        assertEquals(YoutubeiAudioQuality.LOW, effectiveAudioQuality(AudioQualitySetting.Wifi, saved))
        assertEquals(YoutubeiAudioQuality.LOW, effectiveAudioQuality(AudioQualitySetting.Mobile, saved))
        assertEquals(YoutubeiAudioQuality.HIGHEST, effectiveAudioQuality(AudioQualitySetting.Download, saved))
        assertEquals(YoutubeiAudioQuality.HIGHEST, effectiveAudioQuality(AudioQualitySetting.Wifi, saved - "dataSaver"))
    }
}
