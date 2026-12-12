@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music

import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Track
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Playback regressions for the installed Aura build; synthetic audio requires no accounts. */
@RunWith(AndroidJUnit4::class)
class PlaybackInvestigationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app
        get() = instrumentation.targetContext.applicationContext as AuraApp

    private lateinit var store: ViewModelStore
    private lateinit var vm: MainViewModel

    private fun <T> main(block: () -> T): T {
        val value = AtomicReference<Result<T>>()
        instrumentation.runOnMainSync { value.set(runCatching(block)) }
        return value.get().getOrThrow()
    }

    private fun await(label: String, timeout: Long = 90000, predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeout
        while (SystemClock.elapsedRealtime() < deadline) {
            if (main(predicate)) return
            SystemClock.sleep(100)
        }
        fail("Timed out: $label")
    }

    private fun tone(id: String, seconds: Int): Track {
        val rate = 16000
        val size = rate * seconds * 2
        val b = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2)
        b.putShort(2).putShort(16).put("data".toByteArray()).putInt(size)
        repeat(rate * seconds) {
            b.putShort((kotlin.math.sin(it * 2 * Math.PI * 440 / rate) * 1800).toInt().toShort())
        }
        val file = File(app.cacheDir, "qa-$id.wav").apply { writeBytes(b.array()) }
        return Track(
            "qa-$id",
            "Playback QA $id",
            "Synthetic tone",
            duration = seconds * 1000L,
            source = Uri.fromFile(file).toString(),
        )
    }

    @Before
    fun connect() {
        runBlocking { app.graph.preferences.set("sleepUntil", "0") }
        main {
            store = ViewModelStore()
            vm =
                ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory(app))[
                    MainViewModel::class.java]
        }
        await("MediaController connection") { vm.controller != null }
        main {
            vm.controller!!.apply {
                stop()
                clearMediaItems()
                repeatMode = Player.REPEAT_MODE_OFF
                shuffleModeEnabled = false
            }
        }
    }

    @After
    fun cleanup() {
        if (::vm.isInitialized)
            main {
                vm.controller?.apply {
                    pause()
                    stop()
                    clearMediaItems()
                }
                store.clear()
            }
    }

    @Test
    fun crossfadeOverlapsDifferentAlbumsAndKeepsTheQueue() {
        val preferences = app.graph.preferences
        val initial = runBlocking { preferences.values.first()["crossfadeSeconds"] ?: "0" }
        val outgoing = tone("crossfade-out", 10).copy(album = "First album")
        val incoming = tone("crossfade-in", 12).copy(album = "Second album")
        try {
            runBlocking { preferences.set("crossfadeSeconds", "3") }
            main { vm.playQueue(listOf(outgoing, incoming), 0) }
            await("first track playing") { vm.current?.id == outgoing.id && vm.playing }
            val start = SystemClock.elapsedRealtime()
            await("second track handed off past its opening") {
                vm.current?.id == incoming.id && vm.playing && (vm.controller?.currentPosition ?: 0) > 1400
            }
            assertTrue("The next track starts audibly before the first track ends", SystemClock.elapsedRealtime() - start < 11_000)
            assertEquals(listOf(outgoing.id, incoming.id), main { vm.queue.map { it.id } })
        } finally {
            runBlocking { preferences.set("crossfadeSeconds", initial) }
        }
    }

    @Test
    fun localDecodeSeekPauseAndBackgroundPlayback() {
        val track = tone("baseline", 30)
        main { vm.play(track) }
        await("local WAV decoding") { vm.controller!!.isPlaying }
        main { vm.seek(5000) }
        await("seek >= 5 seconds") { vm.controller!!.currentPosition >= 5000 }
        main { vm.controller!!.pause() }
        await("pause") { !vm.controller!!.playWhenReady }
        val at = main { vm.controller!!.currentPosition }
        SystemClock.sleep(350)
        assertTrue(
            "Paused clock advanced",
            kotlin.math.abs(main { vm.controller!!.currentPosition } - at) < 300,
        )
        main { vm.toggle() }
        await("resume") { vm.controller!!.isPlaying }
        instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").close()
        val before = main { vm.controller!!.currentPosition }
        await("background playback clock") {
            vm.controller!!.isPlaying && vm.controller!!.currentPosition > before + 500
        }
        Log.i("AuraPlaybackQA", "PASS local decode / seek / pause / resume / background position")
    }

    @Test
    fun toggleDuringBufferingMustCancelPlaybackIntent() {
        val observed = AtomicReference<Boolean?>()
        val controller = main { vm.controller!! }
        val listener =
            object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    if (
                        observed.get() == null &&
                            player.playbackState == Player.STATE_BUFFERING &&
                            player.playWhenReady &&
                            !player.isPlaying
                    ) {
                        vm.toggle()
                        observed.set(player.playWhenReady)
                        Log.i(
                            "AuraPlaybackQA",
                            "BUFFERING toggle: playWhenReady after toggle=${player.playWhenReady}",
                        )
                        player.pause()
                    }
                }
            }
        main { controller.addListener(listener) }
        try {
            val track = tone("buffering", 20)
            main { vm.play(track) }
            await("buffering transition") { observed.get() != null }
            assertEquals(
                "Toggling while buffering must pause rather than leave playback pending",
                false,
                observed.get(),
            )
        } finally {
            main { controller.removeListener(listener) }
        }
    }

    @Test
    fun playAfterFinalTrackEndsMustRestart() {
        val track = tone("ended", 2)
        main { vm.play(track) }
        await("last track reaches ENDED") { vm.controller!!.playbackState == Player.STATE_ENDED }
        main { vm.toggle() }
        SystemClock.sleep(250)
        val state = main { vm.controller!!.playbackState }
        Log.i("AuraPlaybackQA", "ENDED toggle: state after toggle=$state")
        assertNotEquals(
            "Play at end of queue must rewind/reprepare the current track",
            Player.STATE_ENDED,
            state,
        )
    }

    @Test
    fun shuffledReorderAndPlayNextMatchTheRealPlayerTimeline() {
        val base = tone("queue", 60)
        val tracks = (0..5).map { base.copy(id = "qa-queue-$it", title = "QA queue track $it") }
        main {
            vm.controller!!.shuffleModeEnabled = false
            vm.play(tracks[0], tracks)
        }
        await("queue playback") { vm.controller!!.isPlaying && vm.queue.size == 6 }
        main {
            vm.controller!!.repeatMode = Player.REPEAT_MODE_OFF
            vm.toggleShuffle()
        }
        await("shuffled upcoming snapshot") { vm.shuffle && vm.upcomingQueue.size == 5 }
        val current = main { vm.controller!!.currentMediaItem!!.mediaId }
        val members = main { vm.queue.map { it.id }.toSet() }
        val moved = main { vm.upcomingQueue.last().id }
        val position = main { vm.controller!!.currentPosition }
        main { vm.moveQueue(moved, -4) }
        await("shuffle reorder") { vm.upcomingQueue.firstOrNull()?.id == moved }
        main {
            assertEquals(current, vm.controller!!.currentMediaItem!!.mediaId)
            assertEquals(members, vm.queue.map { it.id }.toSet())
            assertTrue(
                "Reorder reset current audio",
                vm.controller!!.currentPosition >= position - 250,
            )
        }
        val beforeLiveMoves = main { vm.upcomingQueue.map { it.id } }
        val live = beforeLiveMoves.last()
        main {
            vm.placeQueue(live, beforeLiveMoves[2], true)
            vm.placeQueue(live, beforeLiveMoves[1], false)
            vm.placeQueue(live, beforeLiveMoves[1], false)
        }
        val expectedLive = listOf(beforeLiveMoves[0], live) + beforeLiveMoves.drop(1).dropLast(1)
        await("live anchored moves are ordered and idempotent") {
            vm.upcomingQueue.map { it.id } == expectedLive
        }
        val inserted = base.copy(id = "qa-play-next", title = "QA inserted next")
        main { vm.enqueue(inserted, next = true) }
        await("Play next overrides shuffled future order") {
            vm.upcomingQueue.firstOrNull()?.track?.id == inserted.id && vm.queue.size == 7
        }
        main { vm.next() }
        await("actual next matches displayed next") {
            vm.current?.id == inserted.id && vm.controller!!.isPlaying
        }
        // Starting a new queue while Shuffle is already enabled must also include all entries.
        main { vm.play(tracks[3], tracks) }
        await("fresh shuffled queue") {
            vm.current?.id == tracks[3].id && vm.upcomingQueue.size == tracks.size - 1
        }
        val played = mutableSetOf(tracks[3].id)
        repeat(tracks.size - 1) {
            val previous = main { vm.current!!.id }
            main { vm.next() }
            await("next unique shuffled song") { vm.current?.id != previous }
            assertTrue(
                "Shuffle repeated a song before exhausting the queue",
                played.add(main { vm.current!!.id }),
            )
        }
        assertEquals(tracks.map { it.id }.toSet(), played)
        main { assertTrue(vm.upcomingQueue.isEmpty()) }
        Log.i(
            "AuraPlaybackQA",
            "PASS shuffled reorder / Play next / actual transition / all songs once with repeat off",
        )
    }

    @Test
    fun lyricSelectionFollowsPlaybackSeeksAndProvidedTimestamps() {
        val track = tone("lyric-clock", 20)
        main { vm.play(track) }
        await("lyric clock audio") { vm.controller!!.isPlaying }
        main {
            vm.controller!!.pause()
            vm.loadLyricFile("[00:01.00]First\n[00:05.00]Second\n[00:10.00]Third")
            vm.seek(6500)
        }
        await("lyric clock seeks forward") { vm.position in 6400..6600 }
        main { assertEquals(1, dev.aura.music.ui.activeLyricIndex(vm.lyricLines, vm.position)) }
        main { vm.seek(2000) }
        await("lyric clock seeks backwards") { vm.position in 1900..2100 }
        main { assertEquals(0, dev.aura.music.ui.activeLyricIndex(vm.lyricLines, vm.position)) }
        Log.i(
            "AuraPlaybackQA",
            "PASS lyric selection on forward/backward seeks using actual player position",
        )
    }
    @Test
    fun appendedSongsSurviveRapidShuffleCommands() {
        // A slow software emulator must not finish the fixture while persisting 15 appends.
        val base = tone("append-shuffle", 180)
        val original = (0..2).map { base.copy(id = "qa-original-$it") }
        val added = (0..14).map { base.copy(id = "qa-swiped-$it") }
        main { vm.play(original[0], original) }
        await("original queue") { vm.controller!!.isPlaying && vm.queue.size == 3 && vm.current?.id == original[0].id }
        val current = main {
            Log.i("AuraPlaybackQA", "APPEND start position=${vm.controller!!.currentPosition} duration=${vm.controller!!.duration}")
            vm.controller!!.currentMediaItem!!.mediaId
        }
        main {
            added.forEach { vm.enqueue(it) }
            repeat(5) { vm.toggleShuffle() }
        }
        await("all appended songs retained while shuffling") {
            vm.shuffle && vm.queue.size == original.size + added.size &&
                vm.upcomingQueue.size == original.size + added.size - 1 &&
                vm.controller!!.isPlaying
        }
        main {
            assertEquals((original + added).map { it.id }.toSet(), vm.queue.map { it.track.id }.toSet())
            Log.i("AuraPlaybackQA", "APPEND finish position=${vm.controller!!.currentPosition} duration=${vm.controller!!.duration}")
            assertEquals(current, vm.controller!!.currentMediaItem!!.mediaId)
            assertEquals(vm.queue.size, vm.queue.map { it.id }.distinct().size)
            assertTrue(vm.controller!!.isPlaying)
        }
        Log.i("AuraPlaybackQA", "PASS appended songs survive rapid shuffle without playlist reset")
    }

    @Test
    fun playNextSurvivesShuffleAndNewSelectionsUntilPlayed() {
        val base = tone("priority-queue", 90)
        val songs = (0..3).map { base.copy(id = "qa-priority-context-$it") }
        val first = base.copy(id = "qa-priority-first")
        val newest = base.copy(id = "qa-priority-newest")
        main { vm.play(songs[0], songs) }
        await("initial playback") { vm.current?.id == songs[0].id && vm.playing }
        main { vm.enqueue(first, next = true) }
        await("first manual song is next") { vm.upcomingQueue.firstOrNull()?.track?.id == first.id }
        main { vm.enqueue(newest, next = true) }
        val pending = listOf(newest.id, first.id)
        await("latest manual song is first and both songs show priority") {
            vm.upcomingQueue.take(2).map { it.track.id } == pending && vm.priorityTrackIds == pending.toSet()
        }
        main { vm.toggleShuffle() }
        await("shuffle retains priority order") { vm.shuffle && vm.upcomingQueue.take(2).map { it.track.id } == pending }
        main { vm.play(songs[2], songs) }
        await("replacement retains pending songs") {
            vm.current?.id == songs[2].id && vm.playing && vm.upcomingQueue.take(2).map { it.track.id } == pending
        }
        main { vm.toggleShuffle() }
        await("unshuffled order retains priority") { !vm.shuffle && vm.upcomingQueue.take(2).map { it.track.id } == pending }
        main { vm.next() }
        await("actual priority track plays and its priority is consumed") {
            vm.current?.id == newest.id && vm.playing && vm.priorityTrackIds == setOf(first.id)
        }
        main { vm.play(songs[3], songs) }
        await("only unplayed priority is carried") {
            vm.current?.id == songs[3].id && vm.upcomingQueue.firstOrNull()?.track?.id == first.id &&
                vm.queue.none { it.track.id == newest.id }
        }
    }

    @Test
    fun perPlayerVolumeKeepsTheCurrentRecordingAndQueue() {
        val track=tone("volume",60)
        main {vm.play(track)}
        await("volume fixture playing"){vm.controller!!.isPlaying && vm.current?.id==track.id}
        val entry=main{vm.controller!!.currentMediaItem!!.mediaId}
        try {
            main { vm.controller!!.volume = .35f }
            await("service player volume updated"){kotlin.math.abs(vm.controller!!.volume-.35f)<.001f}
            main {
                assertEquals(entry,vm.controller!!.currentMediaItem!!.mediaId)
                assertEquals(1,vm.controller!!.mediaItemCount)
                assertTrue(vm.controller!!.playWhenReady)
            }
        } finally {main { vm.controller?.volume = 1f }}
        Log.i("AuraPlaybackQA","PASS actual service-player volume without queue/recording replacement; audible output unverified")
    }

}
