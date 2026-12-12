package dev.aura.music

import dev.aura.music.offline.SMART_DISABLED
import dev.aura.music.offline.SMART_LOW_ENERGY
import dev.aura.music.offline.SMART_POLICY_STOP_REASONS
import dev.aura.music.offline.SMART_STORAGE
import dev.aura.music.offline.SmartDownloadSettings
import dev.aura.music.playback.AudioQualitySetting
import dev.aura.music.playback.effectiveAudioQuality
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiAudioQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LowEnergyNetworkPolicyTest {
    @Test fun streamingCapLeavesDownloadQualityAndOverridesIndependent() {
        val preferences = mapOf(
            LOW_ENERGY_USAGE to "true",
            "wifiAudioQuality" to "HIGHEST",
            "mobileAudioQuality" to "LOW",
            "downloadAudioQuality" to "HIGHEST",
        )
        assertEquals(YoutubeiAudioQuality.LOW, effectiveAudioQuality(AudioQualitySetting.Wifi, preferences))
        assertEquals(YoutubeiAudioQuality.LOW, effectiveAudioQuality(AudioQualitySetting.Mobile, preferences))
        assertEquals(YoutubeiAudioQuality.HIGHEST, effectiveAudioQuality(AudioQualitySetting.Download, preferences))

        val alwaysHigherQuality = preferences + (LOW_ENERGY_STREAMING to "false")
        assertEquals(YoutubeiAudioQuality.HIGHEST, effectiveAudioQuality(AudioQualitySetting.Wifi, alwaysHigherQuality))
        val dataSaver = alwaysHigherQuality + ("dataSaver" to "true")
        assertEquals(YoutubeiAudioQuality.LOW, effectiveAudioQuality(AudioQualitySetting.Wifi, dataSaver))
    }

    @Test fun lowEnergyPausesActiveSmartJobsWithoutReplacingExistingReasons() {
        val preferences = mapOf("smartDownloads" to "true", LOW_ENERGY_USAGE to "true")
        val restricted = SmartDownloadSettings.from(preferences)
        assertTrue(restricted.enabled)
        assertEquals(SMART_LOW_ENERGY, restricted.pauseReasonForJob(active = true, currentStopReason = 0))
        assertNull(restricted.pauseReasonForJob(active = false, currentStopReason = 0))
        for (reason in listOf(1, SMART_DISABLED, SMART_STORAGE, SMART_LOW_ENERGY)) {
            assertNull(restricted.pauseReasonForJob(active = false, currentStopReason = reason))
        }
        assertFalse(1 in SMART_POLICY_STOP_REASONS)
        assertTrue(SMART_LOW_ENERGY in SMART_POLICY_STOP_REASONS)

        val restored = SmartDownloadSettings.from(preferences + (LOW_ENERGY_SMART_DOWNLOADS to "false"))
        assertNull(restored.pauseReason)
        val explicitlyDisabled = SmartDownloadSettings.from(preferences + ("smartDownloads" to "false"))
        assertEquals(SMART_DISABLED, explicitlyDisabled.pauseReasonForJob(active = false, currentStopReason = SMART_STORAGE))
        assertEquals(SMART_DISABLED, explicitlyDisabled.pauseReasonForJob(active = false, currentStopReason = SMART_LOW_ENERGY))
        assertNull(explicitlyDisabled.pauseReasonForJob(active = false, currentStopReason = 1))
    }
}
