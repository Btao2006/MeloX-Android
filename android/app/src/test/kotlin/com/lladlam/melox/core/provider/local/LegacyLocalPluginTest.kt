package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.lyrics.LyricLine
import com.lladlam.melox.core.lyrics.LyricsDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyLocalPluginTest {
    @org.junit.Test fun currentPublishedPackageCanUseAllOptInLegacyRoutes() {
        val migration = "897ff5fc89fe30d63ebd6b45878c8fd8d6d7be3a6499ff337d05ace601914916"
        val release = "d78fc9b9b4d9fe1a71c9270a1dee36914a7fff64dd0b3e4df2cd6c8e2537f9e6"
        val previous = "9c202f6067cbae34766baece64bf4d91950c28fda4e5139280780a990d0b63e3"
        val routes = listOf(LegacyLocalPlugin.search, LegacyLocalPlugin.favorites,
            LegacyLocalPlugin.playlists, LegacyLocalPlugin.lyrics,
            requireNotNull(com.lladlam.melox.playback.LegacyPluginPlayback.forLegacy(com.lladlam.melox.core.music.model.MusicSource.Local)))
        routes.forEach { route ->
            assertTrue(route.isTrusted(migration))
            assertFalse(route.approved(migration))
            org.junit.Assert.assertTrue(route.isTrusted(release))
            org.junit.Assert.assertTrue(route.isTrusted(previous))
            org.junit.Assert.assertFalse(route.isTrusted("0".repeat(64)))
            org.junit.Assert.assertFalse(route.approved(release))
        }
    }

    private val tracks = List(240) { index ->
        MusicTrack(id = MusicResourceId(LegacyLocalPlugin.search.source, index.toString(16).padStart(64, '0')), title = "Track $index", artists = emptyList())
    }

    private fun fetch(page: Int, size: Int): MusicPage<MusicTrack> =
        MusicPage(tracks.drop((page - 1) * size).take(size), page, size, tracks.size.toLong())

    @Test fun unalignedLegacyWindowUsesPluginPagesInOrder() = runBlocking {
        val calls = mutableListOf<Int>()
        val result = LegacyLocalPlugin.searchPage(2, 73) { page, size ->
            assertEquals(50, size)
            calls += page
            fetch(page, size)
        }
        assertEquals(listOf(2, 3), calls)
        assertEquals(tracks.subList(73, 146).map { it.id }, result.items)
        assertEquals(240L, result.total)
        assertTrue(result.hasMore)
    }

    @Test fun aggregationStopsAtEndAndBeyondEndReturnsEmptyPage() = runBlocking {
        val all = LegacyLocalPlugin.searchPage(1, 1000, ::fetch)
        assertEquals(tracks.map { it.id }, all.items)
        assertFalse(all.hasMore)
        val after = LegacyLocalPlugin.searchPage(3, 200, ::fetch)
        assertTrue(after.items.isEmpty())
        assertEquals(240L, after.total)
        assertFalse(after.hasMore)
    }

    @Test fun cachedLyricsPreserveMetadataAndRejectTruncatedPluginResults() {
        val line = LyricLine(timeMs = 100, text = "example", translation = "translated", adaptTranslation = true)
        val cached = LyricsDocument(listOf(line), pseudoTimingAllowed = true)
        val wire = LyricsDocument(listOf(line.copy(adaptTranslation = false)), pseudoTimingAllowed = false)
        assertEquals(cached, LegacyLocalPlugin.restoreLyricMetadata(wire, cached))
        assertNull(LegacyLocalPlugin.restoreLyricMetadata(wire.copy(lines = emptyList()), cached))
        assertNull(LegacyLocalPlugin.restoreLyricMetadata(wire.copy(lines = listOf(line.copy(translation = null))), cached))
    }

    @Test fun failedReadsFallBackButCancellationPropagates() = runBlocking {
        assertNull(LegacyLocalPlugin.readOrFallback { error("plugin unavailable") })
        val error = runCatching {
            LegacyLocalPlugin.readOrFallback { throw CancellationException() }
        }.exceptionOrNull()
        assertTrue(error is CancellationException)
    }
}
