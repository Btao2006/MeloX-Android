package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class YouTubeHomeShelvesTest {
    private val id = MusicResourceId(MusicSource.YouTubeMusic, "catalog-id")
    private val playlist = MusicPlaylistSummary(id, "list")
    private val ranking = MusicRankingSummary(id, "chart")
    private fun unexpected(): Nothing = throw AssertionError("unrequested lookup")

    @Test fun playlistsOnlyDoNotQueryCharts() = runBlocking {
        val actual = readYouTubeHomeShelves(1, 0, 0, { null },
            { MusicHomeFeed(listOf(playlist, playlist), listOf(MusicTrack(id, "skip", emptyList()))) }, ::unexpected)
        assertEquals(MusicHomeFeed(recommendedPlaylists = listOf(playlist)), actual)
    }

    @Test fun chartsOnlyDoNotQueryHomeAndZeroLimitsMakeNoCalls() = runBlocking {
        assertEquals(MusicHomeFeed(rankings = listOf(ranking)),
            readYouTubeHomeShelves(0, 0, 1, { null }, ::unexpected, { listOf(ranking, ranking) }))
        assertEquals(MusicHomeFeed(), readYouTubeHomeShelves(0, 0, 0, ::unexpected, ::unexpected, ::unexpected))
    }

    @Test fun reviewedFeedNeverFallsThroughToEitherNativeShelf() = runBlocking {
        val reviewed = MusicHomeFeed(listOf(playlist))
        assertSame(reviewed, readYouTubeHomeShelves(1, 0, 0, { reviewed }, ::unexpected, ::unexpected))
    }

    @Test fun cancellationDuringTheOptionalChartReadStillCancelsTheRequest() {
        assertThrows(CancellationException::class.java) { runBlocking {
            readYouTubeHomeShelves(0, 0, 1, { null }, ::unexpected, { throw CancellationException("cancel") })
        } }
    }
}
