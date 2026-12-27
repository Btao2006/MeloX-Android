package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicHomeFeed
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyYouTubeChartCatalogTest {
    private fun id(value: String) = MusicResourceId(MusicSource.YouTubeMusic, value)
    private fun track(value: String) = MusicTrack(id(value), value, emptyList(), artworkUrl = "${value}.jpg")

    @Test fun directoryPreservesEqualTitlesAndSkipsEmptyRowsWithoutProjectingTheTail() = runBlocking {
        var reads = 0
        val first = track("first")
        val second = track("second")
        val preview = sequence {
            yield(first)
            yield(first)
            yield(second)
            error("unrequested fourth entry")
        }
        val catalog = LegacyYouTubeChartCatalog {
            reads++
            listOf(YouTubeChartShelf("Empty", emptySequence()), YouTubeChartShelf("Top", preview),
                YouTubeChartShelf("Top", sequenceOf(track("other"))))
        }
        val rows = catalog.summaries()
        assertEquals(1, reads)
        assertEquals(listOf(id("Top"), id("Top")), rows.map { it.id })
        assertEquals(listOf("first.jpg", "other.jpg"), rows.map { it.artworkUrl })
        assertEquals(listOf(first, first, second), rows[0].previewTracks)
        assertEquals(listOf(track("other")), rows[1].previewTracks)
    }

    @Test fun detailChoosesExactFirstTitleEvenWhenDuplicateAndKeepsTrackOrder() = runBlocking {
        val calls = mutableListOf<String>()
        val first = track("first")
        val second = track("second")
        val catalog = LegacyYouTubeChartCatalog {
            calls += "load"
            listOf(YouTubeChartShelf("TOP", sequence { error("title must match exactly") }),
                YouTubeChartShelf("Top", sequence {
                    calls += "project"
                    yield(first)
                    yield(second)
                    yield(first)
                }),
                YouTubeChartShelf("Top", sequence { error("do not fall through to duplicate title") }),
                YouTubeChartShelf("Empty", emptySequence()),
                YouTubeChartShelf("Empty", sequence { error("first matching empty row owns detail") }))
        }
        assertEquals(listOf(first, second, first), catalog.tracks("Top") { calls += "verify" })
        assertEquals(emptyList<MusicTrack>(), catalog.tracks("Empty") { calls += "verify" })
        assertEquals(listOf("load", "verify", "project", "load", "verify"), calls)
    }

    @Test fun scopeFailureDiscardsTheResponseBeforeAnyTrackProjection() = runBlocking {
        val stale = IllegalStateException("YouTube Music 榜单已变更，请刷新")
        var projected = false
        var guards = 0
        val catalog = LegacyYouTubeChartCatalog {
            listOf(YouTubeChartShelf("Top", sequence { projected = true; yield(track("old")) }))
        }
        assertSame(stale, runCatching { catalog.tracks("Top") { guards++; throw stale } }.exceptionOrNull())
        val missing = runCatching { catalog.tracks("missing") { guards++ } }.exceptionOrNull()
        assertTrue(missing is IllegalStateException)
        assertEquals("这个榜单已经不在 YouTube Music 的排行里", missing?.message)
        assertEquals(1, guards)
        assertEquals(false, projected)
    }

    @Test fun chartFailureIsOptionalOnlyForHomeAndCancellationIsNotSwallowed() = runBlocking {
        val offline = IOException("fixture offline")
        val cancel = CancellationException("fixture cancelled")
        val list = MusicPlaylistSummary(id("collection"), "Collection")
        val home = MusicHomeFeed(recommendedPlaylists = listOf(list))
        val catalog = LegacyYouTubeChartCatalog { throw offline }
        assertSame(offline, runCatching { catalog.summaries() }.exceptionOrNull())
        assertSame(offline, runCatching { catalog.tracks("Top") { error("unreachable") } }.exceptionOrNull())
        assertEquals(home, readYouTubeHomeShelves(1, 0, 1, { null }, { home }, catalog::summaries))
        val cancelled = LegacyYouTubeChartCatalog { throw cancel }
        assertSame(cancel, runCatching { readYouTubeHomeShelves(1, 0, 1, { null }, { home }, cancelled::summaries) }
            .exceptionOrNull())
    }
}
