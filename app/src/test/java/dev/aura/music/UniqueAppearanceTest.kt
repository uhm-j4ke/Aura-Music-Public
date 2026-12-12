package dev.aura.music

import androidx.compose.ui.graphics.*
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Test

class UniqueAppearanceTest {
    @Test fun independentUniqueChoicesRetainPreviousPreferencesAndAllCoverModes() {
        val old=mapOf("interfaceStyle" to "Classic","playerLayout" to "Apple inspired","dockLayout" to "Unified",
            "fullCoverBackground" to "true","backdropVersion" to "3","coverPhotoBackground" to "true","theme" to "Dark")
        val app=old+mapOf("interfaceStyle" to "Unique")
        assertEquals(PlayerLayout.Classic,PlayerLayout.from(app["playerLayout"]))
        assertEquals(DockLayout.Split,effectiveDockLayout(app))
        assertEquals(DockLayout.Unified,effectiveDockLayout(app+mapOf("interfaceStyle" to "Classic")))
        val legacy = app + ("uniqueDockLayout" to "Unified")
        assertEquals(DockLayout.Unified, effectiveDockLayout(legacy + migratePulsePreferences(legacy)))
        assertTrue(playerBackdropMode(app).fullCover)
        val player=old+playerLayoutPreset(PlayerLayout.Unique)
        assertEquals(InterfaceStyle.Classic,InterfaceStyle.from(player["interfaceStyle"]))
        assertEquals("Dark",player["theme"])
        for(full in listOf(false,true)) {
            val p=player+mapOf("fullCoverBackground" to full.toString())
            assertEquals(full,playerBackdropMode(p).fullCover)
            assertEquals(!full,playerBackdropMode(p).blurredCover)
            assertTrue(migrateBackdropPreferences(p).isEmpty())
        }
    }
    @Test fun uniqueThemeAndMutedTextStayReadableWithExtremeArtworkInBothThemes() {
        for(light in listOf(false,true))for(color in listOf(Color.Black,Color.White,Color.Red,Color.Green,Color.Blue)) {
            val look=uniqueBrowsingLook(playerLook(color,listOf(color,color,color)),light)
            assertEquals(if(light)Color.Black else Color.White,look.foreground)
            for(sample in look.accents+look.background) {
                val bg=sample
                val ink=look.foreground.copy(.76f).compositeOver(bg)
                assertTrue("Secondary text must retain contrast",(maxOf(bg.luminance(),ink.luminance())+.05f)/(minOf(bg.luminance(),ink.luminance())+.05f)>=4.5f)
            }
            val full=playerPresetLook(playerLook(color),PlayerLayout.Unique,true,light)
            assertEquals(Color.White,full.foreground)
        }
    }
    @Test fun materialLightBaseIsNeutralLilacAndUniqueKeepsItsWaveAndMotionLimits() {
        val normal=playerPresetLook(playerLook(Color.White),PlayerLayout.Expressive,false)
        assertTrue(normal.background.blue>=normal.background.green)
        assertTrue(normal.background.red>=normal.background.green-.02f)
        assertTrue(playerControlsStyle(playerLayoutPreset(PlayerLayout.Unique)).materialWave)
        assertFalse(playerControlsStyle(playerLayoutPreset(PlayerLayout.Unique)+mapOf("reducedMotion" to "true")).motion)
        assertEquals(InterfaceStyle.Pulse,InterfaceStyle.from(null))
        assertEquals(PlayerLayout.Classic,PlayerLayout.from(null))
    }
    @Test fun songGlassKeepsArtistTextReadableOnWhiteBlackAndColouredCovers() {
        for(ink in listOf(Color.Black,Color.White))for(source in listOf(Color.Black,Color.White,Color.Red,Color.Green,Color.Blue)) {
            val backdrop=coverReadabilityScrim(ink).compositeOver(source)
            for(wash in listOf(Color.Transparent,uniqueSongGlassWash(ink))) {
                val glass=wash.compositeOver(backdrop)
                val text=ink.copy(.8f).compositeOver(glass)
                val contrast=(maxOf(text.luminance(),glass.luminance())+.05f)/(minOf(text.luminance(),glass.luminance())+.05f)
                assertTrue("Artist text on its own cover glass requires 4.5:1",contrast>=4.5f)
            }
        }
    }

}
