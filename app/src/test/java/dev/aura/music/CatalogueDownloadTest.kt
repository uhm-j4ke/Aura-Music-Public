@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music

import java.net.ServerSocket
import kotlin.concurrent.thread
import dev.aura.music.offline.*
import dev.aura.music.playback.*
import dev.aura.music.data.Track
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class CatalogueDownloadTest {
    @get:org.junit.Rule val androidRuntime = app.cash.paparazzi.Paparazzi(
        theme = "android:Theme.Material.NoActionBar.Fullscreen", appCompatEnabled = false)

    private val bytes=ByteArray(1300000) { (it%251).toByte() }
    private class TestServer(val data: ByteArray,val rejectAfter: Int?) {
        val socket=ServerSocket(0,20,java.net.InetAddress.getByName("127.0.0.1"))
        val calls=AtomicInteger()
        val port=socket.localPort
        private val worker=thread(isDaemon=true) {
            while(!socket.isClosed) try {
                socket.accept().use { connection ->
                    val reader=connection.getInputStream().bufferedReader()
                    reader.readLine()
                    val headers=mutableMapOf<String,String>()
                    while(true) { val line=reader.readLine() ?: break; if(line.isEmpty())break
                        headers[line.substringBefore(':').lowercase()]=line.substringAfter(':').trim() }
                    val output=connection.getOutputStream()
                    if(rejectAfter!=null && calls.incrementAndGet()>rejectAfter) {
                        output.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
                    } else {
                        if(rejectAfter==null)calls.incrementAndGet()
                        check(headers["x-audio-test"]=="verified-source")
                        val range=headers.getValue("range").removePrefix("bytes=").split('-')
                        val start=range[0].toInt();val end=minOf(range[1].toInt(),data.lastIndex)
                        check(end-start+1<=AUDIO_RANGE_BYTES)
                        output.write(("HTTP/1.1 206 Partial Content\r\nContent-Type: audio/wav\r\n"+
                            "Content-Range: bytes $start-$end/${data.size}\r\nContent-Length: ${end-start+1}\r\nConnection: close\r\n\r\n").toByteArray())
                        output.write(data,start,end-start+1)
                    }
                    output.flush()
                }
            }catch(_:java.io.IOException){}
        }
        fun stop(ignored: Int) {socket.close();worker.join(1000)}
    }
    private fun server(data:ByteArray=bytes,rejectAfter:Int?=null):Pair<TestServer,AtomicInteger> {
        val server=TestServer(data,rejectAfter);return server to server.calls
    }
    private fun source(server: TestServer,format: Int=251,length: Int=bytes.size) = ResolvedPlaybackSource(
        "http://127.0.0.1:${server.port}/audio",mapOf("X-Audio-Test" to "verified-source"),length.toLong(),format)
    @Test fun completeDownloadSurvivesRestartAndNeverNeedsTheExpiredSource() {
        val (server,calls)=server();val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val files=OfflineFileIndex(root)
            CatalogueDownloader("recording",files,OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build(),{source(server)},{_,_->false}).download(null)
            assertArrayEquals(bytes,files.completed("recording")!!.readBytes());assertEquals(3,calls.get())
            server.stop(0)
            val reopened=OfflineFileIndex(root)
            CatalogueDownloader("recording",reopened,OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build(),{throw AssertionError("Completed download contacted provider")},{_,_->false}).download(null)
            val resolver=PlaybackSourceResolver({Track(it,"Saved","Artist")},{true},{throw AssertionError("Offline resolution contacted server")},
                { reopened.completed(it)?.let { f -> ResolvedPlaybackSource(f.toURI().toString(),contentLength=f.length()) } })
            runBlocking { assertEquals(reopened.completed("recording")!!.toURI().toString(),resolver.resolve("recording").uri) }
            assertArrayEquals(bytes,reopened.completed("recording")!!.readBytes())
        } finally { server.stop(0);root.deleteRecursively() }
    }
    @Test fun later403RefreshesThenRestartsSafelyWhenAudioFormatChanges() {
        val (first,_)=server(rejectAfter=1);val changed=bytes.map { (it+1).toByte() }.toByteArray();val(second,_)=server(changed)
        val root=kotlin.io.path.createTempDirectory().toFile();val refreshes=mutableListOf<Pair<Int?,Boolean>>()
        var alternate=false
        try {
            val files=OfflineFileIndex(root)
            CatalogueDownloader("same-recording",files,OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build(),{if(alternate)source(second,140) else source(first)},
                {format,exclude -> refreshes+=format to exclude;if(exclude)alternate=true;true}).download(null)
            assertEquals(listOf(251 to false,251 to true),refreshes)
            assertArrayEquals(changed,files.completed("same-recording")!!.readBytes())
            assertFalse(files.partial("same-recording").exists())
        } finally {first.stop(0);second.stop(0);root.deleteRecursively()}
    }
    @Test fun cancellationLeavesOnlyPartialBytesAndNewJobResumesThem() {
        val (server,calls)=server();val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val files=OfflineFileIndex(root);lateinit var job:CatalogueDownloader
            job=CatalogueDownloader("resume",files,OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build(),{source(server)},{_,_->false})
            try { job.download {_,read,_->if(read>=100000)job.cancel()};fail("Should stop") }catch(_:InterruptedException){}
            assertNull(files.completed("resume"));assertTrue(files.partial("resume").length() in 1 until bytes.size.toLong())
            val reopened=OfflineFileIndex(root)
            CatalogueDownloader("resume",reopened,OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build(),{source(server)},{_,_->false}).download(null)
            assertArrayEquals(bytes,reopened.completed("resume")!!.readBytes());assertTrue(calls.get()>=3)
        } finally {server.stop(0);root.deleteRecursively()}
    }

    @Test fun aPartialDownloadIsRestartedWhenTheRouteChangesAtTheSameItagAndLength() {
        val root = kotlin.io.path.createTempDirectory().toFile()
        try {
            val files = OfflineFileIndex(root)
            files.prepare("recording", 251, 10).writeBytes(byteArrayOf(1, 2, 3))
            val reopened = OfflineFileIndex(root)
            assertEquals(3L, reopened.prepare("recording", 251, 10).length())
            val alternate = reopened.prepare("recording", 251, 10, alternateAudioRoute = true)
            assertEquals(0L, alternate.length())
            alternate.writeBytes(ByteArray(10) { 4 })
            reopened.complete("recording")
            assertArrayEquals(ByteArray(10) { 4 }, OfflineFileIndex(root).completed("recording")?.readBytes())
        } finally {
            root.deleteRecursively()
        }
    }
    @Test fun incompleteAndMissingFilesNeverAppearCompletedAndStorageLimitIsHonest() {
        val (server,_)=server();val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val files=OfflineFileIndex(root);files.prepare("partial",251,10).writeBytes(byteArrayOf(1))
            try { files.complete("partial");fail("Incomplete file accepted") }catch(_:java.io.IOException){}
            assertNull(files.completed("partial"))
            files.prepare("missing",251,10).writeBytes(ByteArray(10))
            files.complete("missing");assertNotNull(files.completed("missing"))
            files.audio("missing").delete();assertNull(files.completed("missing"))
            assertNull(OfflineFileIndex(root).completed("missing"))
            try {CatalogueDownloader("space",files,OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build(),{source(server)},{_,_->false},freeBytes={0}).download(null);fail("Disk limit ignored")}
            catch(e:java.io.IOException){assertTrue(e.message!!.contains("storage"))}
        } finally {server.stop(0);root.deleteRecursively()}
    }

    @Test fun smartStorageGateStopsBeforeAnyAudioAndCanResumeAsManual() {
        val(server,calls)=server();val root=kotlin.io.path.createTempDirectory().toFile()
        try {
            val files=OfflineFileIndex(root)
            val client=OkHttpClient.Builder().connectionSpecs(listOf(okhttp3.ConnectionSpec.CLEARTEXT)).build()
            val blocked=CatalogueDownloader("quota",files,client,{source(server)},{_,_->false},
                beforeTransfer={throw SmartDownloadBlockedException(SMART_STORAGE)})
            try {blocked.download(null);fail("Quota gate did not stop transfer")}catch(e:SmartDownloadBlockedException){assertEquals(SMART_STORAGE,e.reason)}
            assertEquals(0,calls.get());assertNull(files.completed("quota"));assertEquals(0L,files.partial("quota").length())
            CatalogueDownloader("quota",files,client,{source(server)},{_,_->false}).download(null)
            assertArrayEquals(bytes,files.completed("quota")!!.readBytes())
        } finally {server.stop(0);root.deleteRecursively()}
    }
}
