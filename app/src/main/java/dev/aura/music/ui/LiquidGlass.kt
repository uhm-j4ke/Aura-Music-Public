package dev.aura.music.ui

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.border
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import kotlin.math.ceil

internal const val LIQUID_GLASS = "liquidGlass"
internal val LocalGlassWindow = staticCompositionLocalOf<DockFrostSource?> { null }

internal fun glassEnabled(prefs: Map<String, String>, effects: Boolean, api: Int = Build.VERSION.SDK_INT) =
    api >= 33 && effects && prefs[LIQUID_GLASS] == "true"

// The main window and a popup have different origins. Capture the main window only
// while a separate window needs it. The dock samples its own sibling, never itself.
@Composable
internal fun rememberGlassWindow(enabled: Boolean, look: PlayerLook): DockFrostSource? {
    if (!enabled) return null
    val layer = rememberGraphicsLayer()
    val position = remember { mutableStateOf<DockFrostPosition?>(null) }
    return remember(layer, look) { DockFrostSource(look, layer, position, false, liquid = true) }
}

internal fun Modifier.recordGlassWindow(source: DockFrostSource?): Modifier {
    val layer = source?.layer ?: return this
    return onGloballyPositioned { source.position.value = DockFrostPosition(it, it.positionInRoot()) }
        .drawWithContent {
            if (source.windows > 0 && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                source.invalidateSamples()
            } else drawContent()
        }
}

// Signed distance to a rounded rectangle gives a smooth lens normal all around the
// corners. Sample inward near the rim, with a gentler magnification through the centre.
internal const val GLASS_SHADER = """
uniform shader scene;
uniform float2 extent;
uniform float radius;
uniform float depth;
half4 main(float2 p) {
    float2 v = p - 0.5 * extent;
    float2 q = abs(v) - 0.5 * extent + radius;
    float2 corner = max(q, float2(0.0));
    float d = max(0.0, radius - length(corner) - min(max(q.x,q.y),0.0));
    float2 normal = sign(v) * (length(corner) > 0.001
        ? corner / max(length(corner),0.001)
        : (q.x > q.y ? float2(1.0,0.0) : float2(0.0,1.0)));
    float rim = 1.0 - smoothstep(0.0, depth, d);
    float2 uv = p - normal * depth * 0.61 * rim * rim - v * 0.024;
    float2 shift = normal * rim * depth * 0.028;
    half4 colour = scene.eval(uv);
    colour.r = scene.eval(uv + shift).r;
    colour.b = scene.eval(uv - shift).b;
    float glint = pow(abs(dot(normal,float2(0.48,0.877))), 3.0) * pow(rim, 6.0);
    return half4(min(colour.rgb + half3(glint * 0.32),half3(colour.a)),colour.a);
}
"""

@RequiresApi(33)
private class LensEffect(private val menu: Boolean) {
    private val shader = android.graphics.RuntimeShader(GLASS_SHADER)
    private var previous = IntSize.Zero
    private var previousCorner = 0f
    private var previousDepth = 0f

    fun apply(layer: GraphicsLayer, size: IntSize, corner: Float, depth: Float) {
        if (previous == size && previousCorner == corner && previousDepth == depth) return
        shader.setFloatUniform("extent", size.width.toFloat(), size.height.toFloat())
        shader.setFloatUniform("radius", corner)
        shader.setFloatUniform("depth", depth)
        val bend = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "scene")
        val blur = depth * if (menu) .21f else .115f
        val soften = android.graphics.RenderEffect.createBlurEffect(blur, blur,
            android.graphics.Shader.TileMode.CLAMP)
        layer.renderEffect = android.graphics.RenderEffect.createChainEffect(bend, soften).asComposeRenderEffect()
        previous = size
        previousCorner = corner
        previousDepth = depth
    }
}

