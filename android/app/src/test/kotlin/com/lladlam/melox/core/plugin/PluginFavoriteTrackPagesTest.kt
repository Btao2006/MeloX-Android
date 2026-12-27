package com.lladlam.melox.core.plugin

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PluginFavoriteTrackPagesTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.example.fixture"))

    @Test fun fullSnapshotKeepsProviderIdentityAndStripsAllCoverUrls() = runBlocking {
        val requested = mutableListOf<Pair<Int, Int>>()
        val tracks = collectPluginFavoriteTracks(source, { true }) { page, size ->
            requested += page to size
            MusicPage(if (page == 1) (1..100).map(::track) else listOf(track(101), track(102)), page, size, 102)
        }
        assertEquals(listOf(1 to 100, 2 to 100), requested)
        assertEquals((1..102).map { MusicResourceId(source, "$it") }, tracks.map { it.id })
        assertTrue(tracks.all { it.artworkUrl == null && it.album?.artworkUrl == null })
    }

    @Test fun emptyIsSuccessButShortContinuationsWrongPagesAndDuplicateIdsAreRejected() = runBlocking {
        assertTrue(collectPluginFavoriteTracks(source, { true }) { page, size ->
            MusicPage(emptyList(), page, size, 0)
        }.isEmpty())
        for (invalid in listOf(
            MusicPage(listOf(track(1)), 1, 100, 2, true),
            MusicPage(listOf(track(1)), 2, 100, 1, false),
            MusicPage(listOf(track(1), track(1)), 1, 100, 2, false),
            MusicPage(listOf(track(1).copy(id = MusicResourceId(MusicSource.Jellyfin, "1"))), 1, 100, 1, false),
        )) {
            assertTrue(runCatching { collectPluginFavoriteTracks(source, { true }) { _, _ -> invalid } }
                .exceptionOrNull() is IllegalArgumentException)
        }
    }

    @Test fun revokedSessionAndCancellationNeverPublishAPrefix() = runBlocking {
        var current = true
        var calls = 0
        var cancelled = false
        val result = runCatching {
            collectPluginFavoriteTracks(source, { current }) { page, size ->
                calls++
                if (page == 1) MusicPage((1..100).map(::track), page, size, 101)
                else MusicPage(listOf(track(101)), page, size, 101).also { current = false }
            }
        }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertEquals(2, calls)
        val stopped = CancellationException("fixture cancellation")
        val failure = runCatching { collectPluginFavoriteTracks(source, { true }) { _, _ ->
            cancelled = true
            throw stopped
        } }.exceptionOrNull()
        assertTrue(cancelled)
        assertSame(stopped, failure)
    }

    private fun track(id: Int) = MusicTrack(
        MusicResourceId(source, "$id"), "Test", emptyList(),
        album = MusicAlbumRef(name = "Album", artworkUrl = "https://fixture.invalid/album"), artworkUrl = "https://fixture.invalid/track",
    )
}
