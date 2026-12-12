package dev.aura.music

import dev.aura.music.playback.*
import kotlinx.coroutines.runBlocking
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiException
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiFailureKind
import org.junit.Assert.*
import org.junit.Test

class PlaybackEngineOrderTest {
    @Test
    fun anUnopenedRecordingMakesOneBackupAttemptInEitherOrder() = runBlocking {
        val recording = ResolvedPlaybackSource("https://example.com/same-recording")
        for (primary in PlaybackEngine.entries) {
            val attempts = mutableListOf<PlaybackEngine>()
            var switches = 0
            val result = openWithPlaybackOrder(PlaybackEngineOrder.Route(primary), { true }, { switches++ }) {
                attempts += it
                if (it == primary) throw RejectedAudioStream(410)
                recording
            }
            assertSame(recording, result.first)
            assertEquals(PlaybackEngineOrder.Route(primary.alternate, usedBackup = true), result.second)
            assertEquals(listOf(primary, primary.alternate), attempts)
            assertEquals(1, switches)
        }
    }

    @Test
    fun aBoundRecordingOrAChangedAccountPreventsAnImplicitSwitch() = runBlocking {
        val rejection = RejectedAudioStream(410)
        val route = PlaybackEngineOrder.Route(PlaybackEngine.ArchiveTune)
        for ((current, maySwitch) in listOf(route to false, route.copy(usedBackup = true) to true)) {
            try {
                openWithPlaybackOrder(current, { maySwitch }, { fail("Must keep its current engine") }) { throw rejection }
                fail("Expected the original rejection")
            } catch (failure: RejectedAudioStream) {
                assertSame(rejection, failure)
            }
        }
    }

    @Test
    fun eitherPrimaryCanSwitchToItsBackupOnceWithoutAffectingADuplicate() {
        for (primary in PlaybackEngine.entries) {
            val order = PlaybackEngineOrder()
            order.keepQueueEntries(setOf("entry", "duplicate"))
            order.bind("entry", "recording", "account", PlaybackEngineOrder.Route(primary))
            order.bind("duplicate", "recording", "account", PlaybackEngineOrder.Route(primary))
            assertFalse(order.switchToBackup("entry", "recording", "another account"))
            assertFalse(order.switchToBackup("entry", "another recording", "account"))
            assertTrue(order.switchToBackup("entry", "recording", "account"))
            assertFalse(order.switchToBackup("entry", "recording", "account"))
            assertEquals(primary.alternate, order.route("entry", "recording", "account")?.engine)
            assertEquals(primary, order.route("duplicate", "recording", "account")?.engine)
            order.keepQueueEntries(setOf("duplicate"))
            assertNull(order.route("entry", "recording", "account"))
            order.clear()
            assertNull(order.route("duplicate", "recording", "account"))
        }
    }

    @Test
    fun onlyAnEligibleFormatOrDeliveryFailureCanOpenTheBackup() {
        assertTrue(canOpenWithBackup(RejectedAudioStream(403, 100L)))
        assertTrue(canOpenWithBackup(RejectedAudioStream(410, 0L)))
        assertTrue(canOpenWithBackup(YoutubeiException(YoutubeiFailureKind.NO_FORMAT, "No audio available")))
        assertFalse(canOpenWithBackup(RejectedAudioStream(403, 0L)))
        assertFalse(canOpenWithBackup(RejectedAudioStream(401, 100L)))
        assertFalse(canOpenWithBackup(RejectedAudioStream(429, 100L)))
        assertFalse(canOpenWithBackup(YoutubeiException(YoutubeiFailureKind.LOGIN_REQUIRED, "Sign in")))
        assertFalse(canOpenWithBackup(YoutubeiException(YoutubeiFailureKind.UNAVAILABLE, "Unavailable")))
        assertFalse(canOpenWithBackup(kotlinx.coroutines.CancellationException()))
    }
}
