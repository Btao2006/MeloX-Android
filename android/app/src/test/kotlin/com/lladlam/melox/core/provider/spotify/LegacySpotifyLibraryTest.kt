package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.model.*
import org.junit.Assert.*
import org.junit.Test

class LegacySpotifyLibraryTest {
    private val key = "a".repeat(22)
    @Test fun likedSongsDoNotConsumeAServerRowOrInventAnotherPage() {
        val original = MusicPlaylistSummary(MusicResourceId(LegacySpotifyLibrary.library.source, key), "Playlist")
        val page = MusicPage(listOf(original), 1, 1, 1L, false)
        val mapped = LegacySpotifyLibrary.legacyPage(page)
        assertEquals(listOf("liked-songs", key), mapped.items.map { it.id.value })
        assertTrue(mapped.items.all { it.id.sourceId.builtIn == MusicSource.Spotify })
        assertFalse(mapped.hasMore)
        assertEquals(2L, mapped.total)
        assertEquals(1, LegacySpotifyLibrary.legacyPage(page.copy(page = 2)).items.size)
    }

    @Test fun onlyExplicitlyEditableSpotifyIdsAreMapped() {
        val original = MusicPlaylistSummary(MusicResourceId(MusicSource.Spotify, key), "Playlist", isEditable = true)
        assertEquals(LegacySpotifyLibrary.edits.source, LegacySpotifyLibrary.target(original)?.id?.sourceId)
        assertNull(LegacySpotifyLibrary.target(original.copy(isEditable = null)))
        assertNull(LegacySpotifyLibrary.target(original.copy(isEditable = false)))
        assertNull(LegacySpotifyLibrary.target(original.copy(id = MusicResourceId(MusicSource.Spotify, "liked-songs"))))
        assertNull(LegacySpotifyLibrary.target(original.copy(id = MusicResourceId(MusicSource.Local, key))))
        assertFalse(LegacySpotifyLibrary.edits.isTrusted(LegacySpotifySearch.CATALOG_DIGEST))
    }
}
