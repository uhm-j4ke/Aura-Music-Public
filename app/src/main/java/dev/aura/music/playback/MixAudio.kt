@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music.playback

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.audio.DefaultAudioSink
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.exp

/** Only the temporary incoming deck gets an effect. Always finish dry before the player handoff. */
internal class MixRenderers(context: Context, private val mix: MixTransition, private val duration: Long) :
    DefaultRenderersFactory(context) {
    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean) =
        DefaultAudioSink.Builder(context).setAudioProcessors(arrayOf(MixProcessor(mix, duration))).build()
}

private class MixProcessor(val mix: MixTransition, val duration: Long) : BaseAudioProcessor() {
    private var tone: MixTone? = null
    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() { tone = null }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val filter = tone ?: MixTone(mix, duration, inputAudioFormat.sampleRate, inputAudioFormat.channelCount).also { tone = it }
        val output = replaceOutputBuffer(inputBuffer.remaining())
        while (inputBuffer.remaining() >= 2) output.putShort(filter.sample(inputBuffer.short))
        if (inputBuffer.hasRemaining()) output.put(inputBuffer)
        output.flip()
    }
}

internal class MixTone(private val mix: MixTransition, duration: Long, rate: Int, private val channels: Int) {
    private val low = FloatArray(channels)
    private val band = FloatArray(channels)
    private val bassAlpha = (1 - exp(-2 * PI * 160 / rate)).toFloat()
    private val filterAlpha = (1 - exp(-2 * PI * (if (mix.filter == MixFilter.LowPass) 850 else 620) / rate)).toFloat()
    private val samples = (rate.toLong() * duration * channels / 1000).coerceAtLeast(1L)
    private var cursor = 0L

    fun sample(input: Short): Short {
        if (cursor >= samples) return input
        val channel = (cursor % channels).toInt()
        val progress = cursor++.toFloat() / samples
        low[channel] += bassAlpha * (input - low[channel])
        val dry = input - low[channel] * mix.bassCut(progress)
        band[channel] += filterAlpha * (dry - band[channel])
        val wet = when (mix.filter) {
            MixFilter.LowPass -> band[channel]
            MixFilter.HighPass -> dry - band[channel]
            MixFilter.Off -> dry
        }
        return (wet + (dry - wet) * progress).toInt().coerceIn(-32768, 32767).toShort()
    }
}
