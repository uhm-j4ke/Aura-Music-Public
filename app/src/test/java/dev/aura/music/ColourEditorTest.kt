package dev.aura.music

import androidx.compose.ui.graphics.Color
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.playback.*
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class ColourEditorTest {
    @Test fun coloursRoundTripAndAllQuadrantsWork() {
        for (rgb in 0..0xffffff step 397) {
            val hex = rgb.toString(16).padStart(6,'0').uppercase()
            assertEquals(hex, requireNotNull(parseColour(hex)).toWheel().hex())
        }
        val base = Color.Black.toWheel()
        assertEquals("FFFFFF", base.at(0f, 0f).hex())
        assertEquals("FF0000", base.at(2f, 0f).hex())
        assertEquals("00FFFF", base.at(-1f, 0f).hex())
        assertEquals(90f, base.at(0f, 1f).hue, .001f)
        assertEquals(270f, base.at(0f, -1f).hue, .001f)
    }

    @Test fun savedSwatchesAndAutomaticResetsSurviveBackups() {
        val valid = mapOf(SAVED_COLOURS to "00FFAB,FA0112,102030", DOCK_COLOUR to "", BUTTON_COLOUR to "123456")
        assertEquals(valid, portableLibrarySettings(valid))
        assertEquals(mapOf(SAVED_COLOURS to ""), portableLibrarySettings(mapOf(SAVED_COLOURS to "")))
        assertEquals(listOf("00FFAB"), savedColours("00ffab,00FFAB,BAD!,#FFFFFF"))
        for (bad in listOf("bad", "000000,000000", "11FFFF,XX1234", "F".repeat(2048)))
            assertTrue(portableLibrarySettings(mapOf(SAVED_COLOURS to bad)).isEmpty())
    }

    @Test fun similarDockColoursGetAnOutline() {
        assertTrue(Color.Black.needsDockOutline(Color.Black))
        assertTrue(Color(0xFFF6F5FC).needsDockOutline(Color.White))
        assertFalse(Color.Black.needsDockOutline(Color.White))
    }

    @Test fun presetDoesNotEraseBeatOffsetOrTempo() {
        val matched = MixTransition(bars = 4, bpm = 122, tempoRatio = 1.04f, beatShiftMs = -105)
        val preset = MixTransition(8, FadeShape.Late, BassMode.Early, MixFilter.LowPass)
        assertEquals(matched.copy(shape = FadeShape.Late, bass = BassMode.Early, filter = MixFilter.LowPass),
            matched.withRecipe(preset))
        assertEquals(preset, MixTransition().withRecipe(preset))
    }
}
