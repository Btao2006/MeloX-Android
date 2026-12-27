package com.lladlam.melox.core.provider.qishui

import org.junit.Assert.*
import org.junit.Test

class QishuiPcPlaylistWindowTest {
    @Test fun positionsCountAcrossShortPagesAndDoNotAssumeFixedOffsets() {
        val ledger = QishuiPcPlaylistWindow<String>()
        val first = ledger.begin("library", 1)
        assertEquals("", first.cursor)
        assertTrue(ledger.finish("library", first, 3, "cursor-2", true))
        val second = ledger.begin("library", 2)
        assertEquals(3L, second.consumed)
        assertEquals("cursor-2", second.cursor)
        assertTrue(ledger.finish("library", second, 1, "cursor-3", true))
        assertEquals(4L, ledger.begin("library", 3).consumed)
    }

    @Test fun refreshSuppressesLateOldResponsesAndSubsequentReplay() {
        val ledger = QishuiPcPlaylistWindow<String>()
        val old = ledger.begin("library", 1)
        val refreshed = ledger.begin("library", 1)
        assertThrows(IllegalStateException::class.java) { ledger.finish("library", old, 2, "old", true) }
        assertTrue(ledger.finish("library", refreshed, 2, "new", true))
        assertEquals("new", ledger.begin("library", 2).cursor)
    }

    @Test fun repeatedCursorInvalidatesSequenceAndCannotBeReused() {
        val ledger = QishuiPcPlaylistWindow<String>()
        val first = ledger.begin("library", 1)
        ledger.finish("library", first, 2, "cursor", true)
        val second = ledger.begin("library", 2)
        assertThrows(IllegalStateException::class.java) { ledger.finish("library", second, 1, "cursor", true) }
        assertThrows(IllegalStateException::class.java) { ledger.begin("library", 2) }
    }

    @Test fun differentAccountOrPlaylistCannotReadAnExistingCursor() {
        val ledger = QishuiPcPlaylistWindow<Pair<String, String>>()
        val key = "A" to "playlist"
        ledger.finish(key, ledger.begin(key, 1), 2, "cursor", true)
        assertThrows(IllegalStateException::class.java) { ledger.begin("B" to "playlist", 2) }
        assertThrows(IllegalStateException::class.java) { ledger.begin("A" to "other", 2) }
    }
}
