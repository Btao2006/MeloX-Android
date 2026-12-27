package com.lladlam.melox.ui.player

// Section titles and history also occupy lazy slots. Neither slot indices nor media IDs
// identify a queue occurrence (the same track can legitimately be queued twice).
internal val MeloXQueueEntry.rowKey: String get() = "upcoming-$entryId"

internal data class QueueMove(val from: Int, val to: Int) {
    fun applyTo(queue: List<MeloXQueueEntry>): List<MeloXQueueEntry> {
        val result = queue.toMutableList()
        result.add(to, result.removeAt(from))
        for (index in minOf(from, to)..maxOf(from, to)) {
            result[index] = result[index].copy(index = index)
        }
        return result
    }
}

internal fun resolveQueueMove(
    queue: List<MeloXQueueEntry>,
    currentIndex: Int,
    fromKey: Any,
    toKey: Any,
): QueueMove? {
    if (currentIndex !in queue.indices || fromKey == toKey) return null
    fun indexOf(key: Any): Int {
        if (key !is String || !key.startsWith("upcoming-")) return -1
        val id = key.removePrefix("upcoming-")
        return queue.indexOfFirst { it.entryId == id }
    }
    val from = indexOf(fromKey)
    val to = indexOf(toKey)
    if (from <= currentIndex || to <= currentIndex) return null
    // Manual entries play first. Crossing a section would change playback order invisibly.
    if (queue[from].origin != queue[to].origin) return null
    return QueueMove(from, to)
}
