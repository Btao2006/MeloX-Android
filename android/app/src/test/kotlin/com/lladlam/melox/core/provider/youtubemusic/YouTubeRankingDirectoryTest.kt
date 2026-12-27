package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicRankingSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeRankingDirectoryTest {
    private fun chart(title: String) = MusicRankingSummary(MusicResourceId(MusicSource.YouTubeMusic, title), title)

    @Test fun reviewedListIsAuthoritativeEvenWhenEmpty() = runBlocking {
        val plugin = MusicPage<MusicRankingSummary>(emptyList(), 1, 2, 0L)
        assertSame(plugin, YouTubeRankingDirectory().page("guest", 1, 2, { plugin }, { error("native lookup") }))
    }

    @Test fun pagesUseOneSnapshotAndStableTitlesRatherThanReopeningHome() = runBlocking {
        val directory = YouTubeRankingDirectory()
        val charts = listOf(chart("本周 Top 100"), chart("Trending"), chart("Rock"))
        var calls = 0
        suspend fun page(index: Int) = directory.page("en-US", index, 2, { null }, { calls++; charts })
        assertEquals(charts.take(2), page(1).also { assertTrue(it.hasMore) }.items)
        assertEquals(charts.drop(2), page(2).also { assertFalse(it.hasMore); assertEquals(3L, it.total) }.items)
        assertEquals(1, calls)
    }

    @Test fun changedCatalogScopeDoesNotReuseTheOldRows() = runBlocking {
        val directory = YouTubeRankingDirectory()
        directory.page("old", 1, 1, { null }, { listOf(chart("Old A"), chart("Old B")) })
        val rows = directory.page("new", 2, 1, { null }, { listOf(chart("New A"), chart("New B")) })
        assertEquals(listOf(chart("New B")), rows.items)
    }
}
