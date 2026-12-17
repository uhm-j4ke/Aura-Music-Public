package dev.aura.music

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import dev.aura.music.ui.LocalLandscapeBrowse
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.Entry
import dev.aura.music.data.Track
import dev.aura.music.ui.PlaylistContentsIndex
import dev.aura.music.ui.LocalInterfaceMotion
import dev.aura.music.ui.LocalMotionStyle
import dev.aura.music.ui.MotionStyle
import dev.aura.music.ui.PlaylistSearchViewport
import dev.aura.music.ui.PlaylistToolbar
import dev.aura.music.ui.PlaylistMoves
import dev.aura.music.ui.playlistMoves
import dev.aura.music.ui.orderedPlayableEntries
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlaylistContentsSearchTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun moveMenuFollowsLiveEntryOrderEvenWithGapsAndRepeats() {
        val one = Entry("one", "p", 3, "a", "Title", "Artist")
        val two = one.copy(id = "two", position = 5)
        val three = one.copy(id = "three", position = 9)
        val outside = one.copy(id = "outside", position = 4, playlistId = "q")
        val all = listOf(one, outside, two, three)
        assertEquals(PlaylistMoves(false, true), playlistMoves(all, one))
        assertEquals(PlaylistMoves(true, true), playlistMoves(all, two))
        assertEquals(PlaylistMoves(true, false), playlistMoves(all, three))
        assertEquals(PlaylistMoves(false, false), playlistMoves(all, outside))
        assertEquals(null, playlistMoves(all - two, two))
    }

    @Test fun matchesStoredMetadataAndPreservesRepeatedRecordings() {
        val first = Entry(id = "first", playlistId = "mix", position = 0, trackId = "one",
            title = "Midnight Light", artist = "Beyoncé")
        val pending = first.copy(id = "pending", position = 1, trackId = null, album = "Moonrise", status = "Pending")
        val repeat = first.copy(id = "repeat", position = 2)
        val rows = listOf(first, pending, repeat)
        val index = PlaylistContentsIndex(rows) { "${it.title} ${it.artist} ${it.album}" }
        assertEquals(rows, index.matches("beyonce night"))
        assertEquals(listOf(pending), index.matches("MOONRISE"))
        assertEquals(emptyList<Entry>(), index.matches("another artist"))

        val track = Track("one", "Midnight Light", "Beyoncé")
        assertEquals(listOf("first" to track, "repeat" to track),
            orderedPlayableEntries(rows.reversed(), mapOf("one" to track)))
    }

    @Test fun landscapeSwipesScrollAndTheSearchButtonPreservesPosition() = verifyScroll(wide = true)
    @Test fun closingPortraitSearchAllowsScrollingFromTheCover() = verifyScroll(wide = false)

    private fun verifyScroll(wide: Boolean) {
        if (wide) paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(
            orientation = com.android.resources.ScreenOrientation.LANDSCAPE))
        val view = ComposeView(paparazzi.context)
        var done = false
        view.setContent {
            val root = LocalView.current as RootForTest
            val state = rememberLazyListState()
            MaterialTheme {
                CompositionLocalProvider(LocalLandscapeBrowse provides wide, LocalInterfaceMotion provides false) {
                    PlaylistSearchViewport(state, toolbar = { PlaylistToolbar({}, it) }) { scroll, _ ->
                        LazyColumn(Modifier.fillMaxSize(), state = scroll) {
                            items(40) { Text("Track $it", Modifier.height(54.dp)) }
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                fun find(node: SemanticsNode, name: String): SemanticsNode? {
                    if (node.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true) return node
                    return node.children.firstNotNullOfOrNull { find(it, name) }
                }
                fun button(name: String) = requireNotNull(find(root.semanticsOwner.unmergedRootSemanticsNode, name))
                    .boundsInRoot.center
                var down = 0L
                fun touch(action: Int, x: Float, y: Float) {
                    if (action == MotionEvent.ACTION_DOWN) down = SystemClock.uptimeMillis()
                    val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                }
                suspend fun tap(name: String) {
                    val at = button(name)
                    touch(MotionEvent.ACTION_DOWN, at.x, at.y)
                    touch(MotionEvent.ACTION_UP, at.x, at.y)
                    delay(250)
                }
                delay(300)
                val search = "Search this playlist"
                val initial = button(search)
                if (!wide) {
                    tap(search)
                    tap("Close playlist search")
                }
                touch(MotionEvent.ACTION_DOWN, view.width * .45f, view.height * .8f)
                for (i in 1..5) {
                    delay(65)
                    touch(MotionEvent.ACTION_MOVE, view.width * .45f, view.height * (.8f - i * .1f))
                }
                delay(160)
                touch(MotionEvent.ACTION_UP, view.width * .45f, view.height * .3f)
                delay(350)
                assertTrue(state.firstVisibleItemIndex > 0)
                assertTrue("Search reopened during scroll",
                    find(root.semanticsOwner.unmergedRootSemanticsNode, "Close playlist search") == null)
                if (wide) {
                    assertEquals(initial, button(search))
                    val index = state.firstVisibleItemIndex
                    tap(search)
                    tap("Close playlist search")
                    assertEquals(initial, button(search))
                    assertEquals(index, state.firstVisibleItemIndex)
                }
                done = true
            }
        }
        paparazzi.gif(view, name = if (wide) "landscape-search" else "portrait-dismiss-scroll", start = 0, end = 2400, fps = 16)
        assertTrue("Playlist search and scroll sequence completed", done)
    }

    @Test fun oneUpwardSwipeRevealsSearchEvenWhenPlaylistFitsOnScreen() {
        val view = ComposeView(paparazzi.context)
        val coverPositions = mutableListOf<Float>()
        var revealed = false
        view.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalInterfaceMotion provides true, LocalMotionStyle provides MotionStyle.Smooth) {
                    PlaylistSearchViewport(rememberLazyListState(), toolbar = { PlaylistToolbar({}, it) }) { scroll, _ ->
                        LazyColumn(Modifier.fillMaxSize(), state = scroll) {
                            item {
                                Box(Modifier.height(88.dp).onGloballyPositioned { coverPositions += it.positionInRoot().y }) {
                                    Text("Playlist cover")
                                }
                            }
                            item { Text("One song") }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    delay(230)
                    val before = coverPositions.last()
                    val downTime = SystemClock.uptimeMillis()
                    fun touch(action: Int, acrossHeight: Float) {
                        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                            view.width * .46f, view.height * acrossHeight, 0)
                        try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                    }
                    touch(MotionEvent.ACTION_DOWN, .64f)
                    delay(80)
                    touch(MotionEvent.ACTION_MOVE, .48f)
                    delay(80)
                    touch(MotionEvent.ACTION_MOVE, .30f)
                    delay(80)
                    touch(MotionEvent.ACTION_UP, .30f)
                    delay(480)
                    val after = coverPositions.last()
                    revealed = after > before + 20f && coverPositions.any { it in (before + 3f)..(after - 3f) }
                }
            }
        }
        paparazzi.gif(view, start = 0, end = 1_400, fps = 15)
        assertTrue("The search field should open progressively above the cover after one gesture", revealed)
    }
}
