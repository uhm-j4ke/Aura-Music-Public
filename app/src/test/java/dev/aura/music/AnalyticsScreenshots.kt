package dev.aura.music

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import dev.aura.music.analytics.*
import dev.aura.music.data.Track
import dev.aura.music.ui.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test

class AnalyticsScreenshots {
    @Test fun longListeningTimeUsesOneLine() {
        paparazzi.snapshot("long-listening-time") {
            Theme {
                val density = androidx.compose.ui.platform.LocalDensity.current
                CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density.density, 1.20f)) {
                    Box(Modifier.width(310.dp).background(Color(0xff1d172c)).padding(16.dp)) {
                        AnalyticsSummary(3_413L * 60 * 60_000 + 56 * 60_000L, 12_490, 4_391)
                    }
                }
            }
        }
    }
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(
            screenWidth = 1440, screenHeight = 3088, xdpi = 560, ydpi = 560,
            density = Density.create(560), softButtons = false,
        ),
        theme = "android:Theme.Material.NoActionBar.Fullscreen",
        appCompatEnabled = false,
        useDeviceResolution = true,
    )

    private val zone = ZoneId.of("UTC")
    private val week = ListeningWeek(LocalDate.of(2026, 11, 23))
    private val night = ListeningTrack("night", "Afterglow", "Mira Vale", "Night Windows", "preview:night")
    private val bloom = ListeningTrack("blue", "Everything In Bloom", "Nova Lane", "Indigo Bloom", "preview:blue")
    private val slow = ListeningTrack("sunset", "Slow Motion", "The North Coast", "Coastal", "preview:sunset")
    private val history = listOf(night, bloom, night, slow, night, night, bloom, night, slow, night, bloom, slow)
        .mapIndexed { index, track ->
            Listen(index.toString(), track, week.start(zone) + (5L - index / 3) * 86_400_000 + (22L - index % 3) * 3_600_000,
                (240_000L - (index % 3) * 39_000L))
        }
    private val summary = summarizeListening(history, zone)

    @Test fun analyticsHistoryAndRecap() {
        paparazzi.snapshot(name = "analytics-history") {
            Theme {
                Column(Modifier.fillMaxSize().background(Color(0xff1d172c))
                    .verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Text("Analytics", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                    AnalyticsOverview(summary, 7, "History", {}, {}, {}, week, {}, onTrends = {})
                }
            }
        }
    }

    @Test fun analyticsArtistRanking() {
        paparazzi.snapshot(name = "analytics-artists") {
            Theme {
                Column(Modifier.fillMaxSize().background(Color(0xff1d172c)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Text("Analytics", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
                    AnalyticsOverview(summary, 7, "Artists", {}, {}, {}, week, {}, onTrends = {})
                }
            }
        }
    }

    @Test fun analyticsKeepsFullFilterLabelsWithLargeText() {
        InterfaceStyle.available.forEach { appearance ->
            paparazzi.snapshot(name = "analytics-large-${appearance.name.lowercase()}") {
                Theme {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                        androidx.compose.ui.unit.Density(density.density, 1.55f)) {
                        Column(Modifier.width(294.dp).fillMaxHeight().background(Color(0xff1d172c))
                            .verticalScroll(rememberScrollState()).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AnalyticsOverview(summary, 0, "Albums", {}, {}, {}, week, {},
                                appearance = appearance, onTrends = {})
                        }
                    }
                }
            }
        }
    }

    @Test fun storiesUseListeningData() {
        mapOf(0 to "weekly-overview", 1 to "weekly-repeat", 2 to "weekly-artists", 3 to "weekly-rhythm",
            4 to "weekly-animal", 5 to "weekly-age").forEach { (page, label) ->
            paparazzi.snapshot(name = label) {
                Theme {
                    WeeklyRecap(summary, week, mapOf(night.id to 2017, bloom.id to 2011, slow.id to 1997),
                        yearsLoading = false, canLoadYears = false, onLoadYears = {}, onClose = {}, initialPage = page)
                }
            }
        }
    }

    @Test fun everyAppearanceHasItsOwnFullScreenRecap() {
        InterfaceStyle.available.forEach { appearance ->
            paparazzi.snapshot(name = "recap-${appearance.name.lowercase()}") {
                Theme {
                    WeeklyRecap(summary, week, emptyMap(), yearsLoading = false, canLoadYears = false,
                        onLoadYears = {}, onClose = {}, initialPage = 1, appearance = appearance)
                }
            }
        }
    }

    @Test fun recapShareCardsDifferAcrossAppAppearances() {
        val chosen = recapShareStats(summary, week, mapOf(night.id to 2017, bloom.id to 2011))
        val cover = fixtureCover()
        val directory = File("build/aura-0.13.1-card-fixtures").apply { mkdirs() }
        InterfaceStyle.available.forEach { appearance ->
            val image = drawRecapShareCard(week, chosen, appearance, "Aria is on Aura!", cover)
            org.junit.Assert.assertEquals(1080, image.width)
            org.junit.Assert.assertEquals(1920, image.height)
            org.junit.Assert.assertEquals(0xfff4c383.toInt(), image.getPixel(902, 1323))
            paparazzi.snapshot(name = "recap-share-${appearance.name.lowercase()}") {
                androidx.compose.foundation.Image(image.asImageBitmap(), "Weekly recap share card",
                    Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
            }
            File(directory, "recap-${appearance.name.lowercase()}.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            image.recycle()
        }
        cover.recycle()
    }

    @Test fun rendersShareImagesWithSameExporterUsedByApp() {
        val song = Track(night.id, night.title, night.artist, night.album)
        val cover = fixtureCover()
        val directory = File("build/aura-0.13.1-card-fixtures").apply { mkdirs() }
        mapOf("artwork-card" to emptyList(),
            "lyric-card" to listOf("Let the city fade away", "We can stay in the afterglow")).forEach { (kind, lines) ->
            val image = drawShareCard(song, lines, PlayerLayout.Pulse, cover, "Aria is on Aura!")
            check(image.width == 1080 && image.height == 1350)
            val (x, y) = if (lines.isEmpty()) 632 to 505 else 153 to 188
            org.junit.Assert.assertEquals(0xfff4c383.toInt(), image.getPixel(x, y))
            File(directory, "$kind.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            image.recycle()
        }
        cover.recycle()
    }

    private fun fixtureCover(): Bitmap {
        val cover = Bitmap.createBitmap(380, 380, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cover)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 380f, 380f, 0xff312461.toInt(), 0xffde806d.toInt(), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, 380f, 380f, paint)
        paint.shader = null
        paint.color = 0xfff4c383.toInt()
        canvas.drawCircle(228f, 154f, 91f, paint)
        paint.color = 0xff83476f.toInt()
        canvas.drawOval(-35f, 232f, 427f, 475f, paint)
        return cover
    }

    @Composable
    private fun Theme(content: @Composable () -> Unit) {
        MaterialTheme(colorScheme = darkColorScheme(surface = Color(0xff1d172c), primary = Color(0xffe7cfab),
            surfaceContainerLow = Color(0xff302343))) {
            CompositionLocalProvider(LocalInterfaceMotion provides false, LocalPulseInterface provides true,
                LocalContentColor provides MaterialTheme.colorScheme.onSurface,
                LocalArtworkPreview provides { url, modifier -> CoverFixture(url, modifier) },
                LocalSoftenedArtworkPreview provides { previewBlur }) { content() }
        }
    }

    private val previewBlur by lazy {
        Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply {
            val colors = intArrayOf(0xff704ab5.toInt(), 0xffdd887a.toInt(), 0xff372457.toInt())
            Canvas(this).drawRect(0f, 0f, 32f, 32f, Paint().apply {
                shader = LinearGradient(4f, 6f, 30f, 30f, colors, null, Shader.TileMode.CLAMP)
            })
        }
    }

    @Composable
    private fun CoverFixture(url: String?, modifier: Modifier) {
        val warm = url != "preview:blue"
        val base = if (warm) Color(0xff48316e) else Color(0xff14507b)
        Canvas(modifier.background(Brush.linearGradient(listOf(base, if (warm) Color(0xffdb806e) else Color(0xff85c7c9))))) {
            drawCircle(Color(0xffffc789), size.width * .24f, Offset(size.width * .60f, size.height * .40f))
            drawPath(Path().apply {
                moveTo(0f, size.height * .76f)
                cubicTo(size.width * .3f, size.height * .49f, size.width * .6f, size.height * .91f, size.width, size.height * .66f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }, base.copy(.75f))
        }
    }
}
