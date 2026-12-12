package dev.aura.music.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import coil.compose.AsyncImage
import dev.aura.music.analytics.ListeningSummary
import dev.aura.music.analytics.ListeningWeek
import dev.aura.music.analytics.listeningAge
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal data class RecapShareStat(val label: String, val value: String, val accentIndex: Int)

internal fun recapShareStats(summary: ListeningSummary, week: ListeningWeek, years: Map<String, Int>): List<RecapShareStat> =
    buildList {
        add(RecapShareStat("Listening animal", summary.animal.first, 4))
        summary.artists.firstOrNull()?.let { add(RecapShareStat("Top artist", it.first, 2)) }
        listeningAge(summary.songs, years, week.monday.plusDays(6).year)?.let {
            add(RecapShareStat("Listening age", it.toString(), 5))
        }
        summary.songs.firstOrNull()?.let { add(RecapShareStat("Top song", it.track.title, 1)) }
        add(RecapShareStat("Listening time", listeningDuration(summary.totalMillis), 0))
    }

@Composable
internal fun RecapShareDialog(
    summary: ListeningSummary, week: ListeningWeek, years: Map<String, Int>, appearance: InterfaceStyle,
    onClose: () -> Unit, onError: () -> Unit,
) {
    val context = LocalContext.current
    val credit = LocalAuraProfile.current.shareCredit
    val candidates = remember(summary, week, years) { recapShareStats(summary, week, years) }
    var selected by remember(week) { mutableStateOf(setOf("Listening animal")) }
    val stats = candidates.filter { it.label in selected }
    var file by remember(stats, appearance, credit) { mutableStateOf<File?>(null) }
    var failed by remember(stats, appearance, credit) { mutableStateOf(false) }
    val top = summary.songs.firstOrNull()?.track
    val includeCover = "Top song" in selected
    val cover by key(top, includeCover) {
        produceState<ShareCover?>(null) {
            value = ShareCover(if (includeCover && top != null) loadShareArtwork(context,
                dev.aura.music.data.Track(top.id, top.title, top.artist, top.album, artwork = top.artwork)) else null)
        }
    }
    LaunchedEffect(stats, appearance, credit, cover) {
        if (stats.isEmpty() || cover == null) return@LaunchedEffect
        delay(120)
        try {
            file = withContext(Dispatchers.IO) {
                writeShareCard(context, drawRecapShareCard(week, stats, appearance, credit,
                    cover?.bitmap.takeIf { includeCover }))
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Share weekly recap") },
        text = {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                if (candidates.none { it.label == "Listening age" }) {
                    Text("Calculate listening age on the recap’s last card to include it.",
                        style = MaterialTheme.typography.bodySmall)
                }
                candidates.forEach { stat ->
                    FilterChip(stat.label in selected, onClick = {
                        selected = if (stat.label in selected) selected - stat.label else selected + stat.label
                    }, label = { Text(stat.label) }, modifier = Modifier.fillMaxWidth())
                }
                val preview = file
                when {
                    preview != null -> AsyncImage(preview, "Preview of the selected recap stats",
                        Modifier.fillMaxWidth().height(280.dp), contentScale = ContentScale.Fit)
                    failed -> Text("Couldn’t prepare the image.")
                    stats.isNotEmpty() -> Text("Preparing image…")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = file != null, onClick = {
                file?.let { image -> runCatching { shareCardImage(context, image) }.onFailure { onError() } }
            }) { Text("Share image") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

internal fun drawRecapShareCard(
    week: ListeningWeek, stats: List<RecapShareStat>, style: InterfaceStyle, credit: String? = null,
    topSongCover: Bitmap? = null,
): Bitmap {
    val output = createBitmap(1080, 1920)
    val canvas = Canvas(output)
    val design = recapDesign(style)
    val (base, accent) = design.tones[stats.firstOrNull()?.accentIndex ?: 0]
    val ink = design.ink.toArgb()
    val font = Typeface.create(if (design.classic) "serif" else "sans-serif", Typeface.BOLD)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = LinearGradient(0f, 0f, 1080f, 1920f, base.toArgb(),
        lerp(base, accent, if (design.classic) .13f else .29f).toArgb(), Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    if (design.pulse) {
        listOf(OffsetSpec(120f, 540f, 640f), OffsetSpec(940f, 1320f, 730f)).forEach { glow ->
            paint.shader = RadialGradient(glow.x, glow.y, glow.radius, accent.copy(alpha = .32f).toArgb(), 0, Shader.TileMode.CLAMP)
            canvas.drawCircle(glow.x, glow.y, glow.radius, paint)
        }
    }
    paint.shader = null
    val margin = 96f
    cardText(canvas, "AURA WEEKLY", margin, 230f, 888, 32f, accent.toArgb(), font, 1)
    cardText(canvas, if (design.classic) "My week in music" else "My week\nin music", margin,
        304f, 888, if (design.classic) 78f else 104f, ink, font, 2)
    cardText(canvas, weekLabel(week), margin, 556f, 888, 40f, ink, Typeface.DEFAULT, 1)
    val cardHeight = if (stats.size <= 3) 255f else 184f
    val start = 680f + (1000f - stats.size * cardHeight) / 2
    stats.forEachIndexed { i, stat ->
        val y = start + i * cardHeight
        val statAccent = design.tones[stat.accentIndex].second
        paint.color = lerp(base, statAccent, if (design.pulse) .22f else .13f).toArgb()
        val radius = if (design.pulse) 54f else if (design.classic) 30f else 13f
        canvas.drawRoundRect(margin, y, 1080f - margin, y + cardHeight - 16f, radius, radius, paint)
        cardText(canvas, stat.label, margin + 32, y + 20, 824, 29f, statAccent.toArgb(), Typeface.DEFAULT_BOLD, 1)
        val showCover = stat.accentIndex == 1 && topSongCover != null
        cardText(canvas, stat.value, margin + 32, y + 64, if (showCover) 655 else 824,
            if (stats.size <= 3) 70f else 52f, ink, font, 2)
        if (showCover) drawCardCover(canvas, paint, RectF(815f, y + 18f, 962f, y + 165f),
            topSongCover, statAccent.toArgb(), base.toArgb(), radius / 2)
    }
    credit?.let { cardText(canvas, it, margin, 1790f, 888, 33f, ink, Typeface.DEFAULT, 1) }
    return output
}

private data class OffsetSpec(val x: Float, val y: Float, val radius: Float)
