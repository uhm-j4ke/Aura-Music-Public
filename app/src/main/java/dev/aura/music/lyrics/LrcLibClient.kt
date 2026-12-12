package dev.aura.music.lyrics

import dev.aura.music.BuildConfig
import dev.aura.music.data.Track
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl

class LrcLibClient(private val fetchOverride: (suspend (HttpUrl) -> JsonElement?)? = null) :
    LyricsLookup {
    companion object {
        internal val userAgent = "Aura/${BuildConfig.VERSION_NAME} (Android)"
    }

    private val http by lazy {
        OkHttpClient.Builder().callTimeout(6, TimeUnit.SECONDS).followRedirects(false).build()
    }
    private val mutex = Mutex()
    @Volatile private var nextRequestAt = 0L

    override suspend fun find(track: Track): LyricsRecord? = mutex.withLock {
        if (track.title.isBlank() || track.artist.isBlank()) return@withLock null
        val parameters =
            mapOf(
                "track_name" to LyricsMatching.searchTitle(track.title),
                "artist_name" to LyricsMatching.artist(track.artist),
            )
        val exact =
            "https://lrclib.net/api/get"
                .toHttpUrl()
                .newBuilder()
                .apply {
                    parameters.forEach { (k, v) -> addQueryParameter(k, v) }
                    track.album
                        .takeIf { it.isNotBlank() }
                        ?.let { addQueryParameter("album_name", it) }
                    (track.duration / 1000.0)
                        .takeIf { it in 1.0..3600.0 }
                        ?.let { addQueryParameter("duration", it.toString()) }
                }
                .build()
        val first = request(exact)?.jsonObject?.let(::parseLyricsRecord)
        if (
            first != null &&
                LyricsMatching.matches(track, first) &&
                (first.instrumental || !first.synced.isNullOrBlank())
        )
            return@withLock first
        val search =
            "https://lrclib.net/api/search"
                .toHttpUrl()
                .newBuilder()
                .addQueryParameter(
                    "q",
                    "${LyricsMatching.searchTitle(track.title)} ${LyricsMatching.searchArtists(track)}",
                )
                .build()
        val records =
            request(search)?.jsonArray.orEmpty().take(20).mapNotNull {
                runCatching { parseLyricsRecord(it.jsonObject) }.getOrNull()
            }
        LyricsMatching.select(track, records + listOfNotNull(first))
    }

    private suspend fun request(url: HttpUrl): JsonElement? {
        val wait = nextRequestAt - System.currentTimeMillis()
        if (wait > 1500) throw IOException("Lyrics service is busy. Please try again later.")
        if (wait > 0) delay(wait)
        nextRequestAt = System.currentTimeMillis() + 300
        fetchOverride?.let {
            return it(url)
        }
        val request =
            Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .build()
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive) continuation.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching {
                            response.use {
                                if (it.code == 404) return@use null
                                if (it.code == 429 || it.code == 503) {
                                    val now = System.currentTimeMillis()
                                    val waitMillis =
                                        lyricsRetryDelayMillis(it.header("Retry-After"), now)
                                    nextRequestAt =
                                        if (waitMillis > Long.MAX_VALUE - now - 1000) Long.MAX_VALUE
                                        else
                                            now +
                                                waitMillis +
                                                kotlin.random.Random.nextLong(250, 1000)
                                    throw IOException("Lyrics service is busy. Try again later.")
                                }
                                if (!it.isSuccessful)
                                    throw IOException("Lyrics service returned HTTP ${it.code}.")
                                val source = it.body.source()
                                source.request(512_001)
                                if (source.buffer.size > 512_000)
                                    throw IOException("Lyrics response was too large.")
                                Json.parseToJsonElement(source.readUtf8())
                            }
                        }
                        if (continuation.isActive) continuation.resumeWith(result)
                    }
                }
            )
        }
    }
}

internal fun lyricsRetryDelayMillis(header: String?, now: Long): Long {
    header?.trim()?.toLongOrNull()?.let { seconds ->
        if (seconds > Long.MAX_VALUE / 1000) return Long.MAX_VALUE
        return (seconds.coerceAtLeast(1) * 1000)
    }
    val date = runCatching {
        java.time.ZonedDateTime.parse(header, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME)
            .toInstant()
            .toEpochMilli()
    }
        .getOrNull()
    return date?.let { (it - now).coerceAtLeast(1000) } ?: 60000
}
