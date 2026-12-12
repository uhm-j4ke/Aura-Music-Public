package dev.aura.music

import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.ComposeView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import dev.aura.music.data.Track
import dev.aura.music.ui.LocalPlayerControlsStyle
import dev.aura.music.ui.PlayerLayout
import dev.aura.music.ui.UpcomingQueuePanel
import dev.aura.music.ui.playerControlsStyle
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class QueuePrioritySwipeTest {
    @get:Rule val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5)

    @Test fun rightSwipeInUpNextRequestsOnePriorityCopy() = swipeInUpNext(removing = false)

    @Test fun leftSwipeInUpNextRemovesTheSelectedEntryAndOffersUndo() = swipeInUpNext(removing = true)

    private fun swipeInUpNext(removing: Boolean) {
        val view = ComposeView(paparazzi.context)
        val song = QueueEntry("original", Track("recording", "Afterglow", "Mira Vale"))
        val requested = mutableListOf<QueueEntry>()
        val removed = mutableListOf<Pair<String, Boolean>>()
        view.setContent {
            MaterialTheme {
                val state = rememberLazyListState()
                CompositionLocalProvider(LocalPlayerControlsStyle provides playerControlsStyle(PlayerLayout.Pulse, false)) {
                    UpcomingQueuePanel(
                        current = null, upcoming = listOf(song), shuffle = false, repeat = 0,
                        onShuffle = {}, onRepeat = {}, onClear = {}, onPlay = {}, onRemove = { id, undo -> removed.add(id to undo) },
                        onMove = { _, _ -> }, listState = state, onPriorityCopy = { requested.add(it) },
                    )
                }
                LaunchedEffect(Unit) {
                    delay(290)
                    val layout = state.layoutInfo
                    val row = layout.visibleItemsInfo.single { it.key == song.id }
                    val y = (view.height - layout.viewportSize.height + row.offset + row.size / 2).toFloat()
                    val downTime = SystemClock.uptimeMillis()
                    fun send(action: Int, across: Float) {
                        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, view.width * across, y, 0)
                        try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                    }
                    send(MotionEvent.ACTION_DOWN, if (removing) .74f else .24f)
                    delay(60)
                    send(MotionEvent.ACTION_MOVE, if (removing) .54f else .43f)
                    delay(60)
                    send(MotionEvent.ACTION_MOVE, if (removing) .26f else .64f)
                    delay(60)
                    send(MotionEvent.ACTION_UP, if (removing) .26f else .64f)
                }
            }
        }
        paparazzi.gif(view, start = 0, end = 1_350, fps = 15)
        assertEquals(if (removing) emptyList() else listOf(song), requested)
        assertEquals(if (removing) listOf(song.id to true) else emptyList(), removed)
    }
}
