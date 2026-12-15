package dev.aura.music.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.*

internal enum class PlayerGesture { Tap, Play, Shuffle, Repeat, Previous, Next, Like, Lyrics, Timer, Queue, Close, Menu }

@Composable
internal fun PlayerControlButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    gesture: PlayerGesture = PlayerGesture.Tap,
    modifier: Modifier = Modifier.size(48.dp),
    ink: Color = LocalContentColor.current,
    tone: Color = Color.Transparent,
    corner: Dp = 24.dp,
    iconSize: Dp = 23.dp,
    checked: Boolean? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    showCaption: Boolean = false,
    inlineCaption: Boolean = false,
    caption: String = label,
) {
    val style = LocalPlayerControlsStyle.current.layout
    val motion = LocalInterfaceMotion.current
    val preference = LocalMotionStyle.current
    val profile = preference.resolve(style.motionProfile())
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var taps by remember { mutableIntStateOf(0) }
    var handledTap by remember { mutableIntStateOf(0) }
    val cycle = remember { Animatable(1f) }
    LaunchedEffect(taps, motion, profile) {
        if (taps == handledTap || !motion) {
            cycle.snapTo(1f)
            return@LaunchedEffect
        }
        handledTap = taps
        cycle.snapTo(0f)
        val duration = if (gesture == PlayerGesture.Shuffle) when (profile) {
            AuraMotion.Pulse -> 320
            AuraMotion.Classic -> 285
            AuraMotion.Spotify -> 220
        } else when (profile) {
            AuraMotion.Pulse -> 480
            AuraMotion.Spotify -> 335
            AuraMotion.Classic -> 320
        }
        val easing = if (gesture == PlayerGesture.Shuffle || profile == AuraMotion.Pulse) LinearEasing else FastOutSlowInEasing
        cycle.animateTo(1f, tween(duration, easing = easing))
    }
    val tightCorner by animateDpAsState(
        if (pressed && motion && style == PlayerLayout.Pulse) minOf(corner, 12.dp) else corner,
        if (motion && style == PlayerLayout.Pulse) preference.spec(spring(dampingRatio = .62f, stiffness = 620f)) else snap(),
        label = "player button corners",
    )
    val like = gesture == PlayerGesture.Like
    val phase = if (motion && like) cycle.value else 1f
    val shape = if (like) HeartControlShape(style, checked == true, phase) else RoundedCornerShape(tightCorner)
    val background = if (like && phase < 1f) ink.copy(alpha = maxOf(tone.alpha, .20f)) else tone
    val state = if (checked == null) Modifier else Modifier.semantics { selected = checked }
    val shuffling by remember(gesture, motion, cycle) {
        derivedStateOf { motion && gesture == PlayerGesture.Shuffle && cycle.value in 0f..<1f }
    }
    val button: @Composable (Modifier) -> Unit = { bounds ->
        FilledIconButton(
            onClick = { if (motion) taps++; onClick() },
            modifier = bounds.expressivePressMotion(source, motion).then(state).semantics { contentDescription = label },
            enabled = enabled,
            shape = shape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = background, contentColor = ink,
                disabledContainerColor = background.copy(alpha = background.alpha * .4f), disabledContentColor = ink.copy(.38f)),
            interactionSource = source,
        ) {
            if (loading && style == PlayerLayout.Pulse) PulseLoadingGlyph(Modifier.size(iconSize), ink)
            else if (loading) CircularProgressIndicator(Modifier.size(iconSize), color = ink, strokeWidth = 2.dp)
            else {
                val glyph: @Composable () -> Unit = { PlayerActionGlyph(icon, gesture, style, iconSize, motion, pressed, cycle) }
                val text: @Composable () -> Unit = {
                    Text(caption, fontSize = if (inlineCaption) 14.sp else 11.sp, lineHeight = 14.sp,
                        fontFamily = if (style == PlayerLayout.Classic) FontFamily.Serif else null,
                        softWrap = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showCaption && inlineCaption) Row(horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically) { glyph(); text() }
                else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    glyph()
                    if (showCaption) text()
                }
            }
        }
    }
    if (gesture == PlayerGesture.Shuffle && motion) {
        Box(modifier, propagateMinConstraints = true) {
            button(Modifier)
            if (shuffling && !loading) Canvas(Modifier.matchParentSize()) {
                drawShuffleWeave(cycle.value, ink, iconSize.toPx(), profile)
            }
        }
    } else button(modifier)
}

