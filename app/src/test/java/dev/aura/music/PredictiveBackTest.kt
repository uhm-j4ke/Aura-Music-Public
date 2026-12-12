package dev.aura.music

import androidx.activity.BackEventCompat
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.ui.LocalPredictedSwipe
import dev.aura.music.ui.NavigationPages
import kotlinx.coroutines.delay
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PredictiveBackTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun predictsCancelsAndCommitsUsingTheActivityDispatcher() = verifyBack(motion = true)

    @Test fun reducedMotionCommitsBackWithoutPreviewingTheOtherPage() = verifyBack(motion = false)

    @Test fun predictedSwipeCanBeDisabledWithOtherMotionOn() = verifyBack(motion = true, prediction = false)

    @Test fun sharedBackdropRemainsVisibleWhileSwipingBack() = verifyBack(motion = true, sharedBackdrop = true)

    private fun verifyBack(motion: Boolean, prediction: Boolean = true, sharedBackdrop: Boolean = false) {
        val owner = object : OnBackPressedDispatcherOwner {
            override val lifecycle = LifecycleRegistry.createUnsafe(this).apply {
                currentState = Lifecycle.State.RESUMED
            }
            override val onBackPressedDispatcher = OnBackPressedDispatcher()
        }
        val dispatcher = owner.onBackPressedDispatcher
        val view = ComposeView(paparazzi.context)
        val coordinates = mutableMapOf<String, LayoutCoordinates>()
        var checked = false
        var commits = 0
        fun event(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) = BackEventCompat(0f, 100f, progress, edge)

        view.setContent {
            var page by remember { mutableStateOf("Playlist") }
            CompositionLocalProvider(LocalOnBackPressedDispatcherOwner provides owner, LocalPredictedSwipe provides prediction) {
                NavigationPages(
                    page, "Library".takeIf { page == "Playlist" },
                    onBack = { commits++; page = "Library" },
                    motion = motion, surface = Color(0xFF253548), direction = { _, _ -> -1 },
                    modifier = Modifier.fillMaxSize(),
                    backdrop = if (sharedBackdrop) {
                        {
                            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                                listOf(Color(0xFF2F4650), Color(0xFF8B595C), Color(0xFF22283A)))))
                        }
                    } else null,
                ) { visible ->
                    val color = if (visible == "Playlist") Color(0xFF253548) else Color(0xFF473124)
                    Box(Modifier.fillMaxSize().background(if (sharedBackdrop) Color.Transparent else color)
                        .onGloballyPositioned { coordinates[visible] = it }) {
                        if (sharedBackdrop) Box(Modifier.fillMaxWidth().height(48.dp).background(color))
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(180)
                val originalWidth = coordinates.getValue("Playlist").boundsInRoot().width
                assertTrue(originalWidth > 0)
                dispatcher.dispatchOnBackStarted(event(0f))
                dispatcher.dispatchOnBackProgressed(event(.75f))
                delay(260)
                assertEquals("Playlist", page)
                if (motion && prediction) {
                    assertTrue("The actual previous screen is composed", coordinates["Library"]?.isAttached == true)
                    assertTrue("The current screen has shrunk", coordinates.getValue("Playlist").boundsInRoot().width < originalWidth)
                } else {
                    assertNull(coordinates["Library"])
                }

                dispatcher.dispatchOnBackCancelled()
                delay(440)
                assertEquals("Playlist", page)
                assertEquals(0, commits)
                assertEquals(originalWidth, coordinates.getValue("Playlist").boundsInRoot().width, 1f)
                assertFalse(coordinates["Library"]?.isAttached == true)

                dispatcher.dispatchOnBackStarted(event(0f, BackEventCompat.EDGE_RIGHT))
                dispatcher.dispatchOnBackProgressed(event(.75f, BackEventCompat.EDGE_RIGHT))
                delay(120)
                dispatcher.dispatchOnBackProgressed(event(.85f, BackEventCompat.EDGE_RIGHT))
                delay(220)
                if (motion && prediction) {
                    assertTrue(coordinates["Library"]?.isAttached == true)
                    assertTrue(coordinates.getValue("Playlist").boundsInRoot().width < originalWidth)
                }
                dispatcher.onBackPressed()
                delay(640)
                assertEquals(1, commits)
                assertEquals("Library", page)
                assertFalse(coordinates["Playlist"]?.isAttached == true)
                checked = true
            }
        }
        val name = when {
            !motion -> "reduced-motion-back"
            !prediction -> "predicted-swipe-disabled"
            sharedBackdrop -> "shared-backdrop"
            else -> "predictive-back"
        }
        paparazzi.gif(view, name = name, start = 0, end = 2500, fps = 10)
        assertTrue("Completed both gestures", checked)
    }
}
