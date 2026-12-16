package dev.aura.music.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

internal data class AppMotion(
    val interactive: Boolean,
    val continuous: Boolean,
    val artwork: Boolean,
    val systemAnimations: Boolean,
    val batterySaver: Boolean,
    val dockFrost: Boolean,
)

internal val LocalAppMotion = staticCompositionLocalOf<AppMotion?> { null }

internal fun appMotionPolicy(
    lifecycle: Lifecycle.State,
    durationScale: Float,
    batterySaver: Boolean,
    reducedMotion: Boolean,
    lightweightEffects: Boolean,
    windowFocused: Boolean = true,
    lowEnergyVisuals: Boolean = false,
): AppMotion {
    val systemAnimations = durationScale.isFinite() && durationScale > 0f
    val interactive = systemAnimations && !reducedMotion && lifecycle.isAtLeast(Lifecycle.State.STARTED)
    // A popup takes window focus without pausing the Activity. Stop animations,
    // but keep the captured dock surface until the Activity actually pauses.
    val effects = interactive && lifecycle.isAtLeast(Lifecycle.State.RESUMED) && !batterySaver && !lowEnergyVisuals
    val continuous = effects && windowFocused
    return AppMotion(interactive, continuous, continuous && !lightweightEffects, systemAnimations, batterySaver,
        dockFrost = effects && !lightweightEffects)
}

@Composable
internal fun rememberAppMotion(
    reducedMotion: Boolean,
    lightweightEffects: Boolean,
    lowEnergyVisuals: Boolean = false,
): AppMotion {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    val resolver = context.contentResolver
    val animationSetting = Settings.Global.ANIMATOR_DURATION_SCALE
    var durationScale by remember(context) { mutableStateOf(Settings.Global.getFloat(resolver, animationSetting, 1f)) }
    var batterySaver by remember(context) { mutableStateOf(power?.isPowerSaveMode == true) }

    DisposableEffect(context, lifecycle) {
        fun refresh() {
            durationScale = Settings.Global.getFloat(resolver, animationSetting, 1f)
            batterySaver = power?.isPowerSaveMode == true
        }
        val animations = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = refresh()
        }
        val powerSaving = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = refresh()
        }
        val foreground = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) refresh()
        }
        resolver.registerContentObserver(Settings.Global.getUriFor(animationSetting), false, animations)
        ContextCompat.registerReceiver(context, powerSaving, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        lifecycle.addObserver(foreground)
        refresh()
        onDispose {
            lifecycle.removeObserver(foreground)
            context.unregisterReceiver(powerSaving)
            resolver.unregisterContentObserver(animations)
        }
    }
    return appMotionPolicy(lifecycleState, durationScale, batterySaver, reducedMotion, lightweightEffects,
        windowFocused, lowEnergyVisuals)
}
