package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FavoriteTracksCapabilityTest {
    private val sourceId = requireNotNull(SourceId.parse("plugin:org.example.import-fixture"))
    private val track = MusicTrack(MusicResourceId(sourceId, "track-1"), "Fixture", emptyList())
    private val playlist = MusicPlaylistSummary(MusicResourceId(sourceId, "list-1"), "Liked songs")

    @Test fun aDifferentProviderCanOfferAuthoritativeFavoritesWithoutAPlaylistSurface() = runBlocking {
        val provider = object : MusicProvider, FavoriteTracksCapability {
            override val sourceId = this@FavoriteTracksCapabilityTest.sourceId
            override val displayName = "Fixture"
            override val capabilities = setOf(MusicCapability.Favorites)
            override suspend fun favoriteTracks() = listOf(track)
        }
        assertEquals(listOf(track.id), provider.favoriteTracksForImport().map { it.id })
    }

    @Test fun authoritativeEmptyOrErrorDoesNotGuessFromPlaylistNames() = runBlocking {
        val failure = IOException("fixture failure")
        val provider = object : FixtureLibrary(), FavoriteTracksCapability {
            var fail = false
            override suspend fun favoriteTracks(): List<MusicTrack> {
                if (fail) throw failure
                return emptyList()
            }
        }
        assertEquals(emptyList<MusicTrack>(), provider.favoriteTracksForImport())
        provider.fail = true
        assertSame(failure, runCatching { provider.favoriteTracksForImport() }.exceptionOrNull())
        assertEquals(0, provider.catalogReads)
    }

    @Test fun providersWithoutTheCapabilityKeepTheirLegacyPlaylistFallback() = runBlocking {
        val provider = FixtureLibrary()
        assertEquals(listOf(track), provider.favoriteTracksForImport())
        assertEquals(1, provider.catalogReads)
    }

    private open inner class FixtureLibrary : MusicProvider, UserLibraryCapability, PlaylistCapability {
        override val sourceId = this@FavoriteTracksCapabilityTest.sourceId
        override val displayName = "Fixture"
        override val capabilities = setOf(MusicCapability.Library, MusicCapability.Playlists)
        var catalogReads = 0
        override suspend fun accountSummary(): MusicAccountSummary? = null
        override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> {
            catalogReads++
            return MusicPage(listOf(playlist), page, pageSize, total = 1)
        }
        override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int) =
            MusicPlaylistDetail(playlist, listOf(track), total = 1)
    }
}
