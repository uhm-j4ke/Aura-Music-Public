package dev.aura.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun RecapStoryBackground(
    design: RecapDesign, artwork: String?, animate: Boolean, motion: RecapMotionProfile, position: () -> Float,
) {
    val cover = if (artwork == null) null else rememberSoftenedCover(downloadedArtwork(artwork), strongBlur = true)
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animate, motion.cycleMillis) {
        if (!animate) return@LaunchedEffect
        while (true) {
            delay(38L)
            phase = (phase + 38f / motion.cycleMillis) % 1f
        }
    }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        if (cover != null) SoftenedPhotoLayer(cover, design.ink)
        Canvas(Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val unit = size.minDimension
            val pagePosition = position().coerceIn(0f, design.tones.lastIndex.toFloat())
            val low = pagePosition.toInt()
            val high = (low + 1).coerceAtMost(design.tones.lastIndex)
            val blend = recapBackdropBlend(pagePosition - low)
            val (fromTone, fromAccent) = design.tones[low]
            val (toTone, toAccent) = design.tones[high]
            val tone = lerp(fromTone, toTone, blend)
            val accent = lerp(fromAccent, toAccent, blend)
            val bloom = recapBloom(blend)
            val initialPhase = .12f + (low + blend) * .11f
            val initialAngle = (initialPhase * Math.PI * 2).toFloat()
            val initialCosine = cos(initialAngle)
            val initialSine = sin(initialAngle)
            val angle = ((initialPhase + phase) * Math.PI * 2).toFloat()
            val tintAlpha = if (cover == null) 1f else if (design.pulse) .86f else .92f
            if (bloom == 0f) drawRect(tone.copy(alpha = tintAlpha))
            else {
                val sweep = .26f * bloom
                drawRect(Brush.verticalGradient(
                    0f to lerp(fromTone, toTone, (blend - sweep).coerceAtLeast(0f)).copy(alpha = tintAlpha),
                    .5f to tone.copy(alpha = tintAlpha),
                    1f to lerp(fromTone, toTone, (blend + sweep).coerceAtMost(1f)).copy(alpha = tintAlpha),
                    startY = 0f, endY = height,
                ))
            }
            val approach = .5f + .5f * (initialCosine + (cos(angle) - initialCosine) * motion.drift)
            val drift = initialSine + (sin(angle) - initialSine) * motion.drift
            val a = Offset(width * (.08f + .33f * approach - .08f * bloom), height * (.35f - .16f * drift - .09f * bloom))
            val b = Offset(width * (.92f - .29f * approach + .06f * bloom), height * (.62f + .12f * drift + .11f * bloom))
            val depth = (if (design.pulse) .47f else if (design.classic) .27f else .35f) + .13f * bloom
            val radius = unit * (if (design.pulse) .64f else .57f) * (1f + .46f * bloom)
            val pigment = if (design.classic) lerp(accent, Color.White, .46f) else accent
            recapGlow(a, radius, pigment, depth)
            recapGlow(b, radius * .86f, pigment, depth)
            val distance = (b - a).getDistance()
            val bridge = ((radius * 1.35f - distance) / radius).coerceIn(0f, 1f)
            if (bridge > 0) recapGlow((a + b) / 2f, radius * .72f, pigment, bridge * depth * .67f)
            recapGlow(Offset(width * .73f, height * (.88f - .13f * bloom)), radius, pigment, depth * .35f)

            val wash = if (design.classic) tone.copy(.46f) else tone.copy(.32f)
            drawRect(Brush.verticalGradient(listOf(wash, wash.copy(.20f), wash),
                startY = 0f, endY = height))

            if (design.pulse) {
                drawStar(accent.copy(.87f), Offset(width * .13f, height * (.22f + drift * .012f)), unit * .053f)
                drawStar(accent.copy(.64f), Offset(width * .86f, height * (.76f - drift * .010f)), unit * .036f)
                drawStar(accent.copy(.57f), Offset(width * .81f, height * .20f), unit * .018f)
                drawCircle(accent.copy(.60f), unit * .013f, Offset(width * .19f, height * .78f))
                drawCircle(accent.copy(.43f), unit * .012f, Offset(width * .90f, height * .32f))
                listOf(.39f, .46f, .53f).forEach { lane ->
                    drawArc(accent.copy(.13f), 200f, 84f, false,
                        topLeft = Offset(width * .82f, height * lane), size = Size(unit * .32f, unit * .32f),
                        style = Stroke(1.5f))
                }
            } else {
                val border = accent.copy(if (design.classic) .30f else .17f)
                val inset = unit * .043f
                listOf(.126f, .872f).forEach { y ->
                    drawLine(border, Offset(inset, height * y), Offset(width - inset, height * y),
                        strokeWidth = 1.2f)
                }
                if (design.classic) {
                    drawStar(accent.copy(.45f), Offset(width * .15f, height * .23f), unit * .020f)
                    drawStar(accent.copy(.45f), Offset(width * .85f, height * .78f), unit * .020f)
                }
            }
        }
    }
}

