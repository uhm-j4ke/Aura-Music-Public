package dev.aura.music

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import dev.aura.music.data.Playlist
import dev.aura.music.data.Track
import dev.aura.music.importing.LyricsParser
import dev.aura.music.ui.*
import org.junit.Rule
import org.junit.Test

/** Offline fixtures for native Compose design review. Never included in the app catalogue. */
class DesignReviewScreenshots {
    @get:Rule
    val paparazzi =
        Paparazzi(
            deviceConfig =
                DeviceConfig(
                    screenWidth = 1440,
                    screenHeight = 3088,
                    xdpi = 560,
                    ydpi = 560,
                    density = Density.create(560),
                    softButtons = false,
                ),
            theme = "android:Theme.Material.NoActionBar.Fullscreen",
            appCompatEnabled = false,
            useDeviceResolution = true,
        )
    private val track =
        Track("preview-1", "Amber Skies", "Mira Cole", "Sunroom", 245000, "preview:sunset")
    private val next =
        listOf(
            QueueEntry(
                "two",
                Track("preview-2", "Everything In Bloom", "Nova Lane", artwork = "preview:blue"),
            ),
            QueueEntry(
                "three",
                Track("preview-3", "Slow Motion", "The North Coast", artwork = "preview:green"),
            ),
            QueueEntry(
                "four",
                Track("preview-4", "Weightless", "Mira Cole", artwork = "preview:cream"),
            ),
            QueueEntry(
                "five",
                Track("preview-5", "Another Morning", "Fable", artwork = "preview:pink"),
            ),
        )

