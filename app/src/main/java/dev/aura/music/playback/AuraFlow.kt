package dev.aura.music.playback

import dev.aura.music.data.Track
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.*

internal const val FLOW_LINK = "flowTransition"

@Serializable
internal data class FlowLink(val next: String, val value: MixTransition, val manual: Boolean = false) {
    fun encode() = Json.encodeToString(this)
    companion object {
        fun read(raw: String?) = raw?.let { runCatching { Json.decodeFromString<FlowLink>(it) }.getOrNull() }
    }
}

internal data class FlowRow(val entry: String, val track: Track, val audio: FlowFeatures?, val link: FlowLink? = null)
internal data class FlowPlan(val rows: List<FlowRow>) {
    val analysed = rows.count { it.audio != null }
    val matched = rows.count { it.link?.value?.matched == true }
}

private fun keyDistance(a: Int?, b: Int?): Double {
    if (a == null || b == null) return .5
    // Relative major and minor share a position on the circle of fifths.
    fun fifth(k: Int) = ((k + if (k >= 12) 3 else 0) * 7) % 12
    val d = abs(fifth(a) - fifth(b))
    return min(d, 12 - d) / 6.0
}

private fun ratio(a: Int, b: Int): Double {
    val rate = a.toDouble() / b
    return when {
        rate < 2.0 / 3 -> rate * 2
        rate > 4.0 / 3 -> rate * .5
        else -> rate
    }
}

private fun cost(a: FlowRow, b: FlowRow): Double {
    if (a.track.id == b.track.id) return 10.0
    val x = a.audio ?: return 3.0
    val y = b.audio ?: return 3.0
    val bpm = x.outro?.bpm ?: x.tempo
    val next = y.intro?.bpm ?: y.tempo
    val tempo = if (bpm == null || next == null) .75 else min(1.0, abs(ratio(bpm, next) - 1) * 6)
    return tempo + .65 * keyDistance(x.key, y.key) + .75 * abs(x.energy - y.energy) / 100
}

internal fun flowTransition(a: FlowRow, b: FlowRow): MixTransition {
    val x = a.audio ?: return MixTransition()
    val y = b.audio ?: return MixTransition()
    val outgoing = x.outro
    val incoming = y.intro
    val rising = y.energy - x.energy
    val rate = if (outgoing != null && incoming != null) ratio(outgoing.bpm, incoming.bpm) else 0.0
    val compatible = keyDistance(x.key, y.key) <= .5
    if (outgoing == null || incoming == null || abs(rate - 1) > .08001) {
        return MixTransition(if (compatible) 4 else 2, if (rising > 15) FadeShape.Late else FadeShape.Smooth)
    }
    val bars = if (compatible && abs(rising) < 25) 4 else 2
    val beat = 60000.0 / outgoing.bpm
    // The incoming beat occurs phase / rate after launch. Align it with the
    // outgoing grid, shifting the nominal bar boundary by at most half a beat.
    val delta = incoming.phase / rate - outgoing.phase
    val shift = (delta - round(delta / beat) * beat).roundToInt()
    val result = MixTransition(bars = bars, bpm = outgoing.bpm, beatShiftMs = shift, tempoRatio = rate.toFloat(),
        bass = if (rising >= 0) BassMode.Late else BassMode.Early,
        shape = if (rising > 15) FadeShape.Late else FadeShape.Smooth,
        filter = if (!compatible) MixFilter.HighPass else MixFilter.Off)
    for (count in listOf(bars, 2, 1).distinct()) {
        val candidate = result.copy(bars = count)
        val target = candidate.durationMs(0L, 0L)
        if (target >= 1800L && candidate.durationMs(a.track.duration, b.track.duration) == target) return candidate
    }
    return MixTransition()
}

/** Stable nearest-neighbour ordering. User-edited neighbours form indivisible blocks.
 * Missing audio stays in place. Never sort or deduplicate the library itself. */
internal fun planFlow(
    tracks: List<Pair<String, Track>>, features: Map<String, FlowFeatures>,
    mix: PlaylistMix, arrange: Boolean = true,
): FlowPlan {
    val blocks = mutableListOf<MutableList<FlowRow>>()
    for ((id, track) in tracks) {
        val previous = blocks.lastOrNull()?.last()
        if (previous == null || !mix.custom(previous.entry, id)) blocks.add(mutableListOf())
        blocks.last().add(FlowRow(id, track, features[track.id]))
    }
    val ordered = mutableListOf<FlowRow>()
    var i = 0
    while (i < blocks.size) {
        if (!arrange || blocks[i].any { it.audio == null }) {
            ordered.addAll(blocks[i++])
            continue
        }
        val start = i
        while (i < blocks.size && blocks[i].all { it.audio != null }) i++
        val candidates = blocks.subList(start, i).toMutableList()
        ordered.addAll(candidates.removeAt(0))
        while (candidates.isNotEmpty()) {
            val last = ordered.last()
            val index = candidates.indices.minBy { cost(last, candidates[it].first()) }
            ordered.addAll(candidates.removeAt(index))
        }
    }
    return FlowPlan(ordered.mapIndexed { index, a ->
        val b = ordered.getOrNull(index + 1) ?: return@mapIndexed a
        val manual = mix.custom(a.entry, b.entry)
        val value = when {
            a.track.id == b.track.id -> MixTransition(0)
            manual -> mix.transition(a.entry, b.entry)
            a.track.album.isNotBlank() && a.track.album.trim().equals(b.track.album.trim(), true) -> MixTransition(0)
            else -> flowTransition(a, b)
        }
        a.copy(link = FlowLink(b.entry, value, manual))
    })
}