@Composable
internal fun PlayerLikeButton(liked: Boolean, onLike: () -> Unit, ink: Color, tone: Color) {
    PlayerControlButton(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
        if (liked) "Unlike song" else "Like song", onLike, PlayerGesture.Like,
        ink = ink, tone = tone, checked = liked)
}

@Composable
internal fun PlayerDetailAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    val style = LocalPlayerControlsStyle.current.layout
    val ink = LocalContentColor.current
    val pulse = style == PlayerLayout.Pulse
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val motion = LocalInterfaceMotion.current
    val preference = LocalMotionStyle.current
    val attenuate by animateFloatAsState(if (pressed && motion) if (pulse) .90f else .96f else 1f,
        if (!motion) snap() else preference.spec(if (pulse) spring(dampingRatio = .61f, stiffness = 570f) else tween(115)),
        label = "player detail press")
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(if (pulse) 20.dp else 10.dp))
        .background(if (pulse) ink.copy(.073f) else Color.Transparent)
        .clickable(interactionSource = source, indication = ripple(), role = Role.Button, onClick = onClick)
        .padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp).graphicsLayer { scaleX = attenuate; scaleY = attenuate },
            tint = if (style == PlayerLayout.Classic) LocalPlayerControlsStyle.current.classicShroud.detailAccent(ink) else ink)
        Text(label, fontFamily = if (style == PlayerLayout.Classic) FontFamily.Serif else null, fontSize = 16.sp,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PlayerActionGlyph(icon: ImageVector, gesture: PlayerGesture, style: PlayerLayout, size: Dp,
    motion: Boolean, pressed: Boolean, cycle: Animatable<Float, AnimationVector1D>) {
    val ink = LocalContentColor.current
    val preference = LocalMotionStyle.current
    val profile = preference.resolve(style.motionProfile())
    val bounce = when (profile) {
        AuraMotion.Pulse -> 1f
        AuraMotion.Spotify -> .64f
        AuraMotion.Classic -> .38f
    }
    val pressScale by animateFloatAsState(if (motion && pressed) 1f - .15f * bounce else 1f,
        if (!motion) snap() else preference.spec(if (style == PlayerLayout.Pulse) spring(dampingRatio = .59f, stiffness = 650f)
        else tween(115)), label = "player glyph press")
    val effect = Modifier.size(size).graphicsLayer {
        val t = if (motion && gesture != PlayerGesture.Shuffle) cycle.value else 1f
        alpha = if (motion && gesture == PlayerGesture.Shuffle) 1f - shuffleWeaveOpacity(cycle.value) else 1f
        val peak = sin(PI.toFloat() * t).coerceAtLeast(0f)
        val bump = peak * (if (profile == AuraMotion.Pulse) sin(2f * PI.toFloat() * t) else 1f)
        scaleX = pressScale + bump * .14f * bounce
        scaleY = pressScale + bump * .09f * bounce
        when (gesture) {
            PlayerGesture.Repeat -> rotationZ = if (t < 1f) 360f * t else 0f
            PlayerGesture.Timer, PlayerGesture.Menu -> rotationZ = 16f * peak * bounce
            PlayerGesture.Lyrics -> rotationZ = -12f * peak * bounce
            PlayerGesture.Next -> translationX = 4.dp.toPx() * peak * bounce
            PlayerGesture.Previous -> translationX = -4.dp.toPx() * peak * bounce
            PlayerGesture.Close -> translationY = 3.dp.toPx() * peak * bounce
            PlayerGesture.Queue -> translationY = -3.dp.toPx() * peak * bounce
            else -> Unit
        }
    }
    Icon(icon, null, effect)
}

private fun shuffleWeaveOpacity(fraction: Float): Float =
    minOf(fraction / .13f, (1f - fraction) / .21f).coerceIn(0f, 1f)

internal fun DrawScope.drawShuffleWeave(fraction: Float, ink: Color, glyph: Float, profile: AuraMotion) {
    val t = fraction.coerceIn(0f, 1f)
    val blend = shuffleWeaveOpacity(t)
    if (blend == 0f) return
    val spring = if (profile == AuraMotion.Pulse) .12f else .075f
    val lift = sin(PI.toFloat() * t) * spring
    val travel = sin(2f * PI.toFloat() * t) * .15f
    val stroke = glyph * .080f
    val color = ink.copy(alpha = ink.alpha * blend)
    for (side in listOf(-1f, 1f)) {
        val start = center + Offset(-glyph * .34f, -side * glyph * (.22f + lift * .32f))
        val tip = center + Offset(glyph * (.34f + side * travel * .34f), side * glyph * (.22f + lift))
        val crossingX = center.x + travel * glyph
        val path = Path().apply {
            moveTo(start.x, start.y)
            cubicTo(crossingX - glyph * .14f, start.y, crossingX + glyph * .03f, tip.y, tip.x, tip.y)
        }
        drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round))
        drawLine(color, tip, tip - Offset(glyph * .135f, glyph * .105f), stroke, StrokeCap.Round)
        drawLine(color, tip, tip - Offset(glyph * .135f, -glyph * .105f), stroke, StrokeCap.Round)
    }
}

