package dev.aura.music

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.tween
import androidx.lifecycle.Lifecycle.State
import dev.aura.music.ui.MotionStyle
import dev.aura.music.ui.appMotionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMotionTest {
    @Test fun motionOverridesHaveDistinctTimingAndPreserveNativeDefault() {
        val native = tween<Float>(240)
        assertEquals(native, MotionStyle.MatchAppearance.spec(native))
        assertTrue((MotionStyle.Springy.spec(native) as SpringSpec<Float>).dampingRatio < .6f)
        val smooth = MotionStyle.Smooth.spec(native) as TweenSpec<Float>
        val quick = MotionStyle.Quick.spec(native) as TweenSpec<Float>
        assertTrue(smooth.durationMillis > quick.durationMillis * 3)
        assertTrue(quick.durationMillis <= 100)
    }

    @Test fun openingAndClosingMenusKeepsDockColourWithoutRunningAnimations() {
        val states = listOf(true, false, true, false, true).map { focused ->
            appMotionPolicy(State.RESUMED, 1f, false, false, false, windowFocused = focused)
        }
        assertTrue(states.all { it.dockFrost })
        assertEquals(listOf(true, false, true, false, true), states.map { it.artwork })
        assertFalse(appMotionPolicy(State.STARTED, 1f, false, false, false).dockFrost)
        assertFalse(appMotionPolicy(State.RESUMED, 1f, true, false, false).dockFrost)
        assertFalse(appMotionPolicy(State.RESUMED, 1f, false, false, true).dockFrost)
        assertFalse(appMotionPolicy(State.RESUMED, 1f, false, false, false, lowEnergyVisuals = true).dockFrost)
        assertFalse(appMotionPolicy(State.RESUMED, 0f, false, false, false).dockFrost)
    }

    @Test fun coldStartEnablesInteractionsAsSoonAsTheActivityIsVisible() {
        val created = appMotionPolicy(State.CREATED, 1f, false, false, false)
        assertFalse(created.interactive)
        assertFalse(created.continuous)
        val visible = appMotionPolicy(State.STARTED, 1f, false, false, false)
        assertTrue(visible.interactive)
        assertFalse(visible.continuous)
        val resumed = appMotionPolicy(State.RESUMED, 1f, false, false, false)
        assertTrue(resumed.interactive)
        assertTrue(resumed.continuous)
        assertTrue(resumed.artwork)
    }

    @Test fun restartingInBatterySaverKeepsTabAndControlMotion() {
        val saving = appMotionPolicy(State.RESUMED, 1f, true, false, false)
        assertTrue(saving.interactive)
        assertFalse(saving.continuous)
        assertFalse(saving.artwork)
        assertTrue(saving.batterySaver)
        val resumed = appMotionPolicy(State.RESUMED, .5f, false, false, false)
        assertTrue(resumed.artwork)
    }

    @Test fun unfocusedAndLowEnergyWindowsKeepInteractionsButStopContinuousMotion() {
        val unfocused = appMotionPolicy(State.RESUMED, 1f, false, false, false, windowFocused = false)
        val lowEnergy = appMotionPolicy(State.RESUMED, 1f, false, false, false, lowEnergyVisuals = true)
        for (motion in listOf(unfocused, lowEnergy)) {
            assertTrue(motion.interactive)
            assertFalse(motion.continuous)
            assertFalse(motion.artwork)
        }
    }

    @Test fun onlyVisiblePlaybackProgressTicksAndOnlyDockSlowsInLowEnergy() {
        assertNull(playbackProgressIntervalMillis(null, true, true, true, false))
        assertNull(playbackProgressIntervalMillis(false, false, false, false, false))
        assertNull(playbackProgressIntervalMillis(true, true, false, false, false))
        assertEquals(1_000L, playbackProgressIntervalMillis(true, false, false, true, false))
        assertEquals(500L, playbackProgressIntervalMillis(false, true, false, false, false))
        assertEquals(1_000L, playbackProgressIntervalMillis(false, true, false, false, true))
        assertEquals(200L, playbackProgressIntervalMillis(false, false, true, false, true))
    }

    @Test fun disableAndRestoreAndroidAnimationsWithAuraReduceMotionOff() {
        val systemOff = appMotionPolicy(State.RESUMED, 0f, false, false, false)
        assertFalse(systemOff.systemAnimations)
        assertFalse(systemOff.interactive)
        assertFalse(systemOff.artwork)
        val restored = appMotionPolicy(State.RESUMED, 1f, false, false, false)
        assertTrue(restored.systemAnimations)
        assertTrue(restored.interactive)
    }

    @Test fun reduceMotionOverridesAndroidScaleAndLightweightPreservesControls() {
        val reduced = appMotionPolicy(State.RESUMED, 2f, false, true, false)
        assertTrue(reduced.systemAnimations)
        assertFalse(reduced.interactive)
        assertFalse(reduced.continuous)
        val lightweight = appMotionPolicy(State.RESUMED, 1f, false, false, true)
        assertTrue(lightweight.interactive)
        assertTrue(lightweight.continuous)
        assertFalse(lightweight.artwork)
    }
}
