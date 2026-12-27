package com.lladlam.melox.ui.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 对齐 meilox `SearchHistoryTest`：去重头插 / 空白忽略 / 上限 20 / 坏 JSON 容错。 */
class SearchHistoryStoreTest {
    @Test
    fun updated_dedupsCaseInsensitivelyAndMovesToFront() {
        assertEquals(listOf("Mei", "Song"), updatedSearchHistory(listOf("Song", "mei"), " Mei "))
    }

    @Test
    fun updated_ignoresBlankQuery() {
        assertEquals(listOf("Song"), updatedSearchHistory(listOf("Song"), "  "))
    }

    @Test
    fun updated_capsAtTwenty() {
        val history = (1..20).map { "Song$it" }
        val updated = updatedSearchHistory(history, "New")
        assertEquals(20, updated.size)
        assertEquals("New", updated.first())
        assertEquals("Song19", updated.last())
    }

    @Test
    fun decode_handlesBrokenAndMixedArrays() {
        assertTrue(decodeSearchHistory(null).isEmpty())
        assertTrue(decodeSearchHistory("{broken").isEmpty())
        assertEquals(
            listOf("Mei", "Song"),
            decodeSearchHistory("""[" Mei ",42,"mei","","Song"]"""),
        )
    }

    @Test
    fun encodeDecode_roundTrip() {
        val history = listOf("周杰伦", "Taylor Swift", "千年")
        assertEquals(history, decodeSearchHistory(encodeSearchHistory(history)))
    }
}