private class HeartControlShape(private val style: PlayerLayout, private val liked: Boolean, private val phase: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val path = Path()
        val heart = if (phase < 1f) sin(PI.toFloat() * phase).coerceAtLeast(0f).pow(.65f) else 0f
        for (step in 0..96) {
            val a = step * 2f * PI.toFloat() / 96f
            val s = sin(a)
            val c = cos(a)
            val radius = when {
                liked -> .46f / (s.pow(4) + c.pow(4)).pow(.25f)
                style == PlayerLayout.Pulse -> .445f + .035f * cos(8f * a)
                else -> .465f
            }
            val x = size.width * (.5f + mix(radius * s, .46f * s.pow(3), heart))
            val y = size.height * (.5f + mix(-radius * c,
                -(13f * c - 5f * cos(2f * a) - 2f * cos(3f * a) - cos(4f * a) + 2f) / 38f, heart))
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }

    private fun mix(from: Float, to: Float, fraction: Float) = from + (to - from) * fraction
}

internal data class PlayerTransportWidths(val side: Dp, val center: Dp)

internal fun playerTransportWidths(width: Dp, preferredSide: Dp, preferredCenter: Dp): PlayerTransportWidths {
    val gap = if (width >= 264.dp) 6.dp else 3.dp
    val side = minOf(preferredSide, ((width - gap * 4 - 48.dp) / 4).coerceAtLeast(0.dp))
    return PlayerTransportWidths(side, minOf(preferredCenter, (width - gap * 4 - side * 4).coerceAtLeast(0.dp)))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerTransportRow(
    modifier: Modifier, height: Dp, side: Dp, center: Dp, playing: Boolean = true, collapsedCenter: Dp? = null,
    content: @Composable RowScope.(Dp, Dp) -> Unit,
) {
    val motion = LocalInterfaceMotion.current
    val preference = LocalMotionStyle.current
    BoxWithConstraints(modifier.fillMaxWidth().height(height)) {
        val widths = playerTransportWidths(maxWidth, side, center)
        val target = if (!playing && collapsedCenter != null) minOf(widths.center, collapsedCenter) else widths.center
        val measured by animateDpAsState(target, if (collapsedCenter != null && motion)
            preference.spec(spring(dampingRatio = .74f, stiffness = 470f)) else snap(),
            label = "player transport spacing")
        // On narrow windows all five painted controls still fit on one baseline.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides if (widths.side < 48.dp) widths.side else 48.dp) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = if (LocalSimpleInterface.current) Arrangement.SpaceEvenly else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                content(widths.side, measured.coerceIn(0.dp, widths.center))
            }
        }
    }
}
