package dev.aura.music.auth

import java.io.IOException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

/** Limits all steps together, including the upstream API's internal retries. */
internal suspend fun <T> withLoginDeadline(
    timeoutMillis: Long = 45_000,
    block: suspend () -> T,
): T =
    try {
        withTimeout(timeoutMillis) {
            val result = block()
            currentCoroutineContext().ensureActive()
            result
        }
    } catch (e: TimeoutCancellationException) {
        throw IOException(
            "Account verification timed out. Your sign-in is kept in this view; tap Connect to retry.",
            e,
        )
    }