// Use a translucent tint even with a custom hex colour. Limit the brightest or
// darkest possible result so that the selected foreground keeps its contrast.
internal fun glassTint(colour: Color, ink: Color, menu: Boolean = false): Color {
    val lightInk = ink.luminance() > .5f
    val target = if (lightInk) Color.Black else Color.White
    val opposite = if (lightInk) Color.White else Color.Black
    val tint = colour.copy(alpha = 1f)
    for (step in 0..8) {
        // More diffusion behind menus keeps underlying song titles from competing with actions.
        val opacity = if (menu) .74f + .014f * step else .60f + .022f * step
        val candidate = lerp(tint, target, step * .075f).copy(alpha = opacity)
        val worst = candidate.compositeOver(opposite).luminance() + .05f
        val text = ink.luminance() + .05f
        if (maxOf(worst, text) >= 4.5f * minOf(worst, text)) return candidate
    }
    return target.copy(alpha = .78f)
}

internal class LiquidLens(
    private val source: DockFrostSource, private val sample: GraphicsLayer, private val menu: Boolean,
) {
    private var anchor by mutableStateOf<DockFrostPosition?>(null)
    val locate = Modifier.onGloballyPositioned { anchor = DockFrostPosition(it, it.positionInRoot()) }
    private var lastFill = Color.Unspecified
    private var lastInk = Color.Unspecified
    private var tint = Color.Unspecified
    private var effect = if (Build.VERSION.SDK_INT >= 33) runCatching { LensEffect(menu) }.getOrNull() else null

    fun paint(scope: DrawScope, origin: Offset, bounds: Size, corner: Float, fill: Color, ink: Color) = with(scope) {
        val lens = effect ?: return@with
        val bg = source.layer
        val frame = source.position.value?.coordinates
        val here = anchor?.coordinates
        if (Build.VERSION.SDK_INT < 33 || bg == null || frame?.isAttached != true ||
            here?.isAttached != true || !drawContext.canvas.nativeCanvas.isHardwareAccelerated || bounds.minDimension < 2f)
            return@with
        source.observeFrame()
        if (bg.size == IntSize.Zero || bg.isReleased) return@with
        val delta = here.positionOnScreen() - frame.positionOnScreen() + origin
        if (!delta.isSpecified || !delta.isFinite) return@with
        val region = IntSize(ceil(bounds.width).toInt(), ceil(bounds.height).toInt())
        val radius = minOf(corner, bounds.minDimension * .5f)
        val depth = minOf(23.dp.toPx(), bounds.minDimension * .42f)
        try {
            lens.apply(sample, region, radius, depth)
        } catch (_: RuntimeException) {
            // A device may advertise the API but reject the shader. Keep the solid base.
            effect = null
            return@with
        }
        if (fill != lastFill || ink != lastInk) {
            tint = glassTint(fill, ink, menu)
            lastFill = fill
            lastInk = ink
        }
        sample.record(size = region) { translate(-delta.x, -delta.y) { drawLayer(bg) } }
        translate(origin.x, origin.y) {
            drawLayer(sample)
            drawRect(tint, size = bounds)
        }
    }
}

@Composable
internal fun rememberLiquidLens(source: DockFrostSource?, menu: Boolean = false): LiquidLens? {
    if (source?.liquid != true || source.layer == null || Build.VERSION.SDK_INT < 33) return null
    val sample = rememberGraphicsLayer()
    return remember(source, sample, menu) { LiquidLens(source, sample, menu) }
}

@Composable
internal fun Modifier.liquidSurface(source: DockFrostSource?, shape: Shape, corner: Dp, fill: Color, ink: Color,
    menu: Boolean = false,
): Modifier {
    val lens = rememberLiquidLens(source, menu) ?: return this
    val edge = remember { Brush.linearGradient(listOf(Color.White.copy(.6f), Color.White.copy(.10f),
        Color.White.copy(.25f), Color.White.copy(.48f))) }
    return clip(shape).then(lens.locate).drawWithContent {
        drawRect(fill)
        lens.paint(this, Offset.Zero, size, corner.toPx(), fill, ink)
        drawContent()
    }.border(1.dp, edge, shape)
}

/** Use only for controls in a popup, dialog or sheet hosted in a separate window. */
@Composable
internal fun Modifier.liquidMenu(shape: Shape, radius: Dp, fill: Color, ink: Color): Modifier {
    val window = LocalGlassWindow.current ?: return this
    DisposableEffect(window) {
        window.windows++
        onDispose { window.windows-- }
    }
    return liquidSurface(window, shape, radius, fill, ink, menu = true)
}
