package dev.aura.music.ui

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import dev.aura.music.artwork.SharedArtworkCache
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.imageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Only the backdrop is softened; text and controls never enter a blur layer. */
internal fun Modifier.glassPanel(ink: Color, radius: Int = 24): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    return clip(shape).background(Brush.linearGradient(listOf(
        ink.copy(alpha = .14f), ink.copy(alpha = .045f), ink.copy(alpha = .085f))))
        .border(1.dp, ink.copy(alpha = .14f), shape)
}

internal val LocalSoftenedArtworkPreview = staticCompositionLocalOf<((String?)->Bitmap?)?>{null}
private val softenedCovers = SharedArtworkCache<Bitmap>(24)
private val coverBlurDispatcher=Dispatchers.Default.limitedParallelism(2)

/** Small cached separable box blur: three passes approximate Gaussian blur without per-frame work. */
internal fun softenCover(source: Bitmap, radius: Int = 8): Bitmap {
    val w = source.width; val h = source.height
    val samples = radius * 2 + 1
    var pixels = IntArray(w*h).also { source.getPixels(it, 0, w, 0, 0, w, h) }
    repeat(3) {
        for (horizontal in listOf(true, false)) {
            val out = IntArray(pixels.size)
            val outer = if (horizontal) h else w
            val inner = if (horizontal) w else h
            fun index(a: Int, b: Int) = if (horizontal) a*w+b else b*w+a
            for (a in 0 until outer) {
                var red = 0; var green = 0; var blue = 0
                for (k in -radius..radius) {
                    val c = pixels[index(a, k.coerceIn(0, inner-1))]
                    red += (c shr 16) and 255; green += (c shr 8) and 255; blue += c and 255
                }
                for (b in 0 until inner) {
                    out[index(a,b)] = (255 shl 24) or ((red/samples) shl 16) or ((green/samples) shl 8) or (blue/samples)
                    val old = pixels[index(a, (b-radius).coerceIn(0, inner-1))]
                    val next = pixels[index(a, (b+radius+1).coerceIn(0, inner-1))]
                    red += ((next shr 16) and 255) - ((old shr 16) and 255)
                    green += ((next shr 8) and 255) - ((old shr 8) and 255)
                    blue += (next and 255) - (old and 255)
                }
            }
            pixels = out
        }
    }
    return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
}

@Composable
internal fun CoverPhotoBackdrop(artwork: String?, ink: Color, muted:Boolean=false, strongBlur: Boolean = false) {
    rememberSoftenedCover(downloadedArtwork(artwork), strongBlur)?.let { SoftenedPhotoLayer(it, ink, muted) }
}

@Composable
internal fun rememberSoftenedCover(sourceArt: String?, strongBlur: Boolean = false, keepDetail: Boolean = false): Bitmap? {
    val context = LocalContext.current.applicationContext
    val preview = LocalArtworkPreview.current
    val fixture=LocalSoftenedArtworkPreview.current
    val previewImage=remember(sourceArt,fixture){fixture?.invoke(sourceArt)}
    val cacheKey = sourceArt?.let { when {
        keepDetail -> "photo-blur:$it"
        strongBlur -> "strong-blur:$it"
        else -> it
    } }
    var image by remember(cacheKey,previewImage) { mutableStateOf(previewImage ?: cacheKey?.let { softenedCovers.peek(it) }) }
    LaunchedEffect(cacheKey, preview) {
        if (sourceArt != null && cacheKey != null && preview == null && image == null) {
            image = try {
                softenedCovers.get(cacheKey) {
                    val bitmap=withContext(Dispatchers.IO) {
                        val result=context.imageLoader.execute(ImageRequest.Builder(context)
                            .data(dev.aura.music.artwork.artworkAtSize(sourceArt,192))
                            .allowHardware(false).size(if (keepDetail) 192 else if (strongBlur) 56 else 96).build()) as? SuccessResult
                        (result?.drawable as? BitmapDrawable)?.bitmap
                    }
                    bitmap?.let{withContext(coverBlurDispatcher){softenCover(it, radius = if (keepDetail) 4 else 8)}}
                }
            } catch(cancel:CancellationException){throw cancel}
              catch(_:Exception){null}
        }
    }
    return image
}

