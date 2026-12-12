package dev.aura.music.provider

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** Revision of the vendored Mori core. Aura's local delivery patches are tracked separately. */
internal const val BUNDLED_MORI_REVISION = "6aa25ae22ed40db52fa235000db358fb85234d51"

internal object MoriUpdateChecker {
    private val http = OkHttpClient.Builder().callTimeout(8, TimeUnit.SECONDS).followRedirects(false).build()

    suspend fun latestRevision(): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/rukamori/morideobfuscator/commits/main")
            .header("Accept", "application/vnd.github.sha")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Mori update check failed (HTTP ${response.code}).")
            val body = response.body.source()
            if (body.request(64 * 1024 + 1L)) throw IOException("Mori update response is too large.")
            val payload = body.readUtf8().trim()
            val revision = if (payload.startsWith('{')) {
                val commit = Json.parseToJsonElement(payload) as? JsonObject
                (commit?.get("sha") as? JsonPrimitive)?.content.orEmpty()
            } else payload
            revision.takeIf { it.matches(Regex("[a-f0-9]{40}")) }
                ?: throw IOException("Mori returned an invalid revision.")
        }
    }
}
