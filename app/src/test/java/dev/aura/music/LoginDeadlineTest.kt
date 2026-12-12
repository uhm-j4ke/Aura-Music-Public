package dev.aura.music

import dev.aura.music.auth.withLoginDeadline
import java.io.IOException
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class LoginDeadlineTest {
    @Test
    fun aVerifiedResultCanCompleteNormally() = runBlocking {
        assertEquals("verified account", withLoginDeadline(1000) { "verified account" })
    }

    @Test
    fun stalledVerificationEndsWithARetryableError() = runBlocking {
        try {
            withLoginDeadline(20) { delay(10_000) }
            fail("Expected verification deadline")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("timed out"))
            assertTrue(e.message!!.contains("retry"))
        }
    }

    @Test
    fun swallowedUpstreamTimeoutCannotReportSuccessfulVerification() = runBlocking {
        try {
            withLoginDeadline(20) {
                try {
                    delay(10_000)
                } catch (_: CancellationException) {}
                "stale success"
            }
            fail("Cancelled verification must not succeed")
        } catch (e: IOException) {
            assertTrue(e.message!!.contains("timed out"))
        }
    }

    @Test
    fun leavingTheScreenKeepsCancellationDistinctFromAConnectionError() = runBlocking {
        val cancellation = CancellationException("User closed sign-in")
        try {
            withLoginDeadline { throw cancellation }
            fail("Expected cancellation")
        } catch (e: CancellationException) {
            assertEquals(cancellation.message, e.message)
        }
    }
}
