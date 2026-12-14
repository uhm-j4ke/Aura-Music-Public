package dev.aura.music

import dev.aura.music.analytics.*
import dev.aura.music.playback.displayedPlaybackDuration
import dev.aura.music.ui.PlayerBackdropMode
import dev.aura.music.ui.InterfaceStyle
import dev.aura.music.ui.MotionStyle
import dev.aura.music.ui.playerBackdropMode
import dev.aura.music.ui.recapMotionProfile
import dev.aura.music.ui.recapStaggerStep
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class ListeningAnalyticsTest {
    private val song = ListeningTrack("one", "Amber Skies", "Mira Cole", "Sunroom", null)

    @Test fun restoredPositionCanDrawBeforeExoPlayerKnowsTheDuration() {
        val elapsed = 120_000L
        assertEquals(.5f, elapsed.toFloat() / displayedPlaybackDuration(-1L, 240_000L), 0f)
        assertEquals(245_000L, displayedPlaybackDuration(245_000L, 240_000L))
        assertEquals(0L, displayedPlaybackDuration(-1L, null))
    }

    @Test fun landscapeUsesSolidBackgroundEvenWithPortraitArtworkEnabled() {
        val full = mapOf("fullCoverBackground" to "true")
        val blur = mapOf("spotifyLiveBlur" to "true", "playerLayout" to "Spotify")
        assertTrue(playerBackdropMode(full).fullCover)
        assertTrue(playerBackdropMode(blur).spotifyLiveBlur)
        listOf(full, blur).forEach {
            assertEquals(PlayerBackdropMode(false, false), playerBackdropMode(it, landscape = true))
        }
    }

    @Test fun recapMotionOverrideAppliesAcrossAppearancesAndStaggerCanBeDisabled() {
        val presets = InterfaceStyle.available.map { recapMotionProfile(MotionStyle.MatchAppearance, it) }
        assertEquals(3, presets.distinct().size)
        val springy = recapMotionProfile(MotionStyle.Springy, InterfaceStyle.Classic)
        val smooth = recapMotionProfile(MotionStyle.Smooth, InterfaceStyle.Pulse)
        val quick = recapMotionProfile(MotionStyle.Quick, InterfaceStyle.Pulse)
        assertTrue(springy.lift > smooth.lift && smooth.lift > quick.lift)
        assertTrue(springy.cycleMillis < smooth.cycleMillis)
        for (style in listOf(MotionStyle.Springy, MotionStyle.Smooth, MotionStyle.Quick)) {
            assertEquals(1, InterfaceStyle.available.map { recapMotionProfile(style, it) }.distinct().size)
        }
        assertEquals(3, recapStaggerStep(true, 3))
        assertEquals(0, recapStaggerStep(false, 3))
    }

    @Test fun countsElapsedPlaybackAndKeepsOnePlayAcrossPauseAndSeek() {
        val recorder = ListenRecorder()
        assertNull(recorder.update("a", song, true, 1_000, 50_000))
        assertNull(recorder.update("a", song, false, 4_000, 53_000))
        assertNull(recorder.update("a", song, true, 99_000, 148_000))
        val saved = recorder.update("a", song, true, 101_000, 150_000)!!
        assertEquals(50_000L, saved.startedAt)
        assertEquals(5_000L, saved.playedMillis)
        val updated = recorder.update("a", song, false, 103_000, 152_000)!!
        assertEquals(saved.id, updated.id)
        assertEquals(7_000L, updated.playedMillis)
    }

    @Test fun repeatAndNewQueueEntryAreDifferentPlays() {
        val recorder = ListenRecorder()
        recorder.update("a", song, true, 0, 0)
        val first = recorder.update("a", song, true, 6_000, 6_000, newCycle = true)!!
        val repeat = recorder.update("b", song, true, 12_000, 12_000)!!
        assertNotEquals(first.id, repeat.id)
        assertEquals(first.track, repeat.track)
        assertEquals(6_000L, repeat.playedMillis)
    }

    @Test fun recapClosesAtMondayMidnightInTheListenersTimeZone() {
        val zone = ZoneId.of("Europe/London")
        val sunday = Instant.parse("2026-06-28T22:59:59Z")
        val monday = Instant.parse("2026-06-28T23:00:00Z")
        assertEquals(LocalDate.of(2026, 6, 15), lastCompletedWeek(sunday, zone).monday)
        assertEquals(LocalDate.of(2026, 6, 22), lastCompletedWeek(monday, zone).monday)
    }

    @Test fun bowerbirdCountsEveryPlayAfterTheFirstAndExplainsItsName() {
        val noon = 12 * 3_600_000L
        val plays = listOf(song, song, song.copy(id = "two"), song).mapIndexed { i, track ->
            Listen(i.toString(), track, noon + i * 60_000, 55_000)
        }
        val utc = ZoneId.of("UTC")
        val (name, explanation) = summarizeListening(plays, utc).animal
        assertEquals("Bowerbird", name)
        assertTrue(explanation.contains("collect colourful objects"))
        assertTrue(explanation.contains("2 of your 4 plays were repeats"))
        assertTrue(summarizeListening(plays.take(2), utc).animal.second.contains("was a repeat"))
        assertEquals("Songbird", summarizeListening(plays.take(3), utc).animal.first)
        assertEquals("Night owl", summarizeListening(plays.map { it.copy(startedAt = 0L) }, utc).animal.first)
    }

    @Test fun rankingsKeepRepeatsAndAgeUsesOnlyVerifiedYears() {
        val second = song.copy(id = "two", artist = "Nova Lane")
        val rows = listOf(Listen("a", song, 0L, 60_000), Listen("b", second, 500L, 30_000),
            Listen("c", song, 1_000L, 40_000))
        val summary = summarizeListening(rows, ZoneId.of("UTC"))
        assertEquals(130_000L, summary.totalMillis)
        assertEquals(1, summary.repeatPlays)
        assertEquals("Mira Cole" to 2, summary.artists.first())
        assertNull(listeningAge(summary.songs, emptyMap(), 2026))
        assertEquals(30, listeningAge(summary.songs, mapOf("one" to 2014, "two" to 2025), 2026))
    }
}
