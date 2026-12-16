package dev.aura.music.playback

import kotlinx.serialization.Serializable
import kotlin.math.*

/** Phase is in milliseconds from the first sample of the window. */
@Serializable
internal data class BeatGrid(val bpm: Int, val phase: Int)

@Serializable
internal data class FlowFeatures(
    val intro: BeatGrid?, val outro: BeatGrid?, val key: Int?, val energy: Int,
) {
    val tempo get() = intro?.bpm ?: outro?.bpm
    val keyName get() = key?.let { notes[it % 12] + if (it >= 12) "m" else "" }
    companion object {
        private val notes = listOf("C","C♯","D","E♭","E","F","F♯","G","A♭","A","B♭","B")
    }
}

internal data class AudioWindow(val mono: FloatArray, val rate: Double, val startMs: Long = 0)
private data class Spectrum(val beat: BeatGrid?, val chroma: DoubleArray, val energy: Double)

/** 10 ms onset envelope. Accents from the bass and the full signal are combined.
 * Search for a repeating grid, then fold the onsets over one period to locate its phase. */
private fun beatGrid(onsets: DoubleArray): BeatGrid? {
    if (onsets.size < 600) return null
    val mean = onsets.average()
    val peaks = DoubleArray(onsets.size) { (onsets[it] - mean * 1.4).coerceAtLeast(0.0) }
    val power = peaks.sumOf { it * it }
    if (power < 1e-5 || peaks.count { it > mean } < 7) return null
    fun correlation(lag: Double): Double {
        val whole = lag.toInt()
        val f = lag - whole
        var sum = 0.0
        for (i in 0 until peaks.size - whole - 1)
            sum += peaks[i] * (peaks[i + whole] * (1 - f) + peaks[i + whole + 1] * f)
        return sum / power
    }
    var best = 0
    var score = 0.0
    val scores = DoubleArray(181)
    for (bpm in 70..180) {
        val period = 6000.0 / bpm
        val value = (correlation(period) + .70 * correlation(2 * period) +
            .45 * correlation(3 * period) + .35 * correlation(4 * period)) *
            (1 - .07 * abs(ln(bpm / 120.0)))
        scores[bpm] = value
        if (value > score) { best = bpm; score = value }
    }
    if (score < .42) return null
    // Quantisation favours exact whole-frame lags (e.g. 75 over 37.5 frames).
    // Prefer double time only with strong evidence at the intervening beats.
    if (best <= 90 && scores[best * 2] > score * .66 &&
        correlation(3000.0 / best) > correlation(6000.0 / best) * .55) best *= 2
    val period = 6000.0 / best
    val votes = DoubleArray(period.roundToInt())
    for (i in peaks.indices) {
        val bin = ((i % period) / period * votes.size).roundToInt() % votes.size
        votes[bin] += peaks[i]
    }
    fun strength(i: Int) = (-2..2).sumOf { votes[(i + it + votes.size) % votes.size] }
    val centre = votes.indices.maxBy { i ->
        (-2..2).sumOf { votes[(i + it + votes.size) % votes.size] * (3 - abs(it)) }
    }
    if (strength(centre) < .20 * votes.sum()) return null
    return BeatGrid(best, (centre * period * 10 / votes.size).roundToInt())
}

private fun spectrum(window: AudioWindow): Spectrum? {
    val x = window.mono
    val rate = window.rate
    if (rate < 2400 || x.size < rate * 2) return null
    val frames = (x.size * 100 / rate).toInt()
    var low = 0.0
    val alpha = 1 - exp(-2 * PI * 160 / rate)
    var previous = 0.0
    var sum = 0.0
    val onset = DoubleArray(frames)
    for (i in onset.indices) {
        var level = 0.0
        val begin = (i * rate / 100).toInt()
        val end = ((i + 1) * rate / 100).toInt().coerceAtMost(x.size)
        for (j in begin until end) {
            val v = x[j].toDouble()
            low += alpha * (v - low)
            sum += v * v
            level += v * v + 2 * low * low
        }
        val loudness = ln(1 + 60 * sqrt(level / (end - begin)))
        onset[i] = max(0.0, loudness - previous)
        previous = .72 * loudness + .28 * previous
    }
    val rms = sqrt(sum / x.size)
    if (rms < .0003) return null
    // Goertzel filters across three octaves. Normalise each frame to avoid a single
    // loud chord overwhelming the tonal distribution of the whole passage.
    val n = (rate * .18).roundToInt()
    val hann = DoubleArray(n) { .5 - .5 * cos(2 * PI * it / (n - 1)) }
    val coeff = DoubleArray(36) { 2 * cos(2 * PI * 130.81278 * 2.0.pow(it / 12.0) / rate) }
    val chroma = DoubleArray(12)
    val frame = DoubleArray(n)
    val bins = DoubleArray(12)
    for (offset in 0..x.size - n step n) {
        for (i in frame.indices) frame[i] = x[i + offset] * hann[i]
        bins.fill(0.0)
        for (k in coeff.indices) {
            var a = 0.0
            var b = 0.0
            val c = coeff[k]
            for (v in frame) {
                val next = v + c * a - b
                b = a
                a = next
            }
            bins[k % 12] += sqrt(max(0.0, a * a + b * b - c * a * b))
        }
        val total = bins.sum()
        if (total > .1) for (k in bins.indices) chroma[k] += bins[k] / total
    }
    val energy = ((20 * log10(rms) + 42) * 2.4 + onset.average() * 160).coerceIn(0.0, 100.0)
    return Spectrum(beatGrid(onset), chroma, energy)
}

private val major = doubleArrayOf(6.35,2.23,3.48,2.33,4.38,4.09,2.52,5.19,2.39,3.66,2.29,2.88)
private val minor = doubleArrayOf(6.33,2.68,3.52,5.38,2.60,3.53,2.54,4.75,3.98,2.69,3.34,3.17)

private fun musicalKey(chroma: DoubleArray): Int? {
    val mean = chroma.average()
    val norm = sqrt(chroma.sumOf { (it - mean).pow(2) })
    if (norm < .001) return null
    val scores = DoubleArray(24) { key ->
        val template = if (key < 12) major else minor
        val avg = template.average()
        template.indices.sumOf { (template[it] - avg) * (chroma[(it + key) % 12] - mean) } /
            (norm * sqrt(template.sumOf { (it - avg).pow(2) }))
    }
    val best = scores.indices.maxBy { scores[it] }
    return best.takeIf { scores[best] >= .55 && scores[best] - scores.filterIndexed { i, _ -> i != best }.max() >= .035 }
}

internal fun analyseWindows(head: AudioWindow?, tail: AudioWindow?, lengthMs: Long): FlowFeatures? {
    val first = head?.let(::spectrum)
    val last = if (head === tail) first else tail?.let(::spectrum)
    val available = listOfNotNull(first, last)
    if (available.isEmpty()) return null
    val key = musicalKey(DoubleArray(12) { k -> available.sumOf { it.chroma[k] } })
    fun phase(grid: BeatGrid?, offset: Long): BeatGrid? = grid?.let {
        val period = 60000.0 / it.bpm
        it.copy(phase = (((it.phase + offset) % period + period) % period).roundToInt())
    }
    // Express the ending beat relative to the end of the song, independent of the seek point.
    return FlowFeatures(phase(first?.beat, head?.startMs ?: 0),
        phase(last?.beat, (tail?.startMs ?: 0) - lengthMs), key, available.map { it.energy }.average().roundToInt())
}
