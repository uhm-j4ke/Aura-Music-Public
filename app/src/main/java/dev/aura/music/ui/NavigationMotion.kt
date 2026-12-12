package dev.aura.music.ui

import android.os.SystemClock
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** Only the visible route can register child back handlers during a transition or a preview. */
internal val LocalNavigationActive = staticCompositionLocalOf { true }
internal val LocalPredictedSwipe = staticCompositionLocalOf { true }
internal val LocalShellBackPreviewAlpha = staticCompositionLocalOf<State<Float>?> { null }
internal const val PREDICTED_SWIPE = "predictedSwipe"
private val BackPreviewShape = RoundedCornerShape(22.dp)

internal class NavigationMotion<T : Any>(
    val transition: Transition<T>,
    val backEdge: Int?,
    val targetLayer: Float,
    val previewAlpha: State<Float>,
)

internal class BackSwipeSpeed {
    private data class Sample(val progress: Float, val timeMillis: Long)

    private val samples = ArrayDeque<Sample>()

    fun record(progress: Float, timeMillis: Long) {
        if (samples.lastOrNull()?.timeMillis == timeMillis) samples.removeLast()
        samples.addLast(Sample(progress, timeMillis))
        while (timeMillis - samples.first().timeMillis > 120L) samples.removeFirst()
    }

    fun settle(from: Float, to: Float, timeMillis: Long, style: MotionStyle = MotionStyle.MatchAppearance): TweenSpec<Float> {
        val first = samples.firstOrNull()
        val last = samples.lastOrNull()
        val speed = if (first != null && last != null && last.timeMillis > first.timeMillis) {
            // A pause before release should settle gently even after a fast drag.
            val momentum = 1f - ((timeMillis - last.timeMillis - 32L) / 120f).coerceIn(0f, 1f)
            abs(last.progress - first.progress) * 1000f / (last.timeMillis - first.timeMillis) * momentum
        } else 0f
        val pace = ((speed - .5f) / 4.5f).coerceIn(0f, 1f)
        val distance = abs(to - from)
        val paceMillis = when (style) {
            MotionStyle.MatchAppearance -> 270f - 175f * pace
            MotionStyle.Springy -> 260f - 145f * pace
            MotionStyle.Smooth -> 300f - 165f * pace
            MotionStyle.Quick -> 200f - 110f * pace
        }
        val duration = (paceMillis * (.65f + .35f * distance)).roundToInt()
        return tween(duration, easing = if (pace >= .5f) LinearOutSlowInEasing else FastOutSlowInEasing)
    }
}

