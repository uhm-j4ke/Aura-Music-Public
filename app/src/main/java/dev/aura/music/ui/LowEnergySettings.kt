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
        ) { set(LOW_ENERGY_USAGE, it.toString()) }
        if (LocalUltraPower.current) {
            Text("Ultra low power is active. Only downloads are available.",
                color = Muted, style = MaterialTheme.typography.bodyMedium)
        }
    }
    SettingsPanel {
        Text("When enabled", style = MaterialTheme.typography.titleMedium)
        for ((index, option) in lowEnergyOptions.withIndex()) {
            if (index > 0) HorizontalDivider()
            SettingToggle(option.title, preferences[option.key] != "false") {
                set(option.key, it.toString())
            }
        }
    }
}

private data class LowEnergyOption(val key: String, val title: String)

private val lowEnergyOptions = listOf(
    LowEnergyOption(LOW_ENERGY_VISUALS, "Reduce blur and animation"),
    LowEnergyOption(LOW_ENERGY_PROGRESS, "Fewer progress updates"),
    LowEnergyOption(LOW_ENERGY_STREAMING, "Lower streaming quality"),
    LowEnergyOption(LOW_ENERGY_VIDEO, "Lower video quality and skip autoplay"),
    LowEnergyOption(LOW_ENERGY_CROSSFADE, "Skip crossfade"),
    LowEnergyOption(LOW_ENERGY_SMART_DOWNLOADS, "Pause smart downloads"),
    LowEnergyOption(LOW_ENERGY_DISCOVERY, "Refresh recommendations less often"),
    LowEnergyOption(LOW_ENERGY_SEARCH, "Fewer search suggestions"),
)
