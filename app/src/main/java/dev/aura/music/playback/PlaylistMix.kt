package dev.aura.music.playback

import dev.aura.music.LOW_ENERGY_CROSSFADE
import dev.aura.music.lowEnergyOptionEnabled
import dev.aura.music.ultraLowPowerEnabled
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val MIX_PLAYLIST = "mixPlaylist"
internal const val MIX_ENTRY = "mixEntry"
internal fun playlistMixKey(id: String) = "playlistTransitions:$id"

@Serializable
internal enum class FadeShape(val label: String) {
    Smooth("Smooth"), Early("Bring in early"), Late("Bring in late");

    fun progress(fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        return when (this) {
            Smooth -> t
            Early -> t * (2f - t)
            Late -> t * t
        }
    }
}

@Serializable
internal enum class BassMode(val label: String) { Flat("Flat"), Early("Early bass"), Late("Late bass") }

@Serializable
internal enum class MixFilter(val label: String) { Off("Off"), LowPass("Low pass"), HighPass("High pass") }

@Serializable
internal data class MixTransition(
    val seconds: Int = -1,
    val shape: FadeShape = FadeShape.Smooth,
    val bass: BassMode = BassMode.Flat,
    val filter: MixFilter = MixFilter.Off,
    val midpoint: Int = 50,
    val bars: Int = 0,
    val bpm: Int = 120,
    val tempoRatio: Float = 0f,
    val beatShiftMs: Int = 0,
) {
    fun blend(progress: Float): Float {
        val x = progress.coerceIn(0f, 1f)
        val middle = midpoint.coerceIn(10, 90) / 100f
        return shape.progress(if (x < middle) .5f * x / middle else .5f + .5f * (x - middle) / (1f - middle))
    }

    fun bassCut(progress: Float) = when (bass) {
        BassMode.Flat -> 0f
        BassMode.Early -> 1f - (progress * 2f).coerceIn(0f, 1f)
        BassMode.Late -> 1f - (progress * 2f - 1f).coerceIn(0f, 1f)
    }

    val useBars get() = bars in 1..8 && bpm in 60..200
    val matched get() = useBars && tempoRatio in .92f..1.08f
    fun speedAt(progress: Float): Float {
        if (!matched) return 1f
        val t = ((progress - .74f) / .26f).coerceIn(0f, 1f)
        return tempoRatio + (1f - tempoRatio) * t * t * (3f - 2f * t)
    }
    val hasEffects get() = bass != BassMode.Flat || filter != MixFilter.Off

    fun durationMs(outgoing: Long, incoming: Long): Long {
        if (!useBars && seconds == 0) return 0L
        val shortest = when {
            outgoing <= 0 -> incoming.takeIf { it > 0 }
            incoming <= 0 -> outgoing
            else -> minOf(outgoing, incoming)
        }
        // Leave room for both the incoming and outgoing transitions on short tracks.
        val desired = if (useBars) bars * 240000L / bpm +
            (if (matched) beatShiftMs.coerceIn(-450, 450) else 0) else if (seconds in 1..12) seconds * 1000L
            else ((shortest ?: 120_000L) / 24).coerceIn(2_000L, 8_000L)
        return minOf(desired, (shortest ?: Long.MAX_VALUE) / 3).takeIf { it >= 1000 } ?: 0L
    }
}

@Serializable
internal data class PlaylistMix(
    val enabled: Boolean = false,
    val default: MixTransition = MixTransition(),
    val overrides: Map<String, MixTransition> = emptyMap(),
) {
    // Entry IDs distinguish repeated recordings. An edit only applies to the same ordered pair.
    private fun pair(from: String, to: String) = "${from.length}:$from$to"
    fun custom(from: String, to: String) = pair(from, to) in overrides
    fun transition(from: String, to: String) = overrides[pair(from, to)] ?: default
    fun edit(from: String, to: String, value: MixTransition?) = copy(
        overrides = if (value == null) overrides - pair(from, to) else overrides + (pair(from, to) to value)
    )
    fun encode() = Json.encodeToString(this)
    companion object {
        fun read(raw: String?): PlaylistMix = raw?.let {
            runCatching { Json.decodeFromString<PlaylistMix>(it) }.getOrNull()
        } ?: PlaylistMix()
    }
}

internal fun mixingSuspended(settings: Map<String, String>) =
    ultraLowPowerEnabled(settings) || lowEnergyOptionEnabled(settings, LOW_ENERGY_CROSSFADE)
