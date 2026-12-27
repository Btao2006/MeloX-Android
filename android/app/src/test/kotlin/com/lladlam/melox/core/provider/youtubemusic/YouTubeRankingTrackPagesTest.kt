package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeRankingTrackPagesTest {
    private fun song(id: String) = MusicTrack(MusicResourceId(MusicSource.YouTubeMusic, id), id, emptyList())

    @Test fun changedScopeDuringProjectionDoesNotPublishOrFillCache() = runBlocking {
        val pager = YouTubeRankingTrackPages()
        val stale = IllegalStateException("changed")
        var current = true
        val verify = { if (!current) throw stale }
        val catalog = LegacyYouTubeChartCatalog {
            listOf(YouTubeChartShelf("Top", sequence {
                current = false
                yield(song("old"))
                yield(song("old tail"))
            }))
        }
        val failure = runCatching {
            pager.page("old", 1, 1, verify) { catalog.tracks("Top", verify) }
        }.exceptionOrNull()
        org.junit.Assert.assertSame(stale, failure)
        current = true
        val next = pager.page("old", 2, 1, verify) { listOf(song("fresh"), song("fresh tail")) }
        assertEquals(listOf(song("fresh tail")), next.items)
    }

    @Test fun cachedContinuationChecksScopeAfterWaitingForPager() = runBlocking {
        val pager = YouTubeRankingTrackPages()
        pager.page("old", 1, 1, {}) { listOf(song("a"), song("b")) }
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val blocker = async {
            pager.page("other", 1, 1, {}) { entered.complete(Unit); release.await(); listOf(song("c")) }
        }
        entered.await()
        val stale = IllegalStateException("changed")
        var current = true
        val result = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            runCatching { pager.page("old", 2, 1, { if (!current) throw stale }) { error("unexpected reload") } }
        }
        current = false
        release.complete(Unit)
        blocker.await()
        org.junit.Assert.assertSame(stale, result.await().exceptionOrNull())
    }

    @Test fun firstPageAdvertisesTheTailAndDoesNotLoseRepeatedPositions() = runBlocking {
        val pager = YouTubeRankingTrackPages()
        val rows = listOf(song("one"), song("two"), song("one"))
        val first = pager.page("chart", 1, 2, {}) { rows }
        assertEquals(rows.take(2), first.items)
        assertTrue(first.hasMore)
        val last = pager.page("chart", 2, 2, {}) { error("chart was fetched twice") }
        assertEquals(rows.drop(2), last.items)
        assertEquals(3L, last.total)
        assertFalse(last.hasMore)
    }

    @Test fun aNewRegionOrChartDoesNotReadAnotherChartsSnapshot() = runBlocking {
        val pager = YouTubeRankingTrackPages()
        pager.page("old", 1, 1, {}) { listOf(song("a"), song("b")) }
        val next = pager.page("new", 2, 1, {}) { listOf(song("c"), song("d")) }
        assertEquals(listOf(song("d")), next.items)
        assertFalse(next.hasMore)
    }
}
