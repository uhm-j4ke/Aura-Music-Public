package dev.aura.music.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import kotlin.math.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay

/** Every pixel stays in a light or dark family, including blended animated gradients. */
internal fun contrastSafeArtworkTone(color: Color, foreground: Color): Color =
    if (foreground == Color.Black) lerp(Color.White, color, .25f)
    else {
        var tone = lerp(Color.Black, color, .72f)
        while (tone.luminance() > .12f) tone = lerp(Color.Black, tone, .9f)
        tone
    }

@Composable
internal fun ArtworkBackdrop(look: PlayerLook, moving: Boolean, phaseOverride: Float? = null, artwork: String? = null, coverPhoto: Boolean = false, fullScreenCover: Boolean = false,mutedCover:Boolean=false,soften:Boolean=true, classicShroud: ClassicShroud? = null) {
    key(look.foreground) {
        val base by
            animateColorAsState(
                if (soften && classicShroud == null) contrastSafeArtworkTone(look.background, look.foreground) else look.background,
                tween(if (moving) 900 else 0),
                label = "cover-base",
            )
        val first by
            animateColorAsState(
                if (soften && classicShroud == null) contrastSafeArtworkTone(look.accents.getOrElse(0) { look.background },look.foreground)
                else look.accents.getOrElse(0) { look.background },
                tween(if (moving) 1100 else 0),
                label = "cover-one",
            )
        val second by
            animateColorAsState(
                if (soften && classicShroud == null) contrastSafeArtworkTone(look.accents.getOrElse(1) { look.background },look.foreground)
                else look.accents.getOrElse(1) { look.background },
                tween(if (moving) 1300 else 0),
                label = "cover-two",
            )
        val third by
            animateColorAsState(
                if (soften && classicShroud == null) contrastSafeArtworkTone(look.accents.getOrElse(2) { look.background },look.foreground)
                else look.accents.getOrElse(2) { look.background },
                tween(if (moving) 1500 else 0),
                label = "cover-three",
            )
        var phase by remember { mutableFloatStateOf(0f) }
        val animateBlend = moving && !coverPhoto && !fullScreenCover && phaseOverride == null
        LaunchedEffect(animateBlend) {
            if (animateBlend) {
                var previous = 0L
                while (isActive) {
                    delay(50)
                    val time = android.os.SystemClock.elapsedRealtimeNanos()
                    if (previous != 0L)
                        phase =
                            (phase + ((time - previous) / 1_000_000_000f) * .14f) %
                                (2 * PI).toFloat()
                    previous = time
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val p = phaseOverride ?: phase
            drawRect(base)
            val locations =
                listOf(
                    Offset(
                        size.width * (.25f + .28f * sin(p)),
                        size.height * (.25f + .2f * cos(p * .8f)),
                    ),
                    Offset(
                        size.width * (.7f + .24f * cos(p * .7f)),
                        size.height * (.55f + .27f * sin(p * .9f)),
                    ),
                    Offset(
                        size.width * (.5f + .38f * sin(p * .6f + 2f)),
                        size.height * (.82f + .15f * cos(p)),
                    ),
                )
            listOf(first, second, third).forEachIndexed { index, color ->
                drawRect(
                    Brush.radialGradient(
                        listOf(color.copy(.9f), color.copy(.35f), Color.Transparent),
                        locations[index],
                        size.maxDimension * .8f,
                    )
                )
            }
        }
        if (fullScreenCover) FullScreenCoverBackdrop(artwork, look.foreground, classicShroud)
        else if (coverPhoto) {
            CoverPhotoBackdrop(artwork, look.foreground, mutedCover)
            if (classicShroud != null) {
                Box(Modifier.fillMaxSize().background(classicShroud.background.copy(alpha = .62f)))
            }
        }
    }
}

/** Foreground follows the actual backdrop family, independently of the app theme. */
internal fun browsingLook(cover:PlayerLook,light:Boolean=false):PlayerLook =
    if(light) playerLook(lerp(Color.White,cover.background,.18f),cover.accents)
    else playerLook(lerp(Color.Black,cover.background,.7f),cover.accents)

internal fun browsingColorScheme(look:PlayerLook):androidx.compose.material3.ColorScheme {
    val ink=look.foreground
    val inverse=if(ink==Color.White) Color.Black else Color.White
    val surface=contrastSafeArtworkTone(look.background,ink)
    val base=if(ink==Color.White) androidx.compose.material3.darkColorScheme()
        else androidx.compose.material3.lightColorScheme()
    return base.copy(primary=ink,onPrimary=inverse,secondary=ink,onSecondary=inverse,
        tertiary=ink,onTertiary=inverse,background=surface,onBackground=ink,
        surface=surface,onSurface=ink,onSurfaceVariant=ink.copy(.8f),
        primaryContainer=surface,onPrimaryContainer=ink,secondaryContainer=surface,
        onSecondaryContainer=ink,tertiaryContainer=surface,onTertiaryContainer=ink,
        surfaceVariant=surface,surfaceContainer=surface,surfaceContainerLow=surface,
        surfaceContainerHigh=surface,surfaceContainerHighest=surface,surfaceContainerLowest=surface,
        inverseSurface=ink,inverseOnSurface=inverse,inversePrimary=inverse,outline=ink.copy(.5f))
}
