package dev.aura.music

internal const val ULTRA_LOW_POWER = "ultraLowPower"
internal const val LOW_ENERGY_USAGE = "lowEnergyUsage"
internal const val LOW_ENERGY_VISUALS = "lowEnergyVisuals"
internal const val LOW_ENERGY_STREAMING = "lowEnergyStreaming"
internal const val LOW_ENERGY_VIDEO = "lowEnergyVideo"
internal const val LOW_ENERGY_CROSSFADE = "lowEnergyCrossfade"
internal const val LOW_ENERGY_SMART_DOWNLOADS = "lowEnergySmartDownloads"
internal const val LOW_ENERGY_DISCOVERY = "lowEnergyDiscovery"
internal const val LOW_ENERGY_PROGRESS = "lowEnergyProgress"
internal const val LOW_ENERGY_SEARCH = "lowEnergySearch"

internal fun ultraLowPowerEnabled(preferences: Map<String, String>): Boolean =
    preferences[ULTRA_LOW_POWER] == "true"

internal fun lowEnergyUsageEnabled(preferences: Map<String, String>): Boolean =
    preferences[LOW_ENERGY_USAGE] == "true"

internal fun lowEnergyOptionEnabled(preferences: Map<String, String>, option: String): Boolean =
    lowEnergyUsageEnabled(preferences) && preferences[option] != "false"
