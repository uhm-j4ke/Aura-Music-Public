package dev.aura.music.ui

import android.os.Build
import android.view.View
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.aura.music.artwork.artworkAtSize

internal val LocalSpotifyStyle = staticCompositionLocalOf { false }
internal val spotifyDarkColors = UniqueColors(
    plum = Color(0xFFCCEA85), blue = Color(0xFFBACFAD), peach = Color(0xFF5A383F),
    lilac = Color(0xFF8CA497), glass = Color(0xFF23312C),
)
internal val spotifyLightColors = UniqueColors(
    plum = Color(0xFF456430), blue = Color(0xFFC5D6B5), peach = Color(0xFFDCC4C5),
    lilac = Color(0xFF61786D), glass = Color(0xFFE4EBE3),
)
private val spotifyNight = Color(0xFF101917)
private val spotifyDay = Color(0xFFF3F5EE)

@Composable
internal fun spotifyAccent(): Color =
    if (LocalContentColor.current == Color.Black) Color(0xFFBCD99A) else spotifyDarkColors.plum

internal fun spotifyLook(cover: PlayerLook?, light: Boolean): PlayerLook {
    val base = if (light) spotifyDay else spotifyNight
    val tones = if (light) listOf(Color(0xFFDCE9DA), Color(0xFFE9DCDC))
        else listOf(Color(0xFF213D35), Color(0xFF39282C))
    return PlayerLook(base, if (light) Color.Black else Color.White, tones.mapIndexed { index, tone ->
        cover?.accents?.getOrNull(index)?.let { lerp(tone, it, if (light) .10f else .14f) } ?: tone
    })
}

internal fun spotifyColorScheme(look: PlayerLook): ColorScheme {
    val dark = look.foreground == Color.White
    val palette = if (dark) spotifyDarkColors else spotifyLightColors
    return browsingColorScheme(look).copy(
        primary = palette.plum,
        onPrimary = if (dark) spotifyNight else Color.White,
        background = look.background,
        surface = if (dark) spotifyNight else spotifyDay,
        surfaceVariant = palette.glass,
        secondaryContainer = palette.blue,
        onSecondaryContainer = Color.Black,
        surfaceContainer = palette.glass,
        surfaceContainerHigh = palette.glass,
        surfaceContainerHighest = palette.glass,
    )
}

/** Tint changes with artwork; scrolling and playback position do not invalidate these brushes. */
@Composable
internal fun SpotifyBackdrop(look: PlayerLook, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(look.background).drawWithCache {
        val forest = browserGlow(look.accents.firstOrNull() ?: look.background, Offset(size.width * .2f, size.height * .08f), size.maxDimension * .64f)
        val rose = browserGlow(look.accents.getOrElse(1) { look.background }, Offset(size.width * .93f, size.height * .24f), size.maxDimension * .54f)
        onDrawBehind {
            drawRect(forest)
            drawRect(rose)
        }
    })
}

/** Blur only the artwork layer. The GPU result follows artwork changes, including the crossfade. */
@Composable
internal fun SpotifyLiveBackdrop(
    look: PlayerLook,
    artwork: String?,
    motion: Boolean,
    blurRadius: Dp = 36.dp,
    extraScrim: Float = 0f,
) {
    Box(Modifier.fillMaxSize().clipToBounds()) {
        SpotifyBackdrop(look)
        if (Build.VERSION.SDK_INT < 31) {
            CoverPhotoBackdrop(artwork, look.foreground, strongBlur = blurRadius > 36.dp)
        } else {
            val source = downloadedArtwork(artwork)
            val context = LocalContext.current
            val preview = LocalArtworkPreview.current
            Crossfade(
                targetState = source,
                modifier = Modifier.fillMaxSize().blur(blurRadius, edgeTreatment = BlurredEdgeTreatment.Unbounded),
                animationSpec = tween(if (motion) 300 else 0),
                label = "spotify-live-blur",
            ) { visibleArtwork ->
                if (!visibleArtwork.isNullOrBlank()) {
                    val layer = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 1.16f
                        scaleY = 1.16f
                    }
                    if (preview != null) {
                        preview(visibleArtwork, layer)
                    } else {
                        val request = remember(context, visibleArtwork) {
                            ImageRequest.Builder(context)
                                .data(artworkAtSize(visibleArtwork, 512))
                                .size(512)
                                .build()
                        }
                        AsyncImage(request, null, modifier = layer, contentScale = ContentScale.Crop)
                    }
                }
            }
            if (source != null) {
                Box(Modifier.matchParentSize().background(coverReadabilityScrim(look.foreground)))
            }
        }
        if (extraScrim > 0f) Box(Modifier.matchParentSize().background(look.background.copy(alpha = extraScrim)))
    }
}

