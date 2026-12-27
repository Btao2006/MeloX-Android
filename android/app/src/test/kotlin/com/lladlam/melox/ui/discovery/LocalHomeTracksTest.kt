package com.lladlam.melox.ui.discovery

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalHomeTracksTest {
    private fun reader(read: (Int, Int) -> List<MusicTrack>) = object : MusicProvider, SearchCapability {
        override val source = MusicSource.Local
        override val displayName = "Local"
        override val capabilities = setOf(MusicCapability.IndexedLocalLibrary, MusicCapability.Search)
        override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> {
            assertTrue(query.isEmpty())
            return MusicPage(read(page, pageSize), page, pageSize)
        }
    }

    @Test fun missingLocalFactoryDoesNotProbeOtherSources() = runBlocking {
        val registry = MusicProviderRegistry(emptyList(), factories = mapOf(MusicSource.Jellyfin to {
            error("Unrelated provider was initialized")
        }))
        assertTrue(localHomeTracks(registry).isEmpty())
    }

    @Test fun usesTheRegisteredLocalSourceAndExistingHomeWindow() = runBlocking {
        val old = MusicTrack(MusicResourceId(MusicSource.Local, "old-key"), "Title", emptyList())
        val local = reader { page, size -> assertEquals(1, page); assertEquals(1000, size); listOf(old) }
        assertEquals(listOf(old), localHomeTracks(MusicProviderRegistry(listOf(local))))
    }

    @Test fun doesNotLabelForeignTracksAsLocal() = runBlocking {
        val wrong = MusicTrack(MusicResourceId(MusicSource.Jellyfin, "old-key"), "Title", emptyList())
        assertTrue(localHomeTracks(MusicProviderRegistry(listOf(reader { _, _ -> listOf(wrong) }))).isEmpty())
    }

    @Test fun cancellationIsNotAnEmptyLibrary() {
        assertThrows(CancellationException::class.java) {
            runBlocking { localHomeTracks(MusicProviderRegistry(listOf(reader { _, _ -> throw CancellationException() }))) }
        }
    }
}
