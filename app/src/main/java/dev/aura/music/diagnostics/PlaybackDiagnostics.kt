package dev.aura.music.diagnostics

import java.io.File
import java.time.Instant
import kotlinx.serialization.json.*
import moe.rukamori.archivetune.utils.potoken.VerificationStage

enum class PlaybackEvent {
    RESOLVE_STARTED,
    TOKEN_READY,
    TOKEN_UNAVAILABLE,
    RUNTIME_STARTED,
    SESSION_READY,
    STREAM_REQUESTED,
    PLAYER_SCRIPT,
    STREAM_READY,
    STREAM_REJECTED,
    STREAM_RETRY,
    STREAM_CACHE_HIT,
    EXPERIMENTAL_ENGINE,
    ENGINE_FALLBACK,
    RESOLVE_FAILED,
    PLAYER_ERROR,
}

enum class PlaybackFailure {
    LOGIN_REQUIRED,
    UNAVAILABLE,
    NO_FORMAT,
    PO_TOKEN,
    NETWORK,
    HTTP,
    DECIPHER,
    TIMEOUT,
    INVALID_RESPONSE,
    INTERNAL,
    CANCELLED,
    TOKEN_ASSET,
    TOKEN_WEBVIEW,
    TOKEN_CHALLENGE,
    TOKEN_ENGINE,
}

data class DiagnosticDevice(
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val api: Int,
    val webViewVersion: String,
)

/** Local, bounded, structured events. No arbitrary message, header, cookie or URL API exists. */
class PlaybackDiagnostics(
    private val file: File,
    private val version: String,
    private val versionCode: Int,
    private val enabled: () -> Boolean = { true },
) {
    @Synchronized
    fun record(
        event: PlaybackEvent,
        mediaId: String? = null,
        failure: PlaybackFailure? = null,
        httpStatus: Int? = null,
        playerCode: Int? = null,
        connected: Boolean? = null,
        playerId: String? = null,
        formatId: Int? = null,
        attempt: Int? = null,
        rangeStart: Long? = null,
        rangeLength: Long? = null,
        alternateAudioRoute: Boolean = false,
        verificationStage: VerificationStage? = null,
    ) {
        if (!enabled()) return
        runCatching {
            val entry = buildJsonObject {
                put("time", Instant.now().toString())
                put("appVersion", version)
                put("event", event.name)
                mediaId?.takeIf { VIDEO_ID.matches(it) }?.let { put("youtubeVideoId", it) }
                playerId?.takeIf { PLAYER_ID.matches(it) }?.let { put("playerScriptId", it) }
                formatId?.takeIf { it in 1..999999 }?.let { put("audioFormatId", it) }
                attempt?.takeIf { it in 0..2 }?.let { put("attempt", it + 1) }
                rangeStart?.takeIf { it >= 0 }?.let { put("rangeStart", it) }
                rangeLength?.takeIf { it >= -1 }?.let { put("rangeLength", it) }
                failure?.let { put("failure", it.name) }
                httpStatus?.takeIf { it in 100..599 }?.let { put("httpStatus", it) }
                playerCode?.let { put("media3ErrorCode", it) }
                connected?.let { put("accountConnected", it) }
                if (alternateAudioRoute) put("audioRoute", "visionos")
                verificationStage?.let { put("verificationStage", it.name) }
            }
            val entries = readEvents().takeLast(MAX_EVENTS - 1) + entry
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, file.name + ".tmp")
            temporary.writeText(entries.joinToString("\n") + "\n")
            java.nio.file.Files.move(
                temporary.toPath(),
                file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    @Synchronized
    fun export(device: DiagnosticDevice): String = buildJsonObject {
        put("format", "Aura playback diagnostics v1")
        put("exportedAt", Instant.now().toString())
        put("appVersion", version)
        put("versionCode", versionCode)
        put("resolver", "ArchiveTune Mori / YouTube.js 18.0.0")
        put(
            "device",
            buildJsonObject {
                put("manufacturer", device.manufacturer)
                put("model", device.model)
                put("android", device.androidVersion)
                put("api", device.api)
                put("webView", device.webViewVersion)
            },
        )
        put(
            "privacy",
            "Local-only diagnostic events. No passwords, account cookies, account names, tokens or signed stream URLs. YouTube video IDs may identify attempted songs. Nothing is uploaded automatically.",
        )
        put("events", JsonArray(readEvents()))
    }
        .let { Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), it) }

    @Synchronized
    fun clear() {
        runCatching { file.delete() }
    }

    private fun readEvents(): List<JsonObject> = runCatching {
        if (!file.isFile || file.length() > MAX_BYTES) return@runCatching emptyList()
        file.readLines().takeLast(MAX_EVENTS).mapNotNull { line ->
            runCatching { Json.parseToJsonElement(line).jsonObject }.getOrNull()
        }
    }
        .getOrDefault(emptyList())

    private companion object {
        val PLAYER_ID = Regex("[A-Za-z0-9._-]{6,64}")
        val VIDEO_ID = Regex("[A-Za-z0-9_-]{11}")
        const val MAX_EVENTS = 200
        const val MAX_BYTES = 128 * 1024L
    }
}