@Composable
internal fun <T : Any> rememberNavigationMotion(
    page: T,
    previous: T?,
    motion: Boolean,
    onBack: () -> Unit,
): NavigationMotion<T> {
    val state = remember { SeekableTransitionState(page) }
    val transition = rememberTransition(state, label = "aura-navigation")
    val current by rememberUpdatedState(page)
    val destination by rememberUpdatedState(previous)
    val goBack by rememberUpdatedState(onBack)
    val prediction = motion && LocalPredictedSwipe.current
    val predictionAllowed by rememberUpdatedState(prediction)
    val motionStyle by rememberUpdatedState(LocalMotionStyle.current)
    val scope = rememberCoroutineScope()
    var backEdge by remember { mutableStateOf<Int?>(null) }
    var backCompletion by remember { mutableStateOf<TweenSpec<Float>?>(null) }
    var reset by remember { mutableStateOf<Job?>(null) }
    var currentLayer by remember { mutableFloatStateOf(0f) }
    var targetLayer by remember { mutableFloatStateOf(0f) }
    val commitFade = remember { Animatable(1f) }
    var fadingBack by remember { mutableStateOf(false) }
    val previewAlpha = remember {
        derivedStateOf { if (fadingBack) commitFade.value else 1f - state.fraction.pow(4) }
    }

    LaunchedEffect(page, motion, prediction) {
        reset?.cancel()
        val completingBack = prediction && backEdge != null && state.targetState == page
        val completion = backCompletion.takeIf { completingBack }
        backCompletion = null
        if (state.currentState != page || state.targetState != page) {
            if (!completingBack) {
                backEdge = null
                targetLayer = maxOf(currentLayer, targetLayer) + 1f
            }
            when {
                !motion || (!prediction && state.currentState == page) -> state.snapTo(page)
                completion != null -> coroutineScope {
                    commitFade.snapTo(previewAlpha.value)
                    fadingBack = true
                    launch {
                        val duration = (completion.durationMillis * .48f).roundToInt().coerceIn(45, 115)
                        commitFade.animateTo(0f, tween(duration, easing = LinearOutSlowInEasing))
                    }
                    // Keep alpha independent of the seek fraction, which resets when navigation ends.
                    val start = state.fraction
                    if (start < 1f) {
                        val began = withFrameNanos { it }
                        val durationNanos = completion.durationMillis * 1_000_000f
                        while (true) {
                            val elapsed = withFrameNanos { (it - began) / durationNanos }
                            if (elapsed >= 1f) break
                            state.seekTo(start + (1f - start) * completion.easing.transform(elapsed), page)
                        }
                    }
                    state.snapTo(page)
                }
                else -> state.animateTo(page)
            }
            currentLayer = targetLayer
        }
        backEdge = null
    }
    if (LocalOnBackPressedDispatcherOwner.current != null) PredictiveBackHandler(enabled = previous != null && LocalNavigationActive.current) { events ->
        val from = current
        val target = destination
        val speed = BackSwipeSpeed()
        var previewed = false
        val wasReturning = reset?.isActive == true
        reset?.cancel()
        if (wasReturning) {
            state.snapTo(from)
            backEdge = null
        }
        try {
            events.collect { event ->
                if (predictionAllowed && target != null && from == current && state.currentState == from) {
                    val progress = event.progress.coerceIn(0f, 1f)
                    speed.record(progress, SystemClock.uptimeMillis())
                    if (backEdge == null) {
                        fadingBack = false
                        backEdge = event.swipeEdge
                        targetLayer = currentLayer - 1f
                    }
                    previewed = true
                    state.seekTo(progress, target)
                }
            }
            if (target != null && from == current && target == destination) {
                if (previewed) backCompletion = speed.settle(state.fraction, 1f, SystemClock.uptimeMillis(), motionStyle)
                goBack()
            }
        } catch (cancel: CancellationException) {
            // Cancelled edge gestures leave the history and the screen's saved state intact.
            if (previewed && target != null && from == current && backEdge != null) {
                val start = state.fraction
                val completion = speed.settle(start, 0f, SystemClock.uptimeMillis(), motionStyle)
                reset = scope.launch {
                    if (start > 0f) {
                        val began = withFrameNanos { it }
                        val durationNanos = completion.durationMillis * 1_000_000f
                        var elapsed: Float
                        do {
                            elapsed = withFrameNanos { (it - began) / durationNanos }.coerceIn(0f, 1f)
                            if (from != current || target != destination) return@launch
                            state.seekTo(start * (1f - completion.easing.transform(elapsed)), target)
                        } while (elapsed < 1f)
                    }
                    state.snapTo(from)
                    backEdge = null
                    targetLayer = currentLayer
                }
            }
            throw cancel
        }
    }
    return NavigationMotion(transition, backEdge, targetLayer, previewAlpha)
}

internal fun <T> AnimatedContentTransitionScope<T>.predictiveBackTransform(edge: Int): ContentTransform {
    val direction = if (edge == BackEventCompat.EDGE_RIGHT) -1 else 1
    val animation = tween<Float>(260, easing = LinearEasing)
    return (EnterTransition.None togetherWith
        (scaleOut(animation, targetScale = .92f) +
            slideOutHorizontally(tween(260, easing = LinearEasing)) { direction * it / 13 })).using(null)
}

internal fun Modifier.predictiveBackPreview(navigation: NavigationMotion<*>): Modifier = graphicsLayer {
    shape = BackPreviewShape
    clip = true
    alpha = navigation.previewAlpha.value
}

internal fun <T> AnimatedContentTransitionScope<T>.directionalPageTransform(
    direction: Int,
    profile: AuraMotion,
): ContentTransform = when (profile) {
    AuraMotion.Classic -> (fadeIn(tween(210)) + slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { direction * it / 7 })
        .togetherWith(fadeOut(tween(190)) + slideOutHorizontally(tween(270)) { -direction * it / 15 }).using(null)
    AuraMotion.Spotify -> (fadeIn(tween(150, easing = LinearOutSlowInEasing)) + slideInHorizontally(tween(155)) { direction * it / 24 })
        .togetherWith(fadeOut(tween(100))).using(null)
    AuraMotion.Pulse -> (fadeIn(tween(140)) + slideInHorizontally(spring(dampingRatio = .73f, stiffness = 460f)) { direction * it / 10 } +
        scaleIn(spring(dampingRatio = .72f, stiffness = 440f), initialScale = .975f))
        .togetherWith(fadeOut(tween(125)) + slideOutHorizontally(tween(180)) { -direction * it / 16 }).using(null)
}

