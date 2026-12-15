package dev.aura.music

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.playback.*
import dev.aura.music.ui.*
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class Aura172Test {
    @Test fun colourOverridesAreIndependentAndReadableAcrossEveryAppearance() {
        for (style in InterfaceStyle.available) for (light in listOf(false, true)) {
            val look = appInterfaceLook(style, null, light, false)
            assertSame(look, look.withBackground(null))
            for (hex in listOf("000000", "ffffff", "FEC310", "757575", "FF62BA", "6500CD")) {
                val custom = requireNotNull(parseColour(hex))
                val result = look.withBackground(custom)
                assertEquals(custom, result.background)
                assertEquals(look.accents, result.accents)
                val lum = custom.luminance() + .05f
                val ratio = if (result.foreground == Color.Black) lum / .05f else 1.05f / lum
                assertTrue("$style $hex contrast $ratio", ratio >= 4.5f)
            }
        }
    }

    @Test fun invalidColoursFallBackAndBackupsKeepOnlyPortableOptions() {
        for (input in listOf(null, "", "+12345", "FFFF", "AA001122", "ABCDEF7", "NotRGB")) assertNull(parseColour(input))
        val valid = mapOf(BROWSE_COLOUR to "FFFFFF", DOCK_COLOUR to "112233", BUTTON_COLOUR to "ff5029",
            SIMPLE_INTERFACE to "true", SCROLL_STAGGERED_ENTRANCES to "true")
        assertEquals(valid, portableLibrarySettings(valid + ("auth" to "example")))
        assertTrue(portableLibrarySettings(mapOf(BROWSE_COLOUR to "+A3372", BUTTON_COLOUR to "invalid")).isEmpty())
    }

    @Test fun legacyMixSettingsRemainReadable() {
        val legacy = PlaylistMix.read("""{"enabled":true,"default":{"seconds":4,"shape":"Late"}}""")
        assertTrue(legacy.enabled)
        assertEquals(MixTransition(4, FadeShape.Late), legacy.default)
        assertFalse(legacy.default.hasEffects)
        assertEquals(.25f, legacy.default.blend(.5f), .0001f)
    }

    @Test fun editsBelongToOnePairOnlyAndCanBeReset() {
        val first = MixTransition(7, FadeShape.Early, BassMode.Early, MixFilter.HighPass, 34)
        val other = MixTransition(8, FadeShape.Late, BassMode.Late, MixFilter.LowPass, 78, 4, 130)
        val edited = PlaylistMix(true).edit("1","2",first).edit("2","3",other)
        val restored = PlaylistMix.read(edited.encode())
        assertTrue(restored.custom("1","2"))
        assertFalse(restored.custom("1","3"))
        assertEquals(edited, restored)
        assertEquals(other, restored.transition("2","3"))
        assertEquals(first, restored.edit("2","3",null).transition("1","2"))
        assertEquals(restored.default, restored.edit("2","3",null).transition("2","3"))
    }

    @Test fun fourFourBarsFollowManualTempoAndRespectShortTracks() {
        val choice = MixTransition(bars = 4, bpm = 120)
        assertEquals(8000L, choice.durationMs(210000, 135000))
        assertEquals(6000L, choice.copy(bpm = 160).durationMs(210000, 135000))
        assertEquals(1000L, choice.durationMs(3000, 65000))
        assertEquals(0L, choice.durationMs(2000, 135000))
        assertEquals(0L, choice.copy(bars = 0, seconds = 0).durationMs(210000, 135000))
        assertFalse(choice.copy(bpm = 0).useBars)
    }

    @Test fun allShapesRemainMonotonicAtTheTimingLimits() {
        for (shape in FadeShape.entries) for (midpoint in listOf(-5,10,50,90,111)) {
            val choice = MixTransition(shape = shape, midpoint = midpoint)
            val points = (-1..101).map { choice.blend(it / 100f) }
            assertEquals(0f, points.first(), .0001f)
            assertEquals(1f, points.last(), .0001f)
            assertTrue(points.zipWithNext().all { (a,b) -> a <= b })
            for (p in points) {
                val a = crossfadeGain(p)
                val b = crossfadeGain(1f-p)
                assertEquals(1f, a*a + b*b, .0001f)
            }
        }
    }

    @Test fun filtersChangeSamplesThenReturnToDryAudioWithoutChannelBleed() {
        for (mode in listOf(MixFilter.HighPass, MixFilter.LowPass)) {
            val tone = MixTone(MixTransition(filter = mode), 1000, 8000, 2)
            var sum = 0
            repeat(8000) { n ->
                val input = if (mode == MixFilter.HighPass || n % 2 == 0) 10000 else -10000
                val left = tone.sample(input.toShort())
                if (n < 100) sum += abs(left.toInt())
                assertEquals(0, tone.sample(0).toInt())
            }
            assertTrue("Filter had no effect", sum < 650000)
            assertEquals(12345, tone.sample(12345).toInt())
        }
    }

    @Test fun previewAndTimelineUseMatchingLeadAndTail() {
        for (duration in listOf(0L, 4000L, 32000L)) {
            assertEquals(0f, previewProgress(-4000, duration), .00001f)
            assertEquals(.5f, previewProgress(duration / 2, duration), .00001f)
            assertEquals(1f, previewProgress(duration + 4000, duration), .00001f)
        }
    }

    @Test fun bassReturnsAtDifferentTimes() {
        val late = MixTransition(bass = BassMode.Late)
        val early = late.copy(bass = BassMode.Early)
        assertEquals(0f, early.bassCut(.5f), .0001f)
        assertEquals(1f, late.bassCut(.5f), .0001f)
        assertEquals(0f, late.bassCut(1f), .0001f)
        val filter = MixTone(late, 1000, 48000, 1)
        repeat(18000) { filter.sample(12000) }
        assertTrue(abs(filter.sample(12000).toInt()) < 2)
    }
}