private fun browserGlow(tone: Color, center: Offset, radius: Float): Brush =
    Brush.radialGradient(listOf(tone, tone.copy(alpha = 0f)), center, radius.coerceAtLeast(1f))

@Composable
internal fun Modifier.spotifyPanel(radius: Dp = 20.dp): Modifier {
    val shape = RoundedCornerShape(radius)
    val ink = LocalContentColor.current
    val palette = if (ink == Color.Black) spotifyLightColors else spotifyDarkColors
    return clip(shape).background(palette.glass.copy(alpha = .84f))
        .border(1.dp, ink.copy(alpha = .10f), shape)
}

@Composable
internal fun SpotifyIconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    container: Color = LocalContentColor.current.copy(alpha = .09f),
    tint: Color = LocalContentColor.current,
    corner: Dp? = null,
    content: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape = corner?.let { RoundedCornerShape(it) } ?: CircleShape
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.size(size).expressivePressMotion(interaction, LocalInterfaceMotion.current),
        shape = shape,
        colors = IconButtonDefaults.filledIconButtonColors(containerColor = container, contentColor = tint),
        interactionSource = interaction,
    ) {
        if (content != null) content()
        else Icon(icon, label, Modifier.size(if (size > 48.dp) 32.dp else 22.dp))
    }
}

@Composable
internal fun SpotifyEntityHero(title: String, subtitle: String, artwork: String?) {
    val colour = rememberPlayerLook(artwork).accents.firstOrNull() ?: spotifyAccent()
    val glow = if (LocalBrowseColour.current == null && !LocalSolidBlackBackground.current) colour.copy(alpha = .36f) else Color.Transparent
    BoxWithConstraints(Modifier.fillMaxWidth().drawWithCache {
        val light = Brush.radialGradient(listOf(glow, Color.Transparent), Offset(size.width / 2, size.height * .37f), size.width * .55f)
        onDrawBehind { drawRect(light) }
    }.padding(top = 8.dp, bottom = 4.dp)) {
        val artSize = minOf(maxWidth * .58f, 228.dp)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Artwork(artwork, artSize, Modifier.align(Alignment.CenterHorizontally), radius = 8.dp)
            Text(title, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 13.sp, color = LocalContentColor.current.copy(alpha = .77f))
        }
    }
}

private data class RefreshRequest(val previous: Float, var users: Int = 1)
private val spotifyRefreshRequests = java.util.WeakHashMap<View, RefreshRequest>()

/** Let the display scheduler pick an adaptive high rate while a foreground transition is active. */
@Composable
internal fun SpotifyTransitionRefreshRate(running: Boolean) {
    if (!running || Build.VERSION.SDK_INT < 35 || LocalAppMotion.current?.continuous == false) return
    val view = LocalView.current
    DisposableEffect(view) {
        val request = spotifyRefreshRequests[view]?.also { it.users++ }
            ?: RefreshRequest(view.requestedFrameRate).also {
                spotifyRefreshRequests[view] = it
                view.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_HIGH)
            }
        onDispose {
            if (--request.users == 0) {
                spotifyRefreshRequests.remove(view)
                view.setRequestedFrameRate(request.previous)
            }
        }
    }
}
