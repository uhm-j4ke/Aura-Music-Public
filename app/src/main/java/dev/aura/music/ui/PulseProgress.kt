package dev.aura.music.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal data class PulseProgressSpan(val start: Float, val end: Float)

internal fun pulseProgressFraction(progress: Float?): Float? =
    progress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)

internal fun pulseActivitySpan(phase: Float): PulseProgressSpan {
    val angle = 2f * PI.toFloat() * phase
    val center = .5f + .36f * sin(angle)
    val halfLength = .10f + .08f * (1f + cos(angle)) / 2f
    return PulseProgressSpan((center - halfLength).coerceAtLeast(0f), (center + halfLength).coerceAtMost(1f))
}

@Composable
private fun animatedPulsePhase(durationMillis: Int): State<Float>? {
    if (!LocalInterfaceMotion.current || !LocalNavigationActive.current || LocalAppMotion.current?.continuous == false) {
        return null
    }
    return rememberInfiniteTransition(label = "Pulse loading").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis, easing = LinearEasing)),
        label = "Pulse wave phase",
    )
}

@Composable
internal fun AuraProgressBar(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
) {
    if (LocalPulseInterface.current) PulseProgressBar(modifier, progress)
    else if (progress == null) LinearProgressIndicator(modifier)
    else LinearProgressIndicator(progress, modifier)
}

@Composable
internal fun PulseProgressBar(modifier: Modifier = Modifier, progress: (() -> Float)? = null) {
    val fraction = pulseProgressFraction(progress?.invoke())
    val phase = if (fraction == null || fraction > 0f && fraction < 1f) animatedPulsePhase(1_650) else null
    val color = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = .19f)
    val path = remember { Path() }
    val semantics = if (fraction == null) Modifier.progressSemantics() else Modifier.progressSemantics(fraction)
    Canvas(modifier.fillMaxWidth().height(16.dp).then(semantics)) {
        val amplitude = 2.7.dp.toPx()
        val line = 3.5.dp.toPx()
        val inset = line / 2f
        val span = maxOf(0f, size.width - inset * 2f)
        val current = (phase?.value ?: 0f) + .30f
        val active = if (fraction == null) pulseActivitySpan(current) else PulseProgressSpan(0f, fraction)
        val left = inset + active.start * span
        val right = inset + active.end * span
        val end = inset + span
        val gap = 7.dp.toPx()
        val middle = size.height / 2f
        scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
            if (left - gap > inset) drawRail(inset, left - gap, middle, track, line)
            val remaining = if (fraction == 0f) inset else right + gap
            if (remaining < end) drawRail(remaining, end, middle, track, line)
            if (fraction != null && right + gap < end) drawCircle(color, line / 2f, Offset(end, middle))
            if (right > left) {
                val wavelength = 21.dp.toPx()
                val step = wavelength / 8f
                val angle = current * 2f * PI.toFloat()
                path.rewind()
                path.moveTo(left, middle)
                var x = left + step
                while (x < right) {
                    val edge = minOf(1f, (x - left) / step / 2f, (right - x) / step / 2f)
                    path.lineTo(x, middle + amplitude * edge * sin(x / wavelength * 2f * PI.toFloat() - angle))
                    x += step
                }
                path.lineTo(right, middle)
                drawPath(path, color, style = Stroke(width = line, cap = StrokeCap.Round))
            }
        }
    }
}

private fun DrawScope.drawRail(start: Float, end: Float, y: Float, color: Color, thickness: Float) {
    drawLine(color, Offset(start, y), Offset(end, y), thickness, StrokeCap.Round)
}

@Composable
internal fun PulseLoadingGlyph(modifier: Modifier, color: Color) {
    val phase = animatedPulsePhase(1_350)
    val path = remember { Path() }
    Canvas(modifier.progressSemantics()) {
        val moment = (phase?.value ?: 0f) * 2f * PI.toFloat()
        val morph = (1f - cos(moment)) / 2f
        val radius = size.minDimension * .46f
        path.rewind()
        for (step in 0..80) {
            val angle = step / 80f * 2f * PI.toFloat()
            val petal = .83f + .13f * ((1f - morph) * cos(5f * angle) + morph * cos(8f * angle))
            val x = center.x + radius * petal * cos(angle + moment)
            val y = center.y + radius * petal * sin(angle + moment)
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path, color)
    }
}
