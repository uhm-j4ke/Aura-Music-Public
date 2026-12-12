package dev.aura.music.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat

private fun Context.activity():Activity?=when(this){is Activity->this;is ContextWrapper->baseContext.activity();else->null}
@Composable
internal fun SystemBarAppearance(light: Boolean, lightNavigation: Boolean = light) {
    val context=LocalContext.current
    DisposableEffect(context, light, lightNavigation) {
        context.activity()?.window?.let { window ->
            WindowCompat.getInsetsController(window,window.decorView).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = lightNavigation
            }
            @Suppress("DEPRECATION")
            window.navigationBarColor=android.graphics.Color.TRANSPARENT
            if(Build.VERSION.SDK_INT>=29)window.isNavigationBarContrastEnforced=false
        }
        onDispose { }
    }
}
