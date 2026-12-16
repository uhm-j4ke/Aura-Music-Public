package dev.aura.music.ui

import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

internal data class DockFrostPosition(val coordinates: LayoutCoordinates, val inRoot: Offset)

internal const val VIBRANT_DOCK_BLUR = "vibrantDockBlur"

internal fun liveDockBlurSupported(): Boolean = Build.VERSION.SDK_INT >= 31

internal class DockFrostSource(
    val look: PlayerLook,
    val layer: GraphicsLayer?,
    val position: androidx.compose.runtime.MutableState<DockFrostPosition?>,
    val vibrant: Boolean,
    val liquid: Boolean = false,
) {
    private val count = mutableIntStateOf(0)
    var windows: Int
        get() = count.intValue
        set(value) { count.intValue = value }
    private var nextFrame = 0
    private val frame = mutableIntStateOf(0)

    fun invalidateSamples() {
        frame.intValue = ++nextFrame
    }

    /** Reading this in the dock draw pass invalidates its retained Android layer when the scene changes. */
    fun observeFrame() {
        frame.intValue
    }
}

internal val LocalDockFrost = staticCompositionLocalOf<DockFrostSource?> { null }

@Composable
internal fun RefreshDockFrostDuringBack(previewAlpha: State<Float>?) {
    val source = LocalDockFrost.current
    if (source?.layer == null || previewAlpha == null) return
    LaunchedEffect(source, previewAlpha) {
        // A retained page can move without re-recording the scene's outer draw pass.
        snapshotFlow { previewAlpha.value }.collect { source.invalidateSamples() }
    }
}

@Composable
internal fun Modifier.dockFrost(ink: Color, radius: Dp): Modifier {
    val source = LocalDockFrost.current ?: return this
    if (source.liquid) {
        val fill = LocalDockColours.current.background ?: source.look.background
        return liquidSurface(source, RoundedCornerShape(radius), radius, fill, ink)
    }
    val sample = if (source.layer != null) rememberGraphicsLayer() else null
    val refresh = if (source.layer != null && Build.VERSION.SDK_INT == 31) Android12DockRefresh(LocalView.current) else Modifier
    val position = remember { mutableStateOf<DockFrostPosition?>(null) }
    val shape = RoundedCornerShape(radius)
    return clip(shape)
        .then(refresh)
        .onGloballyPositioned { position.value = DockFrostPosition(it, it.positionInRoot()) }
        .drawWithCache {
            val dark = ink != Color.Black
            val look = source.look
            val first = look.accents.firstOrNull() ?: look.background
            val second = look.accents.getOrElse(1) { first }
            val backdrop = Brush.linearGradient(listOf(lerp(look.background, first, .78f), first, second))
            val neutral = if (dark) Color(0xFF0B1412) else Color(0xFFF5FAF5)
            val veil = Brush.verticalGradient(listOf(
                neutral.copy(alpha = if (dark) .60f else .53f),
                neutral.copy(alpha = if (dark) .69f else .63f),
            ))
            val backdropSaturation = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(1.50f) })
            val blur = 19.dp.toPx()
            val pad = ceil(blur * 2).toInt()
            val region = IntSize(ceil(size.width).toInt() + 2 * pad, ceil(size.height).toInt() + 2 * pad)
            if (sample != null) {
                sample.renderEffect = BlurEffect(blur, blur, TileMode.Clamp)
                sample.colorFilter = if (source.vibrant) {
                    ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(2.15f) })
                } else backdropSaturation
            }
            onDrawBehind {
                val layer = source.layer
                val screen = source.position.value?.coordinates
                val dock = position.value?.coordinates
                drawRect(backdrop, colorFilter = backdropSaturation)
                if (sample != null && layer != null && layer.size != IntSize.Zero &&
                    screen?.isAttached == true && dock?.isAttached == true && drawContext.canvas.nativeCanvas.isHardwareAccelerated
                ) {
                    source.observeFrame()
                    // Only rasterize a dock-sized region, with room for the blur around each edge.
                    val delta = screen.localPositionOf(dock, Offset.Zero)
                    if (delta.isSpecified) {
                        sample.record(size = region) {
                            translate(pad - delta.x, pad - delta.y) { drawLayer(layer) }
                        }
                        translate(-pad.toFloat(), -pad.toFloat()) { drawLayer(sample) }
                    }
                }
                drawRect(veil)
            }
        }
        .border(1.dp, ink.copy(alpha = .17f), shape)
}

private data class Android12DockRefresh(val view: View) : ModifierNodeElement<Android12DockRefreshNode>() {
    override fun create() = Android12DockRefreshNode(view)
    override fun update(node: Android12DockRefreshNode) = node.updateView(view)
}

/** Android 12 can keep the filtered output of a RenderNode after a source layer scrolls. */
private class Android12DockRefreshNode(private var view: View) : Modifier.Node(), DrawModifierNode {
    private var observer: ViewTreeObserver? = null
    private val refresh = ViewTreeObserver.OnPreDrawListener {
        if (isAttached) invalidateDraw()
        true
    }

    override fun onAttach() {
        observer = view.viewTreeObserver.also { it.addOnPreDrawListener(refresh) }
    }

    override fun onDetach() {
        (observer?.takeIf { it.isAlive } ?: view.viewTreeObserver).removeOnPreDrawListener(refresh)
        observer = null
    }

    fun updateView(view: View) {
        if (this.view === view) return
        if (isAttached) onDetach()
        this.view = view
        if (isAttached) onAttach()
    }

    override fun ContentDrawScope.draw() = drawContent()
}

@Composable
internal fun Modifier.uniqueDockGlass(ink: Color, radius: Dp = 28.dp): Modifier =
    LocalDockColours.current.background?.takeUnless { LocalDockFrost.current?.liquid == true }?.let { clip(RoundedCornerShape(radius)).background(it) }
        ?: if (LocalDockFrost.current == null) uniqueGlass(ink, radius)
    else shadow(10.dp, RoundedCornerShape(radius), spotColor = Color.Black.copy(alpha = .13f)).dockFrost(ink, radius)