internal fun <T> AnimatedContentTransitionScope<T>.motionPageTransform(
    style: MotionStyle, direction: Int, native: () -> ContentTransform,
): ContentTransform = when (style) {
    MotionStyle.MatchAppearance -> native()
    MotionStyle.Springy -> (fadeIn(tween(170)) + slideInHorizontally(style.spec(tween(190))) { direction * it / 5 } +
        scaleIn(style.spec(tween(190)), initialScale = .945f))
        .togetherWith(fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { -direction * it / 13 }).using(null)
    MotionStyle.Smooth -> (fadeIn(style.spec(tween(280))) + slideInHorizontally(style.spec(tween(280))) { direction * it / 8 })
        .togetherWith(fadeOut(tween(300, easing = SmoothMotionEasing)) +
            slideOutHorizontally(style.spec(tween(280))) { -direction * it / 18 }).using(null)
    MotionStyle.Quick -> (fadeIn(style.spec(tween(95))) togetherWith fadeOut(tween(75))).using(null)
}

private fun <T> AnimatedContentTransitionScope<T>.dockPageTransform(direction: Int, profile: AuraMotion): ContentTransform {
    val glide = when (profile) {
        AuraMotion.Classic -> spring<IntOffset>(dampingRatio = .94f, stiffness = 430f)
        AuraMotion.Spotify -> spring<IntOffset>(dampingRatio = 1f, stiffness = 680f)
        AuraMotion.Pulse -> spring<IntOffset>(dampingRatio = .82f, stiffness = 440f)
    }
    val enter = fadeIn(tween(195, easing = LinearOutSlowInEasing)) +
        slideInHorizontally(glide) { direction * it / 15 } +
        scaleIn(tween(245, easing = FastOutSlowInEasing), initialScale = .986f)
    val exit = fadeOut(tween(145)) +
        slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { -direction * it / 26 }
    return enter.togetherWith(exit).using(null)
}

@Composable
internal fun <T : Any> NavigationPages(
    page: T,
    previous: T?,
    onBack: () -> Unit,
    motion: Boolean,
    surface: Color,
    direction: (T, T) -> Int,
    modifier: Modifier = Modifier,
    backdrop: (@Composable () -> Unit)? = null,
    dockTabChanged: (T, T) -> Boolean = { _, _ -> false },
    content: @Composable (T) -> Unit,
) {
    val navigation = rememberNavigationMotion(page, previous, motion, onBack)
    val profile = auraMotionProfile()
    val style = LocalMotionStyle.current
    RefreshDockFrostDuringBack(navigation.previewAlpha.takeIf { navigation.backEdge != null })
    val outerActive = LocalNavigationActive.current
    val capture = if (backdrop != null && navigation.backEdge != null) rememberGraphicsLayer() else null
    Box(modifier.clipToBounds(), propagateMinConstraints = true) {
        if (backdrop != null) {
            val sample = if (capture == null) Modifier else Modifier.drawWithContent {
                capture.record { this@drawWithContent.drawContent() }
                drawLayer(capture)
            }
            Box(Modifier.matchParentSize().then(sample)) { backdrop() }
        }
        navigation.transition.AnimatedContent(
            transitionSpec = {
                when {
                    !motion -> (EnterTransition.None togetherWith ExitTransition.None).using(null)
                    navigation.backEdge != null -> predictiveBackTransform(navigation.backEdge)
                    else -> {
                        val travel = direction(initialState, targetState)
                        motionPageTransform(style, travel) {
                            if (dockTabChanged(initialState, targetState)) dockPageTransform(travel, profile)
                            else directionalPageTransform(travel, profile)
                        }
                    }
                }.apply { targetContentZIndex = navigation.targetLayer }
            },
        ) { shown ->
            val foreground = outerActive && shown == page
            val clip = if (navigation.backEdge != null && shown == navigation.transition.currentState) {
                val backing = if (capture == null) Modifier.background(surface) else Modifier.drawBehind { drawLayer(capture) }
                Modifier.predictiveBackPreview(navigation).then(backing)
            } else Modifier
            val accessibility = if (foreground) Modifier else Modifier.semantics { hideFromAccessibility() }
            CompositionLocalProvider(LocalNavigationActive provides foreground) {
                Box(Modifier.fillMaxSize().then(clip).then(accessibility)) { content(shown) }
            }
        }
    }
}
