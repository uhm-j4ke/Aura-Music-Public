package dev.aura.music

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.setContent
import androidx.compose.runtime.SideEffect
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.aura.music.ui.AppMotion
import dev.aura.music.ui.rememberAppMotion
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MotionRestartTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val setting = Settings.Global.ANIMATOR_DURATION_SCALE

    @Test fun readsTheSystemScaleAtStartupAndTracksChangesWhileResumed() {
        val resolver = instrumentation.targetContext.contentResolver
        val original = Settings.Global.getString(resolver, setting)?.toFloatOrNull()
        val observed = AtomicReference<AppMotion>()
        try {
            setScale(0f)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                observe(scenario, observed)
                awaitMotion(observed) { !it.systemAnimations && !it.interactive }
                setScale(1f)
                awaitMotion(observed) { it.systemAnimations && it.interactive }

                observed.set(null)
                scenario.recreate()
                observe(scenario, observed)
                awaitMotion(observed) { it.systemAnimations && it.interactive }
            }
        } finally {
            setScale(original)
        }
    }

    private fun observe(scenario: ActivityScenario<MainActivity>, observed: AtomicReference<AppMotion>) {
        scenario.onActivity { activity ->
            activity.setContent {
                val motion = rememberAppMotion(reducedMotion = false, lightweightEffects = false)
                SideEffect { observed.set(motion) }
            }
        }
    }

    private fun setScale(scale: Float?) {
        val command = if (scale == null) "settings delete global $setting" else "settings put global $setting $scale"
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).use {
            it.readBytes()
        }
    }

    private fun awaitMotion(observed: AtomicReference<AppMotion>, matches: (AppMotion) -> Boolean) {
        val until = SystemClock.uptimeMillis() + 8_000
        while (SystemClock.uptimeMillis() < until && observed.get()?.let(matches) != true) {
            SystemClock.sleep(25)
        }
        assertTrue("Observed motion policy: ${observed.get()}", observed.get()?.let(matches) == true)
    }
}
