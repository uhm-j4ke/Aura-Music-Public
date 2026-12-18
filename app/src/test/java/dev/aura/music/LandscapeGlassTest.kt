package dev.aura.music

import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import dev.aura.music.data.LibraryBackup
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.data.readLibraryBackup
import dev.aura.music.data.writeTo
import java.io.ByteArrayOutputStream
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class LandscapeGlassTest {
    @Test fun floatingControlsFitAndWallpapersSurviveBackups() {
        for (width in listOf(252, 292, 332, 384, 560, 800, 1024)) {
            val resting = prismWidths(width.dp, true, 0f, false)
            assertEquals(64.dp, resting.player)
            assertTrue(resting.tabs >= 160.dp)
            for (fraction in listOf(0f, .25f, .5f, .75f, 1f)) {
                for (search in listOf(false, true)) {
                    if (search && width < 428) continue
                    val frame = prismWidths(width.dp, true, fraction, search)
                    assertTrue(frame.tabs >= (if (search) 260.dp else 64.dp))
                    assertTrue(frame.tabs + frame.player + 8.dp <= width.dp)
                    assertTrue(frame.player >= 64.dp)
                    if (fraction == 1f) assertTrue(frame.player >= 160.dp)
                }
            }
            assertEquals(0.dp, prismWidths(width.dp, false, 1f, false).player)
        }
        val dock = dockChoiceSettings("Floating")
        assertTrue(minimiseDock(dock, false))
        assertFalse(minimiseDock(dock + ("dockMinimised" to "false"), false))
        assertFalse(minimiseDock(emptyMap(), false))
        for (style in InterfaceStyle.available) {
            for (mode in AppBackground.entries.filter { it.wallpaper != null }) {
                val prefs = dock + appBackgroundSettings(style, mode)
                val restored = portableLibrarySettings(prefs)
                assertEquals(mode, appBackground(restored, style))
                assertEquals(DockLayout.Floating, effectiveDockLayout(restored))
            }
        }
    }

    @Test fun pillAndLegacyLayoutsRoundTripWithoutOverwritingIcons() {
        val old = mapOf(DOCK_LAYOUT_OVERRIDE to "Unified", DOCK_STYLE to "Rounded", "pulseDockLayout" to "Split")
        val pill = old + dockChoiceSettings("Pill")
        assertEquals("Pill", dockChoice(portableLibrarySettings(pill)))
        assertEquals(pill, restoreDockChoice(pill))
        assertEquals("Unified", dockChoice(pill + restoreDockChoice(old)))
        assertTrue(restoreDockChoice(emptyMap()).isEmpty())
        val legacy = mapOf(DOCK_LAYOUT_OVERRIDE to "Auto", DOCK_STYLE to "Theme", "interfaceStyle" to "Pulse")
        assertEquals("Split", dockChoice(legacy))
        assertEquals("Unified", dockChoice(legacy, wide = true))
        assertEquals(DockStyle.Rounded, dockIconChoice(legacy))
        assertEquals(DockStyle.Standard, dockIconChoice(legacy + ("interfaceStyle" to "Ember")))
        for (choice in listOf("Unified", "Split")) {
            val selection = portableLibrarySettings(pill + dockChoiceSettings(choice))
            assertEquals(choice, dockChoice(selection))
            assertEquals("Rounded", selection[DOCK_STYLE])
            assertEquals("Split", selection["pulseDockLayout"])
        }
    }

    @Test fun globalLayoutSurvivesBackupAndAutoRecoversEachSavedChoice() {
        val saved = mapOf("dockLayout" to "Split", "pulseDockLayout" to "Unified",
            "spotifyDockLayout" to "Unified", "emberDockLayout" to "Split")
        val original = mapOf(InterfaceStyle.Classic to DockLayout.Split, InterfaceStyle.Pulse to DockLayout.Unified,
            InterfaceStyle.Spotify to DockLayout.Unified, InterfaceStyle.Ember to DockLayout.Split)
        for ((style, choice) in original) {
            val prefs = saved + ("interfaceStyle" to style.label)
            assertNull(fixedDockLayout(prefs))
            assertEquals(choice, effectiveDockLayout(prefs))
            assertEquals(DockLayout.Unified, effectiveDockLayout(prefs, landscape = true))
            for (layout in DockLayout.entries) {
                val fixed = prefs + (DOCK_LAYOUT_OVERRIDE to layout.name)
                val restored = portableLibrarySettings(fixed)
                assertEquals(fixed, restored)
                assertEquals(layout, fixedDockLayout(restored))
                for (wide in listOf(false, true)) assertEquals(layout, effectiveDockLayout(restored, wide))
                val reset = portableLibrarySettings(restored + (DOCK_LAYOUT_OVERRIDE to "Auto"))
                assertEquals(prefs + (DOCK_LAYOUT_OVERRIDE to "Auto"), reset)
                assertNull(fixedDockLayout(reset))
                assertEquals(choice, effectiveDockLayout(reset))
                assertEquals(DockLayout.Unified, effectiveDockLayout(reset, landscape = true))
            }
            val unknown = prefs + (DOCK_LAYOUT_OVERRIDE to "Unknown")
            assertEquals(prefs, portableLibrarySettings(unknown))
            assertEquals(choice, effectiveDockLayout(unknown))
        }
    }

    @Test fun dockStyleDefaultsFollowAppearanceUntilOverridden() {
        assertEquals(DockStyle.Theme, DockStyle.from(emptyMap()))
        assertEquals(DockStyle.Theme, DockStyle.from(mapOf(DOCK_STYLE to "Unknown")))
        val defaults = mapOf(InterfaceStyle.Pulse to true, InterfaceStyle.Spotify to true,
            InterfaceStyle.Classic to false, InterfaceStyle.Ember to false)
        for ((appearance, rounded) in defaults) {
            val prefs = mapOf("interfaceStyle" to appearance.label)
            assertEquals(rounded, DockStyle.from(prefs).rounded(appearance))
            assertEquals(rounded, DockStyle.Theme.rounded(appearance))
            assertTrue(DockStyle.Rounded.rounded(appearance))
            assertFalse(DockStyle.Standard.rounded(appearance))
        }
    }

    @Test fun dockStyleAndLayoutSurviveLibraryBackupIndependently() {
        fun roundTrip(settings: Map<String, String>): Map<String, String> {
            val bytes = ByteArrayOutputStream()
            LibraryBackup(playlists = emptyList(), entries = emptyList(), likes = emptyList(),
                tracks = emptyList(), settings = settings).writeTo(bytes)
            return readLibraryBackup(bytes.toByteArray().inputStream()).settings
        }
        val original = mapOf("interfaceStyle" to "Spotify", "spotifyDockLayout" to "Unified",
            "theme" to "Dark", BUTTON_COLOUR to "97F9D8")
        for (style in DockStyle.entries) for (layout in DockLayout.entries) {
            val saved = original + mapOf(DOCK_STYLE to style.name, DOCK_LAYOUT_OVERRIDE to layout.name)
            val restored = roundTrip(portableLibrarySettings(saved))
            val pill = roundTrip(saved + (PILL_PLAYER to "true"))
            assertEquals(style, DockStyle.from(pill))
            for (wide in listOf(true, false)) {
                assertEquals(DockLayout.Split, effectiveDockLayout(pill, wide))
                assertEquals(layout, effectiveDockLayout(pill + (PILL_PLAYER to "false"), wide))
            }
            assertEquals(saved, restored)
            assertEquals(style, DockStyle.from(restored))
            assertEquals(layout, effectiveDockLayout(restored))
            assertEquals(layout, effectiveDockLayout(restored, landscape = true))
        }
        assertEquals(original, roundTrip(original + (DOCK_STYLE to "Unknown")))
        assertEquals(DockStyle.Theme, DockStyle.from(roundTrip(original)))
    }

    @Test fun splitGapAndPlayerAlwaysFitDuringCollapse() {
        for (width in listOf(384, 456, 600, 800, 932, 1280, 1600)) {
            for (tablet in listOf(false, true)) for (search in listOf(false, true)) {
                for (layout in DockLayout.entries) {
                    var previous = 0.dp
                    for (tick in 0..20) {
                        val measurements = landscapeWidths(width.dp, search, true, tick / 20f, layout, tablet)
                        val (nav, player, gap) = measurements
                        assertEquals(if (layout == DockLayout.Split) 8.dp else 0.dp, gap)
                        assertTrue("Navigation squeezed at $width: $measurements", nav >= 144.dp)
                        assertTrue("Player width reversed: $measurements", player >= previous)
                        previous = player
                        assertTrue("Overflows $width: $measurements", nav + player + gap <= (width + .01f).dp)
                        if (tick == 0) assertEquals(64.dp, player)
                        if (search) assertEquals(if (tablet) minOf(width, 1120).toFloat() else width.toFloat(),
                            (nav + player + gap).value, .01f)
                    }
                }
            }
        }
    }

    @Test fun noPlaybackReservesNoArtworkSpace() {
        for (layout in DockLayout.entries) {
            assertEquals(LandscapeWidths(800.dp, 0.dp, 0.dp), landscapeWidths(800.dp, true, false, 1f, layout))
            assertEquals(LandscapeWidths(288.dp, 0.dp, 0.dp), landscapeWidths(800.dp, false, false, 1f, layout))
        }
    }

    @Test fun tabletShelvesScaleWithSpaceAndLeaveRoomForTextAndTheLibraryRail() {
        val widths = listOf(600, 800, 1280, 1600)
        assertEquals(listOf(4, 5, 7, 8), widths.map { LandscapeShelves(it.dp, 1f, tablet = true).columns })
        assertEquals(listOf(3, 4, 7, 8), widths.map { LandscapeShelves(it.dp, 1f, 104.dp, tablet = true).columns })
        for (width in widths) for (library in listOf(false, true)) {
            var previous = Int.MAX_VALUE
            for (scale in listOf(1f, 1.35f, 1.5f, 2f)) {
                val rail = if (library) minOf(144.dp, 80.dp * scale) + 24.dp else 0.dp
                val grid = LandscapeShelves(width.dp, scale, rail, tablet = true)
                assertTrue(grid.columns in 2..previous)
                previous = grid.columns
                assertTrue(grid.gutter >= rail)
                assertTrue(grid.endGutter in 20.dp..52.dp)
                if (!library) assertEquals(grid.gutter, grid.endGutter)
                assertTrue("Cover must fit the menu and two labels", grid.cover >= 64.dp + 36.dp * scale)
                val used = grid.gutter + grid.cover * grid.columns + grid.gap * (grid.columns - 1) + grid.endGutter
                assertEquals(width.toFloat(), used.value, .01f)
            }
        }
        assertEquals(4, LandscapeShelves(956.dp, 1f).columns)
        for (width in listOf(800, 882, 956)) {
            val library = LandscapeShelves(width.dp, 1f, 104.dp)
            assertEquals(5, library.columns)
            assertEquals(12.dp, library.endGutter)
            assertTrue(library.cover >= 104.dp)
        }
        assertTrue(LandscapeShelves(740.dp, 1.5f, 124.dp).columns < 5)
    }

    @Test fun tabletModeUsesCurrentWindowIncludingSplitScreen() {
        assertTrue(tabletWindow(600, 960))
        assertTrue(tabletWindow(960, 600))
        assertTrue(wideBrowseWindow(800, 1280))
        assertFalse(tabletWindow(599, 960))
        assertFalse(wideBrowseWindow(599, 960))
        assertFalse(tabletWindow(900, 480))
        assertTrue(wideBrowseWindow(900, 480))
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
        for (menu in listOf(false, true)) for (rgb in 0..0xffffff step 15203) {
            val fill = Color(0xff000000.toInt() or rgb)
            val ink = fill.readableInk()
            val tint = glassTint(fill, ink, menu)
            assertTrue(if (menu) tint.alpha in .73f.. .86f else tint.alpha in .5f.. .80f)
            for (under in listOf(Color.Black, Color.White)) {
                val fg = ink.luminance() + .05f
                val bg = tint.compositeOver(under).luminance() + .05f
                assertTrue("$rgb $ink over $under", maxOf(fg, bg) >= minOf(fg, bg) * 4.5f)
            }
        }
        assertNotEquals(glassTint(Color.Red, Color.Black), glassTint(Color.Green, Color.Black))
    }
}
