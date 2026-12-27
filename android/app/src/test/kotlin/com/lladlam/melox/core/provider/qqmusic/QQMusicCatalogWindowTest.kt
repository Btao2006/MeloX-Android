package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QQMusicCatalogWindowTest {
    @Test fun unalignedWindowKeepsItemsBeyondTheRequestedPage() = runBlocking {
        val catalog = (0 until 98).toList()
        val calls = mutableListOf<Int>()
        val result = qqMusicCatalogWindow(2, 35) { page, size ->
            assertEquals(20, size)
            calls += page
            MusicPage(catalog.drop((page - 1) * size).take(size), page, size, catalog.size.toLong())
        }
        assertEquals(listOf(2, 3, 4), calls)
        assertEquals(catalog.subList(35, 70), result.items)
        assertTrue(result.hasMore)
    }

    @Test fun finalUpstreamPageMayHaveExtraItemsBeyondTheRequestedWindow() = runBlocking {
        val catalog = (0 until 38).toList()
        suspend fun fetch(page: Int, size: Int) =
            MusicPage(catalog.drop((page - 1) * size).take(size), page, size, catalog.size.toLong())
        assertTrue(qqMusicCatalogWindow(1, 35, ::fetch).hasMore)
        val last = qqMusicCatalogWindow(2, 35, ::fetch)
        assertEquals(listOf(35, 36, 37), last.items)
        assertFalse(last.hasMore)
    }

    @Test fun mismatchedUpstreamCoordinatesCannotPopulateAnotherLegacyPage() {
        fun mustReject(f: (Int, Int) -> MusicPage<Int>) {
            org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                runBlocking { qqMusicCatalogWindow(2, 35) { page, size -> f(page, size) } }
            }
        }
        mustReject { page, size -> MusicPage(List(size) { it }, page - 1, size) }
        mustReject { page, size -> MusicPage(List(size) { it }, page, size + 1) }
        mustReject { page, size -> MusicPage(List(size + 1) { it }, page, size) }
    }

    @Test fun aLostContinuationIsNotReturnedAsAShortCompletePage() {
        org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            runBlocking {
                qqMusicCatalogWindow(1, 35) { page, size ->
                    MusicPage(List(if (page == 1) size else 1) { it }, page, size, 80, page == 1)
                }
            }
        }
    }
}
