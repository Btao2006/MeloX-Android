package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.provider.CatalogDetailSlice
import com.lladlam.melox.core.music.provider.completeCatalogDetail
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class YouTubeCompleteCatalogDetailTest {
    @Test fun keepsTheDetailHeaderAndDuplicateTrackPositions() = runBlocking {
        val detail = completeCatalogDetail(width = 2) { page, _ ->
            if (page == 1) CatalogDetailSlice("full album title", listOf(3, 2), 3, true)
            else CatalogDetailSlice("later page title", listOf(3), 3, false)
        }
        assertEquals("full album title", detail.summary)
        assertEquals(listOf(3, 2, 3), detail.items)
    }

    @Test fun doesNotPublishAnIncompleteOrChangingAlbum() {
        for (tail in listOf(CatalogDetailSlice("album", emptyList<Int>(), 3L, false), CatalogDetailSlice("album", listOf(1), 4L, false))) {
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { completeCatalogDetail(width = 2) { page, _ ->
                    if (page == 1) CatalogDetailSlice("album", listOf(1, 2), 3L, true) else tail
                } }
            }
        }
    }

    @Test fun acceptsCompleteArtistPagesWhenTheServiceDoesNotPublishATotal() = runBlocking {
        val result = completeCatalogDetail(width = 2) { page, _ ->
            if (page == 1) CatalogDetailSlice("artist", listOf("a", "b"), null, true)
            else CatalogDetailSlice("artist", listOf("c"), null, false)
        }
        assertEquals(listOf("a", "b", "c"), result.items)
    }

    @Test fun shortContinuationAndBudgetExhaustionNeverBecomeAnApparentSuccess() {
        assertThrows(IllegalArgumentException::class.java) { runBlocking {
            completeCatalogDetail(width = 2) { _, _ -> CatalogDetailSlice("artist", listOf(1), null, true) }
        } }
        assertThrows(IllegalStateException::class.java) { runBlocking {
            completeCatalogDetail(width = 1, maxPages = 2) { _, _ -> CatalogDetailSlice("artist", listOf(1), null, true) }
        } }
    }
}
