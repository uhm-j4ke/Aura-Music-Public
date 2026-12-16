@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder

import dev.aura.music.data.Track
import dev.aura.music.playback.*
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class AuraFlowTest {
    private fun signal(bpm: Int, chord: List<Double>, offset: Double = 0.0, volume: Double = 1.0,
        rate: Double = 4410.0): AudioWindow {
        val mono = FloatArray((rate * 16).roundToInt()) { i ->
            val t = i / rate
            val dt = (t - offset + 60.0 / bpm) % (60.0 / bpm)
            val kick = exp(-dt * 50) * .65 * sin(2 * PI * 73 * dt)
            ((kick + chord.sumOf { .10 * sin(2 * PI * it * t) }) * volume).toFloat()
        }
        return AudioWindow(mono, rate)
    }
    private val c = listOf(261.626, 329.628, 391.995)
    private val am = listOf(220.0, 261.626, 329.628)
    private val songs = (0..5).map { "entry$it" to Track("song$it", "Title $it", "Artist $it", duration = 180000) }
    private fun audio(bpm: Int, key: Int = 0, energy: Int = 65) =
        FlowFeatures(BeatGrid(bpm, 100), BeatGrid(bpm, 180), key, energy)
    private fun row(index: Int, bpm: Int) = FlowRow(songs[index].first, songs[index].second, audio(bpm))

    @Test fun tempoAndPhaseFromMusicalSamples() {
        for (rate in listOf(4410.0, 4800.0)) for (tempo in listOf(80, 90, 100, 112, 120, 128, 133, 145, 160, 175)) {
            val signal = signal(tempo, c, .12, rate = rate)
            val audio = requireNotNull(analyseWindows(signal, signal, 16000))
            assertEquals("actual $audio for $tempo at $rate", tempo, audio.tempo)
            assertTrue("beat $audio", abs(audio.intro!!.phase - 120) <= 20)
        }
    }
    @Test fun majorMinorAndLoudness() {
        val loud = requireNotNull(analyseWindows(signal(120, c), null, 0))
        val quiet = requireNotNull(analyseWindows(signal(120, am, volume = .12), null, 0))
        assertEquals("C", loud.keyName)
        assertEquals("Am", quiet.keyName)
        assertTrue(loud.energy > quiet.energy + 15)
    }
    @Test fun silenceMissingAndNoiseDoNotForceSync() {
        assertNull(analyseWindows(null, null, 0))
        assertNull(analyseWindows(AudioWindow(FloatArray(50000), 4096.0), null, 0))
        val random = kotlin.random.Random(173)
        val noise = AudioWindow(FloatArray(65000) { random.nextFloat() - .5f }, 4096.0)
        assertNull(analyseWindows(noise, null, 0)?.intro)
        val noTempo = row(0,120).copy(audio = null)
        assertFalse(flowTransition(noTempo, row(1,122)).matched)
    }
    @Test fun correctBeatOffsetAndPitchPreservingTempoRamp() {
        val x = flowTransition(row(0,120), row(1,125))
        assertTrue(x.matched)
        assertEquals(.96f, x.speedAt(.2f), .0001f)
        assertTrue(x.speedAt(.88f) > .96f)
        assertEquals(1f, x.speedAt(1f), .0001f)
        val elapsed = x.durationMs(180000,180000) + 180 - 100 / x.tempoRatio
        assertEquals(8000f, elapsed, 1f)
        assertFalse(flowTransition(row(0,120), row(1,145)).matched)
        assertEquals(1f, flowTransition(row(0,80), row(1,160)).speedAt(0f), .0001f)
    }
    @Test fun closeTempoKeyAndEnergyWin() {
        val features = listOf(audio(120), audio(144), audio(120,6), audio(120,0,10), audio(120), audio(122,7))
        val plan = planFlow(songs, songs.mapIndexed { i, item -> item.second.id to features[i] }.toMap(), PlaylistMix())
        assertEquals(listOf("entry0","entry4","entry5"), plan.rows.take(3).map { it.entry })
        assertEquals("entry1", songs[1].first)
        assertNull(plan.rows.last().link)
    }
    @Test fun preservesPairsUnknownsAndIntentionalRepeats() {
        val manual = MixTransition(3, FadeShape.Late)
        val mix = PlaylistMix().edit("entry1", "entry2", manual)
        val tracks = songs + ("encore" to songs.first().second)
        val measurements = tracks.associate { it.second.id to audio(120) } - "song3"
        val plan = planFlow(tracks, measurements, mix)
        assertEquals("entry3",plan.rows[3].entry)
        assertEquals(tracks.map { it.first }.sorted(), plan.rows.map { it.entry }.sorted())
        assertEquals(2, plan.rows.count { it.track.id == "song0" })
        val pair = plan.rows.first { it.entry == "entry1" }.link!!
        assertEquals(FlowLink("entry2", manual, true), pair)
        assertEquals(pair, FlowLink.read(pair.encode()))
        assertNull(FlowLink.read("invalid"))
        assertEquals(tracks.map { it.first }, planFlow(tracks, measurements, mix, false).rows.map { it.entry })
    }
    @Test fun repeatedSongsAndAlbumPairsRemainNatural() {
        val album = songs.map { it.first to it.second.copy(album = "Album") }
        val measurements = album.associate { it.second.id to audio(120) }
        assertEquals(0, planFlow(album, measurements, PlaylistMix()).matched)
        val repeat = listOf(songs[0], "twice" to songs[0].second)
        assertEquals(0L, planFlow(repeat, measurements, PlaylistMix()).rows[0].link!!.value.durationMs(180000,180000))
    }
    @Test fun media3StretchesTimeWithoutTransposingTone() {
        val rate = 48000
        for (next in listOf(114, 126)) {
            val speed = flowTransition(row(0, 120), row(1, next)).speedAt(.2f)
            val processor = SonicAudioProcessor()
            processor.setSpeed(speed)
            processor.setPitch(1f)
            processor.configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_16BIT))
            processor.flush()
            val input = ByteBuffer.allocateDirect(rate * 4).order(ByteOrder.nativeOrder())
            repeat(rate * 2) { input.putShort((18000 * sin(2 * PI * 440 * it / rate)).toInt().toShort()) }
            input.flip()
            processor.queueInput(input)
            processor.queueEndOfStream()
            val output = processor.output.order(ByteOrder.nativeOrder()).asShortBuffer()
            val seconds = output.remaining().toDouble() / rate
            assertEquals(2.0 / speed, seconds, .025)
            var crossings = 0
            var previous = 0
            while (output.hasRemaining()) {
                val value = output.get().toInt()
                if (previous <= 0 && value > 0) crossings++
                previous = value
            }
            assertEquals(440.0, crossings / seconds, 3.0)
            processor.reset()
        }
    }

    @Test fun shortClipsUseWholeBarsOrFallBack() {
        val x = row(0, 120)
        val y = row(1, 125)
        val shorter = flowTransition(x.copy(track = x.track.copy(duration = 13000)), y)
        assertEquals(2, shorter.bars)
        assertEquals(shorter.durationMs(0, 0), shorter.durationMs(13000, 180000))
        assertFalse(flowTransition(x.copy(track = x.track.copy(duration = 4000)), y).matched)
    }

    @Test fun largePlaylistWithHalfAndDoubleTime() {
        val entries = (0..499).map { "$it" to Track("id$it","Song","Artist", duration = 220000) }
        val features = entries.mapIndexed { i, pair -> pair.second.id to audio(80 + i % 85) }.toMap()
        val plan = planFlow(entries, features, PlaylistMix())
        assertEquals(500, plan.rows.map { it.entry }.distinct().size)
        assertTrue(plan.matched > 480)
        plan.rows.zipWithNext().forEach { (a,b) -> assertEquals(b.entry, a.link!!.next) }
    }
}
