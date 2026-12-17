package dev.aura.music.ui

import android.os.Build
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.*

/** Scroll content extends under the dock; only its trailing content padding reserves touch clearance. */
internal val LocalDockClearance=staticCompositionLocalOf{0.dp}

@Composable
internal fun BrowsingDockLayout(
    modifier:Modifier=Modifier,
    dock:@Composable (Modifier)->Unit,
    frostLook: PlayerLook? = null,
    liveFrost: Boolean = true,
    vibrantFrost: Boolean = false,
    backdrop: @Composable () -> Unit = {},
    content:@Composable ()->Unit,
) {
    var pixels by remember{mutableIntStateOf(0)}
    val clearance=with(LocalDensity.current){pixels.toDp()}
    FrostedScene(modifier, frostLook, liveFrost, vibrantFrost, overlay = {
        dock(Modifier.align(Alignment.BottomCenter).onSizeChanged { pixels = it.height })
    }) {
        CompositionLocalProvider(LocalDockClearance provides clearance) {
            backdrop()
            content()
        }
    }
}

// Each floating control samples its own sibling content, never a layer containing itself.
@Composable
internal fun FrostedScene(
    modifier: Modifier, frostLook: PlayerLook?, liveFrost: Boolean, vibrantFrost: Boolean,
    overlay: @Composable BoxScope.() -> Unit,
    content: @Composable () -> Unit,
) {
    val scene = if (liveFrost && frostLook != null && Build.VERSION.SDK_INT >= 31) rememberGraphicsLayer() else null
    val scenePosition = remember { mutableStateOf<DockFrostPosition?>(null) }
    val liquid = scene != null && LocalGlassWindow.current != null
    val frost = remember(frostLook, scene, vibrantFrost, liquid) {
        frostLook?.let { DockFrostSource(it, scene, scenePosition, vibrantFrost, liquid) }
    }
    val scroll = remember(frost) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed != Offset.Zero) frost?.invalidateSamples()
                return Offset.Zero
            }
        }
    }
    val capture = if (scene == null || frost == null) Modifier else Modifier
        .onGloballyPositioned { scenePosition.value = DockFrostPosition(it, it.positionInRoot()) }
        .nestedScroll(scroll)
        // Keep the scene's draw pass independent of the dock. Invalidating the samples must not re-record the scene.
        .graphicsLayer()
        .drawWithContent {
            if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                // Retain drawing commands for the backdrop and browsing content. The dock is a sibling.
                scene.record { this@drawWithContent.drawContent() }
                drawLayer(scene)
                frost.invalidateSamples()
            } else drawContent()
        }
    CompositionLocalProvider(LocalDockFrost provides frost) {
        RefreshDockFrostDuringBack(LocalShellBackPreviewAlpha.current)
        Box(modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize().then(capture)) { content() }
            overlay()
        }
    }
}

@Composable
internal fun browsingPadding(all:Dp)=PaddingValues(start=minOf(pageInset(), all),end=minOf(pageInset(), all),top=minOf(14.dp, all),bottom=all+LocalDockClearance.current)
