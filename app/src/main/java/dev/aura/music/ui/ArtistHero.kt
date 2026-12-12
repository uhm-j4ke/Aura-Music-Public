package dev.aura.music.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.aura.music.artwork.artworkAtSize
import dev.aura.music.provider.ArtistProfile

@Composable
internal fun ArtistPageHero(
    profile: ArtistProfile, canPlay: Boolean, following: Boolean, onBack: () -> Unit, onPlay: () -> Unit, onFollow: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val pulse = LocalPulseInterface.current
    val spotify = LocalSpotifyStyle.current
    val ember = LocalEmberInterface.current
    val base = scheme.background
    val accent = when {
        pulse -> PulsePeriwinkle
        spotify -> spotifyAccent()
        else -> homeActionInk()
    }
    val config = LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    Column(Modifier.fillMaxWidth().background(if (ember) Color.Transparent else base)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val photoHeight = when {
                profile.photo == null -> 112.dp
                landscape -> (config.screenHeightDp * .50f).dp.coerceIn(124.dp, 214.dp)
                ember -> (maxWidth * .57f).coerceIn(165.dp, 286.dp)
                else -> (maxWidth * .80f).coerceIn(202.dp, 372.dp)
            }
            val frame = if (ember) Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(14.dp)) else Modifier
            Box(Modifier.fillMaxWidth().then(frame).height(photoHeight).clipToBounds()) {
                ArtistHeroPhoto(profile.photo, base, accent, fade = !ember)
                FilledIconButton(onClick = onBack, modifier = Modifier.padding(start = 18.dp, top = 14.dp)
                    .size(48.dp).pulseSectionButton(), shape = CircleShape,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = .67f),
                        contentColor = Color.White)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back")
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = if (ember) 12.dp else 0.dp, bottom = 11.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(profile.name, modifier = Modifier.fillMaxWidth().semantics { heading() },
                fontSize = if (landscape) 33.sp else if (pulse) 45.sp else 39.sp,
                lineHeight = if (landscape) 37.sp else if (pulse) 48.sp else 43.sp,
                fontWeight = if (pulse || spotify) FontWeight.ExtraBold else FontWeight.Bold,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            profile.monthlyListeners?.takeIf(String::isNotBlank)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onBackground.copy(alpha = .78f))
            }
            Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (canPlay) {
                    if (pulse) PulseAction("Play", Icons.Rounded.PlayArrow, PulseCitron, onPlay)
                    else BrowseButton("Play", onPlay, icon = Icons.Rounded.PlayArrow, compact = true)
                }
                BrowseButton(if (following) "Following" else "Follow", onFollow,
                    style = BrowseButtonStyle.Outlined, icon = if (following) Icons.Rounded.Check else Icons.Rounded.Add, compact = true)
            }
            if (!pulse && !spotify) HomeRule()
        }
    }
}

@Composable
private fun BoxScope.ArtistHeroPhoto(photo: String?, surface: Color, accent: Color, fade: Boolean) {
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
        listOf(lerp(surface, accent, .26f), surface),
    )))
    if (photo == null) {
        Icon(Icons.Rounded.PersonOutline, null, Modifier.align(Alignment.Center).size(48.dp),
            tint = MaterialTheme.colorScheme.onBackground.copy(alpha = .64f))
        return
    }
    val preview = LocalArtworkPreview.current
    if (preview != null) preview(photo, Modifier.matchParentSize())
    else {
        val context = LocalContext.current
        val request = remember(context, photo) {
            ImageRequest.Builder(context)
                .data(artworkAtSize(photo, 960))
                .size(960)
                .crossfade(170)
                .build()
        }
        var alternate by remember(photo) { mutableStateOf(false) }
        AsyncImage(if (alternate) photo else request, null, Modifier.matchParentSize(),
            contentScale = ContentScale.Crop, alignment = Alignment.Center,
            onError = { alternate = true })
    }
    if (!fade) return
    val blur = rememberSoftenedCover(photo, keepDetail = true)
    if (blur != null) {
        Image(blur.asImageBitmap(), null, Modifier.matchParentSize()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val blend = Brush.verticalGradient(
                    0f to Color.Transparent, .42f to Color.Transparent, .82f to Color.Black, 1f to Color.Black,
                )
                onDrawWithContent {
                    drawContent()
                    drawRect(blend, blendMode = BlendMode.DstIn)
                }
            }, contentScale = ContentScale.Crop, alignment = Alignment.Center)
    }
    Box(Modifier.matchParentSize().background(Brush.verticalGradient(
        0f to Color.Black.copy(alpha = .16f),
        .28f to Color.Transparent,
        .49f to Color.Transparent,
        .72f to surface.copy(alpha = .28f),
        .90f to surface.copy(alpha = .83f),
        1f to surface,
    )))
}
