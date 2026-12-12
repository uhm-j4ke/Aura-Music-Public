@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.*
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.*
import dev.aura.music.playback.*
import dev.aura.music.provider.MusicProvider
import java.io.File
import java.nio.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InfinitePlaybackTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrumentation.targetContext.applicationContext as AuraApp
    private fun <T> main(block:()->T):T {
        val result=AtomicReference<Result<T>>()
        instrumentation.runOnMainSync {result.set(runCatching(block))}
        return result.get().getOrThrow()
    }
    private fun await(label:String,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+90000
        while(SystemClock.elapsedRealtime()<deadline){if(main(condition))return;SystemClock.sleep(100)}
        fail("Timed out: $label")
    }
    private fun wav():File {
        val bytes=16000*2*30
        val b=ByteBuffer.allocate(44+bytes).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36+bytes).put("WAVEfmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(bytes)
        while(b.hasRemaining())b.putShort(600)
        return File(app.cacheDir,"infinite-fixture.wav").apply{writeBytes(b.array())}
    }
    @Test fun serviceAppendsAfterManualShuffleEntriesAndDisableStopsRequests() {
        val graph=app.graph;val old=graph.provider
        val field=graph.javaClass.getDeclaredField("provider").apply{isAccessible=true}
        val requests=AtomicInteger()
        val file=wav();val uri=android.net.Uri.fromFile(file).toString()
        val seed=Track("qa-inf-seed","Infinite seed","Synthetic",duration=30000,source=uri)
        val manual=seed.copy(id="qa-inf-manual",title="Manual queue entry")
        val radio=(1..12).map{Track("qa-inf-radio-$it","Radio $it","Synthetic",duration=30000)}
        val fake=object:MusicProvider by old {
            override suspend fun home()=emptyList<dev.aura.music.provider.Shelf>()
            override suspend fun lyrics(track:Track):String?=null
            override suspend fun related(track:Track):List<Track> {Log.i("AuraInfiniteQA","Related request ${requests.incrementAndGet()} for ${track.id}");return listOf(manual,seed)+radio}
            override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
            override suspend fun resolve(track: Track)=ResolvedPlaybackSource(uri)
        }
        val store=ViewModelStore();lateinit var model:MainViewModel;var connected=false
        val traces=CoroutineScope(SupervisorJob()+Dispatchers.IO)
        traces.launch{graph.messages.collect{Log.i("AuraInfiniteQA","Notice: $it")}}
        try {
            field.set(graph,fake)
            runBlocking{graph.preferences.setAll(mapOf("infinitePlayback" to "false","sleepUntil" to "0"));graph.dao.putTracks(listOf(seed,manual)+radio)}
            main{connected=true;model=ViewModelProvider(store,ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]}
            await("controller"){model.controller!=null}
            main{model.controller!!.apply{stop();clearMediaItems();repeatMode=Player.REPEAT_MODE_OFF;shuffleModeEnabled=false};model.play(seed,listOf(seed,manual))}
            await("playing seed"){model.controller!!.isPlaying}
            main{model.toggleShuffle()};await("shuffle command"){model.controller!!.shuffleModeEnabled}
            runBlocking{graph.preferences.set("infinitePlayback","true")}
            val deadline=SystemClock.elapsedRealtime()+90000
            while(SystemClock.elapsedRealtime()<deadline && main{model.queue.size<10}) {
                Log.i("AuraInfiniteQA",main{"calls=${requests.get()}, size=${model.queue.size}, ids=${model.queue.map{it.track.id}}, ready=${model.controller!!.playWhenReady}, state=${model.controller!!.playbackState}, repeat=${model.repeat}, error=${model.playbackError}, infinite=${model.settings.value["infinitePlayback"]}"})
                SystemClock.sleep(3000)
            }
            assertTrue("Recommendations appended; requests=${requests.get()}, size=${main{model.queue.size}}",main{model.queue.size>=10})
            assertEquals(manual.id,main{model.upcomingQueue.first().track.id})
            val ids=main{model.queue.map{it.track.id}}
            assertEquals(ids.size,ids.toSet().size)
            assertTrue(ids.containsAll(listOf(seed.id,manual.id)))
            assertTrue(ids.any{it.startsWith("qa-inf-radio-")})
            runBlocking{graph.preferences.set("infinitePlayback","false")}
            main{model.clearQueue()}
            await("clear preserves current"){model.queue.size==1}
            val before=requests.get();SystemClock.sleep(2500)
            assertEquals(before,requests.get());assertEquals(1,main{model.queue.size})
        } finally {
            runBlocking{graph.preferences.set("infinitePlayback","false")}
            if(connected)main{model.controller?.apply{pause();stop();clearMediaItems()};store.clear()}
            traces.cancel()
            field.set(graph,old)
        }
    }
    @Test fun staleRecommendationCannotOverwriteEditedQueueAndRepeatDefersRequests() {
        lateinit var player:ExoPlayer;var created=false
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        val pending=CompletableDeferred<List<Track>>()
        var revision=0L;var calls=0;var appended=0
        lateinit var filler:InfinitePlayback
        try {
            main {
                player=ExoPlayer.Builder(app).build();created=true
                player.addListener(object:Player.Listener{override fun onTimelineChanged(t:Timeline,reason:Int){revision++}})
                player.setMediaItem(Track("seed","Seed","Artist").mediaItem())
                player.playWhenReady=true;player.repeatMode=Player.REPEAT_MODE_ONE
                filler=InfinitePlayback(player,scope,{revision},{calls++;pending.await()},{},{appended++},{})
                filler.enable(true);filler.tick()
                assertEquals(0,calls)
                player.repeatMode=Player.REPEAT_MODE_OFF;filler.tick()
            }
            await("request starts"){calls==1}
            main{player.addMediaItem(Track("manual","Manual","Artist").mediaItem())}
            pending.complete(listOf(Track("recommendation","Suggested","Artist")))
            SystemClock.sleep(500)
            assertEquals(0,main{appended});assertEquals(2,main{player.mediaItemCount})
        } finally {scope.cancel();main{if(created)player.release()}}
    }
}
