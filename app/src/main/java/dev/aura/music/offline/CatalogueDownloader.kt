@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.aura.music.offline

import androidx.media3.exoplayer.offline.Downloader
import dev.aura.music.playback.AUDIO_RANGE_BYTES
import dev.aura.music.playback.ResolvedPlaybackSource
import java.io.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import okhttp3.*

/** Media3 schedules/pauses this job; only stable recording/format identity is persisted. */
class CatalogueDownloader(
    private val id: String,
    private val files: OfflineFileIndex,
    private val client: OkHttpClient,
    private val resolve: suspend () -> ResolvedPlaybackSource,
    private val refresh: suspend (Int?, Boolean) -> Boolean,
    private val finished: suspend () -> Unit = {},
    private val freeBytes: () -> Long = files::availableBytes,
    private val beforeStart:suspend ()->Unit={},
    private val beforeTransfer:suspend (Long)->Unit={},
) : Downloader {
    private val cancelled = AtomicBoolean(false)
    @Volatile private var call: Call? = null
    @Volatile private var resolving: Job? = null
    override fun cancel() { cancelled.set(true); call?.cancel(); resolving?.cancel() }
    private fun checkCancelled() { if (cancelled.get() || Thread.currentThread().isInterrupted) throw InterruptedException() }
    private fun <T> blocking(block: suspend () -> T): T = try { runBlocking {
        resolving = coroutineContext[Job]
        try { checkCancelled(); block() } finally { resolving = null }
    } } catch (_: TimeoutCancellationException) { throw IOException("Audio source request timed out. Retry.") }
        catch (_: CancellationException) {
            checkCancelled()
            throw IOException("Audio source preparation was interrupted. Retry.")
        }
    private class Rejected(val status: Int) : IOException("Audio source returned HTTP $status.")
    private fun request(source: ResolvedPlaybackSource, offset: Long, end: Long): Response {
        checkCancelled()
        val builder = Request.Builder().url(source.uri)
        source.requestHeaders.forEach { (key,value) -> builder.header(key,value) }
        builder.header("Accept-Encoding","identity").header("Range","bytes=$offset-$end")
        val pending = client.newCall(builder.build()); call = pending
        val response = pending.execute()
        if (response.code in setOf(401,403,410)) { val status=response.code; response.close(); throw Rejected(status) }
        if (!response.isSuccessful) { val status=response.code; response.close(); throw IOException("Download server returned HTTP $status.") }
        return response
    }
    override fun download(progressListener: Downloader.ProgressListener?) {
        try { transfer(progressListener) }
        catch (interrupted: InterruptedException) { throw interrupted }
        catch (_: CancellationException) { throw InterruptedException() }
        catch (error: IOException) {
            if(error is SmartDownloadBlockedException)throw error
            checkCancelled()
            // Media3 may log exceptions: never retain a cause containing signed URLs/headers.
            val text=error.message.orEmpty()
            val status=Regex("HTTP\\s+(\\d{3})").find(text)?.groupValues?.get(1)
            val safe=when {
                status!=null -> "Audio source returned HTTP $status. Retry when connected."
                text.contains("sign in",true)||text.contains("reconnect",true) -> "Reconnect your music account, then retry this download."
                text=="Not enough free storage to download this song." -> text
                text=="This source does not support safe resumable downloads." -> text
                else -> "Download interrupted. Check your connection and retry."
            }
            throw IOException(safe)
        }
        catch (_: Exception) {checkCancelled();throw IOException("This song could not be prepared for downloading.")}
    }
    private fun transfer(progressListener: Downloader.ProgressListener?) {
        var recoveries = 0
        while (true) {
            checkCancelled()
            files.completed(id)?.let {
                progressListener?.onProgress(it.length(),it.length(),100f)
                return
            }
            blocking(beforeStart)
            val source = try { blocking(resolve) } catch (e: CancellationException) { throw InterruptedException() }
            val format = source.audioFormatId ?: throw IOException("This recording has no downloadable audio format.")
            try {
                val total = source.contentLength?.takeIf { it > 0 } ?: request(source,0,0).use { response ->
                    response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                        ?: response.body?.contentLength()?.takeIf { response.code == 200 && it > 0 }
                        ?: throw IOException("The audio source did not provide a complete file length.")
                }
                val part = files.prepare(id, format, total, source.alternateAudioRoute)
                files.completed(id)?.let {
                    progressListener?.onProgress(total,total,100f); blocking(finished); return
                }
                blocking { beforeTransfer(total) }
                if (freeBytes() < (total-part.length()).coerceAtLeast(0) + 32L*1024*1024)
                    throw IOException("Not enough free storage to download this song.")
                var offset = part.length()
                progressListener?.onProgress(total,offset,offset*100f/total)
                while (offset < total) {
                    checkCancelled()
                    val count = minOf(AUDIO_RANGE_BYTES,total-offset)
                    request(source,offset,offset+count-1).use { response ->
                        val range = response.header("Content-Range")
                        val rangeStart = range?.substringAfter("bytes ")?.substringBefore('-')?.toLongOrNull()
                        val rangeTotal = range?.substringAfterLast('/')?.toLongOrNull()
                        if (response.code == 206 && (rangeStart != offset || rangeTotal != total))
                            throw IOException("The downloaded audio changed; retry this song.")
                        if (response.code == 200 && (offset != 0L || total > AUDIO_RANGE_BYTES))
                            throw IOException("This source does not support safe resumable downloads.")
                        if (response.header("Content-Type").orEmpty().let { it.startsWith("text/") || it.contains("json") })
                            throw IOException("The source returned a page instead of audio.")
                        val input = response.body?.byteStream() ?: throw IOException("The audio response was empty.")
                        FileOutputStream(part,true).use { output ->
                            val buffer = ByteArray(32768); var left = count
                            while (left > 0) {
                                checkCancelled()
                                val n = input.read(buffer,0,minOf(buffer.size.toLong(),left).toInt())
                                if (n < 0) throw EOFException("Audio download ended before completion.")
                                output.write(buffer,0,n); offset += n; left -= n
                                progressListener?.onProgress(total,offset,offset*100f/total)
                            }
                            output.fd.sync()
                        }
                    }
                }
                files.complete(id)
                blocking(finished)
                progressListener?.onProgress(total,total,100f)
                return
            } catch (e: Rejected) {
                checkCancelled()
                if (recoveries >= 2 || !blocking { refresh(format, recoveries == 1) }) throw e
                recoveries++
            } catch (e: IOException) {
                checkCancelled()
                throw e
            }
        }
    }
    override fun remove() { files.remove(id) }
}
