@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package dev.aura.music.playback

import android.os.Bundle
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.SessionCommand

object QueueCommands {
    const val APPEND = "dev.aura.music.queue.APPEND"
    const val SHUFFLE = "dev.aura.music.queue.SHUFFLE"
    const val MOVE = "dev.aura.music.queue.MOVE"
    const val NEXT = "dev.aura.music.queue.NEXT"
    const val PRIORITY_ENTRIES = "dev.aura.music.queue.PRIORITY_ENTRIES"

    fun command(action: String) = SessionCommand(action, Bundle.EMPTY)
}

/** Read the actual timeline permutation, including shuffle, rather than reconstructing it in UI. */
fun playbackOrderIndices(player: Player): List<Int> {
    val timeline = player.currentTimeline
    if (timeline.isEmpty) return (0 until player.mediaItemCount).toList()
    val result = ArrayList<Int>(player.mediaItemCount)
    val visited = BooleanArray(player.mediaItemCount)
    var index = timeline.getFirstWindowIndex(player.shuffleModeEnabled)
    while (index in visited.indices && !visited[index]) {
        visited[index] = true
        result += index
        index =
            timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
    }
    return result
}

fun reorderPlaybackIds(
    ids: List<String>,
    current: String?,
    repeatAll: Boolean,
    id: String,
    delta: Int,
): List<String> {
    val active = ids.indexOf(current)
    val slots =
        if (active < 0) ids.indices.toList()
        else
            (active + 1 until ids.size).toList() +
                if (repeatAll) (0 until active).toList() else emptyList()
    val future = slots.map { ids[it] }.toMutableList()
    val from = future.indexOf(id)
    if (from < 0 || id == current || future.isEmpty()) return ids
    val to = (from.toLong() + delta).coerceIn(0, future.lastIndex.toLong()).toInt()
    future.add(to, future.removeAt(from))
    return ids.toMutableList().also { out ->
        slots.forEachIndexed { i, slot -> out[slot] = future[i] }
    }
}

/** A fresh shuffle cycle includes every queued entry, with the current song as its start. */
fun shuffleCycleIds(
    ids: List<String>,
    current: String?,
    random: kotlin.random.Random = kotlin.random.Random.Default,
): List<String> {
    val others = ids.filter { it != current }.shuffled(random)
    return if (current != null && current in ids) listOf(current) + others else others
}

/** Preserve context order while moving pending manual entries immediately after the current entry. */
internal fun <T> priorityNext(order: List<T>, current: T?, pending: List<T>): List<T> {
    if (pending.isEmpty()) return order
    val queued = pending.filter { it != current }
    val context = order.filterNot(queued.toHashSet()::contains).toMutableList()
    context.addAll(context.indexOf(current) + 1, queued)
    return context
}

/** Runs on the service's player looper. A reorder never resets/prepares the decoder. */
class PlaybackQueue(private val player: ExoPlayer) {
    private val priority = mutableListOf<String>()

    private fun ids() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    private fun orderedIds() =
        playbackOrderIndices(player).map { player.getMediaItemAt(it).mediaId }

    private fun setOrder(order: List<String>) {
        val indices = ids().withIndex().associate { it.value to it.index }
        require(order.size == indices.size && order.toSet() == indices.keys)
        player.setShuffleOrder(
            ShuffleOrder.DefaultShuffleOrder(
                order.map { indices.getValue(it) }.toIntArray(),
                System.nanoTime(),
            )
        )
    }

    fun startShuffleCycle() {
        val entries = ids()
        if (entries.isNotEmpty() && entries.distinct().size == entries.size) {
            val current = player.currentMediaItem?.mediaId
            setOrder(priorityNext(shuffleCycleIds(entries, current), current, priority))
        }
    }

    fun withPendingPriority(items: List<MediaItem>, startIndex: Int): List<MediaItem> {
        if (priority.isEmpty() || startIndex !in items.indices) return items
        val replacing = items.mapTo(hashSetOf()) { it.mediaId }
        val existing = (0 until player.mediaItemCount).associate {
            player.getMediaItemAt(it).let { item -> item.mediaId to item }
        }
        val pending = priority.filterNot(replacing::contains).mapNotNull(existing::get)
        return priorityNext(items, items[startIndex], pending)
    }

    fun timelineChanged() {
        if (priority.isNotEmpty()) priority.retainAll(ids().toHashSet())
    }

