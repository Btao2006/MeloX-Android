package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import org.junit.Assert.*
import org.junit.Test

class UnifiedFavoritesBridgeTest {
    @Test fun onlyTheHostCollectionCanUseTheExistingUnifiedFavoritesIdentity() {
        val id = MeloXUnifiedFavorites.PlaylistId
        val original = MusicPlaylistSummary(MusicResourceId(MusicSource.Local, id), "Liked", trackCount = 3)
        val row = MeloXLegacyUiBridge.unifiedFavorites(original)
        assertEquals(MeloXUnifiedFavorites.LegacyPlaylistId, row.id)
        assertEquals(original, row.providerPlaylist)
        assertTrue(row.isMeloXLocal)
        assertEquals(3, row.trackCount)
        val other = original.copy(id = MusicResourceId(requireNotNull(SourceId.parse("plugin:org.example.music")), id))
        assertThrows(IllegalArgumentException::class.java) { MeloXLegacyUiBridge.unifiedFavorites(other) }
    }
}
