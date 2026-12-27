package com.lladlam.melox.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MeloXQueueOrderTest {
    private val queue = List(8) { i ->
        MeloXQueueEntry(
            index = i, entryId = "row-$i", mediaId = "same-song", title = "", artist = "", artworkUrl = null,
            origin = if (i in 2..3) MeloXQueueOrigin.Manual else MeloXQueueOrigin.Base,
        )
    }

    @Test fun movesTheRequestedOccurrenceAndPreservesTheUntouchedPrefix() {
        val move = resolveQueueMove(queue, 1, queue[4].rowKey, queue[7].rowKey)!!
        assertEquals(QueueMove(4, 7), move)
        val after = move.applyTo(queue)
        assertEquals(listOf(0, 1, 2, 3, 5, 6, 7, 4).map { "row-$it" }, after.map { it.entryId })
        assertEquals(queue.indices.toList(), after.map { it.index })
        assertSame(queue[1], after[1])
        assertSame(queue[3], after[3])
    }

    @Test fun resolvesEachDragStepByKeyAgainstTheLatestOrder() {
        val key = queue[7].rowKey
        val first = resolveQueueMove(queue, 1, key, queue[6].rowKey)!!.applyTo(queue)
        val next = resolveQueueMove(first, 1, key, queue[4].rowKey)!!
        assertEquals(QueueMove(6, 4), next)
        assertEquals(key, next.applyTo(first)[4].rowKey)
    }

    @Test fun manualRowsMoveOnlyInsideManualQueue() {
        assertEquals(QueueMove(3, 2), resolveQueueMove(queue, 1, queue[3].rowKey, queue[2].rowKey))
        assertNull(resolveQueueMove(queue, 1, queue[3].rowKey, queue[4].rowKey))
        assertNull(resolveQueueMove(queue, 1, queue[5].rowKey, queue[2].rowKey))
    }

    @Test fun rejectsHistoryCurrentTitlesStaleAndEmptyTargets() {
        val key = queue[5].rowKey
        for (other in listOf(queue[0].rowKey, queue[1].rowKey, key, "manual-title", "upcoming-removed")) {
            assertNull(resolveQueueMove(queue, 1, key, other))
            assertNull(resolveQueueMove(queue, 1, other, key))
        }
        for (current in listOf(-1, 5, 7, 8)) {
            assertNull(resolveQueueMove(queue, current, key, queue[6].rowKey))
        }
        assertNull(resolveQueueMove(emptyList(), 0, key, queue[6].rowKey))
    }
}
