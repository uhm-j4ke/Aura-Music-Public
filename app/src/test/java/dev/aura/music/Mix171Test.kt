package dev.aura.music

import dev.aura.music.data.Track
import dev.aura.music.home.*
import dev.aura.music.playback.*
import org.junit.Assert.*
import org.junit.Test

class Mix171Test {
    private val a = Track("a", "Red", "Juniper")
    private val b = Track("b", "Blue", "juniper ")
    private val c = Track("c", "Green", "Orbit")

    @Test fun mixesRotateDailyAndPreserveArtistIdentity() {
        val songs = listOf(c, a, b, a, c.copy(id = "unknown", artist = " "))
        fun mixes(day: Long) = artistMixes(songs, emptyMap(), emptySet(), emptySet(), day)
        assertEquals(listOf(a,b), mixes(0).first().favourites)
        assertEquals(b, mixes(1).first().seed)
        assertEquals(2, mixes(0).size)
        assertEquals(mixes(0), mixes(2))
    }

    @Test fun offlineMixOnlyIncludesPlayableTracksAndNoRadio() {
        val settings = mapOf("offlineOnly" to "true")
        val local = b.copy(source = "content://shared/b")
        val mix = artistMixes(listOf(a, local, c), settings, emptySet(), setOf(a.id), 0L).single()
        assertEquals(listOf(a, local), artistMixQueue(mix, listOf(c), settings, emptySet()))
    }

    @Test fun artistMixHonoursExclusionsAndFeedbackInSeedsAndRadio() {
        val settings = mapOf(MIX_FEEDBACK + "a" to "Hidden", MIX_FEEDBACK + "c" to "Less")
        val other = Track("x", "Song", "Elsewhere")
        val songs = listOf(a, b, c, other)
        val mix = artistMixes(songs, settings, setOf("x"), emptySet(), 0L).single()
        assertEquals(listOf(b), mix.favourites)
        val newSong = a.copy(id = "new")
        assertEquals(listOf(b, newSong), artistMixQueue(mix, songs + newSong + newSong, settings, setOf("x")))
    }

    @Test fun transitionsFollowOnlyTheSpecifiedEntryPairAndSurviveDisabling() {
        val early = MixTransition(4, FadeShape.Early)
        val original = PlaylistMix(enabled = true).edit("a", "bc", early)
        val saved = PlaylistMix.read(original.copy(enabled = false).encode())
        assertFalse(saved.enabled)
        assertEquals(early, saved.transition("a", "bc"))
        assertEquals(MixTransition(), saved.transition("ab", "c"))
        assertEquals(MixTransition(), saved.transition("bc", "a"))
        assertEquals(PlaylistMix(), saved.edit("a", "bc", null))
        assertEquals(PlaylistMix(), PlaylistMix.read("invalid data"))
    }

    @Test fun adaptiveOverlapRespectsBothDurationsAndUnknownMetadata() {
        assertEquals(5000L, MixTransition().durationMs(120000, 200000))
        assertEquals(8000L, MixTransition().durationMs(300000, 250000))
        assertEquals(5000L, MixTransition().durationMs(0, 0))
        assertEquals(2000L, MixTransition(12).durationMs(6000, 200000))
        assertEquals(0L, MixTransition(6).durationMs(200000, 2000))
        assertEquals(0L, MixTransition(0).durationMs(150000, 180000))
    }

    @Test fun curvesHaveContinuousEndpointsAndConservePower() {
        for (shape in FadeShape.entries) {
            assertEquals(0f, shape.progress(0f), 0f)
            assertEquals(1f, shape.progress(1f), 0f)
            for (step in 1..100) {
                val p = shape.progress(step / 100f)
                assertTrue(p >= shape.progress((step - 1) / 100f))
                val a = crossfadeGain(p)
                val b = crossfadeGain(1f - p)
                assertEquals(1f, a * a + b * b, 0.0001f)
            }
        }
        assertTrue(FadeShape.Early.progress(.5f) > .5f)
        assertTrue(FadeShape.Late.progress(.5f) < .5f)
    }

    @Test fun powerPreferencesOverrideMixing() {
        assertFalse(mixingSuspended(emptyMap()))
        assertTrue(mixingSuspended(mapOf(ULTRA_LOW_POWER to "true")))
        assertTrue(mixingSuspended(mapOf(LOW_ENERGY_USAGE to "true")))
        assertFalse(mixingSuspended(mapOf(LOW_ENERGY_USAGE to "true", LOW_ENERGY_CROSSFADE to "false")))
    }
}
