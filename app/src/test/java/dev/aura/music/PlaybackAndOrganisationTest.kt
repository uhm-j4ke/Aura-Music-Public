package dev.aura.music

import dev.aura.music.data.LIKED_PLAYLIST_ID
import dev.aura.music.data.PlaylistFolder
import dev.aura.music.data.placeInPlaylistFolder
import dev.aura.music.playback.AudioQualitySetting
import dev.aura.music.playback.ResolvedPlaybackSource
import dev.aura.music.playback.StreamCandidate
import dev.aura.music.playback.VerifiedStreamCache
import dev.aura.music.playback.crossfadeGain
import dev.aura.music.playback.crossfadeSeconds
import dev.aura.music.ui.HomeLayout
import dev.aura.music.ui.HomeSection
import dev.aura.music.ui.InterfaceStyle
import dev.aura.music.ui.encode
import dev.aura.music.ui.homeLayoutKey
import dev.aura.music.ui.readHomeLayout
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiAudioQuality
import org.junit.Assert.*
import org.junit.Test

class PlaybackAndOrganisationTest {
    @Test fun audioProfilesHaveIndependentSettingsAndCacheEntries() {
        val values = mapOf("wifiAudioQuality" to "HIGHEST", "mobileAudioQuality" to "LOW", "downloadAudioQuality" to "HIGH")
        assertEquals(YoutubeiAudioQuality.HIGHEST, AudioQualitySetting.Wifi.value(values))
        assertEquals(YoutubeiAudioQuality.LOW, AudioQualitySetting.Mobile.value(values))
        assertEquals(YoutubeiAudioQuality.HIGH, AudioQualitySetting.Download.value(values))
        assertEquals(YoutubeiAudioQuality.HIGH, AudioQualitySetting.Mobile.value(mapOf("mobileAudioQuality" to "invalid")))
        val high = StreamCandidate(ResolvedPlaybackSource("https://r1.googlevideo.com/high"), 251, 300000)
        val low = StreamCandidate(ResolvedPlaybackSource("https://r1.googlevideo.com/low"), 140, 300000)
        val cache = VerifiedStreamCache { 0 }
        cache.put("song", "account", high)
        cache.put("song", "account", low, YoutubeiAudioQuality.LOW)
        assertEquals(high, cache.get("song", "account"))
        assertEquals(low, cache.get("song", "account", YoutubeiAudioQuality.LOW))
        assertNull(cache.get("song", "account", YoutubeiAudioQuality.HIGHEST))
        cache.remove("song")
        assertNull(cache.get("song", "account", YoutubeiAudioQuality.LOW))
    }

    @Test fun folderMovesKeepMembershipUniqueAndMissingDestinationChangesNothing() {
        val folders = listOf(PlaylistFolder("a", "A", setOf("one", "two")), PlaylistFolder("b", "B", setOf("three")))
        val moved = placeInPlaylistFolder(folders, setOf("one", "two", LIKED_PLAYLIST_ID), "b")
        assertTrue(moved.first().playlists.isEmpty())
        assertEquals(setOf("one", "two", "three"), moved.last().playlists)
        assertEquals(moved, placeInPlaylistFolder(moved, setOf("one"), "missing"))
        assertEquals(setOf("one", "three"), placeInPlaylistFolder(moved, setOf("two"), null).last().playlists)
    }

    @Test fun homeLayoutRestoresOrderVisibilityAndPinPerAppearance() {
        val draft = HomeLayout(listOf(HomeSection.Playlists, HomeSection.Mix, HomeSection.Mix),
            setOf(HomeSection.Releases), "playlist")
        val stored = mapOf(homeLayoutKey(InterfaceStyle.Pulse) to draft.encode())
        val pulse = readHomeLayout(stored[homeLayoutKey(InterfaceStyle.Pulse)], InterfaceStyle.Pulse)
        assertEquals(listOf(HomeSection.Playlists, HomeSection.Mix), pulse.order.take(2))
        assertEquals(pulse.order.distinct(), pulse.order)
        assertEquals(setOf(HomeSection.Releases), pulse.hidden)
        assertEquals("playlist", pulse.pinnedPlaylistId)
        val classic = readHomeLayout(stored[homeLayoutKey(InterfaceStyle.Classic)], InterfaceStyle.Classic)
        assertEquals(HomeSection.Recent, classic.order.first())
        assertNull(classic.pinnedPlaylistId)
    }

    @Test fun crossfadeIsOptInAndUsesAnEqualPowerCurve() {
        assertEquals(0, crossfadeSeconds(emptyMap()))
        assertEquals(0, crossfadeSeconds(mapOf("crossfadeSeconds" to "-30")))
        assertEquals(6, crossfadeSeconds(mapOf("crossfadeSeconds" to "6")))
        assertEquals(0f, crossfadeGain(-.2f), .0001f)
        assertEquals(1f, crossfadeGain(1.2f), .0001f)
        val entering = crossfadeGain(.25f)
        val leaving = crossfadeGain(.75f)
        assertEquals(1f, entering * entering + leaving * leaving, .0001f)
    }
}
