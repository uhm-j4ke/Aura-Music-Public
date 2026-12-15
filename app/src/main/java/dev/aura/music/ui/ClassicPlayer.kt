package dev.aura.music.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AuraScreenTransition(
    screen: String,
    motion: Boolean,
    artworkKey: String?,
    modifier: Modifier = Modifier,
    backTarget: String? = null,
    playerMotion: AuraMotion = AuraMotion.Classic,
    onBack: () -> Unit = {},
    content: @Composable (String, Modifier) -> Unit,
) {
    val browseMotion = auraMotionProfile()
    val style = LocalMotionStyle.current
    SharedTransitionLayout(modifier.fillMaxSize()) {
        val cover = rememberSharedContentState(artworkKey ?: "no-artwork")
        val navigation = rememberNavigationMotion(screen, backTarget, motion, onBack)
        navigation.transition.AnimatedContent(
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                when {
                    !motion -> (EnterTransition.None togetherWith ExitTransition.None).using(null)
                    navigation.backEdge != null -> predictiveBackTransform(navigation.backEdge)
                    else -> {
                        val fromSettings = initialState.startsWith("settings:")
                        val toSettings = targetState.startsWith("settings:")
                        val travel = if (toSettings || !fromSettings && targetState == "player") 1 else -1
                        motionPageTransform(style, travel) {
                            if (fromSettings || toSettings) directionalPageTransform(travel, browseMotion)
                            else when (playerMotion) {
                                AuraMotion.Classic -> (fadeIn(tween(220)) togetherWith fadeOut(tween(155))).using(null)
                                AuraMotion.Spotify -> (fadeIn(tween(140)) togetherWith fadeOut(tween(100))).using(null)
                                AuraMotion.Pulse -> (fadeIn(tween(165)) +
                                    scaleIn(spring(dampingRatio = .74f, stiffness = 455f), initialScale = .975f))
                                    .togetherWith(fadeOut(tween(130))).using(null)
                            }
                        }
                    }
                }.apply { targetContentZIndex = navigation.targetLayer }
            },
        ) { shown ->
            SpotifyTransitionRefreshRate(motion && artworkKey != null && transition.isRunning)
            val artwork = if (motion && navigation.backEdge == null && artworkKey != null && !shown.startsWith("settings:")) {
                Modifier.sharedElement(cover, this,
                    boundsTransform = { _, _ -> style.spec(spring(dampingRatio = .9f, stiffness = 420f)) },
                    zIndexInOverlay = 2f)
            } else Modifier
            val clip = if (navigation.backEdge != null && shown == navigation.transition.currentState)
                Modifier.predictiveBackPreview(navigation) else Modifier
            val accessibility = if (shown == screen) Modifier else Modifier.semantics { hideFromAccessibility() }
            CompositionLocalProvider(
                LocalNavigationActive provides (shown == screen),
                LocalShellBackPreviewAlpha provides navigation.previewAlpha.takeIf { navigation.backEdge != null },
            ) {
                Box(Modifier.fillMaxSize().then(clip).then(accessibility)) { content(shown, artwork) }
            }
        }
    }
}

internal enum class ClassicShroud(val background: Color, val accent: Color, val button: Color) {
    White(Color(0xFFF8F3F1), Color(0xFF9D171D), Color(0xFFFFF6EB)),
    Black(Color(0xFF171717), Color(0xFF68CBFF), Color(0xFF303030));

    fun look(cover: PlayerLook): PlayerLook = playerLook(
        lerp(background, cover.background, .06f),
        cover.accents.map { lerp(background, it, .09f) },
    )

    fun detailAccent(ink: Color): Color = when {
        this == White && ink == Color.White -> lerp(accent, ink, .56f)
        this == Black && ink == Color.Black -> lerp(accent, ink, .48f)
        else -> accent
    }

    companion object {
        const val preferenceKey = "classicShroud"
        fun from(value: String?): ClassicShroud = if (value == Black.name) Black else White
    }
}

internal fun Modifier.classicCoverShroud(shroud: ClassicShroud): Modifier = drawWithCache {
    val background = shroud.background
    val gradient = if (size.width > size.height) {
        val rightToLeft = layoutDirection == LayoutDirection.Rtl
        Brush.horizontalGradient(
            0f to Color.Transparent,
            .24f to background.copy(alpha = .10f),
            .38f to background.copy(alpha = .95f),
            1f to background,
            startX = if (rightToLeft) size.width else 0f,
            endX = if (rightToLeft) 0f else size.width,
        )
    } else {
        Brush.verticalGradient(
            0f to Color.Transparent,
            .28f to Color.Transparent,
            .46f to background.copy(alpha = .90f),
            .59f to background.copy(alpha = .98f),
            1f to background,
        )
    }
    val statusScrim = Brush.verticalGradient(
        0f to Color.Black.copy(alpha = .62f),
        1f to Color.Transparent,
        endY = 60.dp.toPx(),
    )
    onDrawBehind {
        drawRect(gradient)
        drawRect(statusScrim, size = androidx.compose.ui.geometry.Size(size.width, minOf(size.height, 60.dp.toPx())))
    }
}

