package dev.aura.music

import androidx.compose.ui.graphics.*
import dev.aura.music.data.Track
import dev.aura.music.playback.infiniteCandidates
import dev.aura.music.playback.rankedListeningHistory
import dev.aura.music.data.SavedTrack
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class InfiniteAndAppearanceTest {
    @Test fun browsingTextFollowsFinalBackdropAndAllSampledTonesStayReadable() {
        val samples=listOf(Color.Black,Color.White,Color.Red,Color.Yellow,Color.Blue,Color.Gray,Color(0xFF624659))
        for(background in samples) {
            val look=browsingLook(playerLook(background,samples))
            val scheme=browsingColorScheme(look)
            assertEquals(look.foreground,scheme.onSurface)
            assertEquals(look.foreground,scheme.onBackground)
            assertEquals(look.foreground,scheme.primary)
            for(sample in samples) {
                val tone=contrastSafeArtworkTone(sample,look.foreground)
                val foreground=look.foreground.copy(.8f).compositeOver(tone)
                val contrast=(maxOf(tone.luminance(),foreground.luminance())+.05f)/
                    (minOf(tone.luminance(),foreground.luminance())+.05f)
                assertTrue("Muted text contrast $contrast",contrast>=4.5f)
            }
        }
    }
    @Test fun eachLayoutHasOneCoherentBackgroundAndControlsEvenWithConflictingLegacyFlags() {
        for(layout in PlayerLayout.entries) {
            val prefs=playerLayoutPreset(layout)+mapOf("fullScreenCoverArtwork" to "true",
                "coverPhotoBackground" to "true","expressivePlayerButtons" to "true","playerSliderStyle" to "Layered")
            val mode=playerBackdropMode(prefs)
            assertFalse(mode.fullCover && mode.blurredCover)
            assertEquals(layout==PlayerLayout.Expressive,mode.fullCover)
            assertTrue(playerControlsStyle(prefs).expressiveButtons)
            assertFalse(playerControlsStyle(prefs).classicSlider)
        }
    }
    @Test fun recommendationsMixPersonalRadioAndNeverDuplicateOrReplaceQueuedRecordings() {
        val related=(1..14).map{Track("r$it","Related $it","Artist")}
        val personal=listOf(Track("p1","Favourite radio","Artist"),related[0],Track("local","Local","Artist",source="file:///local"))
        val result=infiniteCandidates(related,personal,setOf("r1","r2"))
        assertEquals(8,result.size)
        assertTrue(result.any{it.id=="p1"})
        assertEquals(result.size,result.map{it.id}.toSet().size)
        assertFalse(result.any{it.id in setOf("r1","r2","local")})
    }
    @Test fun legacyHistoryAndNewCountersSortTogetherWithoutMixedNumberTypes() {
        val history=listOf(SavedTrack("old",playedAt=100),SavedTrack("new",playedAt=50),
            SavedTrack("recent-old",playedAt=200),SavedTrack("invalid",playedAt=20),
            SavedTrack("liked",liked=true),SavedTrack("unplayed"))
        val sorted=rankedListeningHistory(history,mapOf("listenCount:new" to "2","listenCount:invalid" to "bad"))
        assertEquals(listOf("new","recent-old","old","invalid","liked"),sorted.map{it.trackId})
    }

}
