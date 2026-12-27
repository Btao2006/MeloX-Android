package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.provider.ReviewedMediaSelection
import com.lladlam.melox.core.music.provider.pluginPageWindow
import com.lladlam.melox.core.music.provider.cappedPluginPageWindow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PluginPageWindowTest {
    @Test fun largePagesFollowOriginalOffsetsAndPreserveDuplicates() = runBlocking {
        val requests = ArrayList<Pair<Int, Int>>()
        val page = pluginPageWindow(2, 200) { index, width ->
            requests += index to width
            MusicPage(listOf("same", "item-$index"), index, width, 430L, true)
        }
        assertEquals(listOf(3 to 100, 4 to 100), requests)
        assertEquals(listOf("same", "item-3", "same", "item-4"), page.items)
        assertEquals(2, page.page)
        assertEquals(200, page.pageSize)
        assertTrue(page.hasMore)
    }
    @Test fun stableTotalsAndOpaqueMediaKeysAreMandatory() = runBlocking {
        assertTrue(runCatching { pluginPageWindow(1, 200) { p, n -> MusicPage(listOf(p), p, n, 250L+p, true) } }.isFailure)
        assertEquals(listOf("b", "a"), ReviewedMediaSelection.reorder(listOf("a", "b"), listOf("1", "0")))
        for (keys in listOf(listOf("1", "1"), listOf("0"), listOf("0", "2"), listOf("00", "1"))) {
            assertTrue(runCatching { ReviewedMediaSelection.reorder(listOf("a", "b"), keys) }.isFailure)
        }
    }

    @Test fun qqNonDivisibleOffsetsPreserveRowsAndUnconsumedTail() = runBlocking {
        val source = (0..66).map { if (it == 31 || it == 32) "duplicate" else "row-$it" }
        val requests = mutableListOf<Pair<Int, Int>>()
        suspend fun load(page: Int) = cappedPluginPageWindow(page, 31, 20) { wire, width ->
            requests += wire to width
            MusicPage(source.drop((wire - 1) * width).take(width), wire, width, source.size.toLong(), wire * width < source.size)
        }
        val second = load(2)
        assertEquals(listOf(2 to 20, 3 to 20, 4 to 20), requests)
        assertEquals(source.subList(31, 62), second.items)
        assertTrue(second.hasMore) // upstream's terminal window had five unconsumed rows
        val third = load(3)
        assertEquals(source.drop(62), third.items)
        assertFalse(third.hasMore)
    }

    @Test fun qqWindowRejectsSparseRowsAndTotalDrift() = runBlocking {
        val sparse = runCatching { cappedPluginPageWindow(2, 31, 20) { wire, width ->
            MusicPage(List(19) { it }, wire, width, 67, true)
        } }
        assertEquals("CONFLICT", sparse.exceptionOrNull()?.message)
        val drift = runCatching { cappedPluginPageWindow(2, 31, 20) { wire, width ->
            MusicPage(List(width) { it }, wire, width, 100L + wire, true)
        } }
        assertEquals("CONFLICT", drift.exceptionOrNull()?.message)
    }

    @Test fun lateTotalCannotInvalidateAlreadyReadKuwoRows() = runBlocking {
        val error = runCatching { cappedPluginPageWindow(1, 61, 50) { wire, width ->
            if (wire == 1) MusicPage(List(width) { it }, wire, width, hasMore = true)
            else MusicPage(emptyList(), wire, width, total = 49, hasMore = false)
        } }
        assertEquals("CONFLICT", error.exceptionOrNull()?.message)
    }

}
