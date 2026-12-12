package dev.aura.music.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

internal fun recapEntryProgress(pageOffset: Float, part: Int): Float {
    val arrival = 1f - abs(pageOffset).coerceAtMost(1f)
    val first = .18f + .084f * part
    val last = .76f + .038f * part
    return easeRecap((arrival - first) / (last - first))
}

internal fun recapLayerTravel(pageOffset: Float, reveal: Float): Float =
    pageOffset.coerceIn(-1f, 1f) * (1f - .45f * reveal)

internal fun recapBackdropBlend(progress: Float) = easeRecap(progress)

internal fun recapBloom(blend: Float): Float =
    if (blend <= 0f || blend >= 1f) 0f else sin(blend * PI).toFloat()

internal fun recapFlickStrength(pixelsPerSecond: Float, pagePixels: Int): Float {
    val pagesPerSecond = abs(pixelsPerSecond) / pagePixels.coerceAtLeast(1)
    return easeRecap((pagesPerSecond - .65f) / 2.15f)
}

internal fun recapLandingPulse(phase: Float, part: Int): Float {
    val delay = part * .062f
    val progress = ((phase - delay) / (1f - delay)).coerceIn(0f, 1f)
    if (progress == 0f || progress == 1f) return 0f
    val remaining = 1f - progress
    return sin(progress * 2 * PI).toFloat() * remaining * remaining
}

private fun easeRecap(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
