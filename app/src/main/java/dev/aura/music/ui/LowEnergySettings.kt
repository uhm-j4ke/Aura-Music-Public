package dev.aura.music.ui

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import dev.aura.music.LOW_ENERGY_CROSSFADE
import dev.aura.music.LOW_ENERGY_DISCOVERY
import dev.aura.music.LOW_ENERGY_PROGRESS
import dev.aura.music.LOW_ENERGY_SEARCH
import dev.aura.music.LOW_ENERGY_SMART_DOWNLOADS
import dev.aura.music.LOW_ENERGY_STREAMING
import dev.aura.music.LOW_ENERGY_USAGE
import dev.aura.music.LOW_ENERGY_VIDEO
import dev.aura.music.LOW_ENERGY_VISUALS
import dev.aura.music.lowEnergyUsageEnabled

@Composable
internal fun LowEnergySettings(preferences: Map<String, String>, set: (String, String) -> Unit) {
    SettingsPanel {
        SettingToggle(
            "Use low energy settings",
            lowEnergyUsageEnabled(preferences),
            summary = "Save power during everyday listening. Online playback, your library and manual downloads stay available.",
        ) { set(LOW_ENERGY_USAGE, it.toString()) }
        if (LocalUltraPower.current) {
            Text("Ultra low power is active. Its downloads-only library and restrictions still apply.",
                color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
    SettingsPanel {
        Text("Choose which changes apply when low energy usage is on.",
            color = Muted, style = MaterialTheme.typography.bodyMedium)
        for ((index, option) in lowEnergyOptions.withIndex()) {
            if (index > 0) HorizontalDivider()
            SettingToggle(option.title, preferences[option.key] != "false", option.summary) {
                set(option.key, it.toString())
            }
        }
    }
}

private data class LowEnergyOption(val key: String, val title: String, val summary: String)

private val lowEnergyOptions = listOf(
    LowEnergyOption(LOW_ENERGY_VISUALS, "Lightweight visuals", "Keep animated artwork still and reduce blur and other continuous effects."),
    LowEnergyOption(LOW_ENERGY_PROGRESS, "Fewer progress updates", "Update the dock less often and stop checking progress when it’s hidden."),
    LowEnergyOption(LOW_ENERGY_STREAMING, "Lower streaming quality", "Use lower quality for new audio streams. Download quality stays separate."),
    LowEnergyOption(LOW_ENERGY_VIDEO, "Lighter video playback", "Use lower video resolution and open music videos only when you choose Video."),
    LowEnergyOption(LOW_ENERGY_CROSSFADE, "Skip crossfade", "Play one song at a time without starting the next song early."),
    LowEnergyOption(LOW_ENERGY_SMART_DOWNLOADS, "Pause Smart downloads", "Pause automatic downloads. You can still download songs yourself."),
    LowEnergyOption(LOW_ENERGY_DISCOVERY, "Fewer recommendation refreshes", "Keep saved mixes available and do less recommendation work in the background."),
    LowEnergyOption(LOW_ENERGY_SEARCH, "Fewer search requests", "Search what you type and skip extra online suggestions and lookups."),
)
