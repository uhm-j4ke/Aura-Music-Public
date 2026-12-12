package dev.aura.music.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dev.aura.music.LOW_ENERGY_STREAMING
import dev.aura.music.data.Preferences
import dev.aura.music.lowEnergyOptionEnabled
import kotlinx.coroutines.flow.first
import moe.rukamori.archivetune.morideobfuscator.youtubei.YoutubeiAudioQuality

internal const val DATA_SAVER = "dataSaver"

internal fun dataSaverEnabled(preferences: Map<String, String>) = preferences[DATA_SAVER] == "true"

internal enum class AudioQualitySetting(val key: String, val label: String) {
    Wifi("wifiAudioQuality", "Wi-Fi streaming"),
    Mobile("mobileAudioQuality", "Mobile streaming"),
    Download("downloadAudioQuality", "New downloads");

    fun value(preferences: Map<String, String>): YoutubeiAudioQuality =
        audioQualityChoices.entries.firstOrNull { it.value.name == preferences[key] }?.value ?: YoutubeiAudioQuality.HIGH
}

internal val audioQualityChoices = linkedMapOf(
    "Data saver" to YoutubeiAudioQuality.LOW,
    "High" to YoutubeiAudioQuality.HIGH,
    "Highest" to YoutubeiAudioQuality.HIGHEST,
)

internal fun effectiveAudioQuality(setting: AudioQualitySetting, preferences: Map<String, String>): YoutubeiAudioQuality =
    if (setting != AudioQualitySetting.Download &&
        (dataSaverEnabled(preferences) || lowEnergyOptionEnabled(preferences, LOW_ENERGY_STREAMING))
    ) YoutubeiAudioQuality.LOW
    else setting.value(preferences)

internal class AudioQualityPreferences(context: Context, private val preferences: Preferences) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    private val entries = LinkedHashMap<String, YoutubeiAudioQuality>()
    private var queueEntries: Set<String> = emptySet()

    fun onQueueChanged(currentEntries: Set<String>) = synchronized(entries) {
        queueEntries = currentEntries
        entries.keys.retainAll(currentEntries)
    }

    suspend fun quality(download: Boolean, entryId: String?): YoutubeiAudioQuality {
        if (!download && entryId != null) synchronized(entries) { entries[entryId] }?.let { return it }
        val choices = preferences.values.first()
        if (download) return effectiveAudioQuality(AudioQualitySetting.Download, choices)
        val capabilities = connectivity?.getNetworkCapabilities(connectivity.activeNetwork)
        val wiredOrWifi = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
        val cellular = capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val metered = connectivity?.isActiveNetworkMetered != false
        val setting = if (wiredOrWifi || (!cellular && !metered)) AudioQualitySetting.Wifi else AudioQualitySetting.Mobile
        val quality = effectiveAudioQuality(setting, choices)
        if (entryId == null) return quality
        // A seek or range reopen must read the same format configuration as the entry's first open.
        return synchronized(entries) {
            if (entryId in queueEntries) entries.getOrPut(entryId) { quality } else quality
        }
    }
}
