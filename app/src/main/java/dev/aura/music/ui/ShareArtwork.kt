package dev.aura.music.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import dev.aura.music.AuraApp
import dev.aura.music.artwork.artworkAtSize
import dev.aura.music.data.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal fun shareArtworkCandidates(art: String?): List<String> =
    listOfNotNull(artworkAtSize(art, 1280), art).filter(String::isNotBlank).distinct()

internal suspend fun loadShareArtwork(context: Context, track: Track): Bitmap? = withContext(Dispatchers.IO) {
    val graph = (context.applicationContext as? AuraApp)?.graph
    val libraryTrack = try {
        graph?.dao?.track(track.id)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }
    val attached = listOfNotNull(track.artwork, libraryTrack?.artwork).distinct()
    suspend fun load(url: String): Bitmap? = try {
        withTimeoutOrNull(6_000L) {
            val request = ImageRequest.Builder(context).data(url).size(1080).allowHardware(false).build()
            (context.imageLoader.execute(request) as? SuccessResult)?.drawable?.toBitmap()
        }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    }
    val exact = graph?.offline?.files?.artwork(track.id)
    if (exact?.isFile == true) load(Uri.fromFile(exact).toString())?.let { return@withContext it }
    val saved = graph?.offline?.artworks?.value.orEmpty()
    for (url in attached.mapNotNull { saved[artworkAtSize(it, 640)] }.distinct()) {
        load(url)?.let { return@withContext it }
    }
    val source = track.source ?: libraryTrack?.source
    if (source != null && Uri.parse(source).scheme in setOf("content", "file")) {
        embeddedShareCover(context, source)?.let { return@withContext it }
    }
    val candidates = attached.flatMap(::shareArtworkCandidates).distinct()
    for (url in candidates) load(url)?.let { return@withContext it }
    val catalogueArt = if (source == null && graph != null) try {
        withTimeoutOrNull(5_000L) { graph.provider.recordingArtwork(track.id) }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        null
    } else null
    for (url in shareArtworkCandidates(catalogueArt) - candidates.toSet()) {
        load(url)?.let { return@withContext it }
    }
    null
}

private fun embeddedShareCover(context: Context, source: String): Bitmap? = try {
    val metadata = MediaMetadataRetriever()
    try {
        metadata.setDataSource(context, Uri.parse(source))
        metadata.embeddedPicture?.let { bytes ->
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            val longest = maxOf(options.outWidth, options.outHeight)
            val sample = (longest / 1080).coerceAtLeast(1).takeHighestOneBit()
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    } finally {
        metadata.release()
    }
} catch (_: Exception) {
    null
}
