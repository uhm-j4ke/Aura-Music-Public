package dev.aura.music.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.graphics.vector.ImageVector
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
    SettingsGroup {
        SettingToggle("Use low energy settings", lowEnergyUsageEnabled(preferences),
            icon = Icons.Rounded.BatterySaver,
            summary = if (LocalUltraPower.current) "Ultra low power is active. Only downloads are available." else null
        ) { set(LOW_ENERGY_USAGE, it.toString()) }
    }
    SettingsHeading("When enabled")
    SettingsPair(first = {
        EnergyOptions(lowEnergyOptions.take(4), preferences, set)
    }, second = {
        EnergyOptions(lowEnergyOptions.drop(4), preferences, set)
    })
}

@Composable
private fun EnergyOptions(options: List<LowEnergyOption>, preferences: Map<String, String>, set: (String, String) -> Unit) {
    SettingsGroup {
        for (option in options) {
            SettingToggle(option.title, preferences[option.key] != "false", icon = option.icon) {
                set(option.key, it.toString())
            }
        }
    }
}

private data class LowEnergyOption(val key: String, val title: String, val icon: ImageVector)

private val lowEnergyOptions = listOf(
    LowEnergyOption(LOW_ENERGY_VISUALS, "Reduce blur and animation", Icons.Rounded.BlurOn),
    LowEnergyOption(LOW_ENERGY_PROGRESS, "Fewer progress updates", Icons.Rounded.Timer),
    LowEnergyOption(LOW_ENERGY_STREAMING, "Lower streaming quality", Icons.Rounded.GraphicEq),
    LowEnergyOption(LOW_ENERGY_VIDEO, "Lower video quality and skip autoplay", Icons.Rounded.Videocam),
    LowEnergyOption(LOW_ENERGY_CROSSFADE, "Skip crossfade", Icons.Rounded.AllInclusive),
    LowEnergyOption(LOW_ENERGY_SMART_DOWNLOADS, "Pause smart downloads", Icons.Rounded.Download),
    LowEnergyOption(LOW_ENERGY_DISCOVERY, "Refresh recommendations less often", Icons.Rounded.Explore),
    LowEnergyOption(LOW_ENERGY_SEARCH, "Fewer search suggestions", Icons.Rounded.Search),
)
