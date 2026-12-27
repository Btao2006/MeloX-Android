package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import org.junit.Assert.*
import org.junit.Test

class SpotifyLibraryPageTest {
    private val playlist = MusicPlaylistSummary(
        id = MusicResourceId(MusicSource.Spotify, "X".repeat(22)),
        title = "Ordinary playlist",
        creatorId = "fixture-owner",
        isEditable = true,
    )

    @Test fun exactNativeEndDoesNotAdvertiseAnEmptyNextPage() {
        val native = MusicPage(listOf(playlist), page = 1, pageSize = 1, total = 1L)
        val linked = native.copy(hasMore = false)
        val display = spotifyLibraryWithLikedSongs(native)
        assertEquals(spotifyLibraryWithLikedSongs(linked), display)
        assertEquals(2L, display.total)
        assertEquals(1, display.pageSize)
        assertFalse(display.hasMore)
        assertEquals(playlist, display.items.last())
        val liked = display.items.first()
        assertEquals(MusicResourceId(MusicSource.Spotify, "liked-songs"), liked.id)
        assertEquals(false, liked.isEditable)
        assertNull(liked.creatorId)
    }

    @Test fun likedSongsDetailAndLibraryUseTheSameReadOnlySummary() {
        val detailSummary = spotifyLikedSongsPlaylist()
        val page = MusicPage(listOf(playlist), page = 1, pageSize = 30, total = 1L)
        val row = spotifyLibraryWithLikedSongs(page).items.first()
        assertEquals(detailSummary, row)
        assertEquals(MusicResourceId(MusicSource.Spotify, "liked-songs"), row.id)
        assertEquals("Liked songs", row.title)
        assertEquals(false, row.isEditable)
        assertNull(row.creatorId)
    }

    @Test fun aFullFinalContinuationKeepsItsWindowAndDoesNotRepeatTheVirtualRow() {
        val input = MusicPage(listOf(playlist), page = 2, pageSize = 1, total = 2L)
        val display = spotifyLibraryWithLikedSongs(input)
        assertEquals(input.copy(total = 3L), display)
        assertFalse(display.hasMore)
    }

    @Test fun preservesUnknownTotalsAndTheSourceContinuationEvenForAnEmptyPage() {
        val input = MusicPage<MusicPlaylistSummary>(emptyList(), page = 1, pageSize = 30, hasMore = true)
        val display = spotifyLibraryWithLikedSongs(input)
        assertTrue(display.hasMore)
        assertNull(display.total)
        assertEquals("liked-songs", display.items.single().id.value)
        val empty = spotifyLibraryWithLikedSongs(input.copy(total = 0L, hasMore = false))
        assertEquals(1L, empty.total)
        assertFalse(empty.hasMore)
    }
}
