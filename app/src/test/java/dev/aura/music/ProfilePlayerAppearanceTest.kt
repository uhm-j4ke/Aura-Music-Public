package dev.aura.music

import androidx.compose.ui.graphics.*
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class ProfilePlayerAppearanceTest {
    @Test fun solidBlackPreservesThePlayersSavedArtworkModes() {
        val photo = playerLayoutPreset(PlayerLayout.Spotify) +
            mapOf("spotifyLiveBlur" to "true", "fullCoverBackground" to "false", "backdropVersion" to "3")
        val choices = listOf(emptyMap(), photo, photo + ("fullCoverBackground" to "true"),
            photo + mapOf("spotifyLiveBlur" to "false", "coverPhotoBackground" to "true"))
        for (choice in choices) {
            val enabled = choice + (SOLID_BLACK_BACKGROUND to "true")
            assertEquals(playerBackdropMode(choice), playerBackdropMode(enabled))
        }
        assertEquals(Color.Black, solidBlackLook.background)
        assertEquals(Color.White, solidBlackLook.foreground)
    }

    @Test fun legacyPlayersResolveToClassicAndKeepTheSavedShroudAcrossLayoutChanges() {
        for (legacy in listOf("Original", "Apple inspired")) {
            assertEquals(PlayerLayout.Classic, PlayerLayout.from(legacy))
        }
        assertEquals(ClassicShroud.White, playerControlsStyle(emptyMap()).classicShroud)
        val prefs = mapOf(ClassicShroud.preferenceKey to "Black", "fullCoverBackground" to "true")
        val switched = prefs + playerLayoutPreset(PlayerLayout.Unique)
        assertEquals(PlayerLayout.Pulse, playerControlsStyle(switched).layout)
        val restored = switched + playerLayoutPreset(PlayerLayout.Classic)
        assertEquals(ClassicShroud.Black, playerControlsStyle(restored).classicShroud)
        assertTrue(playerBackdropMode(restored).fullCover)
    }

    @Test fun classicAccentIsReadableForBothShroudsOverLightAndDarkArtwork() {
        for (shroud in ClassicShroud.entries) {
            val ink = if (shroud == ClassicShroud.Black) Color.White else Color.Black
            for (artwork in listOf(Color.Black, Color.White, Color.Red, Color.Blue)) {
                val square = shroud.look(playerLook(artwork))
                assertEquals(ink, square.foreground)
                val full = shroud.background.copy(alpha = .90f).compositeOver(artwork)
                for (background in square.accents + listOf(square.background, full, shroud.button)) {
                    val contrast = (maxOf(background.luminance(), shroud.accent.luminance()) + .05f) /
                        (minOf(background.luminance(), shroud.accent.luminance()) + .05f)
                    assertTrue("Classic control contrast was $contrast", contrast >= 4.5f)
                }
            }
        }
    }

    @Test fun spotifyInterfaceAndPlayerUseIndependentSettingsAndKeepTheOtherDocks() {
        val previous = mapOf("interfaceStyle" to "Unique", "playerLayout" to "Apple inspired",
            "uniqueDockLayout" to "Unified", "dockLayout" to "Unified", "fullCoverBackground" to "true")
        val switchedInterface = previous + ("interfaceStyle" to "Spotify")
        assertEquals(PlayerLayout.Classic, playerControlsStyle(switchedInterface).layout)
        assertEquals(DockLayout.Split, effectiveDockLayout(switchedInterface))
        val spotifyPlayer = previous + playerLayoutPreset(PlayerLayout.Spotify)
        assertEquals(InterfaceStyle.Pulse, InterfaceStyle.from(spotifyPlayer["interfaceStyle"]))
        assertEquals(DockLayout.Unified, effectiveDockLayout(spotifyPlayer + migratePulsePreferences(spotifyPlayer)))
        assertTrue(playerBackdropMode(spotifyPlayer).fullCover)
        assertEquals("spotifyDockLayout", dockLayoutPreference(InterfaceStyle.Spotify))
        assertEquals("uniqueDockLayout", dockLayoutPreference(InterfaceStyle.Unique))
    }

    @Test fun spotifyRealtimeBlurYieldsToFullCoverAndLeavesOtherPresetsOnTheirSavedBackground() {
        val p = mapOf("spotifyLiveBlur" to "true", "coverPhotoBackground" to "true", "backdropVersion" to "3")
        val spotify = p + playerLayoutPreset(PlayerLayout.Spotify)
        assertEquals(PlayerBackdropMode(false, false, true), playerBackdropMode(spotify))
        assertEquals(PlayerBackdropMode(true, false), playerBackdropMode(spotify + ("fullCoverBackground" to "true")))
        assertEquals(PlayerBackdropMode(false, true), playerBackdropMode(spotify + ("spotifyLiveBlur" to "false")))
        assertEquals(PlayerBackdropMode(false, true), playerBackdropMode(p + playerLayoutPreset(PlayerLayout.Unique)))
    }

    @Test fun pulseMigrationKeepsTheOldStylesSavedDockAndViewWithoutChangingTheOtherChoice() {
        val prefs = mapOf("interfaceStyle" to "Expressive", "playerLayout" to "Spotify", "dockLayout" to "Unified",
            "uniqueDockLayout" to "Split", "expressivePlaylistView" to "List", "uniquePlaylistView" to "Grid")
        assertEquals(mapOf("interfaceStyle" to "Pulse", "pulseDockLayout" to "Unified", "pulsePlaylistView" to "List"),
            migratePulsePreferences(prefs))
        val unique = prefs + mapOf("interfaceStyle" to "Unique", "playerLayout" to "Material expressive", "pulseDockLayout" to "Unified")
        assertEquals(mapOf("interfaceStyle" to "Pulse", "playerLayout" to "Pulse", "pulsePlaylistView" to "Grid"),
            migratePulsePreferences(unique))
        assertEquals(PlayerLayout.Pulse, PlayerLayout.from("Unique"))
        assertEquals(PlayerLayout.Pulse, PlayerLayout.from("Material expressive"))
        assertEquals(InterfaceStyle.Pulse, InterfaceStyle.from("Unique"))
        assertEquals(InterfaceStyle.Pulse, InterfaceStyle.from("Expressive"))
    }
    @Test fun everyPresetCanIndependentlyEnableCoverOrRestoreTheSavedBlur() {
        for(layout in PlayerLayout.entries)for(full in listOf(false,true)) {
            val selection = if (full) PlayerBackground.FullCover else PlayerBackground.Blur
            val p = playerLayoutPreset(layout) + selection.settings(layout) + ("fullScreenCoverArtwork" to "true")
            val mode=playerBackdropMode(p)
            assertEquals(full,mode.fullCover)
            assertEquals(!full,mode.blurredCover)
            assertFalse(mode.fullCover && mode.blurredCover)
        }
    }
    @Test fun migrationPreservesOldFullCoverOnceAndDoesNotReapplyAfterUserChangesIt() {
        val legacy=playerLayoutPreset(PlayerLayout.Expressive)
        val migrated=legacy+migrateBackdropPreferences(legacy)
        assertEquals("true",migrated["fullCoverBackground"])
        for (layout in PlayerLayout.entries.filterNot { it == PlayerLayout.Ember })
            assertTrue(playerBackdropMode(migrated + playerLayoutPreset(layout)).fullCover)
        assertTrue(playerBackdropMode(migrated + playerLayoutPreset(PlayerLayout.Ember)).solid)
        val changed=migrated+mapOf("fullCoverBackground" to "false")
        assertTrue(migrateBackdropPreferences(changed).isEmpty())
        assertFalse(playerBackdropMode(changed).fullCover)
        assertEquals("false",migrateBackdropPreferences(legacy+mapOf("fullCoverBackground" to "false"))["fullCoverBackground"])
        assertEquals("false",migrateBackdropPreferences(emptyMap())["fullCoverBackground"])
    }
    @Test fun expressiveShapesVaryWithoutChangingDuringRecompositionOrLosingMotionLimits() {
        val values=(0..99).map{expressiveShapeVariant(it,123)}
        assertEquals(values,(0..99).map{expressiveShapeVariant(it,123)})
        assertTrue(values.distinct().size>=5)
        assertNotEquals(values,(0..99).map{expressiveShapeVariant(it,456)})
        assertTrue((0..99).all{expressiveShapeVariant(it,456,true) in 0..1})
        assertTrue(playerControlsStyle(playerLayoutPreset(PlayerLayout.Classic)).expressiveButtons)
        assertTrue(playerControlsStyle(PlayerLayout.Expressive).randomShapes)
        assertFalse(playerControlsStyle(mapOf("reducedMotion" to "true")).motion)
    }
    @Test fun lightBrowsingRetainsDistinctCoverColoursAndReadableMutedText() {
        for(expressive in listOf(false,true)) {
            val red=if(expressive)expressiveBrowsingLook(playerLook(Color.Red,listOf(Color.Red)),true)
                else browsingLook(playerLook(Color.Red,listOf(Color.Red)),true)
            val blue=if(expressive)expressiveBrowsingLook(playerLook(Color.Blue,listOf(Color.Blue)),true)
                else browsingLook(playerLook(Color.Blue,listOf(Color.Blue)),true)
            assertEquals(Color.Black,red.foreground);assertEquals(Color.Black,blue.foreground)
            val a=contrastSafeArtworkTone(red.accents.first(),red.foreground)
            val b=contrastSafeArtworkTone(blue.accents.first(),blue.foreground)
            assertTrue(kotlin.math.abs(a.red-b.red)+kotlin.math.abs(a.blue-b.blue)>.05f)
            for(look in listOf(red,blue))for(sample in look.accents+look.background) {
                val tone=contrastSafeArtworkTone(sample,look.foreground)
                val text=look.foreground.copy(.8f).compositeOver(tone)
                assertTrue((maxOf(tone.luminance(),text.luminance())+.05f)/(minOf(tone.luminance(),text.luminance())+.05f)>=4.5f)
            }
        }
    }
    @Test fun selectedPresetForegroundIsReadableAndDockDefaultsRemainCompatible() {
        assertEquals(DockLayout.Unified,DockLayout.from(null))
        assertEquals(DockLayout.Split,DockLayout.from("Split"))
        for(layout in PlayerLayout.entries)for(full in listOf(false,true))for(color in listOf(Color.Black,Color.White,Color.Red,Color.Blue)) {
            val look=playerPresetLook(playerLook(color),layout,full)
            val tone=contrastSafeArtworkTone(look.background,look.foreground)
            val contrast=(maxOf(tone.luminance(),look.foreground.luminance())+.05f)/(minOf(tone.luminance(),look.foreground.luminance())+.05f)
            assertTrue(contrast>=4.5f)
        }
    }
}
