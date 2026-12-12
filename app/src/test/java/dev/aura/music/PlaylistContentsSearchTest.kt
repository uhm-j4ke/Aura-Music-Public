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
import dev.aura.music.ui.orderedPlayableEntries
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlaylistContentsSearchTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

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
