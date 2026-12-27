package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicPage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class NeteaseSearchPageFallbackTest {
    private data class Song(val id: Int, val artwork: String? = null)

    @Test fun pluginOwnsPagesEvenWithMissingArtworkOrNoRows() = runBlocking {
        for (rows in listOf(listOf(Song(7)), emptyList())) {
            val plugin = MusicPage(rows, page = 2, pageSize = 5, total = 15)
            assertSame(plugin, neteaseSearchPageWithNativeFallback(plugin,
                nativeSearch = { error("unexpected native search") },
                nativeArtwork = { error("unexpected native artwork request") },
            ))
        }
    }

    @Test fun unavailablePluginUsesOriginalNativeRowsAndPagination() = runBlocking {
        val native = MusicPage(listOf(Song(12), Song(7)), page = 3, pageSize = 20, total = 53, hasMore = false)
        val calls = mutableListOf<String>()
        val result = neteaseSearchPageWithNativeFallback(null,
            nativeSearch = { calls += "search"; native },
            nativeArtwork = { rows ->
                calls += "artwork"
                assertSame(native.items, rows)
                rows.map { it.copy(artwork = "cover/${it.id}") }
            },
        )
        assertEquals(listOf("search", "artwork"), calls)
        assertEquals(native.copy(items = listOf(Song(12, "cover/12"), Song(7, "cover/7"))), result)
    }
}
