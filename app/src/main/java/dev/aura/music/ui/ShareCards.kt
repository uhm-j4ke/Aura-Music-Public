package dev.aura.music.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.palette.graphics.Palette
import coil.compose.AsyncImage
import dev.aura.music.data.Track
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun ShareCardDialog(
    track: Track,
    lyrics: List<String>,
    initialLine: Int,
    style: PlayerLayout,
    onClose: () -> Unit,
    onError: () -> Unit,
) {
    val context = LocalContext.current
    val credit = LocalAuraProfile.current.shareCredit
    val candidates = remember(lyrics, initialLine) {
        lyrics.withIndex().drop((initialLine - 2).coerceAtLeast(0)).take(7)
            .map { it.index to it.value.take(180) }.filter { it.second.isNotBlank() }
    }
    var chosen by remember(track.id, candidates) {
        mutableStateOf(candidates.minByOrNull { kotlin.math.abs(it.first - initialLine) }
            ?.let { setOf(it.first) }.orEmpty())
    }
    var file by remember(track, chosen, style, credit) { mutableStateOf<File?>(null) }
    var failed by remember(track, chosen, style, credit) { mutableStateOf(false) }
    val loadedCover by produceState<ShareCover?>(null, track) {
        value = ShareCover(loadShareArtwork(context, track))
    }
    LaunchedEffect(track, chosen, style, credit, loadedCover) {
        file = null
        val cover = loadedCover ?: return@LaunchedEffect
        delay(120)
        try {
            file = withContext(Dispatchers.IO) {
                val lines = candidates.filter { it.first in chosen }.map { it.second }
                writeShareCard(context, drawShareCard(track, lines, style, cover.bitmap, credit))
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (candidates.isEmpty()) "Share artwork" else "Share a lyric card") },
        text = {
            Column(Modifier.heightIn(max = 550.dp).verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val preview = file
                if (preview != null) AsyncImage(preview, "Aura share card preview",
                    Modifier.widthIn(max = 270.dp).fillMaxWidth().aspectRatio(4f / 5f), contentScale = ContentScale.Fit)
                else if (failed) Text("Couldn’t prepare the image.")
                else Text("Preparing card…")
                if (candidates.isNotEmpty()) {
                    candidates.forEach { (index, line) ->
                        FilterChip(index in chosen, {
                            chosen = if (index in chosen) chosen - index else if (chosen.size < 3) chosen + index else chosen
                        }, label = { Text(line, maxLines = 2) }, modifier = Modifier.fillMaxWidth())
                    }
                    if (chosen.isEmpty()) Text("Artwork only")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = file != null, onClick = {
                val image = file ?: return@TextButton
                try {
                    shareCardImage(context, image)
                } catch (_: Exception) {
                    onError()
                }
            }) { Text("Share image") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

internal data class ShareCover(val bitmap: Bitmap?)

internal fun shareCardImage(context: Context, image: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".share", image)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, "Aura card", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share from Aura"))
}

internal fun writeShareCard(context: Context, rendered: Bitmap): File {
    return try {
        val dir = File(context.cacheDir, "shared-cards").apply { mkdirs() }
        val expiry = System.currentTimeMillis() - 24 * 60 * 60 * 1_000L
        dir.listFiles()?.filter { it.lastModified() < expiry }?.forEach { it.delete() }
        val output = File.createTempFile("aura-", ".png", dir)
        try {
            output.outputStream().use { check(rendered.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            output
        } catch (error: Exception) {
            output.delete()
            throw error
        }
    } finally {
        rendered.recycle()
    }
}

internal fun drawShareCard(
    track: Track, lines: List<String>, style: PlayerLayout, cover: Bitmap?, credit: String? = null,
): Bitmap {
    val output = createBitmap(1080, 1350)
    val canvas = Canvas(output)
    val pulse = style == PlayerLayout.Pulse
    val classic = style == PlayerLayout.Classic
    val accent = when {
        pulse -> 0xfff4ee81
        classic -> 0xfff6cda9
        style == PlayerLayout.Ember -> 0xffff812d
        else -> 0xffcaffb4
    }.toInt()
    val ink = 0xfffaf5ff.toInt()
    val dark = (if (classic) 0xff231e22 else 0xff15121b).toInt()
    val coverSwatch = cover?.let { Palette.from(it).maximumColorCount(8).generate().getVibrantColor(dark) } ?: accent
    val swatch = androidx.core.graphics.ColorUtils.blendARGB(dark, coverSwatch, if (pulse) .46f else .25f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    paint.shader = LinearGradient(0f, 0f, 1080f, 1350f, swatch, dark, Shader.TileMode.CLAMP)
    canvas.drawPaint(paint)
    paint.shader = null
    val sans = Typeface.create("sans-serif", Typeface.BOLD)
    val display = if (classic) Typeface.create("serif", Typeface.BOLD) else sans
    val radius = if (pulse) 64f else if (classic) 25f else 16f
    cardText(canvas, "Aura", 72f, 48f, 936, 43f, ink, display, 1)
    if (lines.isEmpty()) {
        drawCardCover(canvas, paint, RectF(72f, 126f, 1008f, 1062f), cover, accent, swatch, radius)
        val titleHeight = cardText(canvas, track.title, 72f, 1085f, 936, 52f, ink, display, 2)
        cardText(canvas, track.artist, 72f, 1092f + titleHeight, 936, 30f, accent, Typeface.DEFAULT, 1)
    } else {
        drawCardCover(canvas, paint, RectF(72f, 136f, 200f, 264f), cover, accent, swatch, radius / 2)
        val titleHeight = cardText(canvas, track.title, 229f, 139f, 775, 46f, ink, display, 2)
        cardText(canvas, track.artist, 229f, 147f + titleHeight, 775, 30f, accent, Typeface.DEFAULT, 1)
        paint.color = accent
        canvas.drawRoundRect(72f, 333f, 84f, 1110f, 6f, 6f, paint)
        val text = lines.joinToString("\n\n")
        val quote = fittedCardLayout(text, 875, 750, if (lines.size == 1) 78f else 62f, ink, display)
        canvas.save()
        canvas.translate(123f, 338f + (750 - quote.height) / 2f)
        quote.draw(canvas)
        canvas.restore()
    }
    credit?.let { cardText(canvas, it, 72f, 1280f, 936, 29f, ink, Typeface.DEFAULT, 1) }
    return output
}

private fun fittedCardLayout(text: String, width: Int, height: Int, size: Float, color: Int, type: Typeface): StaticLayout {
    var fontSize = size
    while (true) {
        val layout = staticCardLayout(text, width, fontSize, color, type, Int.MAX_VALUE)
        if (layout.height <= height || fontSize <= 22f) return layout
        fontSize -= 2f
    }
}

internal fun drawCardCover(canvas: Canvas, paint: Paint, rect: RectF, cover: Bitmap?, accent: Int, tone: Int, radius: Float) {
    paint.shader = if (cover != null) BitmapShader(cover, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        val scale = maxOf(rect.width() / cover.width, rect.height() / cover.height)
        setLocalMatrix(Matrix().apply {
            setScale(scale, scale)
            postTranslate(rect.centerX() - cover.width * scale / 2f, rect.centerY() - cover.height * scale / 2f)
        })
    } else LinearGradient(rect.left, rect.top, rect.right, rect.bottom, accent, tone, Shader.TileMode.CLAMP)
    canvas.drawRoundRect(rect, radius, radius, paint)
    paint.shader = null
    if (cover == null) cardText(canvas, "♪", rect.left + rect.width() * .32f,
        rect.top + rect.height() * .24f, rect.width().toInt() / 2, rect.width() * .35f,
        0xff151219.toInt(), Typeface.DEFAULT_BOLD, 1)
}

internal fun cardText(
    canvas: Canvas, text: String, x: Float, y: Float, width: Int, size: Float, color: Int, font: Typeface, maxLines: Int,
): Int {
    val layout = staticCardLayout(text, width, size, color, font, maxLines)
    canvas.save()
    canvas.translate(x, y)
    layout.draw(canvas)
    canvas.restore()
    return layout.height
}

private fun staticCardLayout(text: String, width: Int, size: Float, color: Int, font: Typeface, maxLines: Int): StaticLayout {
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = font }
    return StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
        .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).build()
}
