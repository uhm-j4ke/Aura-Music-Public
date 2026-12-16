package dev.aura.music

import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class LandscapeGlassTest {
    @Test fun dockFitsAndFullyCentresTabsAfterShrink() {
        for (width in listOf(384, 456, 608, 858, 932, 1200)) for (search in listOf(false, true)) {
            for (tick in 0..20) {
                val (nav, player, offset) = landscapeWidths(width.dp, search, true, tick / 20f)
                val left = (width.dp - nav - player) / 2 + offset
                assertTrue(left >= 0.dp)
                assertTrue(left + nav + player <= (width + .01f).dp)
                if (tick == 0) {
                    assertEquals(64.dp, player)
                    assertEquals(width / 2f, (left + nav / 2).value, .01f)
                }
                if (tick == 20) assertEquals(0.dp, offset)
            }
        }
    }

    @Test fun noPlaybackReservesNoArtworkSpace() {
        assertEquals(LandscapeWidths(800.dp, 0.dp, 0.dp), landscapeWidths(800.dp, true, false, 1f))
        assertEquals(LandscapeWidths(288.dp, 0.dp, 0.dp), landscapeWidths(800.dp, false, false, 1f))
    }

    @Test fun refractionRespectsPowerAndAndroidVersion() {
        val p = mapOf(LIQUID_GLASS to "true", LANDSCAPE_MINIMISE to "false",
            "landscape:pulsePlaylistView" to "Grid", "pulsePlaylistView" to "List")
        assertEquals(p, portableLibrarySettings(p))
        assertFalse(glassEnabled(emptyMap(), true, 36))
        assertFalse(glassEnabled(p, true, 32))
        assertTrue(glassEnabled(p, true, 33))
        assertFalse(glassEnabled(p, false, 36))
    }

    @Test fun glassKeepsForegroundLegibleEvenOverOppositeColours() {
        for (rgb in 0..0xffffff step 15203) {
            val fill = Color(0xff000000.toInt() or rgb)
            val ink = fill.readableInk()
            val tint = glassTint(fill, ink)
            assertTrue(tint.alpha in .5f.. .80f)
            for (under in listOf(Color.Black, Color.White)) {
                val fg = ink.luminance() + .05f
                val bg = tint.compositeOver(under).luminance() + .05f
                assertTrue("$rgb $ink over $under", maxOf(fg, bg) >= minOf(fg, bg) * 4.5f)
            }
        }
        assertNotEquals(glassTint(Color.Red, Color.Black), glassTint(Color.Green, Color.Black))
    }
}
