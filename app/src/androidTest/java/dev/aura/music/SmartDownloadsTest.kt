@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music

import android.os.SystemClock
import android.util.Log
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.scheduler.Requirements
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.data.Track
import dev.aura.music.offline.*
import dev.aura.music.playback.*
import dev.aura.music.provider.MusicProvider
import java.nio.*
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import okhttp3.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Controlled recording/HTTP fixture: real Media3 jobs and durable bytes, no catalogue acceptance claim. */
@RunWith(AndroidJUnit4::class)
class SmartDownloadsTest {
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    private val app get()=instrumentation.targetContext.applicationContext as AuraApp
    private fun <T> main(block:()->T):T {
        val value=AtomicReference<Result<T>>()
        instrumentation.runOnMainSync{value.set(runCatching(block))};return value.get().getOrThrow()
    }
    private fun await(label:String,condition:()->Boolean) {
        val until=SystemClock.elapsedRealtime()+60000
        while(SystemClock.elapsedRealtime()<until){if(main(condition))return;SystemClock.sleep(100)}
        fail("Timed out: $label")
    }
    private fun wav():ByteArray {
        val count=8000*2*2
        return ByteBuffer.allocate(44+count).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray());putInt(36+count);put("WAVEfmt ".toByteArray());putInt(16)
            putShort(1);putShort(1);putInt(8000);putInt(16000);putShort(2);putShort(16)
            put("data".toByteArray());putInt(count);while(hasRemaining())putShort(500)
        }.array()
    }
    @Test fun thresholdKeepEvictionAndDisabledStorageGateUseRealDownloadJobs() {
        val graph=app.graph;val offline=main{graph.offline}
        await("index initialized"){offline.manager.isInitialized}
        val prefix="qa-smart-v050-";val old=prefix+"old";val pin=prefix+"pin";val manual=prefix+"manual"
        val blocked=prefix+"oversized";val probe=prefix+"budget-probe"
        val ids=listOf(old,pin,manual,blocked,probe)
        val saved=runBlocking{graph.preferences.values.first()}
        val original=graph.provider;val field=graph.javaClass.getDeclaredField("provider").apply{isAccessible=true}
        val oldClient=offline.catalogueClient;val data=wav()
        val fake=object:MusicProvider by original {
            override suspend fun home()=emptyList<dev.aura.music.provider.Shelf>()
            override suspend fun lyrics(track:Track):String?=null
            override suspend fun resolveForDownload(track: Track) = resolve(track)
            override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
            override suspend fun resolve(track: Track):ResolvedPlaybackSource {
                check(track.id in ids)
                return ResolvedPlaybackSource.youtube("https://qa.googlevideo.com/${track.id}?expires=fixture",
                    mapOf("User-Agent" to "Aura-smart-fixture"),
                    if(track.id==blocked)300L*1024*1024 else data.size.toLong(),140)
            }
        }
        val client=OkHttpClient.Builder().addInterceptor {chain->
            val request=chain.request();assertEquals("Aura-smart-fixture",request.header("User-Agent"))
            assertFalse("Storage-rejected job must not transfer audio",request.url.encodedPath.contains("oversized"))
            val range=Regex("bytes=(\\d+)-(\\d+)").matchEntire(request.header("Range").orEmpty())!!
            val start=range.groupValues[1].toInt();val end=minOf(range.groupValues[2].toInt(),data.lastIndex)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(206).message("Smart fixture")
                .header("Content-Type","audio/wav").header("Content-Range","bytes $start-$end/${data.size}")
                .body(ResponseBody.create(null,data.copyOfRange(start,end+1))).build()
        }.build()
        try {
            field.set(graph,fake);offline.catalogueClient=client
            // Make reruns independent of a prior instrumentation interruption; only fixture IDs are touched.
            main{ids.forEach{offline.remove(it)}}
            await("prior smart fixture jobs removed"){ids.all{offline.manager.downloadIndex.getDownload(it)==null && offline.files.diskBytes(it)==0L && offline.smartIndex.get(it).listens==0}}
            runBlocking {
                graph.dao.putTracks(ids.map{Track(it,"Smart test ${it.substringAfterLast('-')}","Synthetic PCM",duration=2000)})
                graph.preferences.setAll(mapOf("smartDownloads" to "true","smartDownloadPlays" to "3","smartDownloadLimit" to "250","wifiOnly" to "false"))
            }
            await("smart enabled"){offline.manager.setRequirements(Requirements(0));offline.smart.status.value.enabled}
            for(id in listOf(old,pin,manual)) {
                main{offline.smart.listened(id)}
                await("first qualified listen"){offline.smartIndex.get(id).listens==1}
                assertNull(offline.manager.downloadIndex.getDownload(id))
                main{offline.smart.listened(id)}
                await("second qualified listen"){offline.smartIndex.get(id).listens==2}
                assertNull(offline.manager.downloadIndex.getDownload(id))
                main{offline.smart.listened(id)}
                await("automatic complete"){offline.manager.setRequirements(Requirements(0));offline.files.completed(id)!=null && offline.manager.downloadIndex.getDownload(id)?.state==Download.STATE_COMPLETED}
                assertArrayEquals(data,offline.files.completed(id)!!.readBytes());assertTrue(offline.smartIndex.automatic(id))
            }
            main{offline.keep(manual);graph.activePlaybackId.value=pin}
            await("manual protection"){offline.smartIndex.get(manual).ownership==DownloadOwnership.Manual}
            val pinBytes=offline.files.diskBytes(pin);val cap=250L*1024*1024
            offline.smartIndex.claim(probe)
            // An almost-full reservation must remove only the old automatic file, never manual/current.
            runBlocking{offline.smart.reserve(probe,cap-pinBytes-4096-1)}
            await("old automatic removed"){offline.manager.downloadIndex.getDownload(old)==null && offline.files.diskBytes(old)==0L}
            assertTrue(offline.smartIndex.get(old).dormant)
            assertNotNull(offline.files.completed(pin));assertNotNull(offline.files.completed(manual))
            offline.smartIndex.release(probe);offline.smartIndex.userRemoved(probe)
            // A real write failure must be reported without killing playback/application scope.
            val directory=java.io.File(app.filesDir,"smart_downloads")
            assertTrue(directory.setWritable(false,false))
            try {
                val spawned=main {
                    val parent=graph.scope.coroutineContext[kotlinx.coroutines.Job]!!
                    val before=parent.children.toSet()
                    offline.smart.listened(probe)
                    parent.children.filter{it !in before}.toList()
                }
                assertTrue(spawned.isNotEmpty())
                runBlocking{kotlinx.coroutines.withTimeout(10000){spawned.forEach{it.join()}}}
                assertEquals(0,offline.smartIndex.get(probe).listens)
            } finally {assertTrue(directory.setWritable(true,true))}
            main{repeat(3){offline.smart.listened(blocked)}}
            await("storage gate becomes stopped rather than completed"){offline.manager.setRequirements(Requirements(0));offline.manager.downloadIndex.getDownload(blocked)?.stopReason==SMART_STORAGE}
            assertNull(offline.files.completed(blocked))
            runBlocking{graph.preferences.set("smartDownloads","false")}
            await("disabled waiting job"){!offline.smart.status.value.enabled && offline.manager.downloadIndex.getDownload(blocked)?.stopReason==SMART_DISABLED}
            assertNotNull(offline.files.completed(pin));assertNotNull(offline.files.completed(manual))
            val restarted=SmartDownloadIndex(java.io.File(app.filesDir,"smart_downloads"))
            assertTrue(restarted.automatic(pin));assertFalse(restarted.automatic(manual))
            Log.i("AuraPlaybackQA","PASS smart third-listen real jobs; completed bytes; manual/current protection; oldest-auto eviction; contained storage-write failure; over-cap stop; disabled pause; durable ownership")
        } finally {
            main{graph.activePlaybackId.value=null}
            runBlocking{graph.preferences.setAll(mapOf("smartDownloads" to (saved["smartDownloads"] ?: "false"),"smartDownloadPlays" to (saved["smartDownloadPlays"] ?: "3"),"smartDownloadLimit" to (saved["smartDownloadLimit"] ?: "1024"),"wifiOnly" to (saved["wifiOnly"] ?: "true")))}
            ids.filter{it!=pin && it!=manual}.forEach{id->main{offline.remove(id)}}
            field.set(graph,original);offline.catalogueClient=oldClient
        }
    }

    @Test fun freshProcessAutoDownloadPlaysAndSeeksWithNetworkingDisabled() {
        val graph=app.graph;val offline=main{graph.offline}
        await("reopened download index"){offline.manager.isInitialized}
        assertNull(app.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork)
        val id="qa-smart-v050-pin"
        assertArrayEquals(wav(),offline.files.completed(id)!!.readBytes())
        assertTrue(offline.smartIndex.automatic(id))
        assertEquals(DownloadOwnership.Manual,offline.smartIndex.get("qa-smart-v050-manual").ownership)
        val original=graph.provider;val field=graph.javaClass.getDeclaredField("provider").apply{isAccessible=true}
        val attempts=java.util.concurrent.atomic.AtomicInteger()
        val fake=object:MusicProvider by original {
            override suspend fun home()=emptyList<dev.aura.music.provider.Shelf>()
            override suspend fun lyrics(track:Track):String?=null
            override suspend fun resolveForDownload(track: Track) = resolve(track)
            override suspend fun resolveForPlayback(track: Track, entryId: String) = resolve(track)
            override suspend fun resolve(track: Track):ResolvedPlaybackSource {attempts.incrementAndGet();throw AssertionError("Automatic download requested network")}
        }
        val store=androidx.lifecycle.ViewModelStore();lateinit var model:MainViewModel
        val before=offline.smartIndex.get(id).listens
        val smartWas=runBlocking{graph.preferences.get("smartDownloads","false")}
        try {
            runBlocking{graph.preferences.set("smartDownloads","true")}
            await("smart count enabled"){offline.smart.status.value.enabled}
            field.set(graph,fake)
            main{model=androidx.lifecycle.ViewModelProvider(store,androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory(app))[MainViewModel::class.java]}
            await("controller"){model.controller!=null}
            val track=runBlocking{graph.dao.track(id)}!!
            main{model.controller!!.apply{pause();stop();clearMediaItems();repeatMode=androidx.media3.common.Player.REPEAT_MODE_OFF;shuffleModeEnabled=false};model.play(track)}
            await("full downloaded recording ends"){model.controller!!.playbackState==androidx.media3.common.Player.STATE_ENDED}
            assertTrue(main{model.controller!!.duration}>=1900)
            await("real playback qualifies once"){offline.smartIndex.get(id).listens==before+1}
            main{model.toggle()};await("replay"){model.controller!!.isPlaying}
            main{model.seek(1000)};await("offline seek"){model.controller!!.currentPosition>=1000}
            assertEquals(0,attempts.get())
            Log.i("AuraPlaybackQA","PASS fresh-process automatic backup full local decode/end/replay/seek with networking disabled and zero online audio resolutions")
        } finally {
            main{model.controller?.apply{pause();stop();clearMediaItems()};store.clear()}
            runBlocking{graph.preferences.set("smartDownloads",smartWas)}
            listOf(id,"qa-smart-v050-manual").forEach{main{offline.remove(it)}}
            field.set(graph,original)
        }
    }
}