@Composable
internal fun SoftenedPhotoLayer(bitmap: Bitmap, ink: Color,muted:Boolean=false) {
        val filter=remember(muted){if(muted) ColorFilter.colorMatrix(ColorMatrix().apply{setToSaturation(.18f)}) else null}
        Image(bitmap.asImageBitmap(), null, contentScale = ContentScale.Crop,colorFilter=filter,
            modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.16f; scaleY = 1.16f })
        Box(Modifier.fillMaxSize().background(if (ink == Color.White) Color.Black.copy(.62f) else Color.White.copy(.68f)))
}

/** Keep visible shapes from the art, with more contrast protection behind the lower controls. */
@Composable
internal fun PlayerSoftCover(artwork: String?, ink: Color, shroud: ClassicShroud? = null) {
    val image = rememberSoftenedCover(downloadedArtwork(artwork), keepDetail = true) ?: return
    val scrim = shroud?.background ?: if (ink.luminance() > .5f) Color.Black else Color.White
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter,
            contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to scrim.copy(alpha = .55f), .36f to scrim.copy(alpha = .28f),
            .62f to scrim.copy(alpha = .63f), 1f to scrim.copy(alpha = .90f),
        )))
    }
}

/** Protects text even when a cover mixes pure white and pure black regions. */
internal fun coverReadabilityScrim(ink: Color): Color =
    if (ink == Color.White) Color.Black.copy(.62f) else Color.White.copy(.68f)

/** Full-resolution artwork is cropped once by the viewport, never blurred or animated. */
@Composable
internal fun FullScreenCoverBackdrop(artwork: String?, ink: Color, classicShroud: ClassicShroud? = null) {
    val sourceArt=downloadedArtwork(artwork)
    val preview = LocalArtworkPreview.current
    if (preview != null) preview(sourceArt, Modifier.fillMaxSize())
    else if (sourceArt != null) {
        val context = LocalContext.current
        val request = remember(sourceArt, context) {
            ImageRequest.Builder(context)
                .data(dev.aura.music.artwork.artworkAtSize(sourceArt, 1280))
                .size(1280).build()
        }
        key(sourceArt) {
            AsyncImage(request, null, modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop)
        }
    }
    if (classicShroud != null) {
        Box(Modifier.fillMaxSize().classicCoverShroud(classicShroud))
        return
    }
    val scrim = coverReadabilityScrim(ink)
    val configuration=androidx.compose.ui.platform.LocalConfiguration.current
    val wide=configuration.screenWidthDp>configuration.screenHeightDp
    val unique = LocalPlayerControlsStyle.current.layout.usesUniqueLayout
    val spotify=LocalPlayerControlsStyle.current.layout==PlayerLayout.Spotify
    val protection=if((unique || spotify) && !wide) Brush.verticalGradient(0f to Color.Black.copy(.68f),.13f to Color.Black.copy(.66f),
        .28f to Color.Black.copy(.10f),.43f to Color.Black.copy(.16f),.58f to Color.Black.copy(.76f),1f to Color.Black.copy(.84f))
        else if(wide) Brush.horizontalGradient(0f to scrim.copy(alpha=.18f),
        .25f to scrim.copy(alpha=.3f),.42f to scrim.copy(alpha=.91f),1f to scrim.copy(alpha=.96f))
        else Brush.verticalGradient(0f to scrim,.09f to scrim.copy(alpha=.12f),.42f to scrim.copy(alpha=.12f),
            .66f to scrim.copy(alpha=.86f),1f to scrim.copy(alpha=.94f))
    Box(Modifier.fillMaxSize().background(protection))
    if(unique && wide)Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(.68f),.24f to Color.Black.copy(.66f),.4f to Color.Transparent)))
}

@Composable
internal fun Modifier.coverControlSurface(enabled: Boolean, ink: Color): Modifier {
    if (LocalPlayerControlsStyle.current.expressiveButtons)
        return if(enabled) background(coverReadabilityScrim(ink).copy(alpha=.82f),RoundedCornerShape(18.dp)) else this
    val shape = androidx.compose.foundation.shape.CircleShape
    return if (!enabled) this else background(coverReadabilityScrim(ink).copy(alpha = .82f), shape)
        .border(1.dp, ink.copy(alpha = .2f), shape)
}
