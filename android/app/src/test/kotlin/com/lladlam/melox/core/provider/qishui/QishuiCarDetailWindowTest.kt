package com.lladlam.melox.core.provider.qishui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QishuiCarDetailWindowTest {
    private fun more(cursor: String) = JSONObject().put("has_more", true).put("next_cursor", cursor)

    @Test fun cursorCannotBeReusedForAnotherPlaylistOrAfterRefresh() {
        val windows = QishuiCarDetailWindow()
        val first = windows.begin("account:playlist:30", 1)
        assertTrue(windows.finish("account:playlist:30", first, more("opaque-1"), 30, 64))
        assertThrows(IllegalStateException::class.java) { windows.begin("account:other:30", 2) }
        assertThrows(IllegalStateException::class.java) { windows.begin("account:playlist:30", 3) }
        val second = windows.begin("account:playlist:30", 2)
        assertEquals("opaque-1", second.cursor)
        val refreshed = windows.begin("account:playlist:30", 1)
        assertThrows(IllegalStateException::class.java) { windows.finish("account:playlist:30", second, more("opaque-2"), 30, 64) }
        windows.abort("account:playlist:30", second)
        assertTrue(windows.finish("account:playlist:30", refreshed, more("new-start"), 30, 64))
    }

    @Test fun cyclesMissingStatusAndDriftingCountsInvalidatePagination() {
        val windows = QishuiCarDetailWindow()
        val key = "detail"
        fun first(total: Long?): QishuiCarDetailWindow.Request {
            val request = windows.begin(key, 1)
            assertTrue(windows.finish(key, request, more("cursor"), 20, total))
            return windows.begin(key, 2)
        }
        val cycle = first(40)
        assertThrows(IllegalStateException::class.java) { windows.finish(key, cycle, more("cursor"), 20, 40) }
        assertThrows(IllegalStateException::class.java) { windows.begin(key, 2) }
        val drift = first(40)
        assertThrows(IllegalStateException::class.java) {
            windows.finish(key, drift, JSONObject().put("has_more", false), 20, 41)
        }
        val missing = first(null)
        assertThrows(IllegalStateException::class.java) { windows.finish(key, missing, JSONObject(), 20, null) }
        val empty = first(null)
        assertThrows(IllegalStateException::class.java) { windows.finish(key, empty, more("next"), 0, null) }
        val done = first(null)
        assertFalse(windows.finish(key, done, JSONObject().put("has_more", false), 2, null))
        assertThrows(IllegalStateException::class.java) { windows.begin(key, 3) }
    }
}
