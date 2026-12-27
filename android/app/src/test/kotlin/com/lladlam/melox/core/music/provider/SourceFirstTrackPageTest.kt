package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceFirstTrackPageTest {
    private fun provider(
        id: SourceId,
        search: suspend (String, Int, Int) -> MusicPage<MusicTrack>,
    ): MusicProvider = object : MusicProvider, SearchCapability {
        override val sourceId = id
        override val displayName = id.value
        override val capabilities = setOf(MusicCapability.Search)
        override suspend fun searchSongs(query: String, page: Int, pageSize: Int) = search(query, page, pageSize)
    }

    @Test fun sameSourceQueryWindowAndCatalogRowsAreKept() = runBlocking {
        val source = SourceId.fromBuiltIn(MusicSource.Bilibili)
        val a = MusicTrack(MusicResourceId(source, "BV0000000001:3"), "a", emptyList())
        val b = MusicTrack(MusicResourceId(source, "BV0000000001:7"), "b", emptyList())
        val rows = listOf(b, a, a)
        val registry = MusicProviderRegistry(
            listOf(provider(source) { query, page, size ->
                assertEquals(" title artist ", query)
                assertEquals(1, page)
                assertEquals(20, size)
                MusicPage(rows, page, size, 75L)
            }),
            factories = mapOf(MusicSource.Jellyfin to { error("Unselected provider was initialized") }),
        )
        val actual = registry.require(source).searchFirstTrackPage(" title artist ", pageSize = 20)
        assertSame(rows, actual)
        assertTrue(actual.all { it.id.sourceId == source })
    }

    @Test fun providerWithoutSearchDoesNotProduceCandidates() = runBlocking {
        val selected = object : MusicProvider {
            override val source = MusicSource.Bilibili
            override val displayName = source.displayName
            override val capabilities = emptySet<MusicCapability>()
        }
        assertTrue(selected.searchFirstTrackPage("query", pageSize = 20).isEmpty())
    }

    @Test fun failuresRemainAvailableToTheCallingRetryPolicy() = runBlocking {
        val original = IllegalStateException("catalog unavailable")
        val selected = provider(SourceId.fromBuiltIn(MusicSource.Bilibili)) { _, _, _ -> throw original }
        val failure = runCatching { selected.searchFirstTrackPage("query", pageSize = 20) }.exceptionOrNull()
        assertSame(original, failure)
    }
}
