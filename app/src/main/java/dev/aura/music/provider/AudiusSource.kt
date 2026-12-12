package dev.aura.music.provider

import dev.aura.music.data.Track
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private val audiusApi = "https://api.audius.co/v1/".toHttpUrl()
private val audiusTrackId = Regex("[A-Za-z0-9]{1,24}")

internal fun audiusTrackLink(input: String): HttpUrl? {
    val link = input.trim().toHttpUrlOrNull() ?: return null
    if (!link.isHttps || link.host !in setOf("audius.co", "www.audius.co") ||
        link.port != 443 || link.username.isNotEmpty() || link.password.isNotEmpty()) return null
    val path = link.pathSegments.dropLastWhile(String::isEmpty)
    if (path.size != 2 || path.any { !it.matches(Regex("[A-Za-z0-9_-]{1,180}")) }) return null
    return "https://audius.co/".toHttpUrl().newBuilder()
        .addPathSegment(path[0]).addPathSegment(path[1]).build()
}

internal fun audiusTrackMetadata(payload: String, link: HttpUrl): Track {
    val root = Json.parseToJsonElement(payload).jsonObject
    val item = root["data"] as? JsonObject ?: throw IOException("This Audius link does not point to a track.")
    fun JsonObject.text(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull
    if (item.text("permalink") != link.encodedPath)
        throw IOException("Audius returned a different track for this link.")
    if ((item["is_streamable"] as? JsonPrimitive)?.booleanOrNull != true ||
        item["stream_conditions"]?.let { it != JsonNull } == true) {
        throw IOException("This Audius track is not available for public playback.")
    }
    val id = item.text("id")?.takeIf(audiusTrackId::matches)
        ?: throw IOException("Audius did not identify the track.")
    val duration = (item["duration"] as? JsonPrimitive)?.longOrNull?.takeIf { it in 1..86400 }
        ?: throw IOException("Audius did not supply the track duration.")
    val title = item.text("title")?.trim()?.takeIf(String::isNotEmpty)
        ?: throw IOException("Audius did not supply the track title.")
    val artist = (item["user"] as? JsonObject)?.text("name")?.trim().orEmpty().ifEmpty { "Audius artist" }
    val cover = (item["artwork"] as? JsonObject)?.text("480x480")?.toHttpUrlOrNull()
        ?.takeIf { it.isHttps && it.username.isEmpty() && it.password.isEmpty() }?.toString()
    val source = audiusApi.newBuilder().addPathSegment("tracks").addPathSegment(id).addPathSegment("stream")
        .addQueryParameter("app_name", "Aura").build()
    return Track("audius:$id", title, artist, duration = duration * 1000, artwork = cover,
        source = source.toString())
}

internal class AudiusSource {
    private val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).followSslRedirects(false).build()

    suspend fun resolve(input: String): Track {
        val link = audiusTrackLink(input) ?: throw IOException("Enter a public Audius track link.")
        val url = audiusApi.newBuilder().addPathSegment("resolve").addQueryParameter("url", link.toString())
            .addQueryParameter("app_name", "Aura").build()
        return suspendCancellableCoroutine { continuation ->
            val call = client.newCall(Request.Builder().url(url).header("Accept", "application/json").build())
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(IOException("Couldn’t reach Audius. Try again."))
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw IOException("Audius could not open this track (HTTP ${it.code}).")
                            val body = it.body.source()
                            if (body.request(128 * 1024 + 1L)) throw IOException("Audius returned too much track metadata.")
                            try {
                                audiusTrackMetadata(body.readUtf8(), link)
                            } catch (failure: IllegalArgumentException) {
                                throw IOException("Audius returned invalid track metadata.", failure)
                            }
                        }
                    }
                    if (continuation.isActive) continuation.resumeWith(result)
                }
            })
        }
    }
}
