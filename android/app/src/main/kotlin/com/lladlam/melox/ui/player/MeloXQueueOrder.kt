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

// The layout may still expose the previous occupant of the drop slot. Resolve the
// slot in the latest order, not by that occupant's key (which would undo a move).
internal fun queueDropTarget(
    initial: List<MeloXQueueEntry>,
    latest: List<MeloXQueueEntry>,
    currentIndex: Int,
    key: String,
    slotDelta: Int,
): String? {
    if (currentIndex !in initial.indices || initial.size != latest.size) return null
    val row = initial.firstOrNull { it.rowKey == key } ?: return null
    fun section(queue: List<MeloXQueueEntry>) = queue.asSequence().drop(currentIndex + 1)
        .filter { it.origin == row.origin }.map { it.entryId }.toList()
    val before = section(initial)
    val start = before.indexOf(row.entryId)
    if (start < 0 || start + slotDelta !in before.indices) return null
    val now = if (latest === initial) before else section(latest)
    // A different reorder or queue replacement during a gesture invalidates its slot.
    if (before !== now && (row.entryId !in now || before - row.entryId != now - row.entryId)) return null
    val target = now[start + slotDelta]
    return if (target == row.entryId) null else "upcoming-$target"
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
