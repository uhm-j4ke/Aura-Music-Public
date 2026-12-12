package dev.aura.music.playback

import dev.aura.music.QueueEntry

/** Queue membership comes from the full controller playlist, never composed/visible rows. */
fun upcomingInOrder(
    queue: List<QueueEntry>,
    currentId: String?,
    repeatAll: Boolean,
): List<QueueEntry> {
    val index = queue.indexOfFirst { it.id == currentId }
    if (index < 0) return queue
    return queue.drop(index + 1) + if (repeatAll) queue.take(index) else emptyList()
}

fun sameQueueMembers(before: List<String>, after: List<String>): Boolean =
    before.groupingBy { it }.eachCount() == after.groupingBy { it }.eachCount()

/** Resolve a move in displayed upcoming order to one stable physical playlist operation. */
fun queueMoveTarget(
    ids: List<String>,
    current: String?,
    repeatAll: Boolean,
    id: String,
    delta: Int,
): Int? {
    val active = ids.indexOf(current)
    val future =
        if (active < 0) ids
        else ids.drop(active + 1) + (if (repeatAll) ids.take(active) else emptyList())
    val index = future.indexOf(id)
    if (index < 0 || id == current) return null
    val destination = (index + delta).coerceIn(0, future.lastIndex)
    if (destination == index) return null
    val from = ids.indexOf(id)
    val to = ids.indexOf(future[destination])
    return when {
        destination > index && from > to -> to + 1
        destination < index && from < to -> to - 1
        else -> to
    }
}
