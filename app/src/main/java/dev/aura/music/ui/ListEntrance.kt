package dev.aura.music.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first

internal const val LIST_ENTRANCE_SLOTS = 8
internal const val STAGGERED_ENTRANCES = "staggeredEntrances"
internal val LocalStaggeredEntrances = staticCompositionLocalOf { true }
private val LocalPulseSectionButtons = staticCompositionLocalOf<ListEntrance?> { null }
private val PulsePop = CubicBezierEasing(.22f, .8f, .3f, 1.16f)

internal data class ListEntranceTiming(
    val easing: Easing,
    val duration: Int,
    val stagger: Int,
    val initialScale: Float,
    val travelDp: Int,
) {
    val totalDuration = duration + (LIST_ENTRANCE_SLOTS - 1) * stagger

    fun progress(elapsedMillis: Float, slot: Int): Float =
        if (slot !in 0 until LIST_ENTRANCE_SLOTS) 1f
        else ((elapsedMillis - slot * stagger) / duration).coerceIn(0f, 1f)
}

internal fun listEntranceTiming(style: MotionStyle, appearance: AuraMotion): ListEntranceTiming = when (style) {
    MotionStyle.MatchAppearance -> when (appearance) {
        AuraMotion.Pulse -> ListEntranceTiming(PulsePop, 205, 27, .94f, 8)
        AuraMotion.Classic -> ListEntranceTiming(SmoothMotionEasing, 220, 24, .99f, 6)
        AuraMotion.Spotify -> ListEntranceTiming(LinearOutSlowInEasing, 140, 18, 1f, 3)
    }
    MotionStyle.Springy -> ListEntranceTiming(PulsePop, 260, 27, .90f, 14)
    MotionStyle.Smooth -> ListEntranceTiming(SmoothMotionEasing, 350, 22, .98f, 14)
    MotionStyle.Quick -> ListEntranceTiming(LinearOutSlowInEasing, 95, 16, 1f, 0)
}

internal class ListEntrance(val timing: ListEntranceTiming) {
    val clock = Animatable(0f)
    var finished by mutableStateOf(false)
}

@Composable
internal fun rememberListEntrance(section: Any, ready: Boolean, requireStaggerSetting: Boolean = true): ListEntrance? {
    if (!LocalNavigationActive.current || (requireStaggerSetting &&
            (!LocalStaggeredEntrances.current || !LocalListOpeningAllowed.current()))) return null
    val motion = LocalInterfaceMotion.current
    val style = LocalMotionStyle.current
    val appearance = auraMotionProfile()
    val entrance = remember(section, style, appearance) { ListEntrance(listEntranceTiming(style, appearance)) }
    val availability = rememberUpdatedState(ready)
    LaunchedEffect(entrance, motion) {
        if (!motion) {
            if (entrance.clock.value > 0f) entrance.finished = true
            return@LaunchedEffect
        }
        if (entrance.finished) return@LaunchedEffect
        snapshotFlow { availability.value }.first { it }
        val duration = entrance.timing.totalDuration
        entrance.clock.animateTo(duration.toFloat(), tween(duration, easing = LinearEasing))
        entrance.finished = true
    }
    return entrance.takeIf { motion && ready && !it.finished }
}

internal fun Modifier.listEntrance(entrance: ListEntrance?, slot: Int): Modifier {
    if (entrance == null || slot !in 0 until LIST_ENTRANCE_SLOTS) return this
    val timing = entrance.timing
    return graphicsLayer {
        val progress = timing.progress(entrance.clock.value, slot)
        val movement = timing.easing.transform(progress)
        alpha = .16f + .84f * LinearOutSlowInEasing.transform(progress)
        scaleX = timing.initialScale + (1f - timing.initialScale) * movement
        scaleY = scaleX
        translationY = timing.travelDp.dp.toPx() * (1f - movement)
    }
}

@Composable
internal fun ListEntranceItem(entrance: ListEntrance?, slot: Int, content: @Composable () -> Unit) {
    Box(Modifier.scrollEntrance(slot).listEntrance(entrance, slot)) { content() }
}

@Composable
internal fun PulseSectionButtons(section: Any, content: @Composable () -> Unit) {
    val entrance = if (LocalPulseInterface.current) rememberListEntrance(section, true, requireStaggerSetting = false) else null
    CompositionLocalProvider(LocalPulseSectionButtons provides entrance, content = content)
}

@Composable
internal fun Modifier.pulseSectionButton(slot: Int = 0): Modifier =
    listEntrance(LocalPulseSectionButtons.current, slot)
