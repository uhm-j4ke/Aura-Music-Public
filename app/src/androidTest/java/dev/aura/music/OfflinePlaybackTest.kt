@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music

import android.os.SystemClock
import android.util.Log
import androidx.lifecycle.*
import androidx.media3.common.Player
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Track
import dev.aura.music.offline.AuraDownloadService
import dev.aura.music.playback.*
import dev.aura.music.provider.MusicProvider
import java.nio.*
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import okhttp3.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Run the two tests in separate instrumentation processes; disable networking before phase two. */
@RunWith(AndroidJUnit4::class)
class OfflinePlaybackTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrumentation.targetContext.applicationContext as AuraApp
    private val id="qa-offline-v040"
    private fun <T> main(block:()->T):T {
        val value=AtomicReference<Result<T>>();instrumentation.runOnMainSync{value.set(runCatching(block))};return value.get().getOrThrow()
    }
    private fun await(label:String,condition:()->Boolean) {
        val until=SystemClock.elapsedRealtime()+90000
        while(SystemClock.elapsedRealtime()<until){if(main(condition))return;SystemClock.sleep(100)}
        fail("Timed out: $label")
    }
    private fun wav(rate:Int,channels:Int):ByteArray {
        val count=rate*channels*2*12
        return ByteBuffer.allocate(44+count).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray());putInt(36+count);put("WAVEfmt ".toByteArray());putInt(16)
            putShort(1);putShort(channels.toShort());putInt(rate);putInt(rate*channels*2)
            putShort((channels*2).toShort());putShort(16);put("data".toByteArray());putInt(count)
            while(hasRemaining())putShort(600)
        }.array()
    }
    @Test fun phaseOneDownloadPersistsCompleteSameRecordingAfterFormatRecovery() {
        val graph=app.graph;val offline=main{graph.offline};await("download index"){offline.manager.isInitialized}
        val original=graph.provider;val field=graph.javaClass.getDeclaredField("provider").apply{isAccessible=true}
        val clientField=offline.javaClass.getDeclaredField("catalogueClient").apply{isAccessible=true}
        val oldClient=clientField.get(offline);val first=wav(22050,2);val alternative=wav(16000,1)
        val format=AtomicInteger(251);val refreshes=AtomicInteger()
        val fake=object:MusicProvider by original {
            override suspend fun home()=emptyList<dev.aura.music.provider.Shelf>()
            override suspend fun lyrics(track:Track):String?=null
            override suspend fun resolveForDownload(track: Track) = resolve(track)
            override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
            override suspend fun resolve(track: Track):ResolvedPlaybackSource {
                check(track.id==id)
                return ResolvedPlaybackSource.youtube("https://qa.googlevideo.com/$id/${format.get()}?expires=fixture",
                    mapOf("User-Agent" to "Aura-offline-fixture"),if(format.get()==251)first.size.toLong() else alternative.size.toLong(),format.get())
            }
            override suspend fun refreshPlayback(
                track: Track, rejectedFormatId: Int?, excludeRejected: Boolean, failedReadOffset: Long?,
                forDownload: Boolean,
            ): Boolean {
                refreshes.incrementAndGet();if(excludeRejected)format.set(140);return true
            }
        }
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val request=chain.request();assertEquals("Aura-offline-fixture",request.header("User-Agent"))
            val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.header("Range").orEmpty())!!
            val start=range.groupValues[1].toLong();val data=if(format.get()==251)first else alternative
            val end=minOf(range.groupValues[2].toLong(),data.lastIndex.toLong())
            assertTrue(end-start+1<=AUDIO_RANGE_BYTES)
            val rejected=format.get()==251 && start>=AUDIO_RANGE_BYTES
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if(rejected)403 else 206)
                .message("Offline fixture").header("Content-Type","audio/wav")
                .header("Content-Range","bytes $start-$end/${data.size}")
                .body(ResponseBody.create(null,if(rejected)ByteArray(0) else data.copyOfRange(start.toInt(),end.toInt()+1))).build()
        }.build()
        val requirements=main{offline.manager.requirements}
        try {
            field.set(graph,fake);clientField.set(offline,client)
            val track=Track(id,"Complete offline fixture","Synthetic PCM",duration=12000)
            runBlocking{graph.dao.putTracks(listOf(track))}
            main {
                offline.files.remove(id)
                offline.manager.setRequirements(Requirements(0))
                val request=DownloadRequest.Builder(id,android.net.Uri.parse("aura-download://catalogue/$id")).setCustomCacheKey(id).build()
                DownloadService.sendAddDownload(app,AuraDownloadService::class.java,request,true)
            }
            await("complete saved audio"){offline.manager.setRequirements(Requirements(0));offline.manager.downloadIndex.getDownload(id)?.state==Download.STATE_COMPLETED && offline.files.completed(id)!=null}
            await("final UI download state is retained"){offline.states.value.any{it.id==id && it.status=="Downloaded"}}
            assertArrayEquals(alternative,offline.files.completed(id)!!.readBytes());assertEquals(2,refreshes.get())
            val request=offline.manager.downloadIndex.getDownload(id)!!.request
            assertEquals("aura-download",request.uri.scheme);assertNull(request.uri.query)
            Log.i("AuraPlaybackQA","PASS offline download service/index, range headers, two-stage recovery, clean format restart and durable completed bytes")
        } finally {field.set(graph,original);clientField.set(offline,oldClient);main{offline.manager.setRequirements(requirements)}}
    }
    @Test fun phaseTwoFreshProcessPlaysEntireRecordingAndSeeksWithoutProvider() {
        val graph=app.graph;val offline=main{graph.offline};await("reopened download index"){offline.manager.isInitialized}
        val network=app.getSystemService(android.net.ConnectivityManager::class.java)
        assertNull("Disable Wi-Fi and mobile networking before the fresh-process offline phase",network.activeNetwork)
        assertArrayEquals(wav(16000,1),offline.files.completed(id)!!.readBytes())
        val original=graph.provider;val field=graph.javaClass.getDeclaredField("provider").apply{isAccessible=true}
        val online=AtomicInteger()
        val fake=object:MusicProvider by original {
            override suspend fun home()=emptyList<dev.aura.music.provider.Shelf>()
            override suspend fun lyrics(track:Track):String?=null
            override suspend fun resolveForDownload(track: Track) = resolve(track)
            override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
            override suspend fun resolve(track: Track):ResolvedPlaybackSource {online.incrementAndGet();throw AssertionError("Offline audio requested online resolution")}
        }
        val store=ViewModelStore();lateinit var model:MainViewModel;var connected=false
        try {
            field.set(graph,fake)
            offline.streamCache.keys.filter{it.startsWith(id)}.forEach{offline.streamCache.removeResource(it)}
            main{model=ViewModelProvider(store,ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java];connected=true}
            await("controller"){model.controller!=null}
            val track=runBlocking{graph.dao.track(id)}!!
            main{model.controller!!.apply{pause();stop();clearMediaItems();repeatMode=Player.REPEAT_MODE_OFF;shuffleModeEnabled=false};model.play(track)}
            await("real local decoder"){model.controller!!.isPlaying}
            await("full saved recording reaches end"){model.controller!!.playbackState==Player.STATE_ENDED}
            assertTrue(main{model.controller!!.duration}>=11500)
            main{model.toggle()};await("replay downloaded recording"){model.controller!!.isPlaying}
            main{model.seek(5000)};await("offline seek"){model.controller!!.currentPosition>=5000}
            assertEquals(0,online.get())
            assertTrue(offline.completed(id))
            Log.i("AuraPlaybackQA","PASS fresh-process complete local decode/end/replay/seek with zero online audio resolutions")
        } finally {
            if(connected)main{model.controller?.apply{pause();stop();clearMediaItems()};store.clear()}
            field.set(graph,original)
        }
    }
}
