package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.portableLibrarySettings
import dev.aura.music.provider.ArtistProfile
import dev.aura.music.ui.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class InterfaceAuditScreenshots {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun artistHasADistinctHeroInEachInterface() {
        val art = androidx.core.graphics.createBitmap(385, 385).apply {
            val canvas = android.graphics.Canvas(this)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.shader = android.graphics.LinearGradient(0f, 0f, 385f, 355f,
                0xffd8a072.toInt(), 0xff443462.toInt(), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawPaint(paint)
            paint.shader = null
            paint.color = 0xffefb57d.toInt()
            canvas.drawCircle(278f, 80f, 91f, paint)
            paint.color = 0xff23263d.toInt()
            canvas.drawOval(101f, 196f, 315f, 460f, paint)
            paint.color = 0xffa65f50.toInt()
            canvas.drawOval(148f, 71f, 255f, 218f, paint)
            paint.color = 0xff292033.toInt()
            canvas.drawOval(136f, 47f, 255f, 129f, paint)
        }
        val blur = softenCover(android.graphics.Bitmap.createScaledBitmap(art, 192, 192, true), radius = 4)
        val artist = ArtistProfile("fixture-artist", "Mira Cole",
            "fixture-artist-art", "Artist biography", "24K monthly listeners", emptyList())
        for (style in InterfaceStyle.available) {
            val look = appInterfaceLook(style, null, style != InterfaceStyle.Spotify, false)
            paparazzi.snapshot("artist-${style.label.lowercase()}") {
                val spotify = style == InterfaceStyle.Spotify
                val pulse = style == InterfaceStyle.Pulse
                MaterialTheme(colorScheme = when {
                    spotify -> spotifyColorScheme(look)
                    pulse -> pulseColorScheme(look)
                    else -> browsingColorScheme(look)
                }) {
                    CompositionLocalProvider(
                        LocalContentColor provides look.foreground,
                        LocalClassicInterface provides (style == InterfaceStyle.Classic),
                        LocalPulseInterface provides pulse,
                        LocalSpotifyStyle provides spotify,
                        LocalArtworkPreview provides { _, bounds ->
                            androidx.compose.foundation.Image(
                                art.asImageBitmap(), null, bounds,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            )
                        },
                        LocalSoftenedArtworkPreview provides { blur },
                    ) {
                        Column(Modifier.fillMaxSize().background(look.background)) {
                            ArtistPageHero(artist, canPlay = true, following = true, onBack = {}, onPlay = {}, onFollow = {})
                            Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Heading("Popular")
                                SongRow(dev.aura.music.data.Track("sample", "Afterglow", "Mira Cole"))
                                SongRow(dev.aura.music.data.Track("sample2", "Night Windows", "Mira Cole"))
                            }
                        }
                    }
                }
            }
        }
        blur.recycle()
        art.recycle()
    }

    @Test fun eachInterfaceRemembersItsBackgroundWithExistingPlayerSettings() {
        val prefs = mapOf(
            appBackgroundKey(InterfaceStyle.Classic) to AppBackground.Solid.name,
            appBackgroundKey(InterfaceStyle.Pulse) to AppBackground.ArtworkBlur.name,
            appBackgroundKey(InterfaceStyle.Spotify) to AppBackground.Solid.name,
            "spotifyLiveBlur" to "true",
            "playerLayout" to "Spotify",
        )
        assertEquals(AppBackground.Solid, appBackground(prefs, InterfaceStyle.Classic))
        assertEquals(AppBackground.ArtworkBlur, appBackground(prefs, InterfaceStyle.Pulse))
        assertEquals(AppBackground.Solid, appBackground(prefs, InterfaceStyle.Spotify))
        assertTrue(playerBackdropMode(prefs).spotifyLiveBlur)
        assertEquals(AppBackground.ArtworkBlur,
            appBackground(prefs - appBackgroundKey(InterfaceStyle.Spotify), InterfaceStyle.Spotify))
        assertEquals(prefs, portableLibrarySettings(prefs))
    }

    @Test fun recentsAreAPageInTheHomeTabHistory() {
        val tabs = TabHistory()
        tabs.open("Home", HOME_RECENT_ROUTE)
        val recent = tabs.page
        assertEquals(HOME_RECENT_ROUTE, recent.route)
        assertNull(tabs.previousPage?.route)
        tabs.select("Library")
        tabs.select("Home")
        assertEquals(recent, tabs.page)
        assertTrue(recent in tabs.reset("Home"))
        assertNull(tabs.page.route)
    }

    @Test fun motionOverrideAppliesToEveryPlayerAndSurvivesBackup() {
        assertEquals(MotionStyle.MatchAppearance, MotionStyle.from("unsupported"))
        for (layout in PlayerLayout.entries) {
            val default = layout.motionProfile()
            assertEquals(default, MotionStyle.MatchAppearance.resolve(default))
            assertEquals(AuraMotion.Pulse, MotionStyle.Springy.resolve(default))
            assertEquals(AuraMotion.Classic, MotionStyle.Smooth.resolve(default))
            assertEquals(AuraMotion.Spotify, MotionStyle.Quick.resolve(default))
        }
        assertEquals(MotionStyle.Smooth, MotionStyle.from("Uniform"))
        val prefs = mapOf(MOTION_STYLE to MotionStyle.Smooth.name,
            STAGGERED_ENTRANCES to "false", SCROLL_STAGGERED_ENTRANCES to "true")
        assertEquals(prefs, portableLibrarySettings(prefs))
        assertEquals(prefs, portableLibrarySettings(prefs + (MOTION_STYLE to "Uniform")))
    }

    @Test fun shuffleWeaveStaysInsideItsButton() {
        val width = 112
        val image = ImageBitmap(width, width)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(48f, 48f)) {
            translate(32f, 32f) { drawShuffleWeave(.45f, Color.White, 24f, AuraMotion.Pulse) }
        }
        val pixels = IntArray(width * width)
        image.readPixels(pixels)
        val painted = pixels.indices.filter { Color(pixels[it]).alpha > .6f }
        assertTrue(painted.any { it / width < 56 })
        assertTrue(painted.any { it / width > 56 })
        assertTrue(painted.all { it % width in 32..79 && it / width in 32..79 })
    }
}