@Composable
internal fun ClassicPlayer(
    state: PlayerViewState,
    actions: PlayerActions,
    artworkModifier: Modifier,
    motion: Boolean,
    fullCover: Boolean,
    showHeader: Boolean = true,
    video: (@Composable () -> Unit)? = null,
) {
    val ink = LocalContentColor.current
    val shroud = LocalPlayerControlsStyle.current.classicShroud
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = pageInset())) {
        val wide = maxWidth > maxHeight && video == null
        val landscapeCoverSpace = maxWidth * .39f
        val portraitCoverSpace = (maxHeight * .49f - 65.dp).coerceAtLeast(0.dp)
        val fontScale = LocalDensity.current.fontScale
        val controlsHeight = if (fontScale > 1.25f) 377.dp else 312.dp
        val artSize = if (wide) minOf(maxWidth * .42f, (maxHeight - 60.dp).coerceAtLeast(0.dp))
        else minOf(maxWidth, 420.dp, (maxHeight - controlsHeight).coerceAtLeast(100.dp))
        val videoHeight = minOf(artSize, maxWidth * 9f / 16f)
        val layout = if (wide) Modifier.fillMaxSize() else Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState()).heightIn(min = maxHeight)
        Column(layout) {
            if (showHeader) Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayerControlButton(Icons.Rounded.KeyboardArrowDown, "Close player", actions.close, PlayerGesture.Close,
                    tone = if (fullCover) ink.copy(.07f) else Color.Transparent, corner = 16.dp)
                Spacer(Modifier.weight(1f))
                PlayerControlButton(Icons.Rounded.MoreVert, "More options", actions.more, PlayerGesture.Menu,
                    tone = if (fullCover) ink.copy(.07f) else Color.Transparent, corner = 16.dp)
            }
            if (wide) {
                Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    if (fullCover) Spacer(Modifier.width(landscapeCoverSpace))
                    else Artwork(state.track.artwork, artSize, artworkModifier, radius = 20.dp)
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center) {
                        ClassicPlayerControls(state, actions, motion, fullCover, shroud)
                    }
                }
            } else {
                Spacer(Modifier.height(18.dp))
                if (!fullCover) Spacer(Modifier.weight(1f))
                if (video != null) Box(Modifier.fillMaxWidth().height(videoHeight)) { video() }
                else if (fullCover) Spacer(Modifier.height(portraitCoverSpace))
                else Artwork(state.track.artwork, artSize, artworkModifier.align(Alignment.CenterHorizontally), radius = 20.dp)
                Spacer(Modifier.height(23.dp))
                Spacer(Modifier.weight(if (fullCover) 1f else 2f))
                ClassicPlayerControls(state, actions, motion, fullCover, shroud)
            }
        }
    }
}

@Composable
private fun ClassicPlayerControls(
    state: PlayerViewState,
    actions: PlayerActions,
    motion: Boolean,
    fullCover: Boolean,
    shroud: ClassicShroud,
) {
    val ink = LocalContentColor.current
    val accent = shroud.accent
    if (fullCover && state.currentLyric != null) CoverLyricLine(state.currentLyric, actions.lyrics)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            SongTitle(state.track.title, style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.SemiBold)
            Text(state.track.artist, Modifier.clickable(onClick = actions.artist).padding(vertical = 5.dp),
                color = ink.copy(alpha = .78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayerLikeButton(state.liked, actions.like, accent, if (state.liked) accent.copy(.12f) else Color.Transparent)
    }
    Spacer(Modifier.height(4.dp))
    CompositionLocalProvider(LocalPlayerControlsStyle provides LocalPlayerControlsStyle.current.copy(classicSlider = true)) {
        key(state.track.id) {
            ExpressiveSeekBar(state.position, state.duration, state.playing, accent, actions.seek, motion, showTotal = true)
        }
    }
    PlayerTransportRow(Modifier, 64.dp, 48.dp, 60.dp) { side, center ->
        val secondary = Modifier.size(side)
        if (!LocalSimpleInterface.current) PlayerControlButton(Icons.Rounded.Shuffle, "Shuffle", actions.shuffle, PlayerGesture.Shuffle, secondary,
            ink = accent, tone = accent.copy(if (state.shuffle) .13f else 0f), corner = 12.dp, checked = state.shuffle)
        PlayerControlButton(Icons.Rounded.SkipPrevious, "Previous track", actions.previous, PlayerGesture.Previous, secondary, ink = accent)
        PlayerControlButton(if (state.playbackRequested) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            if (state.playbackRequested) "Pause" else "Play", actions.toggle, PlayerGesture.Play,
            Modifier.size(center).border(1.dp, ink.copy(.16f), RoundedCornerShape(16.dp)),
            tone = shroud.button, ink = accent, corner = 16.dp)
        PlayerControlButton(Icons.Rounded.SkipNext, "Next track", actions.next, PlayerGesture.Next, secondary, ink = accent)
        if (!LocalSimpleInterface.current) PlayerControlButton(if (state.repeat == 1) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
            when (state.repeat) { 1 -> "Repeat one"; 2 -> "Repeat all"; else -> "Repeat off" },
            actions.repeat, PlayerGesture.Repeat, secondary, ink = accent,
            tone = accent.copy(if (state.repeat != 0) .13f else 0f), corner = 12.dp, checked = state.repeat != 0)
    }
    if (state.buffering) LinearProgressIndicator(Modifier.fillMaxWidth(), color = accent)
    state.error?.let {
        Text("Playback unavailable. Open More options to retry.", color = ink.copy(alpha = .8f), fontSize = 12.sp)
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PlayerControlButton(Icons.Rounded.Lyrics, "Lyrics", actions.lyrics, PlayerGesture.Lyrics,
            Modifier.weight(1f).height(48.dp), ink = accent, tone = ink.copy(.06f), corner = 16.dp,
            iconSize = 19.dp, showCaption = true, inlineCaption = true)
        if (state.sleepUntil > 0) PlayerControlButton(Icons.Rounded.Timer, "Sleep timer active", actions.timer,
            PlayerGesture.Timer, ink = accent)
        PlayerControlButton(Icons.Rounded.QueueMusic, "Queue", actions.queue, PlayerGesture.Queue,
            Modifier.weight(1f).height(48.dp), ink = accent, tone = ink.copy(.06f), corner = 16.dp,
            iconSize = 19.dp, showCaption = true, inlineCaption = true)
    }
}
