package dev.aura.music

import dev.aura.music.diagnostics.*
import java.io.File
import kotlinx.serialization.json.*
import moe.rukamori.archivetune.utils.potoken.VerificationStage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlaybackDiagnosticsTest {
    @get:Rule val temporary = TemporaryFolder()
    private val device = DiagnosticDevice("Samsung", "SM-S918B", "16", 36, "test-webview")

    private fun file() = File(temporary.root, "playback.jsonl")

    @Test
    fun logSurvivesRestartAndIdentifiesBuildAndFailure() {
        PlaybackDiagnostics(file(), "0.2.3", 5)
            .record(PlaybackEvent.RESOLVE_FAILED, "dQw4w9WgXcQ", PlaybackFailure.DECIPHER, 403)
        val exported =
            Json.parseToJsonElement(PlaybackDiagnostics(file(), "0.2.3", 5).export(device))
                .jsonObject
        assertEquals("0.2.3", exported.getValue("appVersion").jsonPrimitive.content)
        val entry = exported.getValue("events").jsonArray.single().jsonObject
        assertEquals("DECIPHER", entry.getValue("failure").jsonPrimitive.content)
        assertEquals(403, entry.getValue("httpStatus").jsonPrimitive.int)
        assertEquals("dQw4w9WgXcQ", entry.getValue("youtubeVideoId").jsonPrimitive.content)
    }

    @Test
    fun logHasAFixedBoundAndClearRemovesPersistedEvents() {
        val log = PlaybackDiagnostics(file(), "0.2.3", 5)
        repeat(205) { log.record(PlaybackEvent.PLAYER_ERROR, playerCode = it) }
        val entries =
            Json.parseToJsonElement(log.export(device)).jsonObject.getValue("events").jsonArray
        assertEquals(200, entries.size)
        assertEquals(5, entries.first().jsonObject.getValue("media3ErrorCode").jsonPrimitive.int)
        log.clear()
        assertTrue(
            Json.parseToJsonElement(log.export(device))
                .jsonObject
                .getValue("events")
                .jsonArray
                .isEmpty()
        )
    }

    @Test
    fun signedUrlsAndAccountPayloadsCannotEnterTheMediaIdField() {
        val log = PlaybackDiagnostics(file(), "0.2.3", 5)
        log.record(
            PlaybackEvent.RESOLVE_FAILED,
            "https://example.com/audio?pot=secret-token&Cookie=secret-cookie",
            PlaybackFailure.PO_TOKEN,
            playerId = "https://secret-token/",
        )
        val exported = log.export(device)
        assertFalse(exported.contains("secret-token"))
        assertFalse(exported.contains("secret-cookie"))
        assertFalse(exported.contains("youtubeVideoId"))
    }

    @Test
    fun exportIdentifiesTheVerificationStageUsingAStableLabel() {
        val log = PlaybackDiagnostics(file(), "0.15.2", 57)
        log.record(PlaybackEvent.TOKEN_UNAVAILABLE, failure = PlaybackFailure.TOKEN_ENGINE,
            verificationStage = VerificationStage.INTERPRETER)
        val event = Json.parseToJsonElement(log.export(device)).jsonObject.getValue("events").jsonArray.single().jsonObject
        assertEquals("INTERPRETER", event.getValue("verificationStage").jsonPrimitive.content)
    }

    @Test
    fun damagedTailDoesNotPreventExportOrNewErrors() {
        file().writeText("{broken\n")
        val log = PlaybackDiagnostics(file(), "0.2.3", 5)
        log.record(PlaybackEvent.PLAYER_ERROR, playerCode = 2004)
        assertEquals(
            1,
            Json.parseToJsonElement(log.export(device))
                .jsonObject
                .getValue("events")
                .jsonArray
                .size,
        )
    }
}
