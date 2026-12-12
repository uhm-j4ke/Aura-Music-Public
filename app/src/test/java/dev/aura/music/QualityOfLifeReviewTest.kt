package dev.aura.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class QualityOfLifeReviewTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5,
        theme = "android:Theme.Material.NoActionBar.Fullscreen",
        appCompatEnabled = false,
    )

    @Test fun controlsAcrossAppearances() {
        InterfaceStyle.available.forEach { style ->
            paparazzi.snapshot("buttons-${style.name.lowercase()}") {
                ReviewAppearance(style) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HomeBrandHeader({}, {})
                        SearchHeader("Afterglow", "Blend", {}, {}, {}, includeDeviceSearch = true)
                        HorizontalDivider()
                        Text("Playlist", style = MaterialTheme.typography.titleLarge)
                        CollectionActions(onPlay = {}, onShuffle = {}, onPreview = {})
                        Text("Playlist menu", style = MaterialTheme.typography.titleMedium)
                        Surface(Modifier.width(244.dp), shape = auraMenuShape(),
                            color = auraMenuSurface(), contentColor = auraMenuInk(), border = auraMenuBorder()) {
                            Column(Modifier.padding(vertical = 5.dp)) {
                                AuraMenuItem(text = { Text("Queue playlist") }, onClick = {},
                                    leadingIcon = { Icon(Icons.Rounded.QueueMusic, null) })
                                AuraMenuItem(text = { Text("Download playlist") }, onClick = {},
                                    leadingIcon = { Icon(Icons.Rounded.Download, null) })
                                AuraMenuItem(text = { Text("Rename playlist") }, onClick = {},
                                    leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                            }
                        }
                    }
                }
            }
        }
    }

    @Test fun narrowAndLargeTextAcrossAppearances() {
        InterfaceStyle.available.forEach { style ->
            val bounds = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
            paparazzi.snapshot("large-text-${style.name.lowercase()}") {
                ReviewAppearance(style) {
                    val density = LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides Density(density.density, 1.55f)) {
                        Column(Modifier.width(294.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
                            Text("Playlist", style = MaterialTheme.typography.titleLarge)
                            CollectionActions(onPlay = {}, onShuffle = {}, onPreview = {})
                            ChoiceRow(3) {
                                listOf("Play", "Shuffle", "Mix").forEach { label ->
                                    BrowseButton(label, {}, Modifier.weight(1f).onGloballyPositioned {
                                        bounds[label] = it.boundsInRoot()
                                    }, compact = true)
                                }
                            }
                            SearchHeader("", "Blend", {}, {}, {}, includeDeviceSearch = true)
                            AppearanceSettings(SettingsPage.Background, mapOf("interfaceStyle" to style.label,
                                "playerLayout" to "Spotify"), null, {}, {})
                        }
                    }
                }
            }
            assertEquals(3, bounds.size)
            val frames = listOf("Play", "Shuffle", "Mix").map(bounds::getValue)
            assertTrue(frames.zipWithNext().all { (a, b) -> a.right < b.left && kotlin.math.abs(a.center.y - b.center.y) < 2f })
        }
    }

    @Test fun libraryTabsAndUsernameAcrossAppearances() {
        InterfaceStyle.available.forEach { style ->
            paparazzi.snapshot("library-${style.name.lowercase()}") {
                ReviewAppearance(style) {
                    LibraryCollection(
                        cards = listOf(LibraryCard("p", "Night Windows", "12 songs", null)),
                        section = "Playlists", query = "", state = LazyListState(),
                        onSection = {}, onQuery = {}, onOpen = {}, onAdd = {}, onDownloads = {}, onSmartPlaylists = {},
                        accountName = "Aria Shaw", onSettings = {}, onAccount = {},
                    )
                }
            }
        }
    }

    @Test fun gradientAndBlurUseDifferentImageContent() {
        val art = createBitmap(192, 192).apply {
            eraseColor(0xff2b225d.toInt())
            val canvas = android.graphics.Canvas(this)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.color = 0xffff9a56.toInt()
            canvas.drawCircle(126f, 67f, 46f, paint)
            paint.color = 0xff49baa2.toInt()
            canvas.drawRect(28f, 112f, 178f, 156f, paint)
        }
        val softCover = softenCover(art, radius = 4)
        assertTrue(android.graphics.Color.red(softCover.getPixel(126, 67)) >
            android.graphics.Color.red(softCover.getPixel(55, 67)) + 90)
        paparazzi.snapshot("cover-background-comparison") {
            ReviewAppearance(InterfaceStyle.Pulse) {
                val look = playerLook(Color(0xff2b225d), listOf(Color(0xff2b225d), Color(0xffff9a56), Color(0xff49baa2)))
                CompositionLocalProvider(LocalSoftenedArtworkPreview provides { softCover }) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Colour gradient")
                        Box(Modifier.fillMaxWidth().height(204.dp)) { ArtworkBackdrop(look, moving = false) }
                        Text("Blurred cover")
                        Box(Modifier.fillMaxWidth().height(204.dp)) { PlayerSoftCover("preview:cover", Color.White) }
                    }
                }
            }
        }
        softCover.recycle()
        art.recycle()
    }

    @Test fun usernameAndArtworkKeysStayBoundToTheirInputs() {
        assertEquals("Aria Shaw", auraUsername(" Aria\n Shaw "))
        assertEquals(24, auraUsername("🌿".repeat(30)).codePointCount(0, 48))
        assertEquals("Aria is on Aura!", AuraProfile("Aria").shareCredit)
        assertNull(AuraProfile().shareCredit)
        assertNull(profilePhotoFile(paparazzi.context, "../picture.jpg"))
        val signed = "https://lh3.googleusercontent.com/one=w160?signature=keep"
        assertEquals(listOf(signed), shareArtworkCandidates(signed))
        assertEquals(listOf("https://lh3.googleusercontent.com/one=w1280", "https://lh3.googleusercontent.com/one=w160"),
            shareArtworkCandidates("https://lh3.googleusercontent.com/one=w160"))
        assertEquals(14f, buttonLabelSize(14f, 11f, 100, 80))
        assertEquals(11f, buttonLabelSize(14f, 11f, 40, 100))
    }

    @Composable
    private fun ReviewAppearance(style: InterfaceStyle, content: @Composable () -> Unit) {
        val pulse = style == InterfaceStyle.Pulse
        val classic = style == InterfaceStyle.Classic
        val ember = style == InterfaceStyle.Ember
        val spotify = style == InterfaceStyle.Spotify
        val light = !spotify && !ember
        val look = appInterfaceLook(style, null, light, false)
        MaterialTheme(colorScheme = when (style) {
            InterfaceStyle.Pulse -> pulseColorScheme(look)
            InterfaceStyle.Spotify -> spotifyColorScheme(look)
            InterfaceStyle.Ember -> emberColorScheme(look)
            else -> browsingColorScheme(look)
        }) {
            CompositionLocalProvider(
                LocalPulseInterface provides pulse, LocalClassicInterface provides classic,
                LocalSpotifyStyle provides spotify, LocalUniqueInterface provides (!classic && !ember),
                LocalExpressiveInterface provides (!classic && !ember), LocalContentColor provides look.foreground,
                LocalEmberInterface provides ember, LocalNeutralSettingsControls provides spotify,
                LocalInterfaceMotion provides false,
                LocalAuraProfile provides AuraProfile("Aria Shaw", "preview:profile"),
                LocalArtworkPreview provides { key, modifier ->
                    Box(modifier.background(if (key == "preview:profile") Color(0xff9758bc) else Color(0xff675783)),
                        contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Text(if (key == "preview:profile") "A" else "♪", color = Color.White)
                    }
                },
            ) { Box(Modifier.fillMaxSize().background(look.background)) { content() } }
        }
    }
}