    @Composable
    private fun FixtureArtwork(url: String?, modifier: Modifier) {
        val name = url.orEmpty().substringAfter(':')
        val colors =
            when (name) {
                "blue" -> listOf(Color(0xFF183943), Color(0xFF88B2BB))
                "green" -> listOf(Color(0xFF253C36), Color(0xFF83956F))
                "cream" -> listOf(Color(0xFFE8E3D8), Color(0xFFCAB99A))
                "pink" -> listOf(Color(0xFF83495B), Color(0xFFE5B5B3))
                else -> listOf(Color(0xFF51292D), Color(0xFFB56B48), Color(0xFFE1AF71))
            }
        BoxWithConstraints(modifier.background(Brush.verticalGradient(colors))) {
            val labelSize = (maxWidth.value * .045f).sp
            val coverPadding = maxWidth * .05f
            Canvas(Modifier.fillMaxSize()) {
                val cream = name == "cream"
                drawCircle(
                    if (cream) Color(0xFF867B69) else Color(0xFFF2C991).copy(.85f),
                    radius = size.width * .22f,
                    center = Offset(size.width * .67f, size.height * .33f),
                )
                val path =
                    Path().apply {
                        moveTo(0f, size.height * .72f)
                        cubicTo(
                            size.width * .25f,
                            size.height * .40f,
                            size.width * .55f,
                            size.height * .95f,
                            size.width,
                            size.height * .62f,
                        )
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                drawPath(path, if (cream) Color(0xFFB3AA97) else colors.first().copy(.65f))
                val second =
                    Path().apply {
                        moveTo(0f, size.height * .87f)
                        cubicTo(
                            size.width * .3f,
                            size.height * .75f,
                            size.width * .75f,
                            size.height * .9f,
                            size.width,
                            size.height * .72f,
                        )
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    }
                drawPath(second, colors.first().copy(.55f))
            }
            Text(
                if (name == "sunset") "SUNROOM" else name.uppercase(),
                fontSize = labelSize,
                letterSpacing = (labelSize.value * .16f).sp,
                fontWeight = FontWeight.Bold,
                color = if (name == "cream") Color.Black.copy(.75f) else Color.White.copy(.8f),
                modifier = Modifier.align(Alignment.BottomStart).padding(coverPadding),
            )
        }
    }

    @Composable
    private fun Theme(light: Boolean, content: @Composable () -> Unit) {
        MaterialTheme(
            colorScheme =
                if (light)
                    lightColorScheme(
                        primary = Color.Black,
                        onPrimary = Color.White,
                        background = Color(0xFFFAFAFA),
                        surface = Color.White,
                        onSurface = Color.Black,
                        onBackground = Color.Black,
                    )
                else
                    darkColorScheme(
                        primary = Color.White,
                        onPrimary = Color.Black,
                        background = Color(0xFF0B0B0C),
                        surface = Color(0xFF171719),
                        onSurface = Color.White,
                        onBackground = Color.White,
                    )
        ) {
            CompositionLocalProvider(
                LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                LocalArtworkPreview provides { url, modifier -> FixtureArtwork(url, modifier) },
            ) {
                content()
            }
        }
    }

    @Composable
    private fun SystemFrame(dark: Boolean, content: @Composable () -> Unit) {
        val c = if (dark) Color.White else Color.Black
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(28.dp).padding(horizontal = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("9:41", fontSize = 12.sp, color = c, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(
                        Icons.Rounded.SignalCellularAlt,
                        null,
                        tint = c,
                        modifier = Modifier.size(13.dp),
                    )
                    Icon(Icons.Rounded.Wifi, null, tint = c, modifier = Modifier.size(13.dp))
                    Icon(Icons.Rounded.BatteryFull, null, tint = c, modifier = Modifier.size(14.dp))
                }
            }
            Box(Modifier.weight(1f)) { content() }
            Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.width(110.dp)
                        .height(4.dp)
                        .background(c.copy(.7f), RoundedCornerShape(10.dp))
                )
            }
        }
    }

    private val cards =
        listOf(
            LibraryCard("likes", "Liked Songs", "128 songs", "preview:pink", true),
            LibraryCard("late", "Late Night Drive", "42 songs", "preview:blue"),
            LibraryCard("imported", "Sunday Slowdown", "56 songs", "preview:sunset"),
            LibraryCard("morning", "Morning Light", "24 songs", "preview:cream"),
            LibraryCard("green", "Open Spaces", "38 songs", "preview:green"),
            LibraryCard("pink", "On Repeat", "19 songs", "preview:pink"),
        )

    @Test fun libraryLight() {paparazzi.snapshot("01-library-light") {
        ExpressiveFrame(light=true,selected="Library",expressive=false) {
            LibraryCollection(cards,"Playlists","",onSection={},onQuery={},onOpen={},onAdd={})
        }
    }}
    @Test fun libraryDark() {paparazzi.snapshot("02-library-dark") {
        ExpressiveFrame(selected="Library",expressive=false) {
            LibraryCollection(cards,"Playlists","",onSection={},onQuery={},onOpen={},onAdd={})
        }
    }}

    @Composable
    private fun PreviewNavigation() {
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.background,
            tonalElevation = 0.dp,
        ) {
            listOf(
                    "Home" to Icons.Rounded.Home,
                    "Search" to Icons.Rounded.Search,
                    "Library" to Icons.Rounded.LibraryMusic,
                )
                .forEach { (name, icon) ->
                    NavigationBarItem(
                        selected = name == "Library",
                        onClick = {},
                        icon = { Icon(icon, name) },
                        label = { Text(name) },
                        colors =
                            NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent),
                    )
                }
        }
    }

    @Test
    fun playerWarm() {
        paparazzi.snapshot("03-player-s23-ultra") {
            Theme(false) {
                Box(Modifier.fillMaxSize().background(Color(0xFF3D2928))) {
                    SystemFrame(true) {
                        PlayerMainScreen(
                            PlayerViewState(
                                track,
                                playing = true,
                                position = 83000,
                                duration = 245000,
                                liked = true,
                                shuffle = true,
                                repeat = 2,
                            ),
                            playerLook(Color(0xFF3D2928)),
                            PlayerActions(),
                            motion = false,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun playerWhite() {
        paparazzi.snapshot("04-player-bright-cover") {
            val whiteBitmap =
                android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
                    .apply { eraseColor(android.graphics.Color.WHITE) }
            org.junit.Assert.assertEquals(
                "White artwork must keep black player text",
                Color.Black,
                playerLook(artworkBackground(whiteBitmap)).foreground,
            )
            whiteBitmap.recycle()
            Theme(true) {
                Box(Modifier.fillMaxSize().background(Color(0xFFE9E5DC))) {
                    SystemFrame(false) {
                        PlayerMainScreen(
                            PlayerViewState(
                                track.copy(artwork = "preview:cream"),
                                playing = true,
                                position = 83000,
                                duration = 245000,
                                liked = true,
                                shuffle = true,
                                repeat = 1,
                            ),
                            playerLook(Color(0xFFE9E5DC)),
                            PlayerActions(),
                            motion = false,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun upcoming() {
        paparazzi.snapshot("05-upcoming-tracks") {
            Theme(false) {
                Box(Modifier.fillMaxSize().background(Color(0xFF252A2E))) {
                    SystemFrame(true) {
                        Column(Modifier.padding(horizontal = 24.dp)) {
                            Row(
                                Modifier.fillMaxWidth().height(56.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowDown, null)
                                Text(
                                    "Amber Skies",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f).padding(start = 20.dp),
                                )
                                Icon(Icons.Rounded.Timer, null)
                            }
                            UpcomingQueuePanel(
                                QueueEntry("one", track),
                                next,
                                true,
                                2,
                                {},
                                {},
                                {},
                                {},
                                { _, _ -> },
                                { _, _ -> },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun sleepTimer() {
        paparazzi.snapshot("06-sleep-timer") {
            Theme(false) {
                Box(Modifier.fillMaxSize().background(Color(0xFF3D2928))) {
                    SystemFrame(true) {
                        Box(Modifier.fillMaxSize()) {
                            PlayerMainScreen(
                                PlayerViewState(
                                    track,
                                    playing = true,
                                    position = 83000,
                                    duration = 245000,
                                    sleepUntil = 1,
                                ),
                                playerLook(Color(0xFF3D2928)),
                                PlayerActions(),
                                false,
                            )
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(.5f)))
                            Surface(
                                Modifier.align(Alignment.BottomCenter),
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                color = Color(0xFF252224),
                            ) {
                                Column {
                                    Box(
                                        Modifier.fillMaxWidth().height(26.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            Modifier.size(32.dp, 4.dp)
                                                .background(
                                                    Color.White.copy(.25f),
                                                    RoundedCornerShape(4.dp),
                                                )
                                        )
                                    }
                                    SleepTimerPanel(30) {}
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun spotifyLinkImportHelp() {
        paparazzi.snapshot("07-spotify-link-import-help") {
            Theme(true) {
                Surface {
                    SystemFrame(false) {
                        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Import playlist", style = MaterialTheme.typography.headlineSmall)
                            SpotifyLinkHelp()
                            Button(onClick = {}) { Text("Choose file") }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun LyricsFixture(light: Boolean) {
        val foreground = if (light) Color.Black else Color.White
        val background = if (light) Color(0xFFE7E4DD) else Color(0xFF342B3E)
        val lines =
            LyricsParser.parse(
                "[00:10.00]The city falls into a hush\n[00:15.00]We leave the daylight far behind\n[00:20.00]<00:20.00>Hold <00:20.80>on <00:21.50>to <00:22.00>this <00:22.70>moment\n[00:26.00]Let every colour come alive\n[00:32.00]There is a rhythm in the quiet\n[00:38.00]A little light we get to keep"
            )
        Theme(!light) {
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.verticalGradient(listOf(background, background.copy(alpha = 1f)))
                    )
            ) {
                Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 36.dp)) {
                    Text(
                        "Amber Skies",
                        color = foreground,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("Mira Cole", color = foreground.copy(.65f), fontSize = 14.sp)
                    Spacer(Modifier.height(16.dp))
                    AdaptiveLyricsLayout(
                        lyrics = { modifier -> Box(modifier) {
                            LyricsPanel(lines, 22000, "LRCLIB", foreground, true, false)
                        } },
                        timing = { LyricTimingControls(0, foreground, {}, {}, {}) },
                        controls = { Row(Modifier.fillMaxWidth().height(76.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.SkipPrevious, "Previous", tint = foreground)
                            Icon(Icons.Rounded.Pause, "Pause", tint = foreground, modifier = Modifier.size(42.dp))
                            Icon(Icons.Rounded.SkipNext, "Next", tint = foreground)
                        } },
                    )
                }
            }
        }
    }

    @Test
    fun lyricsDark() {
        paparazzi.snapshot("08-lyrics-dark") { LyricsFixture(false) }
    }

    @Test
    fun lyricsLight() {
        paparazzi.snapshot("09-lyrics-light") { LyricsFixture(true) }
    }

    @Test
    fun auraIcon() {
        paparazzi.snapshot("10-aura-icon") {
            Theme(false) {
                val markScale = LAUNCHER_PREVIEW_SCALE
                Column(
                    Modifier.fillMaxSize().background(Color(0xFF111118)).padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "Aura",
                        color = Color.White,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "Halo",
                        color = Color.White.copy(.55f),
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(36.dp))
                    Box(Modifier.size(180.dp).clip(RoundedCornerShape(42.dp))) {
                        Image(
                            painterResource(R.drawable.ic_aura_halo_back),
                            null,
                            Modifier.fillMaxSize(),
                        )
                        Image(
                            painterResource(R.drawable.ic_aura_halo_front),
                            "Aura icon",
                            Modifier.fillMaxSize().graphicsLayer {
                                scaleX = markScale
                                scaleY = markScale
                            },
                        )
                    }
                    Spacer(Modifier.height(32.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        Box(Modifier.size(76.dp).clip(CircleShape)) {
                            Image(
                                painterResource(R.drawable.ic_aura_halo_back),
                                null,
                                Modifier.fillMaxSize(),
                            )
                            Image(
                                painterResource(R.drawable.ic_aura_halo_front),
                                null,
                                Modifier.fillMaxSize().graphicsLayer {
                                    scaleX = markScale
                                    scaleY = markScale
                                },
                            )
                        }
                        Box(
                            Modifier.size(76.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color(0xFFD9E4CD))
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_aura_halo_mono),
                                "Themed icon",
                                tint = Color(0xFF283325),
                                modifier =
                                    Modifier.fillMaxSize().graphicsLayer {
                                        scaleX = markScale
                                        scaleY = markScale
                                    },
                            )
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Text(
                        "Adaptive · Round · Android themed",
                        color = Color.White.copy(.55f),
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }

    @Composable
    private fun HomeDockFixture(light: Boolean, onDockHeight: (Float) -> Unit = {}) {
        val density = LocalDensity.current.density
        val look =
            PlayerLook(
                if (light) Color(0xFFF1E7DE) else Color(0xFF393044),
                if (light) Color.Black else Color.White,
                listOf(Color(0xFFBA6455), Color(0xFF466785), Color(0xFFB5A06E)),
            )
        Theme(light) {
            SystemFrame(!light) {
                Box(Modifier.fillMaxSize()) {
                    ArtworkBackdrop(homeGradientLook(light, 18), false, 1.2f)
                    Column(Modifier.fillMaxSize()) {
                        Column(Modifier.weight(1f).padding(horizontal = 24.dp)) {
                            Text(
                                "aura",
                                fontSize = 44.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 20.dp),
                            )
                            Text(
                                "A little closer to the music.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(.6f),
                            )
                            Spacer(Modifier.height(32.dp))
                            Text(
                                "Continue listening",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(20.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Column {
                                    Artwork("preview:sunset", 150.dp, radius = 20.dp)
                                    Text(
                                        "Amber Skies",
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                    Text("Mira Cole", fontSize = 12.sp)
                                }
                                Column {
                                    Artwork("preview:blue", 150.dp, radius = 20.dp)
                                    Text(
                                        "Everything In Bloom",
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(top = 10.dp),
                                    )
                                    Text("Nova Lane", fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(32.dp))
                            Text(
                                "Your rotation",
                                fontSize = 24.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            next.take(3).forEach { entry ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Artwork(entry.track.artwork, 48.dp)
                                    Column(Modifier.padding(start = 14.dp)) {
                                        Text(entry.track.title, fontWeight = FontWeight.Medium)
                                        Text(
                                            entry.track.artist,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurface.copy(.6f),
                                        )
                                    }
                                }
                            }
                        }
                        FloatingPlaybackDock(
                            track,
                            true,
                            83000,
                            245000,
                            "Home",
                            look,
                            false,
                            {},
                            {},
                            {},
                            {},
                            modifier = Modifier.onSizeChanged { onDockHeight(it.height / density) },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun floatingDockDark() {
        var height = 0f
        paparazzi.snapshot("11-home-dock-dark") { HomeDockFixture(false) { height = it } }
        org.junit.Assert.assertTrue(
            "Dock must leave room for Home content: $height dp",
            height in 100f..200f,
        )
    }

    @Test
    fun floatingDockLight() {
        var height = 0f
        paparazzi.snapshot("12-home-dock-light") { HomeDockFixture(true) { height = it } }
        org.junit.Assert.assertTrue(
            "Dock must leave room for Home content: $height dp",
            height in 100f..200f,
        )
    }

    @Test
    fun artworkMotionPlayer() {
        val look =
            PlayerLook(
                Color(0xFF3B2B37),
                Color.White,
                listOf(Color(0xFFAA4E57), Color(0xFF476B98), Color(0xFFB38E55)),
            )
        paparazzi.snapshot("13-player-colours-lyrics") {
            Theme(false) {
                SystemFrame(true) {
                    Box(Modifier.fillMaxSize()) {
                        ArtworkBackdrop(look, false, 1.4f)
                        PlayerMainScreen(
                            PlayerViewState(
                                track,
                                playing = true,
                                position = 83000,
                                duration = 245000,
                                currentLyric = "Hold on to this moment",
                            ),
                            look,
                            PlayerActions(),
                            motion = false,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun queueLastEntry() {
        val entries =
            (0..79).map {
                QueueEntry("long-$it", track.copy(id = "long-$it", title = "Queued song ${it+1}"))
            }
        val scroll = LazyListState(firstVisibleItemIndex = 81)
        paparazzi.snapshot("14-queue-last-entry") {
            Theme(false) {
                Surface {
                    SystemFrame(true) {
                        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
                            UpcomingQueuePanel(
                                QueueEntry("playing", track),
                                entries,
                                false,
                                0,
                                {},
                                {},
                                {},
                                {},
                                { _, _ -> },
                                { _, _ -> },
                                listState = scroll,
                            )
                        }
                    }
                }
            }
        }
        org.junit.Assert.assertTrue(
            "Last queued song must be reachable",
            scroll.layoutInfo.visibleItemsInfo.any { it.key == "long-79" },
        )
    }

    @Test
    fun settingsGroups() = paparazzi.snapshot("15-settings-groups") {
        Theme(false) {
            SystemFrame(true) {
                SettingsWindow(SettingsPage.Home, track.artwork, light = false, motion = false, onBack = {}) {
                    SettingsHub {}
                }
            }
        }
    }

    private fun landscape() {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig(screenWidth = 1440, screenHeight = 3088,
            xdpi = 560, ydpi = 560, density = Density.create(560), softButtons = false,
            orientation = com.android.resources.ScreenOrientation.LANDSCAPE))
    }

    @Test fun landscapePlayer() {
        landscape()
        paparazzi.snapshot("17-landscape-player") {
            Theme(false) {
                Box(Modifier.fillMaxSize()) {
                    ArtworkBackdrop(PlayerLook(Color(0xFF39242B), Color.White,
                        listOf(Color(0xFFDF8356),Color(0xFF822B46),Color(0xFFAB7445))), false)
                    PlayerMainScreen(PlayerViewState(track, playing = true, position = 83000, duration = 245000),
                        playerLook(Color(0xFF39242B)), PlayerActions(), motion = false)
                }
            }
        }
    }

    @Test fun collectionFinalRowRemainsInFullHeightViewport() {
        val scroll = LazyListState(firstVisibleItemIndex = 200)
        paparazzi.snapshot("18-collection-final-row") {
            Theme(false) { Surface { Column(Modifier.fillMaxSize()) {
                Text("Long playlist · 200 tracks", fontSize = 24.sp, modifier = Modifier.padding(20.dp))
                Box(Modifier.weight(1f)) { CollectionViewport(scroll) {
                    item { Text("Playlist artwork and controls", Modifier.height(240.dp)) }
                    items(200) { index -> Text("Track ${index+1}", Modifier.fillMaxWidth().height(72.dp).padding(16.dp)) }
                } }
            } } }
        }
        org.junit.Assert.assertTrue(scroll.layoutInfo.visibleItemsInfo.any { it.index == 200 })
        org.junit.Assert.assertTrue("Collection viewport collapsed", scroll.layoutInfo.viewportSize.height > 1000)
    }

    @Test fun cachedPhotoBackdropSoftensEdgesAndKeepsControlsCrisp() {
        val original = android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888)
        for (y in 0 until 96) for (x in 0 until 96) original.setPixel(x,y,
            if (x < 48) android.graphics.Color.rgb(240,100,35) else android.graphics.Color.rgb(80,30,170))
        val blurred = softenCover(original)
        org.junit.Assert.assertNotEquals(original.getPixel(47,48), blurred.getPixel(47,48))
        paparazzi.snapshot("19-cover-photo-blur") { Theme(false) {
            Box(Modifier.fillMaxSize()) {
                SoftenedPhotoLayer(blurred, Color.White)
                PlayerMainScreen(PlayerViewState(track, position = 83000, duration = 245000,
                    currentLyric = "Hold on to this moment"), playerLook(Color(0xFF30242B)), PlayerActions(), motion = false)
            }
        } }
    }

    @Test fun landscapeLyrics() {
        landscape()
        paparazzi.snapshot("20-landscape-lyrics") { LyricsFixture(false) }
    }

    @Test fun landscapeQueueFinalEntry() {
        landscape()
        val scroll = LazyListState(firstVisibleItemIndex = 81)
        paparazzi.snapshot("21-landscape-queue") { Theme(false) { Surface {
            Box(Modifier.fillMaxSize().padding(16.dp)) {
                UpcomingQueuePanel(QueueEntry("now",track),
                    (0..79).map { QueueEntry("land-$it",track.copy(title="Queued song ${it+1}")) },
                    true, 0, {}, {}, {}, {}, { _, _ -> }, { _, _ -> }, listState = scroll)
            }
        } } }
        org.junit.Assert.assertTrue(scroll.layoutInfo.visibleItemsInfo.any { it.key == "land-79" })
    }

    @Test fun landscapeTimerLastControlsCanScrollIntoView() {
        landscape()
        val scroll = androidx.compose.foundation.ScrollState(Int.MAX_VALUE)
        paparazzi.snapshot("22-landscape-timer") { Theme(false) { Surface { Box(Modifier.fillMaxSize()) {
            SleepTimerPanel(30, scroll) {}
        } } } }
        org.junit.Assert.assertTrue("Timer must scroll in landscape", scroll.maxValue > 0)
        org.junit.Assert.assertEquals(scroll.maxValue, scroll.value)
    }

    @Composable private fun FullCoverFixture(light: Boolean, expressive: Boolean = false) {
        val ink = if (light) Color.Black else Color.White
        val shroud = if (light) ClassicShroud.White else ClassicShroud.Black
        val shown = if (light) track.copy(artwork = "preview:cream") else track
        CompositionLocalProvider(LocalPlayerControlsStyle provides PlayerControlsStyle(expressive, expressive, classicShroud = shroud)) {
            Box(Modifier.fillMaxSize()) {
                FullScreenCoverBackdrop(shown.artwork, ink, shroud)
                PlayerMainScreen(PlayerViewState(shown, playing = true, position = 83000, duration = 245000,
                    currentLyric = "Hold on to this moment"),
                    PlayerLook(if (light) Color(0xFFE8E3D8) else Color(0xFF39242B), ink), PlayerActions(),
                    motion = false, fullScreenCover = true)
            }
        }
    }

    @Test fun fullScreenCoverReplacesSquareAndLowersPortraitControls() {
        var covers = 0
        var backgroundSize = androidx.compose.ui.unit.IntSize.Zero
        paparazzi.snapshot("23-full-screen-cover") { Theme(false) {
            CompositionLocalProvider(LocalArtworkPreview provides { url, modifier ->
                covers++
                FixtureArtwork(url, modifier.onSizeChanged { backgroundSize = it })
            }) { FullCoverFixture(false) }
        } }
        org.junit.Assert.assertEquals("Only the background cover should render", 1, covers)
        org.junit.Assert.assertEquals(1440, backgroundSize.width)
        org.junit.Assert.assertEquals(3088, backgroundSize.height)
    }

    @Test fun fullScreenBrightCoverWithExpressiveControls() {
        paparazzi.snapshot("24-full-screen-cover-light-expressive") { Theme(true) { FullCoverFixture(true, true) } }
    }

    @Test fun fullScreenLandscapeCoverWithExpressiveControls() {
        landscape()
        paparazzi.snapshot("25-full-screen-cover-landscape") { Theme(false) { FullCoverFixture(false, true) } }
    }

    @Test fun expressiveMiniPlayerAndMaterialWave() {
        paparazzi.snapshot("26-expressive-mini-player") { Theme(false) {
            Box(Modifier.fillMaxSize().background(Color(0xFF19151D)), contentAlignment = Alignment.BottomCenter) {
                FloatingPlaybackDock(track, false, 83000, 245000, "Home", playerLook(Color(0xFF39242B)),
                    false, {}, {}, {}, {}, controlsStyle = PlayerControlsStyle(true,true))
            }
        } }
    }

    @Test fun materialSliderWithNormalPlayer() {
        paparazzi.snapshot("27-material-expressive-slider") { Theme(false) {
            CompositionLocalProvider(LocalPlayerControlsStyle provides PlayerControlsStyle(true,true)) {
                Box(Modifier.fillMaxSize()) {
                    ArtworkBackdrop(playerLook(Color(0xFF39242B)), false)
                    PlayerMainScreen(PlayerViewState(track, playing = true, position = 83000, duration = 245000,
                        currentLyric = "Hold on to this moment"), playerLook(Color(0xFF39242B)), PlayerActions(), motion = false)
                }
            }
        } }
    }

    @Composable private fun LayoutFixture(layout: PlayerLayout, cover: Boolean = false, shroud: ClassicShroud = ClassicShroud.White) {
        val fullCover = cover || layout == PlayerLayout.Expressive
        val originalLook = PlayerLook(Color(0xFF262033), Color.White, listOf(Color(0xFF715788), Color(0xFF436B76), Color(0xFF815D79)))
        val look = if (layout == PlayerLayout.Classic) shroud.look(originalLook) else originalLook
        CompositionLocalProvider(LocalPlayerControlsStyle provides playerControlsStyle(layout, false, shroud)) {
            Box(Modifier.fillMaxSize()) {
                ArtworkBackdrop(look, false, artwork = track.artwork, fullScreenCover = fullCover,
                    classicShroud = shroud.takeIf { layout == PlayerLayout.Classic })
                PlayerMainScreen(PlayerViewState(track,true,position=83000,duration=245000,currentLyric="Hold on to this moment"),
                    look,PlayerActions(),motion=false,fullScreenCover=fullCover)
            }
        }
    }
    @Test fun expressiveLayoutPortrait() {paparazzi.snapshot("28-expressive-layout") {Theme(false){LayoutFixture(PlayerLayout.Expressive)}}}
    @Test fun appleLayoutPortrait() {paparazzi.snapshot("29-apple-layout") {Theme(false){LayoutFixture(PlayerLayout.Classic, shroud = ClassicShroud.Black)}}}
    @Test fun originalLandscapeCompact() {landscape();paparazzi.snapshot("30-original-landscape") {Theme(false){LayoutFixture(PlayerLayout.Classic)}}}
    @Test fun expressiveLandscapeCompact() {landscape();paparazzi.snapshot("31-expressive-landscape") {Theme(false){LayoutFixture(PlayerLayout.Expressive)}}}
    @Test fun appleLandscapeCompact() {landscape();paparazzi.snapshot("32-apple-landscape") {Theme(false){LayoutFixture(PlayerLayout.Classic, shroud = ClassicShroud.Black)}}}
    @Test fun expressiveFullCoverLandscape() {landscape();paparazzi.snapshot("33-expressive-cover-landscape") {Theme(false){LayoutFixture(PlayerLayout.Expressive,true)}}}
    @Test fun appleFullCoverPortrait() {paparazzi.snapshot("34-apple-full-cover") {Theme(false){LayoutFixture(PlayerLayout.Classic, true, ClassicShroud.Black)}}}
    @Test fun artistDescriptionAndMetric() {paparazzi.snapshot("35-artist-profile") {Theme(false){
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().padding(24.dp)) {item {
            ArtistProfileHeader(dev.aura.music.provider.ArtistProfile("fixture","Mira Cole","preview:sunset",
                "Original artist-profile design fixture. This biography and metric are fictional preview data, never installed catalogue content.",
                "1.2M monthly listeners",emptyList(),"Preview fixture"))
        };items(5){i->EntityRow(dev.aura.music.provider.CatalogueItem("album-$i","Studio album ${i+1}","Album · Preview","preview:blue","Albums")) {}}}
    }}}
    @Test fun downloadsProgressAndFailures() {paparazzi.snapshot("36-downloads") {Theme(false){
        DownloadsList(listOf(dev.aura.music.offline.OfflineState(track.id,"Downloaded",100f,4000000),
            dev.aura.music.offline.OfflineState("preview-2","Downloading",38f,1200000),
            dev.aura.music.offline.OfflineState("preview-3","Failed",12f,300000,"Download interrupted. Check your connection and retry.")),
            listOf(track)+next.map{it.track},{},{},{},{},{},{})
    }}}
    @Test fun boundedLandscapeTimerDialog() {
        landscape();val scroll=androidx.compose.foundation.ScrollState(Int.MAX_VALUE)
        paparazzi.snapshot("37-landscape-timer-dialog") {Theme(false){
            LandscapeOptionsFrame("Sleep timer",Color(0xFF262033),Color.White,{}) {SleepTimerPanel(30,scroll){}}
        }}
        org.junit.Assert.assertTrue(scroll.maxValue>0)
        org.junit.Assert.assertEquals(scroll.maxValue,scroll.value)
    }
    @Test fun transparentLibraryAndDockBackdrop() {paparazzi.snapshot("38-glass-interface") {Theme(false){
        Box(Modifier.fillMaxSize()) {
            ArtworkBackdrop(PlayerLook(Color(0xFF272338),Color.White,listOf(Color(0xFF4F6879),Color(0xFF81556E))),false)
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {LibraryCollection(listOf(LibraryCard("one","Night Drive","32 songs","preview:blue")),
                    "Playlists","",onSection={},onQuery={},onOpen={},onAdd={},onDownloads={})}
                FloatingPlaybackDock(track,true,83000,245000,"Library",playerLook(Color(0xFF302338)),false,{},{},{},{})
            }
        }
    }}}
    @Test fun landscapeDockUsesOneRow() {landscape();paparazzi.snapshot("39-landscape-dock") {Theme(false){
        Box(Modifier.fillMaxSize().background(Color(0xFF272338)),contentAlignment=Alignment.BottomCenter) {
            FloatingPlaybackDock(track,true,83000,245000,"Home",playerLook(Color(0xFF302338)),false,{},{},{},{},
                controlsStyle=playerControlsStyle(PlayerLayout.Expressive, false))
        }
    }}}

    @Test fun expressiveBrightCoverBlackText() {paparazzi.snapshot("41-expressive-light-cover") {Theme(true){
        CompositionLocalProvider(LocalPlayerControlsStyle provides playerControlsStyle(PlayerLayout.Expressive, false)) {
            val look=playerLook(Color(0xFFE8E3D8))
            Box(Modifier.fillMaxSize()) {ArtworkBackdrop(look,false)
                PlayerMainScreen(PlayerViewState(track.copy(artwork="preview:cream"),true,position=83000,duration=245000,
                    currentLyric="Hold on to this moment"),look,PlayerActions(),motion=false)
            }
        }
    }}}
    @Test fun appleBrightCoverBlackText() {paparazzi.snapshot("42-apple-light-cover") {Theme(true){
        CompositionLocalProvider(LocalPlayerControlsStyle provides playerControlsStyle(playerLayoutPreset(PlayerLayout.Classic),false)) {
            val look=playerLook(Color(0xFFE8E3D8))
            Box(Modifier.fillMaxSize()) {ArtworkBackdrop(look,false)
                PlayerMainScreen(PlayerViewState(track.copy(artwork="preview:cream"),true,position=83000,duration=245000,
                    currentLyric="Hold on to this moment"),look,PlayerActions(),motion=false)
            }
        }
    }}}

    @Composable private fun BrowsingContrastFixture(background:Color) {
        val look=browsingLook(playerLook(background))
        MaterialTheme(colorScheme=browsingColorScheme(look)) {
            CompositionLocalProvider(LocalContentColor provides look.foreground) {
                Box(Modifier.fillMaxSize()) {
                    ArtworkBackdrop(look,false)
                    Column(Modifier.fillMaxSize().padding(24.dp)) {
                        Heading("aura","A little closer to the music.")
                        Text("Continue listening",fontSize=25.sp,fontWeight=FontWeight.Bold)
                        Row(Modifier.padding(vertical=18.dp),horizontalArrangement=Arrangement.spacedBy(18.dp)) {
                            next.take(2).forEach {entry->Column(Modifier.weight(1f)) {
                                Artwork(entry.track.artwork,148.dp)
                                Text(entry.track.title,fontWeight=FontWeight.Bold)
                                Text(entry.track.artist,color=Muted)
                            }}
                        }
                        Text("Recommended albums",fontSize=23.sp,fontWeight=FontWeight.Bold)
                        next.forEach {entry->EntityRow(dev.aura.music.provider.CatalogueItem(entry.id,
                            entry.track.title,entry.track.artist,entry.track.artwork,"Songs")){}}
                    }
                }
            }
        }
    }
    @Test fun darkBrowsingOverridesLightThemeText() {paparazzi.snapshot("43-browsing-dark-contrast") {Theme(true){BrowsingContrastFixture(Color(0xFF28243D))}}}
    @Test fun brightBrowsingOverridesDarkThemeText() {paparazzi.snapshot("44-browsing-bright-contrast") {Theme(false){BrowsingContrastFixture(Color(0xFFF2E9CD))}}}
    @Test fun groupedAppearanceSettings() = paparazzi.snapshot("45-grouped-appearance") {
        SettingsPageFixture(SettingsPage.Appearance, mapOf("interfaceStyle" to "Classic"))
    }

    @Test fun backgroundChoicesShowTheEffectiveAppAndPlayerSettings() = paparazzi.snapshot("background-choices") {
        SettingsPageFixture(SettingsPage.Background, mapOf("interfaceStyle" to "Pulse", "playerLayout" to "Spotify",
            SOLID_BLACK_BACKGROUND to "true", "spotifyLiveBlur" to "true"))
    }

    @Test fun launcherIconChoices() = paparazzi.snapshot("launcher-icons") {
        Theme(true) {
            SystemFrame(false) {
                SettingsWindow(SettingsPage.AppIcon, track.artwork, light = true, motion = false, onBack = {}) {
                    LauncherIconChoices(LauncherIcon.Halo) {}
                }
            }
        }
    }

    @Composable
    private fun SettingsPageFixture(page: SettingsPage, preferences: Map<String, String>, liveEffects: Boolean = false) {
        val light = preferences["theme"] == "Light"
        Theme(light) {
            SystemFrame(!light) {
                SettingsWindow(page, track.artwork, light, motion = false, onBack = {},
                    solidBlack = preferences[SOLID_BLACK_BACKGROUND] == "true",
                    neutralControls = preferences["interfaceStyle"] == "Spotify") {
                    CompositionLocalProvider(LocalInterfaceMotion provides liveEffects) {
                        val prefs = if (liveEffects) preferences else preferences + ("reducedMotion" to "true")
                        AppearanceSettings(it, prefs, track, {}, {})
                    }
                }
            }
        }
    }

    @Test fun infiniteQueueControls() {paparazzi.snapshot("46-infinite-queue") {Theme(false){
        Box(Modifier.fillMaxSize().padding(24.dp)) {
            UpcomingQueuePanel(QueueEntry("current",track),next,false,0,{},{},{},{},{_,_->},{_,_->},
                infinite=true,onInfinite={},priorityIds=setOf(next.first().id))
        }
    }}}


    @Composable
    private fun ExpressiveFrame(light:Boolean=false,selected:String="Home",expressive:Boolean=true,lookOverride:PlayerLook?=null,dockLayout:DockLayout=DockLayout.Unified,onDock:(androidx.compose.ui.geometry.Rect)->Unit={},content:@Composable ()->Unit) {
        Theme(light) {
            val look=lookOverride ?: if(expressive)expressiveBrowsingLook(null,light) else playerLook(MaterialTheme.colorScheme.surface)
            MaterialTheme(colorScheme=browsingColorScheme(look)) {
                CompositionLocalProvider(LocalExpressiveInterface provides expressive,LocalInterfaceMotion provides false,
                    LocalContentColor provides look.foreground) {
                    Box(Modifier.fillMaxSize()) {
                        ArtworkBackdrop(look,false)
                        BrowsingDockLayout(Modifier.padding(top=28.dp),dock={dockModifier->
                            FloatingPlaybackDock(track,true,92000,245000,selected,look,false,{},{},{},{},
                                modifier=dockModifier.padding(bottom=20.dp).onGloballyPositioned{onDock(it.boundsInRoot())},layout=dockLayout)
                        }) {content()}
                        SystemFrame(!light) {}
                    }
                }
            }
        }
    }
    private val expressiveRecent get()=listOf(track)+next.map{it.track}
    private val expressiveShelves get()=listOf(dev.aura.music.provider.Shelf("Recommended albums",
        next.map{dev.aura.music.provider.CatalogueItem("album:${it.id}",it.track.title,it.track.artist,it.track.artwork,"Albums")}))
    @Test fun expressiveHomeDark() {paparazzi.snapshot("47-expressive-home-dark") {
        ExpressiveFrame {HomeContent(expressiveRecent,expressiveShelves,"For you",false,null)}
    }}
    @Test fun expressiveHomeLight() {paparazzi.snapshot("48-expressive-home-light") {
        ExpressiveFrame(light=true) {HomeContent(expressiveRecent,expressiveShelves,"For you",false,null)}
    }}
    @Test fun expressiveLibraryWithBackup() {paparazzi.snapshot("49-expressive-library") {
        ExpressiveFrame(selected="Library") {LibraryCollection(listOf(
            LibraryCard(OFFLINE_BACKUP_ID,"Offline Backup","17 complete songs",null))+cards,"Playlists","",
            onSection={},onQuery={},onOpen={},onAdd={},onDownloads={})}
    }}
    @Test fun expressiveBlendSearch() {paparazzi.snapshot("50-expressive-blend-search") {
        ExpressiveFrame(selected="Search") {
            androidx.compose.foundation.lazy.LazyColumn(contentPadding=PaddingValues(24.dp)) {
                item {SearchHeader("mir","Blend",{},{},{})}
                item {SearchSectionHeading("Songs") {};SongRow(track)}
                item {SearchSectionHeading("Artists") {};EntityRow(dev.aura.music.provider.CatalogueItem("fixture-artist","Mira Cole","Artist","preview:pink","Artists")) {}}
                item {SearchSectionHeading("Albums") {};EntityRow(expressiveShelves.first().items.first()) {}}
                item {SearchSectionHeading("Playlists") {};EntityRow(dev.aura.music.provider.CatalogueItem("fixture-playlist","Late Night Drive","Preview creator","preview:blue","Playlists")) {}}
            }
        }
    }}
    @Test fun expressivePlaylistAndRows() {paparazzi.snapshot("51-expressive-playlist") {
        ExpressiveFrame(selected="Library") {
            androidx.compose.foundation.lazy.LazyColumn(contentPadding=PaddingValues(24.dp)) {
                item {Action(Icons.Rounded.ArrowBack,"Back") {};EntityHero("Late Night Drive","5 songs · preview fixture","preview:blue")
                    CollectionActions(onPlay={},onShuffle={}) {Action(Icons.Rounded.Download,"Download") {}}
                }
                items(expressiveRecent.size) {SongRow(expressiveRecent[it],downloaded=it==1)}
            }
        }
    }}
    @Test fun expressiveArtistProfile() {paparazzi.snapshot("52-expressive-artist") {
        ExpressiveFrame {
            androidx.compose.foundation.lazy.LazyColumn(contentPadding=PaddingValues(24.dp)) {
                item {Action(Icons.Rounded.ArrowBack,"Back") {};ArtistProfileHeader(dev.aura.music.provider.ArtistProfile(
                    "fixture-artist","Mira Cole","preview:pink","An original fictional artist used only for offline layout review.",null,emptyList()))}
                item {Heading("Songs")}
                items(expressiveRecent.size) {SongRow(expressiveRecent[it])}
            }
        }
    }}
    @Test fun expressiveOfflineSettings() = paparazzi.snapshot("53-smart-download-settings") {
        Theme(false) {
            SystemFrame(true) {
                SettingsWindow(SettingsPage.Downloads, track.artwork, light = false, motion = false, onBack = {}) {
                    SettingsPanel {
                        SettingToggle("Download on Wi-Fi only", true) {}
                        SmartDownloadControls(mapOf("smartDownloads" to "true", "smartDownloadPlays" to "3"),
                            dev.aura.music.offline.SmartDownloadStatus(enabled = true, usedBytes = 83_000_000), {}, {})
                    }
                }
            }
        }
    }

    @Test fun expressiveClassicSelector() = paparazzi.snapshot("54-interface-selector") {
        SettingsPageFixture(SettingsPage.Interface, mapOf("interfaceStyle" to "Classic"))
    }

    @Test fun expressiveHomeLandscape() {landscape();paparazzi.snapshot("55-expressive-home-landscape") {
        ExpressiveFrame {HomeContent(expressiveRecent,expressiveShelves,"For you",false,null)}
    }}

    private fun overlayFinalRow(wide:Boolean) {
        if(wide)landscape()
        var viewportBottom=0f;var dockTop=Float.MAX_VALUE;var lastBottom=Float.MAX_VALUE
        paparazzi.snapshot(if(wide)"57-overlay-final-row-landscape" else "56-overlay-final-row") {
            Theme(true) {
                BrowsingDockLayout(Modifier.background(MaterialTheme.colorScheme.background),dock={modifier->
                    Box(modifier.fillMaxWidth().height(100.dp).onGloballyPositioned{dockTop=it.boundsInRoot().top}
                        .padding(12.dp).background(Color(0xFFB8CBAE),RoundedCornerShape(24.dp)),contentAlignment=Alignment.Center) {
                        Text("Floating dock")
                    }
                }) {
                    Box(Modifier.fillMaxSize().onGloballyPositioned{viewportBottom=it.boundsInRoot().bottom}) {
                        CollectionViewport(LazyListState(firstVisibleItemIndex=199)) {
                            items(200){index->
                                Text("Track ${index+1}",Modifier.fillMaxWidth().height(48.dp)
                                    .then(if(index==199)Modifier.onGloballyPositioned{lastBottom=it.boundsInRoot().bottom} else Modifier))
                            }
                        }
                    }
                }
            }
        }
        org.junit.Assert.assertTrue("Scroll viewport must extend under the dock",viewportBottom>dockTop+40f)
        org.junit.Assert.assertTrue("Last item must scroll clear of dock controls",lastBottom<=dockTop+1f)
    }
    @Test fun dockOverlaysViewportAndFinalRowStaysReachable()=overlayFinalRow(false)
    @Test fun landscapeDockOverlaysViewportAndFinalRowStaysReachable()=overlayFinalRow(true)

    @Test fun natureListeningCardsAndContentUnderDock() {paparazzi.snapshot("58-nature-history-cards") {
        ExpressiveFrame(light=true) {HomeContent(expressiveRecent,expressiveShelves,"For you",false,null,
            state=LazyListState(firstVisibleItemIndex=1))}
    }}
    @Test fun personalLibraryLight() {paparazzi.snapshot("59-personal-library-light") {
        ExpressiveFrame(light=true,selected="Library",lookOverride=expressiveBrowsingLook(playerLook(Color(0xFFB85145),listOf(Color(0xFFBD684A),Color(0xFF685485))),true)) {
            LibraryCollection(listOf(LibraryCard(OFFLINE_BACKUP_ID,"Offline Backup","17 complete songs",null))+cards,"Playlists","",
                onSection={},onQuery={},onOpen={},onAdd={},onDownloads={},accountName="Alex",onSettings={},onAccount={})
        }
    }}
    @Test fun personalLibraryDark() {paparazzi.snapshot("60-personal-library-dark") {
        ExpressiveFrame(selected="Library") {
            LibraryCollection(listOf(LibraryCard(OFFLINE_BACKUP_ID,"Offline Backup","17 complete songs",null))+cards,"Playlists","",
                onSection={},onQuery={},onOpen={},onAdd={},onDownloads={},accountName="Alex",onSettings={},onAccount={})
        }
    }}
    @Test fun personalLibraryLocalAudio() {paparazzi.snapshot("61-personal-library-local") {
        ExpressiveFrame(light=true,selected="Library") {
            LibraryCollection(cards,"Local audio","",onSection={},onQuery={},onOpen={},onAdd={},onDownloads={},
                accountName="Alex",onSettings={},onAccount={}) {
                item {SongRow(track);SongRow(next.first().track)}
            }
        }
    }}
    @Test fun roundedControlsClipCallerPaint() {paparazzi.snapshot("62-rounded-control-clipping") {Theme(false) {
        CompositionLocalProvider(LocalExpressiveInterface provides true,LocalContentColor provides Color.White,
            LocalPlayerControlsStyle provides playerControlsStyle(PlayerLayout.Expressive, false)) {
            Column(Modifier.fillMaxSize().background(Color(0xFF24212E)).padding(30.dp),verticalArrangement=Arrangement.spacedBy(30.dp)) {
                Heading("Rounded controls","Caller backgrounds must follow the actual outline.")
                Row(horizontalArrangement=Arrangement.spacedBy(20.dp)) {
                    Action(Icons.Rounded.MoreHoriz,"Options",Modifier.size(80.dp).background(Color.White)) {}
                    PlayerIconButton({},Modifier.size(80.dp).background(Color.White),primary=true){Icon(Icons.Rounded.Pause,null,tint=Color.Black)}
                }
                PlayerViewState(track,true,position=92000,duration=245000).let {OriginalPlayfulTransport(it,PlayerActions())}
            }
        }
    }}}
    private fun approvedPlayer(layout: PlayerLayout, cover: Boolean, wide: Boolean, number: Int, shroud: ClassicShroud? = null) {
        if(wide)landscape()
        val fixture = when (shroud) {
            ClassicShroud.White -> "original"
            ClassicShroud.Black -> "apple"
            null -> layout.name.lowercase()
        }
        paparazzi.snapshot("$number-$fixture-" + if (cover) "cover" else "square") {Theme(false) {
            val finish = shroud ?: ClassicShroud.White
            val look = playerPresetLook(playerLook(Color(0xFF342C43), listOf(Color(0xFF725783), Color(0xFFB57D5B))),
                layout, cover, classicShroud = finish)
            MaterialTheme(colorScheme=browsingColorScheme(look)) {
            val testMixedInterface = layout == PlayerLayout.Expressive
            CompositionLocalProvider(LocalExpressiveInterface provides true,LocalContentColor provides look.foreground,
                LocalSpotifyStyle provides testMixedInterface, LocalUniqueInterface provides testMixedInterface) {
                PlayerInterface(playerControlsStyle(layout, false, finish), look.foreground) {
                    Box(Modifier.fillMaxSize()) {
                        ArtworkBackdrop(look, false, artwork = track.artwork, fullScreenCover = cover,
                            classicShroud = finish.takeIf { layout == PlayerLayout.Classic })
                        PlayerMainScreen(PlayerViewState(track,true,position=92000,duration=245000,currentLyric="A little closer to the light"),
                            look,PlayerActions(),motion=false,fullScreenCover=cover)
                    }
                }
            }
            }
        }}
    }
    @Test fun approvedOriginalSquare()=approvedPlayer(PlayerLayout.Classic, false, false, 63, ClassicShroud.White)
    @Test fun approvedAppleSquare()=approvedPlayer(PlayerLayout.Classic, false, false, 64, ClassicShroud.Black)
    @Test fun approvedMaterialSquare()=approvedPlayer(PlayerLayout.Expressive,false,false,65)
    @Test fun approvedOriginalCover()=approvedPlayer(PlayerLayout.Classic, true, false, 66, ClassicShroud.White)
    @Test fun approvedAppleCover()=approvedPlayer(PlayerLayout.Classic, true, false, 67, ClassicShroud.Black)
    @Test fun approvedMaterialCover()=approvedPlayer(PlayerLayout.Expressive,true,false,68)
    @Test fun approvedOriginalLandscape()=approvedPlayer(PlayerLayout.Classic, false, true, 69, ClassicShroud.White)
    @Test fun approvedAppleLandscape()=approvedPlayer(PlayerLayout.Classic, false, true, 70, ClassicShroud.Black)
    @Test fun approvedMaterialLandscape()=approvedPlayer(PlayerLayout.Expressive,false,true,71)
    @Test fun approvedOriginalCoverLandscape()=approvedPlayer(PlayerLayout.Classic, true, true, 72, ClassicShroud.White)
    @Test fun approvedAppleCoverLandscape()=approvedPlayer(PlayerLayout.Classic, true, true, 73, ClassicShroud.Black)
    @Test fun approvedMaterialCoverLandscape()=approvedPlayer(PlayerLayout.Expressive,true,true,74)
    private fun splitDockOverlay(wide:Boolean) {
        if(wide)landscape()
        var dockTop=0f;var viewportBottom=0f;var lastBottom=Float.MAX_VALUE
        paparazzi.snapshot(if(wide)"76-split-dock-landscape" else "75-split-dock-portrait") {Theme(true) {
            val look=expressiveBrowsingLook(playerLook(Color(0xFFA85B45),listOf(Color(0xFFA85B45),Color(0xFF765785))),true)
            CompositionLocalProvider(LocalExpressiveInterface provides true,LocalContentColor provides look.foreground) {
                Box(Modifier.fillMaxSize()) {
                    ArtworkBackdrop(look,false)
                    BrowsingDockLayout(dock={m->
                        FloatingPlaybackDock(track,true,92000,245000,"Library",look,false,{},{},{},{},
                            modifier=m.onGloballyPositioned{dockTop=it.boundsInRoot().top},layout=DockLayout.Split)
                    }) {
                        Box(Modifier.fillMaxSize().onGloballyPositioned{viewportBottom=it.boundsInRoot().bottom}) {
                            CollectionViewport(LazyListState(firstVisibleItemIndex=199)) {
                                items(200){n->Text("Playlist song "+(n+1),Modifier.fillMaxWidth().height(48.dp)
                                    .then(if(n==199)Modifier.onGloballyPositioned{lastBottom=it.boundsInRoot().bottom} else Modifier))}
                            }
                        }
                    }
                }
            }
        }}
        org.junit.Assert.assertTrue("Viewport extends beneath split dock",viewportBottom>dockTop+40f)
        org.junit.Assert.assertTrue("Final song scrolls above split controls",lastBottom<=dockTop+1f)
    }
    @Test fun splitDockPortraitKeepsFinalRowReachable()=splitDockOverlay(false)
    @Test fun splitDockLandscapeKeepsFinalRowReachable()=splitDockOverlay(true)

    @Test fun originalLyricPreviewNeverCutsThroughVisibleTextLines() {
        val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        paparazzi.snapshot("77-original-complete-lyric-lines") {Theme(false) {
            Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.spacedBy(20.dp)) {
                Heading("Live lyrics","Complete lines at normal and larger text sizes")
                OriginalLyricPreview("A little closer to the light, and every word is part of the song we keep singing together.",
                    {},Modifier.fillMaxWidth().height(112.dp),{layouts+=it})
                val density=LocalDensity.current
                CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(density.density,1.6f)) {
                    OriginalLyricPreview("A little closer to the light, and every word is part of the song we keep singing together.",
                        {},Modifier.fillMaxWidth().height(112.dp),{layouts+=it})
                }
            }
        }}
        org.junit.Assert.assertTrue(layouts.size>=2)
        layouts.forEach {layout->
            org.junit.Assert.assertTrue("Last visible baseline must fit inside measured text",layout.getLineBottom(layout.lineCount-1)<=layout.size.height+1f)
            for(line in 0 until layout.lineCount)org.junit.Assert.assertTrue("Whole line stays inside horizontal bounds",layout.getLineRight(line)<=layout.size.width+1f)
        }
    }
    @Test fun adaptiveLauncherMarkFitsSamsungAndCircularSafeMasks() {
        val expected = mapOf(
            LauncherIcon.Halo to "LauncherOriginal",
            LauncherIcon.Orbit to "LauncherClassic",
            LauncherIcon.Crest to "LauncherPulse",
            LauncherIcon.Ember to "LauncherAfterglow",
        )
        org.junit.Assert.assertEquals(expected.keys.toList(), LauncherIcon.entries.toList())
        val context = paparazzi.context
        for ((icon, alias) in expected) {
            org.junit.Assert.assertEquals("dev.aura.music.$alias", icon.component("dev.aura.music").className)
            // Render both real inset layers directly. Layoutlib lacks the device icon mask.
            val resources = when (icon) {
                LauncherIcon.Halo -> listOf(R.drawable.ic_aura_halo_front_inset, R.drawable.ic_aura_halo_mono_inset)
                LauncherIcon.Orbit -> listOf(R.drawable.ic_aura_orbit_front_inset, R.drawable.ic_aura_orbit_mono_inset)
                LauncherIcon.Crest -> listOf(R.drawable.ic_aura_crest_front_inset, R.drawable.ic_aura_crest_mono_inset)
                LauncherIcon.Ember -> listOf(R.drawable.ic_aura_ember_front_inset, R.drawable.ic_aura_ember_mono_inset)
            }
            for (resource in resources) {
                val layer = requireNotNull(context.getDrawable(resource))
                val side = 324 // 108dp at 3x
                val bitmap = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888)
                layer.setBounds(0, 0, side, side)
                layer.draw(android.graphics.Canvas(bitmap))
                val child = requireNotNull((layer as android.graphics.drawable.InsetDrawable).drawable)
                val bounds = child.bounds
                org.junit.Assert.assertEquals("$icon centred", side, bounds.left + bounds.right)
                org.junit.Assert.assertEquals("$icon centred", side, bounds.top + bounds.bottom)
                org.junit.Assert.assertEquals("$icon width", side * .82f, bounds.width().toFloat(), 2f)
                org.junit.Assert.assertEquals("$icon height", side * .82f, bounds.height().toFloat(), 2f)
                var opaque = 0
                for (y in 0 until side) for (x in 0 until side) {
                    if (android.graphics.Color.alpha(bitmap.getPixel(x, y)) <= 12) continue
                    opaque++
                    val dx = (x + .5f) / 3f - 54f
                    val dy = (y + .5f) / 3f - 54f
                    org.junit.Assert.assertTrue("$icon exceeds the 66dp safe circle", dx * dx + dy * dy <= 33f * 33f)
                }
                org.junit.Assert.assertTrue("$icon did not render", opaque > 1200)
            }
        }
        paparazzi.snapshot("78-launcher-safe-masks") {
            Theme(true) {
                val markSize = 82.dp * LAUNCHER_PREVIEW_SCALE
                Column(Modifier.fillMaxSize().background(Color(0xFFF1F0EF)).padding(28.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
                    Heading("Aura launcher", "Round and rounded-square masks")
                    for (icon in LauncherIcon.entries) {
                        Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                            for (mask in listOf(CircleShape, RoundedCornerShape(26.dp), RoundedCornerShape(18.dp))) {
                                Box(Modifier.size(82.dp).clip(mask), contentAlignment = Alignment.Center) {
                                    Image(painterResource(icon.background), null, Modifier.matchParentSize())
                                    Image(painterResource(icon.foreground), icon.name, Modifier.requiredSize(markSize))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private val uniqueTrack get()=track.copy(title="Afterglow",artist="Mira Vale",album="Night Windows",artwork="preview:unique")
    @Composable private fun UniqueTestArtwork(url:String?,modifier:Modifier) {
        if(url!="preview:unique"){FixtureArtwork(url,modifier);return}
        Canvas(modifier.background(Brush.linearGradient(listOf(Color(0xFF254961),Color(0xFF416987),Color(0xFFD6A0B4))))) {
            val pink=Path().apply {
                moveTo(size.width*.8f,0f);cubicTo(size.width*.7f,size.height*.4f,size.width*.12f,size.height*.55f,0f,size.height*.48f)
                lineTo(0f,size.height);lineTo(size.width,size.height);lineTo(size.width,0f);close()
            }
            drawPath(pink,Brush.linearGradient(listOf(Color(0xFFEEB7BE),Color(0xFFF3C8AD),Color(0xFF8F647E))))
            val mauve=Path().apply {moveTo(0f,size.height*.94f);cubicTo(size.width*.38f,size.height*.7f,size.width*.5f,size.height*.86f,size.width,size.height*.5f);lineTo(size.width,size.height);lineTo(0f,size.height);close()}
            drawPath(mauve,Color(0xFF9A6B87))
        }
    }
    @Composable private fun UniqueFrame(light:Boolean=true,selected:String="Home",onDock:(androidx.compose.ui.geometry.Rect)->Unit={},pulse:Boolean=false,solid:Boolean=false,content:@Composable ()->Unit) {
        Theme(light) {
            val cover = playerLook(Color(0xFF92647F))
            val look = if (pulse) pulseLook(cover, light) else uniqueBrowsingLook(cover, light)
            MaterialTheme(colorScheme=if (pulse) pulseColorScheme(look) else browsingColorScheme(look),typography=uniqueTypography()) {
                CompositionLocalProvider(LocalUniqueInterface provides true,LocalExpressiveInterface provides true,
                    LocalPulseInterface provides pulse,
                    LocalInterfaceMotion provides false,LocalContentColor provides look.foreground,
                    LocalArtworkPreview provides {url,m->UniqueTestArtwork(url,m)},
                    LocalSoftenedArtworkPreview provides {url->uniqueBlurFixture(url)}) {
                    Box(Modifier.fillMaxSize()) {
                        if (solid) AppBackgroundSurface(look, AppBackground.Solid, uniqueTrack.artwork, false, false)
                        else if (pulse) SpotifyBackdrop(look) else UniqueBackdrop(look)
                        BrowsingDockLayout(Modifier.padding(top=28.dp),dock={m->
                            FloatingPlaybackDock(uniqueTrack,true,102000,236000,selected,look,false,{},{},{},{},
                                modifier=m.padding(bottom=20.dp).onGloballyPositioned{onDock(it.boundsInRoot())},layout=DockLayout.Split)
                        }) {content()}
                        SystemFrame(!light){}
                    }
                }
            }
        }
    }
    @Test fun uniqueHomeLight() {paparazzi.snapshot("79-unique-home-light") {
        UniqueFrame {HomeContent(listOf(uniqueTrack)+next.map{it.track},expressiveShelves,"For you",false,null,personalMix=listOf(uniqueTrack))}
    }}
    @Test fun uniqueHomeDark() {paparazzi.snapshot("80-unique-home-dark") {
        UniqueFrame(light=false) {HomeContent(listOf(uniqueTrack)+next.map{it.track},expressiveShelves,"For you",false,null,personalMix=listOf(uniqueTrack))}
    }}
    @Test fun uniqueSearchBlend() {paparazzi.snapshot("81-unique-search") {
        UniqueFrame(selected="Search") {
            androidx.compose.foundation.lazy.LazyColumn(contentPadding=browsingPadding(24.dp)) {
                item {SearchHeader("After","Blend",{},{},{})}
                item {SearchSectionHeading("Songs"){};SongRow(uniqueTrack);SongRow(next.first().track)}
                item {SearchSectionHeading("Albums"){};Row(horizontalArrangement=Arrangement.spacedBy(18.dp)){expressiveShelves.first().items.take(2).forEach{Tile(it){}}}}
                item {SearchSectionHeading("Artists"){};EntityRow(dev.aura.music.provider.CatalogueItem("artist","Mira Vale","Artist","preview:unique","Artists")){}}
            }
        }
    }}
    private val uniqueCards get()=listOf(LibraryCard("liked","Liked Songs","Your saved favourites",null,true),
        LibraryCard(OFFLINE_BACKUP_ID,"Offline Backup","17 complete songs",null),LibraryCard("night","Late nights","24 songs","preview:blue"),LibraryCard("repeat","On repeat","12 songs","preview:unique"))
    @Test fun uniqueLibrary() {paparazzi.snapshot("82-unique-library") {
        UniqueFrame(selected="Library") {LibraryCollection(uniqueCards,"Playlists","",onSection={},onQuery={},onOpen={},onAdd={},onDownloads={},accountName="Aria Shaw",onSettings={},onAccount={})}
    }}

    @Test fun pulseHomeMatchesTheBrightDesign() = paparazzi.snapshot("121-pulse-home") {
        UniqueFrame(pulse = true, solid = true) {
            HomeContent(listOf(uniqueTrack) + next.map { it.track }, expressiveShelves, "For you", false, null,
                personalMix = listOf(uniqueTrack) + next.take(2).map { it.track })
        }
    }

    @Test fun pulseHomeDarkKeepsTheColourfulMix() = paparazzi.snapshot("122-pulse-home-dark") {
        UniqueFrame(light = false, pulse = true, solid = true) {
            HomeContent(listOf(uniqueTrack) + next.map { it.track }, expressiveShelves, "For you", false, null,
                personalMix = listOf(uniqueTrack) + next.take(2).map { it.track })
        }
    }

    @Test fun pulseSearchHasExpressiveImportAndSongTiles() = paparazzi.snapshot("123-pulse-search") {
        UniqueFrame(selected = "Search", pulse = true) {
            LazyColumn(contentPadding = browsingPadding(20.dp)) {
                item { SearchHeader("After", "Blend", {}, {}, {}, includeDeviceSearch = true) }
                item { SearchSectionHeading("Songs") {}; SongRow(uniqueTrack); SongRow(next.first().track) }
                item {
                    SearchSectionHeading("Albums") {}
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        expressiveShelves.first().items.take(2).forEach { Tile(it) {} }
                    }
                }
            }
        }
    }

    @Test fun pulseLibraryHasPinnedTilesAndCreate() = paparazzi.snapshot("124-pulse-library") {
        UniqueFrame(selected = "Library", pulse = true) {
            LibraryCollection(uniqueCards.mapIndexed { i, card -> card.copy(pinned = i < 2) }, "Playlists", "",
                onSection = {}, onQuery = {}, onOpen = {}, onAdd = {}, onDownloads = {}, accountName = "Aria Shaw",
                onSettings = {}, onAccount = {})
        }
    }
    @Test fun pulseLoadingUsesAWaveOnSearch() = paparazzi.snapshot("134-pulse-search-loading") {
        UniqueFrame(selected = "Search", pulse = true, solid = true) {
            Column(Modifier.fillMaxSize().padding(browsingPadding(20.dp))) {
                SearchHeader("Afterglow", "Songs", {}, {}, {}, includeDeviceSearch = true)
                Loading()
            }
        }
    }

    @Test fun pulseDownloadUsesMeasuredProgressInDarkTheme() = paparazzi.snapshot("135-pulse-download-progress") {
        UniqueFrame(light = false, selected = "Library", pulse = true, solid = true) {
            val downloads = listOf(
                dev.aura.music.offline.OfflineState(uniqueTrack.id, "Downloading", 42f, 4_000_000),
                dev.aura.music.offline.OfflineState(next.first().track.id, "Downloaded", 100f, 5_000_000),
            )
            DownloadsList(downloads, listOf(uniqueTrack, next.first().track), {}, {}, {}, {}, {}, {})
        }
    }

    @Test fun pulseSettingsUseExpressiveChoices() = paparazzi.snapshot("136-pulse-appearance-choices") {
        Theme(true) {
            SystemFrame(false) {
                SettingsWindow(SettingsPage.Interface, uniqueTrack.artwork, true, false, {},
                    appStyle = InterfaceStyle.Pulse, background = AppBackground.Solid) { page ->
                    AppearanceSettings(page, mapOf("interfaceStyle" to "Pulse", "theme" to "Light"), uniqueTrack, {}, {})
                }
            }
        }
    }

    @Test fun uniquePlaylist() {paparazzi.snapshot("83-unique-playlist") {
        UniqueFrame(selected="Library") {CollectionViewport(LazyListState()) {
            item {Row {Action(Icons.Rounded.ArrowBack,"Back"){};Spacer(Modifier.weight(1f));Action(Icons.Rounded.Add,"Add songs"){};Action(Icons.Rounded.MoreHoriz,"Playlist options"){}};EntityHero("Late nights","24 songs · Your playlist","preview:unique");CollectionActions(true,{},{}){Action(Icons.Rounded.Download,"Download all"){}}}
            items(8){SongRow(if(it==0)uniqueTrack else next[it%next.size].track)}
        }}
    }}
    @Test fun uniqueArtist() {paparazzi.snapshot("84-unique-artist") {
        UniqueFrame {CollectionViewport(LazyListState()) {
            item {Action(Icons.Rounded.ArrowBack,"Back"){};ArtistProfileHeader(dev.aura.music.provider.ArtistProfile("fixture-artist","Mira Vale","preview:unique","Fictional artist biography for native layout review only. Production shows the genuine source description and attribution.",null,emptyList()))}
            item {Heading("Songs")};items(6){SongRow(if(it==0)uniqueTrack else next[it%next.size].track)}
        }}
    }}
    @Test fun uniqueSettings() = paparazzi.snapshot("85-unique-settings") {
        SettingsPageFixture(SettingsPage.Interface, mapOf("interfaceStyle" to "Unique", "theme" to "Light"))
    }

    private fun uniquePlayerFixture(number:Int,full:Boolean=false,wide:Boolean=false,large:Boolean=false,dark:Boolean=false,
        bright:Boolean=false,pulse:Boolean=false,playing:Boolean=true) {
        if(wide)landscape()
        val bounds=mutableMapOf<String,androidx.compose.ui.geometry.Rect>()
        val lyricLayouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        val layout = if (pulse) PlayerLayout.Pulse else PlayerLayout.Unique
        paparazzi.snapshot("$number-${layout.name.lowercase()}-player"+(if(full)"-cover" else "-square")+(if(wide)"-landscape" else "")+(if(large)"-large-text" else "")+(if(dark)"-dark" else "")+(if(bright)"-white-art" else "")) {
            Theme(!dark) {
                val look=playerPresetLook(playerLook(if(bright)Color.White else Color(0xFF92647F)),layout,full,!dark)
                val density=LocalDensity.current
                CompositionLocalProvider(LocalUniqueInterface provides true,LocalExpressiveInterface provides true,
                    LocalInterfaceMotion provides false,LocalContentColor provides look.foreground,
                    LocalDensity provides androidx.compose.ui.unit.Density(density.density,if(large)1.6f else 1f),
                    LocalPlayerControlsStyle provides playerControlsStyle(layout, false),
                    LocalArtworkPreview provides {url,m->if(bright)Box(m.background(Color.White)) else UniqueTestArtwork(url,m)}) {
                    MaterialTheme(colorScheme=browsingColorScheme(look),typography=uniqueTypography()) {
                        Box(Modifier.fillMaxSize()) {
                            if(full)ArtworkBackdrop(look,false,artwork=uniqueTrack.artwork,fullScreenCover=true)
                            else if (pulse) SpotifyBackdrop(look) else UniqueBackdrop(look)
                            SystemFrame(look.foreground==Color.White) {UniquePlayer(PlayerViewState(if(large)uniqueTrack.copy(title="Afterglow — a very long recording title for large text") else uniqueTrack,playing,position=102000,duration=236000,shuffle=pulse,currentLyric="Let the city fade away\nWe can stay in the afterglow"),
                                look,PlayerActions(),fullCover=full,onBounds={name,rect->bounds[name]=rect},onLyricLayout={lyricLayouts+=it})}
                        }
                    }
                }
            }
        }
        if(!full && !wide && !large) {
            org.junit.Assert.assertTrue("Square player must display both complete sample lyric lines",lyricLayouts.isNotEmpty())
            lyricLayouts.forEach {l->
                org.junit.Assert.assertEquals("Both reference lyric lines must remain visible in the actual player card",2,l.lineCount)
                org.junit.Assert.assertFalse("Reference lyric must not be ellipsized",l.isLineEllipsized(0) || l.isLineEllipsized(1))
                org.junit.Assert.assertTrue(l.getLineBottom(1)<=l.size.height+1f)
            }
        }
        val viewport=bounds.getValue("viewport")
        for(name in listOf("seek","transport","footer")) {
            val rect=bounds.getValue(name)
            org.junit.Assert.assertTrue("$name remains within screen",rect.top>=viewport.top-1f && rect.bottom<=viewport.bottom+1f && rect.left>=viewport.left-1f && rect.right<=viewport.right+1f)
            org.junit.Assert.assertTrue("$name is visible",rect.height>0 && rect.width>0)
        }
        val seek=bounds.getValue("seek");val transport=bounds.getValue("transport");val footer=bounds.getValue("footer")
        org.junit.Assert.assertFalse("Seek and transport must not overlap",seek.overlaps(transport))
        org.junit.Assert.assertTrue("Footer clears transport and seek",footer.top>=maxOf(transport.bottom,seek.bottom)-1f)
    }
    @Test fun uniquePlayerSquare()=uniquePlayerFixture(86)
    @Test fun uniquePlayerFullCover()=uniquePlayerFixture(87,full=true)
    @Test fun uniquePlayerLandscape()=uniquePlayerFixture(88,wide=true)
    @Test fun uniquePlayerFullCoverLandscape()=uniquePlayerFixture(89,full=true,wide=true)
    @Test fun uniquePlayerWhiteCoverContrast()=uniquePlayerFixture(90,full=true,bright=true)
    @Test fun pulseSquarePlayerPlaying() = uniquePlayerFixture(125, pulse = true)
    @Test fun pulseSquarePlayerPaused() = uniquePlayerFixture(126, pulse = true, playing = false)
    @Test fun pulseFullCoverPlaying() = uniquePlayerFixture(127, pulse = true, full = true)
    @Test fun pulseFullCoverPaused() = uniquePlayerFixture(128, pulse = true, full = true, playing = false)
    @Test fun pulsePlayerLandscapeKeepsControlsVisible() = uniquePlayerFixture(129, pulse = true, wide = true, dark = true)
    @Test fun pulsePlayerLargeTextKeepsControlsVisible() = uniquePlayerFixture(130, pulse = true, large = true)
    private fun uniqueDockLastRow(wide:Boolean) {
        if(wide)landscape()
        var top=0f;var bottom=0f;var last=Float.MAX_VALUE
        paparazzi.snapshot(if(wide)"92-unique-dock-last-landscape" else "91-unique-dock-last-portrait") {
            UniqueFrame(onDock={top=it.top}) {
                Box(Modifier.fillMaxSize().onGloballyPositioned{bottom=it.boundsInRoot().bottom}) {
                    CollectionViewport(LazyListState(firstVisibleItemIndex=199)) {
                        items(200){n->Text("Song "+(n+1),Modifier.fillMaxWidth().height(48.dp).then(if(n==199)Modifier.onGloballyPositioned{last=it.boundsInRoot().bottom} else Modifier))}
                    }
                }
            }
        }
        org.junit.Assert.assertTrue("Content extends beneath Unique dock",bottom>top+40)
        org.junit.Assert.assertTrue("Final row remains reachable above Unique dock",last<=top+1)
    }
    @Test fun uniqueDockPortraitFinalRow()=uniqueDockLastRow(false)
    @Test fun uniqueDockLandscapeFinalRow()=uniqueDockLastRow(true)
    @Test fun uniquePlayerLargeTextKeepsControlsVisible()=uniquePlayerFixture(93,large=true)
    @Test fun uniquePlayerDark()=uniquePlayerFixture(94,dark=true)
    @Test fun uniqueLocalAudio() {paparazzi.snapshot("95-unique-local-audio") {
        UniqueFrame(selected="Library") {LibraryCollection(uniqueCards,"Local audio","",onSection={},onQuery={},onOpen={},onAdd={},onDownloads={},accountName="Aria Shaw",onSettings={},onAccount={}) {
            item {TextButton({}){Icon(Icons.Rounded.FolderOpen,null);Text("Choose audio files")};SongRow(uniqueTrack);SongRow(next.first().track)}
        }}
    }}
    @Test fun uniqueAlbumLandscape() {landscape();paparazzi.snapshot("96-unique-album-landscape") {
        UniqueFrame(selected="Library") {CollectionViewport(LazyListState()) {item {EntityHero("Night Windows","Mira Vale · Album","preview:unique");CollectionActions(true,{},{})};items(12){SongRow(uniqueTrack)}}}
    }}

    @Test fun uniqueLyricCardFitsCompleteLinesAtNormalAndLargeText() {
        val layouts=mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        paparazzi.snapshot("97-unique-lyric-line-bounds") {Theme(true) {
            CompositionLocalProvider(LocalUniqueInterface provides true) {
                Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
                    Heading("Unique lyrics","Complete lines in the reference-style lyric card")
                    UniqueLyricPreview("Let the city fade away\nWe can stay in the afterglow",{},Modifier.fillMaxWidth().height(112.dp),{layouts+=it})
                    val d=LocalDensity.current
                    CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density,1.6f)) {
                        UniqueLyricPreview("Let the city fade away, and we can stay in the afterglow",{},Modifier.fillMaxWidth().height(90.dp),{layouts+=it})
                    }
                }
            }
        }}
        org.junit.Assert.assertTrue(layouts.size>=2)
        layouts.forEach {l->
            org.junit.Assert.assertTrue("Visible lyric glyphs must fit vertically",l.getLineBottom(l.lineCount-1)<=l.size.height+1f)
            for(n in 0 until l.lineCount)org.junit.Assert.assertTrue("Visible lyric glyphs must fit horizontally",l.getLineRight(n)<=l.size.width+1f)
        }
    }

    private fun uniqueBlurFixture(url:String?):android.graphics.Bitmap? {
        if(url==null)return null
        val b=android.graphics.Bitmap.createBitmap(96,96,android.graphics.Bitmap.Config.ARGB_8888)
        val c=android.graphics.Canvas(b);val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val tones=when {
            url.contains("unique")->intArrayOf(0xFF254961.toInt(),0xFFEAB8B7.toInt(),0xFF9A6B87.toInt())
            url.contains("green")->intArrayOf(0xFF253C36.toInt(),0xFF83956F.toInt(),0xFFCEB87E.toInt())
            else->intArrayOf(0xFF183943.toInt(),0xFF88B2BB.toInt(),0xFFF2C991.toInt())
        }
        paint.shader=android.graphics.LinearGradient(0f,0f,96f,96f,tones,null,android.graphics.Shader.TileMode.CLAMP)
        c.drawRect(0f,0f,96f,96f,paint)
        paint.shader=null;paint.color=tones.last();c.drawCircle(70f,25f,24f,paint)
        return softenCover(b)
    }
    @Test fun uniqueSearchSongGlassKeepsDistinctBlurredArtworkAndSharpContent() {
        paparazzi.snapshot("98-unique-search-song-glass") {Theme(true) {
            val cover=uniqueBrowsingLook(null,true)
            MaterialTheme(colorScheme=browsingColorScheme(cover),typography=uniqueTypography()) {
                CompositionLocalProvider(LocalUniqueInterface provides true,LocalExpressiveInterface provides true,
                    LocalContentColor provides Color.Black,LocalArtworkPreview provides {u,m->UniqueTestArtwork(u,m)},
                    LocalSoftenedArtworkPreview provides {u->uniqueBlurFixture(u)}) {
                    Column(Modifier.fillMaxSize().padding(24.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                        Heading("Song glass","Each result uses its own softened cover")
                        SongRow(uniqueTrack)
                        SongRow(next.last().track.copy(artwork = "preview:green"))
                        MaterialTheme(colorScheme=browsingColorScheme(uniqueBrowsingLook(null,false))) {
                            CompositionLocalProvider(LocalContentColor provides Color.White) {
                                SongRow(uniqueTrack)
                                SongRow(next.last().track.copy(artwork = "preview:green"))
                            }
                        }
                    }
                }
            }
        }}
    }

    @Composable
    private fun SpotifyBrowsingFixture(tab: String, solid: Boolean = false, content: @Composable () -> Unit) {
        val cover = playerLook(Color(0xFF533039))
        val look = if (solid) appInterfaceLook(InterfaceStyle.Spotify, cover, light = false, solidBlack = false)
            else spotifyLook(cover, light = false)
        MaterialTheme(colorScheme = spotifyColorScheme(look), typography = uniqueTypography()) {
            CompositionLocalProvider(
                LocalContentColor provides look.foreground,
                LocalExpressiveInterface provides true,
                LocalUniqueInterface provides true,
                LocalSpotifyStyle provides true,
                LocalArtworkPreview provides { url, modifier -> FixtureArtwork(url, modifier) },
                LocalSoftenedArtworkPreview provides { url -> uniqueBlurFixture(url) },
            ) {
                Box(Modifier.fillMaxSize()) {
                    BrowsingDockLayout(Modifier.padding(top = 28.dp), frostLook = look, backdrop = {
                        if (solid) AppBackgroundSurface(look, AppBackground.Solid, track.artwork, false, false) else SpotifyBackdrop(look)
                    },
                        dock = { modifier ->
                        FloatingPlaybackDock(track, true, 102000, 236000, tab, look, false, {}, {}, {}, {},
                            modifier = modifier.padding(bottom = 20.dp), layout = DockLayout.Split)
                    }) { content() }
                    SystemFrame(true) {}
                }
            }
        }
    }

    @Test fun spotifyHomeUsesTheSharedDock() = paparazzi.snapshot("103-spotify-home") {
        SpotifyBrowsingFixture("Home", solid = true) {
            HomeContent(listOf(track) + next.map { it.track }, expressiveShelves, "All", false, null,
                playlists = listOf(Playlist("night-drive", "Night Drive", artwork = "preview:blue"),
                    Playlist("slow-sundays", "Slow Sundays", artwork = "preview:cream")),
                personalMix = listOf(track) + next.map { it.track })
        }
    }

    @Test fun spotifySearchKeepsArtworkBehindSharpSongRows() = paparazzi.snapshot("104-spotify-search") {
        SpotifyBrowsingFixture("Search") {
            androidx.compose.foundation.lazy.LazyColumn(contentPadding = browsingPadding(20.dp)) {
                item { SearchHeader("Amber", "Blend", {}, {}, {}) }
                item {
                    SearchSectionHeading("Songs") {}
                    SongRow(track, searchTreatment = true)
                    SongRow(next.first().track, searchTreatment = true)
                }
            }
        }
    }

    @Test fun spotifyLibraryKeepsTheExistingActions() = paparazzi.snapshot("105-spotify-library") {
        SpotifyBrowsingFixture("Library") {
            LibraryCollection(uniqueCards, "Playlists", "", onSection = {}, onQuery = {}, onOpen = {}, onAdd = {},
                onDownloads = {}, accountName = "Aria Shaw", onSettings = {}, onAccount = {})
        }
    }

    @Test fun spotifyLibraryCanShowCompactPlaylistRows() = paparazzi.snapshot("111-spotify-library-list") {
        SpotifyBrowsingFixture("Library") {
            LibraryCollection(uniqueCards, "Playlists", "", onSection = {}, onQuery = {}, onOpen = {}, onAdd = {},
                onDownloads = {}, accountName = "Aria Shaw", onSettings = {}, onAccount = {},
                playlistView = SpotifyPlaylistView.List)
        }
    }

    @Test fun frostedUnifiedDockKeepsLightThemeControlsLegible() = paparazzi.snapshot("112-frosted-unified-dock-light") {
        val look = homeGradientLook(light = true, seed = 7)
        MaterialTheme(colorScheme = browsingColorScheme(look)) {
            CompositionLocalProvider(
                LocalContentColor provides look.foreground,
                LocalArtworkPreview provides { url, modifier -> FixtureArtwork(url, modifier) },
            ) {
                BrowsingDockLayout(
                    frostLook = look,
                    backdrop = { ArtworkBackdrop(look, moving = false) },
                    dock = { modifier ->
                        FloatingPlaybackDock(track, false, 42_000, track.duration, "Home", look, false, {}, {}, {}, {},
                            modifier = modifier.padding(bottom = 20.dp))
                    },
                ) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 22.dp)) {
                        Artwork("preview:pink", 320.dp, Modifier.align(Alignment.BottomCenter).padding(bottom = 36.dp))
                    }
                }
                SystemFrame(dark = false) {}
            }
        }
    }

    @Test fun spotifyAppearanceUsesOrganisedGroups() = paparazzi.snapshot("107-spotify-appearance") {
        SettingsPageFixture(SettingsPage.Player, mapOf("interfaceStyle" to "Spotify", "playerLayout" to "Spotify",
            ClassicShroud.preferenceKey to ClassicShroud.Black.name))
    }

    @Test fun classicPlayerSettingsShowsSavedShroud() = paparazzi.snapshot("119-classic-player-settings") {
        SettingsPageFixture(SettingsPage.Player, mapOf("interfaceStyle" to "Spotify", "playerLayout" to "Classic",
            ClassicShroud.preferenceKey to ClassicShroud.Black.name))
    }

    @Test fun solidBlackIsVisibleAtTheTopOfAppearance() = paparazzi.snapshot("119-solid-black-appearance") {
        Theme(true) {
            val prefs = mapOf(SOLID_BLACK_BACKGROUND to "true", "theme" to "Light",
                "interfaceStyle" to "Classic", "playerLayout" to "Classic")
            SystemFrame(true) {
                SettingsWindow(SettingsPage.Appearance, track.artwork, light = true, motion = false,
                    onBack = {}, solidBlack = true) { page ->
                    AppearanceSettings(page, prefs, track, {}, {})
                }
            }
        }
    }

    @Test fun sharedDockAndMotionPage() = paparazzi.snapshot("115-shared-dock-settings") {
        SettingsPageFixture(SettingsPage.Dock, mapOf("interfaceStyle" to "Classic", "dockMinimised" to "true"))
    }

    @Test fun pulseSearchClearAndHistoryActionsHaveRoom() = paparazzi.snapshot("pulse-search-clear-and-history") {
        Theme(true) {
            val look = appInterfaceLook(InterfaceStyle.Pulse, null, light = true, solidBlack = false)
            MaterialTheme(colorScheme = pulseColorScheme(look), typography = uniqueTypography()) {
                CompositionLocalProvider(LocalPulseInterface provides true, LocalContentColor provides look.foreground) {
                    SystemFrame(false) {
                        Column(Modifier.fillMaxSize().background(look.background).padding(20.dp)) {
                            BrowseSearchField("Afterglow", "Search songs", {})
                            RecentSearches(listOf("Afterglow", "Everything In Bloom"), {}, {}, {})
                        }
                    }
                }
            }
        }
    }

    @Test fun spotifyDockSettingsUseNeutralControlsAndShowVibrantBlur() = paparazzi.snapshot("120-spotify-dock-controls") {
        SettingsPageFixture(SettingsPage.Dock,
            mapOf("interfaceStyle" to "Spotify", "theme" to "Light", VIBRANT_DOCK_BLUR to "true",
                STAGGERED_ENTRANCES to "false"), liveEffects = true)
    }

    @Test fun minimalistHomeUsesRealDockLayout() = paparazzi.snapshot("116-minimalist-home") {
        Theme(true) {
            val look = appInterfaceLook(InterfaceStyle.Classic, null, light = true, solidBlack = false)
            MaterialTheme(colorScheme = browsingColorScheme(look), typography = classicBrowsingTypography(Typography())) {
                CompositionLocalProvider(LocalClassicInterface provides true, LocalContentColor provides look.foreground) {
                    SystemFrame(false) {
                        BrowsingDockLayout(frostLook = look,
                            backdrop = { AppBackgroundSurface(look, AppBackground.Solid, track.artwork, false, false) },
                            dock = { modifier ->
                                FloatingPlaybackDock(track, true, 84_000, 240_000, "Home", look,
                                    false, {}, {}, {}, {}, modifier,
                                    controlsStyle = playerControlsStyle(PlayerLayout.Pulse, motion = false))
                            }) {
                            val recent = (listOf(track) + expressiveRecent).distinctBy { it.id }
                            HomeContent(recent, emptyList(), "All", false, null, personalMix = recent,
                                playlists = listOf(Playlist("road-trip", "Road Trip", artwork = "preview:blue")), onLibrary = {})
                        }
                    }
                }
            }
        }
    }

    @Test fun minimalistLibraryUsesCompactList() = paparazzi.snapshot("117-minimalist-library") {
        Theme(false) {
            val look = classicBrowsingLook(null, light = false)
            CompositionLocalProvider(LocalClassicInterface provides true, LocalContentColor provides look.foreground) {
                SystemFrame(true) {
                    BrowsingDockLayout(frostLook = look, backdrop = { SpotifyBackdrop(look) }, dock = { modifier ->
                        FloatingPlaybackDock(track, true, 84_000, 240_000, "Library", look,
                            false, {}, {}, {}, {}, modifier)
                    }) {
                        LibraryCollection(uniqueCards, "Playlists", "", onSection = {}, onQuery = {},
                            onOpen = {}, onAdd = {}, onDownloads = {}, playlistView = SpotifyPlaylistView.List)
                    }
                }
            }
        }
    }

    @Test fun spotifyRealtimeBlurKeepsTheForegroundSharp() = paparazzi.snapshot("110-spotify-realtime-blur") {
        val look = spotifyLook(playerLook(Color(0xFF533039)), light = false)
        MaterialTheme(colorScheme = spotifyColorScheme(look), typography = uniqueTypography()) {
            CompositionLocalProvider(
                LocalContentColor provides look.foreground,
                LocalSpotifyStyle provides true,
                LocalPlayerControlsStyle provides playerControlsStyle(playerLayoutPreset(PlayerLayout.Spotify), false),
                LocalArtworkPreview provides { url, modifier -> FixtureArtwork(url, modifier) },
                LocalSoftenedArtworkPreview provides { url -> uniqueBlurFixture(url) },
            ) {
                Box(Modifier.fillMaxSize()) {
                    SpotifyLiveBackdrop(look, track.artwork, false)
                    SystemFrame(true) {
                        SpotifyPlayer(PlayerViewState(track, true, position = 102000, duration = 236000),
                            PlayerActions(), Modifier, motion = false, fullCover = false)
                    }
                }
            }
        }
    }

    @Test fun spotifySquarePlayerFitsGalaxyS23Ultra() = spotifyPlayerFixture("99-spotify-square")
    @Test fun spotifyFullCoverFitsGalaxyS23Ultra() = spotifyPlayerFixture("100-spotify-full-cover", full = true)
    @Test fun spotifyLandscapeKeepsControlsVisible() = spotifyPlayerFixture("101-spotify-landscape", wide = true)
    @Test fun spotifyPlayerFitsWithLargeText() = spotifyPlayerFixture("102-spotify-large-text", large = true)
    @Test fun spotifyFullCoverFitsWithLargeText() = spotifyPlayerFixture("132-spotify-cover-large-text", full = true, large = true)
    @Test fun spotifyFullCoverFitsInLandscape() = spotifyPlayerFixture("133-spotify-cover-landscape", full = true, wide = true)

    @Test fun songTilesStayReadableAcrossAppStylesAtLargeText() {
        for (light in listOf(true, false)) {
            paparazzi.snapshot(if (light) "113-song-tiles-large-text-light" else "115-song-tiles-large-text-dark") {
                val look = playerLook(if (light) Color(0xFFEFEAF0) else Color(0xFF171B1A))
                val ink = look.foreground
                Column(Modifier.fillMaxSize().background(look.background)) {
                    for (style in listOf(InterfaceStyle.Expressive, InterfaceStyle.Classic, InterfaceStyle.Unique, InterfaceStyle.Spotify)) {
                        MaterialTheme(colorScheme = browsingColorScheme(look),
                            typography = if (style in listOf(InterfaceStyle.Unique, InterfaceStyle.Spotify)) uniqueTypography() else Typography()) {
                            val density = LocalDensity.current
                            CompositionLocalProvider(
                                LocalDensity provides Density(density.density, 1.6f),
                                LocalClassicInterface provides (style == InterfaceStyle.Classic),
                                LocalExpressiveInterface provides (style != InterfaceStyle.Classic),
                                LocalUniqueInterface provides (style == InterfaceStyle.Unique || style == InterfaceStyle.Spotify),
                                LocalSpotifyStyle provides (style == InterfaceStyle.Spotify),
                                LocalContentColor provides ink,
                                LocalArtworkPreview provides { url, modifier ->
                                    if (url == null) Box(modifier.background(ink.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.MusicNote, "No artwork")
                                    } else FixtureArtwork(url, modifier)
                                },
                                LocalSoftenedArtworkPreview provides ::uniqueBlurFixture,
                            ) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                                    Text(style.label, Modifier.padding(bottom = 3.dp), color = ink, fontSize = 12.sp)
                                    SongRow(track.copy(title = "Far Beyond the End of the Night, Live at the Albert Hall and the Last Encore"))
                                    if (style == InterfaceStyle.Unique) {
                                        SongRow(next.first().track.copy(artwork = null), checked = true)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test fun librarySelectionLeavesTheLastSongAboveTheDock() {
        var lastBottom = Float.MAX_VALUE
        var dockTop = 0f
        var minimumGap = 0f
        paparazzi.snapshot("114-library-selection-large-text") {
            ExpressiveFrame(light = true, selected = "Library", onDock = { dockTop = it.top }) {
                val density = LocalDensity.current
                minimumGap = with(density) { 48.dp.toPx() }
                CompositionLocalProvider(LocalDensity provides Density(density.density, 1.6f)) {
                    LibraryCollection(emptyList(), "Local audio", "", state = LazyListState(firstVisibleItemIndex = 200),
                        onSection = {}, onQuery = {}, onOpen = {}, onAdd = {}, onDownloads = {},
                        selection = LibrarySelection(setOf("song-195", "song-199"), {}, {}, {}, null, "", null),
                    ) {
                        items(200, key = { "song-$it" }) { index ->
                            SongRow(track.copy(id = "song-$index", title = "Song ${index + 1}"),
                                checked = index == 195 || index == 199,
                                modifier = if (index == 199) Modifier.onGloballyPositioned {
                                    lastBottom = it.boundsInRoot().bottom
                                } else Modifier)
                        }
                    }
                }
            }
        }
        org.junit.Assert.assertTrue("The final song must clear the selection bar and dock", lastBottom <= dockTop - minimumGap + 1f)
    }

    private fun spotifyPlayerFixture(name: String, full: Boolean = false, wide: Boolean = false, large: Boolean = false) {
        if (wide) landscape()
        val bounds = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
        val look = playerPresetLook(playerLook(Color(0xFF533039)), PlayerLayout.Spotify, full, false)
        paparazzi.snapshot(name) {
            val density = LocalDensity.current
            MaterialTheme(colorScheme = spotifyColorScheme(look), typography = uniqueTypography()) {
                CompositionLocalProvider(
                    LocalContentColor provides look.foreground,
                    LocalSpotifyStyle provides true,
                    LocalDensity provides androidx.compose.ui.unit.Density(density.density, if (large) 1.6f else 1f),
                    LocalPlayerControlsStyle provides playerControlsStyle(playerLayoutPreset(PlayerLayout.Spotify), false),
                    LocalArtworkPreview provides { url, modifier -> FixtureArtwork(url, modifier) },
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (full) ArtworkBackdrop(look, false, artwork = track.artwork, fullScreenCover = true)
                        else SpotifyBackdrop(look)
                        SystemFrame(true) {
                            SpotifyPlayer(
                                PlayerViewState(track, true, position = 102000, duration = 236000,
                                    currentLyric = "Meet me where the night begins", nextLyric = "Follow the signal through"),
                                PlayerActions(), Modifier, motion = false, fullCover = full,
                                onBounds = { key, rect -> bounds[key] = rect },
                            )
                        }
                    }
                }
            }
        }
        val viewport = bounds.getValue("viewport")
        val controls = listOf("seek", "transport", "footer").map { bounds.getValue(it) }
        controls.forEach { rect ->
            org.junit.Assert.assertTrue(rect.width > 0 && rect.height > 0)
            org.junit.Assert.assertTrue(rect.left >= viewport.left - 1 && rect.right <= viewport.right + 1)
            org.junit.Assert.assertTrue(rect.top >= viewport.top - 1 && rect.bottom <= viewport.bottom + 1)
        }
        controls.zipWithNext().forEach { (above, below) ->
            org.junit.Assert.assertTrue("Player controls must not overlap", above.bottom <= below.top + 1)
        }
    }

}
