package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.TrackAvailability
import com.lladlam.melox.core.music.provider.FavoriteTracksCapability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.music.provider.favoriteTracksForImport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexedLocalFavoriteTracksTest {
    private val source = SourceId.fromBuiltIn(MusicSource.Local)

    private fun track(key: String) = LocalTrackRecord(
        fileKey = key, contentUri = "content://fixtures/$key", displayName = "Display $key",
        title = "Original title", artist = "Original artist", album = "Original album",
        durationMs = 23_000L, mimeType = "audio/flac", sizeBytes = 100L, lastModifiedMs = 11L,
        artworkUri = "content://fixtures/covers/$key", isFavorite = true,
    )

    @Test fun recognizedFieldsAndStableFileIdentityArePreserved() {
        val original = track("local-1").copy(
            recognizedTitle = "Recognized title", recognizedArtist = "Recognized artist",
            recognizedAlbum = "Recognized album", recognizedArtworkUrl = "content://fixtures/recognized/cover",
        )
        val expected = MusicTrack(
            MusicResourceId(source, "local-1"), "Recognized title", listOf(MusicArtistRef(name = "Recognized artist")),
            album = MusicAlbumRef(name = "Recognized album", artworkUrl = "content://fixtures/recognized/cover"),
            artworkUrl = "content://fixtures/recognized/cover", durationMs = 23_000L,
            availability = TrackAvailability.Playable,
            providerMetadata = ProviderTrackMetadata.Local(original.contentUri, original.fileKey),
        )
        assertEquals(listOf(expected), indexedLocalFavoriteTracks(listOf(original)))
        assertEquals(expected, original.toMusicTrack())
    }

    @Test fun theSnapshotFiltersOnlyFavoriteFlagsAndIgnoresFileProbeStatus() {
        val stale = track("stale").copy(title = "", artist = " ", album = "", durationMs = 0L,
            contentUri = "content://fixtures/unmounted")
        val repeat = stale.copy(title = "Second row with same file key")
        val mapped = indexedLocalFavoriteTracks(listOf(track("not-liked").copy(isFavorite = false), stale, repeat))
        assertEquals(listOf(MusicResourceId(source, "stale"), MusicResourceId(source, "stale")), mapped.map { it.id })
        assertEquals(listOf("Display stale", "Second row with same file key"), mapped.map { it.title })
        assertEquals("未知歌手", mapped.first().artists.single().name)
        assertNull(mapped.first().album)
        assertNull(mapped.first().durationMs)
        assertEquals("content://fixtures/covers/stale", mapped.first().artworkUrl)
        assertEquals(ProviderTrackMetadata.Local("content://fixtures/unmounted", "stale"), mapped.first().providerMetadata)
        assertEquals(TrackAvailability.Playable, mapped.first().availability)
    }

    @Test fun importUsesExactLocalSnapshotAndPropagatesCancellation() = runBlocking {
        val cancelled = CancellationException("fixture import cancelled")
        var failure: CancellationException? = null
        val local = object : MusicProvider, FavoriteTracksCapability {
            override val sourceId = this@IndexedLocalFavoriteTracksTest.source
            override val displayName = "Local fixture"
            override val capabilities = setOf(MusicCapability.Favorites)
            override suspend fun favoriteTracks(): List<MusicTrack> {
                failure?.let { throw it }
                return indexedLocalFavoriteTracks(listOf(track("not-liked").copy(isFavorite = false)))
            }
        }
        val registry = MusicProviderRegistry(listOf(local))
        registry.registerDynamic(object : MusicProvider, FavoriteTracksCapability {
            override val sourceId = requireNotNull(SourceId.parse("plugin:org.example.local"))
            override val displayName = "Unselected plugin fixture"
            override val capabilities = emptySet<MusicCapability>()
            override suspend fun favoriteTracks(): List<MusicTrack> = error("Must not read a different source")
        })
        assertSame(local, registry.require(MusicSource.Local))
        assertTrue(registry.require(MusicSource.Local).favoriteTracksForImport().isEmpty())
        failure = cancelled
        assertSame(cancelled, runCatching { registry.require(MusicSource.Local).favoriteTracksForImport() }.exceptionOrNull())
    }
}
