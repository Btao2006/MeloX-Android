package com.lladlam.melox.core.provider.qqmusic

import org.junit.Assert.*
import org.junit.Test

class QQMusicLibraryPageTest {
    @Test fun switchingToNativeForAnUnalignedWidePageKeepsTheSameOffset() {
        val rows = (0 until 175).map { "playlist-$it" }
        val second = qqMusicLibraryPage(2, 73, rows.size, rows.size.toLong(), rows::get)
        assertEquals(rows.subList(73, 146), second.items)
        assertEquals(2, second.page)
        assertEquals(73, second.pageSize)
        assertTrue(second.hasMore)
        val last = qqMusicLibraryPage(3, 73, rows.size, rows.size.toLong(), rows::get)
        assertEquals(rows.drop(146), last.items)
        assertFalse(last.hasMore)
    }

    @Test fun emptyAndOutOfRangeReadsReturnTheRequestedWindowWithoutLookingAtAnotherRow() {
        val empty = qqMusicLibraryPage(3, 100, 0, 0) { error("no rows") }
        assertEquals(3, empty.page)
        assertEquals(100, empty.pageSize)
        assertFalse(empty.hasMore)
        val pastEnd = qqMusicLibraryPage(Int.MAX_VALUE, 200, 1, 1) { error("past end") }
        assertTrue(pastEnd.items.isEmpty())
        assertFalse(pastEnd.hasMore)
    }
}
