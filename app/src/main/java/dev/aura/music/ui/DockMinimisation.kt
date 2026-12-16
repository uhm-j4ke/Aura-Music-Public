@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package dev.aura.music.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.aura.music.data.Track
import kotlinx.coroutines.delay

internal const val DOCK_IDLE_MILLIS = 10_000L
internal val LocalDockSurfaceTransition = staticCompositionLocalOf<Modifier> { Modifier }

@Composable
internal fun DockMinimisation(
    track: Track,
    dockModifier: Modifier,
    surfaceColor: Color,
    motion: Boolean,
    countdownEnabled: Boolean,
    navigationHeight: Dp,
    sideNavigation: Boolean,
    onNavigate: (String) -> Unit,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    expanded: @Composable (Modifier, (String) -> Unit, () -> Unit, () -> Unit, () -> Unit, () -> Unit) -> Unit,
    navigationSurface: @Composable () -> Unit,
    navigation: @Composable ((String) -> Unit) -> Unit,
    onProgressVisible: ((Boolean) -> Unit)? = null,
) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        DOCK_IDLE_MILLIS, containsIcons = true, containsText = true, containsControls = true,
    ) ?: DOCK_IDLE_MILLIS
    var lastInteraction by remember { mutableIntStateOf(0) }
    var minimised by remember { mutableStateOf(false) }
    ReportDockProgressVisibility(!minimised, onProgressVisible)
    LaunchedEffect(lastInteraction, minimised, countdownEnabled, lifecycle, timeout) {
        if (!minimised && countdownEnabled && lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
            delay(timeout)
            minimised = true
        }
    }
    val navigate: (String) -> Unit = { tab -> lastInteraction++; onNavigate(tab) }
    val touch = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            lastInteraction++
        }
    }

    Box(Modifier.fillMaxSize()) {
        // One stationary navigation surface below the moving glass, and one set of controls above it.
        val navigationFrame = Modifier
            .align(if (sideNavigation) Alignment.BottomEnd else Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(12.dp, 8.dp)
            .then(if (sideNavigation) Modifier.width(216.dp) else Modifier.fillMaxWidth())
            .height(navigationHeight)
        Box(navigationFrame, propagateMinConstraints = true) { navigationSurface() }
        AnimatedMiniPlayer(track, dockModifier, surfaceColor, motion, minimised, navigationHeight, touch,
            onExpand = { lastInteraction++; minimised = false },
        ) { cover ->
            expanded(cover, navigate,
                { lastInteraction++; onOpen() },
                { lastInteraction++; onToggle() },
                { lastInteraction++; onPrevious() },
                { lastInteraction++; onNext() })
        }
        Box(navigationFrame) { navigation(navigate) }
    }
}

@Composable
private fun AnimatedMiniPlayer(
    track: Track,
    dockModifier: Modifier,
    surfaceColor: Color,
    motion: Boolean,
    minimised: Boolean,
    navigationHeight: Dp,
    touch: Modifier,
    onExpand: () -> Unit,
    expanded: @Composable (Modifier) -> Unit,
) {
    // Only the dock contributes scroll clearance. The stage spans the artwork and glass travel.
    SharedTransitionLayout(Modifier.fillMaxSize()) {
        val artwork = rememberSharedContentState("mini-player-artwork")
        val surface = rememberSharedContentState("mini-player-surface")
        val travel: BoundsTransform = remember {
            BoundsTransform { _, _ -> spring(dampingRatio = 1f, stiffness = 245f) }
        }
        AnimatedContent(
            targetState = minimised,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val enter = when {
                    !motion -> EnterTransition.None
                    targetState -> fadeIn(tween(180))
                    else -> fadeIn(tween(140, delayMillis = 430))
                }
                val exit = if (motion) fadeOut(tween(150)) else ExitTransition.None
                (enter togetherWith exit).using(null)
            },
            label = "minimise-mini-player",
        ) { compact ->
            if (motion) SpotifyTransitionRefreshRate(transition.isRunning)
            val cover = if (motion) Modifier.sharedElement(
                artwork, this, boundsTransform = travel, zIndexInOverlay = 2f,
            ) else Modifier
            val glass = if (motion) Modifier.sharedBounds(
                surface, this, enter = fadeIn(tween(215)), exit = fadeOut(tween(290, delayMillis = 90)),
                boundsTransform = travel, resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                zIndexInOverlay = 1f,
            ) else Modifier
            CompositionLocalProvider(LocalDockSurfaceTransition provides glass) {
                Box(Modifier.fillMaxSize()) {
                    val bottom = if (compact == minimised) dockModifier else Modifier.align(Alignment.BottomCenter)
                    if (compact) {
                        Column(
                            bottom.then(touch).navigationBarsPadding().padding(12.dp, 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val shape = androidx.compose.foundation.shape.CircleShape
                            Box {
                                Box(Modifier.matchParentSize().then(glass).background(surfaceColor, shape))
                                Artwork(track.artwork, 58.dp, cover.clip(shape)
                                    .semantics { contentDescription = "Mini-player, ${track.title}" }
                                    .clickable(
                                        role = Role.Button, onClickLabel = "Expand mini-player",
                                        onClick = onExpand,
                                    ), shape = shape)
                            }
                            Spacer(Modifier.fillMaxWidth().height(navigationHeight))
                        }
                    } else {
                        Box(bottom.then(touch)) {
                            expanded(cover)
                        }
                    }
                }
            }
        }
    }
}