    fun priorityIds(): List<String> = priority.toList()

    fun restorePriority(saved: List<String>, items: List<MediaItem>) {
        val available = items.mapTo(hashSetOf()) { it.mediaId }
        priority.clear()
        priority.addAll(saved.distinct().filter(available::contains))
    }

    fun startedPlaying() {
        player.currentMediaItem?.mediaId?.let { priority.remove(it) }
    }

    fun currentChanged(startNewShuffle: Boolean) {
        if (player.isPlaying) startedPlaying()
        keepPriorityNext(preserveShuffle = !startNewShuffle)
        if (startNewShuffle) startShuffleCycle()
    }

    private fun keepPriorityNext(preserveShuffle: Boolean = true) {
        if (priority.isEmpty()) return
        val current = player.currentMediaItem?.mediaId ?: return
        val pending = priority.filter { it != current }
        if (pending.isEmpty()) return
        val order = if (preserveShuffle && player.shuffleModeEnabled) orderedIds() else null
        val physical = ids().toMutableList()
        var anchor = current
        for (id in pending) {
            val from = physical.indexOf(id)
            val previous = physical.indexOf(anchor)
            val to = if (from < previous) previous else previous + 1
            if (from != to) {
                player.moveMediaItem(from, to)
                physical.add(to, physical.removeAt(from))
            }
            anchor = id
        }
        if (order != null) {
            val updated = priorityNext(order, current, pending)
            if (updated != orderedIds()) setOrder(updated)
        }
    }

    fun move(id: String, delta: Int): Boolean {
        val before = ids()
        if (
            before.distinct().size != before.size ||
                id == player.currentMediaItem?.mediaId ||
                id !in before
        )
            return false
        if (player.shuffleModeEnabled) {
            val order = orderedIds()
            setOrder(
                reorderPlaybackIds(
                    order,
                    player.currentMediaItem?.mediaId,
                    player.repeatMode == Player.REPEAT_MODE_ALL,
                    id,
                    delta,
                )
            )
        } else {
            val target =
                queueMoveTarget(
                    before,
                    player.currentMediaItem?.mediaId,
                    player.repeatMode == Player.REPEAT_MODE_ALL,
                    id,
                    delta,
                )
            if (target != null) player.moveMediaItem(before.indexOf(id), target)
        }
        if (id in priority) {
            val reordered = orderedIds().filter(priority::contains)
            priority.clear()
            priority.addAll(reordered)
        }
        keepPriorityNext()
        check(sameQueueMembers(before, ids()))
        return true
    }

    fun place(id: String, target: String, after: Boolean): Boolean {
        val order = orderedIds()
        val current = player.currentMediaItem?.mediaId
        val index = order.indexOf(current)
        val future =
            if (index < 0) order
            else
                order.drop(index + 1) +
                    if (player.repeatMode == Player.REPEAT_MODE_ALL) order.take(index)
                    else emptyList()
        val from = future.indexOf(id)
        if (from < 0 || target !in future || id == target) return false
        val without = future.filter { it != id }
        val to = without.indexOf(target) + if (after) 1 else 0
        if (to == from) return true
        return move(id, to - from)
    }

    fun append(item: MediaItem): Boolean {
        if (item.mediaId.isBlank() || item.mediaId in ids()) return false
        val before = ids()
        val order = orderedIds() + item.mediaId
        player.addMediaItem(item)
        if (player.shuffleModeEnabled) setOrder(order)
        check(ids().toSet() == before.toSet() + item.mediaId)
        return true
    }

    fun toggleShuffle(): Boolean {
        val before = ids()
        player.shuffleModeEnabled = !player.shuffleModeEnabled
        if (player.shuffleModeEnabled) startShuffleCycle()
        check(sameQueueMembers(before, ids()))
        return true
    }

    fun addNext(item: MediaItem, priorityIndex: Int = 0): Boolean {
        if (item.mediaId.isBlank() || item.mediaId in ids()) return false
        val order = if (player.shuffleModeEnabled) orderedIds() else null
        val current = player.currentMediaItem?.mediaId
        val index = priorityIndex.coerceIn(0, priority.size)
        priority.add(index, item.mediaId)
        player.addMediaItem(
            (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount),
            item,
        )
        if (order != null) setOrder(priorityNext(order + item.mediaId, current, priority))
        else if (index > 0) keepPriorityNext()
        return true
    }
}