private fun DrawScope.recapGlow(center: Offset, radius: Float, pigment: Color, strength: Float) {
    if (radius <= 0f || strength <= 0f) return
    drawCircle(Brush.radialGradient(
        0f to pigment.copy(strength),
        .38f to pigment.copy(strength * .78f),
        .72f to pigment.copy(strength * .26f),
        1f to Color.Transparent,
        center = center, radius = radius,
    ), radius = radius, center = center)
}

private fun DrawScope.drawStar(color: Color, center: Offset, radius: Float) {
    val x = center.x
    val y = center.y
    val middle = radius * .22f
    drawPath(Path().apply {
        moveTo(x, y - radius)
        lineTo(x + middle, y - middle)
        lineTo(x + radius, y)
        lineTo(x + middle, y + middle)
        lineTo(x, y + radius)
        lineTo(x - middle, y + middle)
        lineTo(x - radius, y)
        lineTo(x - middle, y - middle)
        close()
    }, color)
}

/** Original, flat geometric stickers. Each animal uses the active slide’s own ink and accents. */
@Composable
internal fun RecapAnimalArt(animal: String, accent: Color, tone: Color, design: RecapDesign, modifier: Modifier) {
    Canvas(modifier) {
        withTransform({
            scale(size.width / 200f, size.height / 200f, Offset.Zero)
        }) {
            val ink = if (design.classic) Color(0xff31202c) else lerp(tone, Color(0xff131323), .53f)
            val cream = if (design.classic) Color(0xfffffae4) else Color(0xfffff1cb)
            val pink = if (animal == "Wandering fox") Color(0xfff88454) else lerp(accent, Color(0xfff077a6), .4f)
            val shape = design.corner.value * .92f
            drawRoundRect(accent, topLeft = Offset(10f, 10f), size = Size(180f, 180f),
                cornerRadius = CornerRadius(shape))
            drawStar(cream, Offset(36f, 44f), 10f)
            drawStar(cream, Offset(162f, 62f), 12f)
            drawCircle(cream, 3f, Offset(151f, 156f))
            when (animal) {
                "Night owl" -> {
                    drawRoundRect(ink, Offset(48f, 61f), Size(104f, 107f), CornerRadius(33f))
                    drawPath(artPolygon(48f, 91f, 48f, 54f, 77f, 73f, 125f, 73f, 152f, 54f, 152f, 91f), ink)
                    drawOval(pink, Offset(69f, 116f), Size(62f, 43f))
                    drawCircle(cream, 21f, Offset(76f, 100f))
                    drawCircle(cream, 21f, Offset(124f, 100f))
                    drawCircle(ink, 8f, Offset(79f, 102f))
                    drawCircle(ink, 8f, Offset(121f, 102f))
                    drawPath(artPolygon(92f, 113f, 108f, 113f, 100f, 124f), Color(0xffffa14f))
                    drawRoundRect(cream, Offset(72f, 161f), Size(18f, 8f), CornerRadius(4f))
                    drawRoundRect(cream, Offset(110f, 161f), Size(18f, 8f), CornerRadius(4f))
                }
                "Wandering fox" -> {
                    drawPath(artPolygon(40f, 60f, 78f, 82f, 122f, 82f, 160f, 60f, 151f, 122f, 100f, 159f, 49f, 122f), ink)
                    drawPath(artPolygon(49f, 69f, 84f, 90f, 116f, 90f, 151f, 69f, 143f, 114f, 100f, 151f, 57f, 114f), pink)
                    drawPath(artPolygon(61f, 113f, 100f, 129f, 139f, 113f, 100f, 151f), cream)
                    drawCircle(ink, 5f, Offset(78f, 111f))
                    drawCircle(ink, 5f, Offset(122f, 111f))
                    drawCircle(ink, 7f, Offset(100f, 132f))
                }
                else -> {
                    drawPath(artPolygon(39f, 97f, 64f, 103f, 83f, 139f, 44f, 134f), ink)
                    drawOval(ink, Offset(54f, 93f), Size(96f, 65f))
                    drawCircle(ink, 29f, Offset(120f, 89f))
                    drawOval(if (animal == "Bowerbird") Color(0xff7aced8) else pink, Offset(70f, 105f), Size(62f, 37f))
                    drawPath(artPolygon(146f, 83f, 168f, 92f, 146f, 101f), cream)
                    drawCircle(cream, 5f, Offset(127f, 80f))
                    drawLine(ink, Offset(101f, 148f), Offset(95f, 164f), 5f)
                    drawLine(ink, Offset(112f, 148f), Offset(121f, 164f), 5f)
                }
            }
        }
    }
}

private fun artPolygon(vararg corners: Float) = Path().apply {
    moveTo(corners[0], corners[1])
    for (i in 2 until corners.size step 2) lineTo(corners[i], corners[i + 1])
    close()
}
