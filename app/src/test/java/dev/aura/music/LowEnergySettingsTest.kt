package dev.aura.music

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LowEnergySettingsTest {
    private val options = listOf(
        LOW_ENERGY_VISUALS, LOW_ENERGY_PROGRESS, LOW_ENERGY_STREAMING, LOW_ENERGY_VIDEO,
        LOW_ENERGY_CROSSFADE, LOW_ENERGY_SMART_DOWNLOADS, LOW_ENERGY_DISCOVERY, LOW_ENERGY_SEARCH,
    )

    @Test fun existingSettingsAndUltraDoNotEnableLowEnergy() {
        for (preferences in listOf(emptyMap(), mapOf(ULTRA_LOW_POWER to "true"))) {
            assertFalse(lowEnergyUsageEnabled(preferences))
            options.forEach { assertFalse(lowEnergyOptionEnabled(preferences, it)) }
        }
    }

    @Test fun enablingLowEnergyAppliesDefaultsWithoutEnablingUltra() {
        val preferences = mapOf(LOW_ENERGY_USAGE to "true")
        assertFalse(ultraLowPowerEnabled(preferences))
        options.forEach { assertTrue(lowEnergyOptionEnabled(preferences, it)) }
    }

    @Test fun eachOptionRemembersItsOwnValueWhenTheModeIsToggled() {
        for (disabled in options) {
            val inactive = mapOf(LOW_ENERGY_USAGE to "false", disabled to "false")
            options.forEach { assertFalse(lowEnergyOptionEnabled(inactive, it)) }

            val active = inactive + (LOW_ENERGY_USAGE to "true")
            assertFalse(lowEnergyOptionEnabled(active, disabled))
            options.filterNot { it == disabled }.forEach { assertTrue(lowEnergyOptionEnabled(active, it)) }
        }
    }
}
