package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class IndexedLocalTracksTest {
    private val local = SourceId.fromBuiltIn(MusicSource.Local)
    private val optional = requireNotNull(SourceId.parse("plugin:org.melox.local"))
    private fun provider(id: SourceId, indexed: Boolean = true, fetch: () -> MusicTrack) =
        object : MusicProvider, SearchCapability {
            override val sourceId = id
            override val displayName = id.value
            override val capabilities = if (indexed) setOf(MusicCapability.IndexedLocalLibrary, MusicCapability.Search)
                else setOf(MusicCapability.Search)
            override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> {
                assertEquals("", query)
                return MusicPage(listOf(fetch()), page, pageSize)
            }
        }
    private fun track(id: SourceId) = MusicTrack(MusicResourceId(id, "retained-file-key"), "Indexed track", emptyList())

    @Test fun disabledAndUnregisteredPluginRequestsDoNotUseLegacyIndex() = runBlocking {
        var legacyCreations = 0
        var legacyReads = 0
        val plugin = provider(optional) { track(optional) }
        val registry = MusicProviderRegistry(emptyList(), factories = mapOf(MusicSource.Local to {
            legacyCreations++
            provider(local) { legacyReads++; track(local) }
        }))
        registry.registerDynamic(plugin)
        val window = requireNotNull(indexedLocalTracks(registry, optional, 2, 30))
        assertEquals(MusicResourceId(optional, "retained-file-key"), window.items.single().id)
        assertEquals(2, window.page)
        assertEquals(30, window.pageSize)
        registry.setDynamicEnabled(optional, false)
        assertNull(indexedLocalTracks(registry, optional, 1, 30))
        registry.unregisterDynamic(optional)
        assertNull(indexedLocalTracks(registry, optional, 1, 30))
        assertEquals(0, legacyReads)
        registry.registerDynamic(provider(optional) { track(optional) })
        assertEquals(window.items, indexedLocalTracks(registry, optional, 2, 30)?.items)
        assertEquals(0, legacyCreations)
        assertEquals(0, legacyReads)
        assertEquals(listOf(track(local)), indexedLocalTracks(registry, local, 1, 30)?.items)
        assertEquals(1, legacyCreations)
        assertEquals(1, legacyReads)
    }

    @Test fun ordinarySearchProviderIsNotTreatedAsDeviceIndex() = runBlocking {
        val registry = MusicProviderRegistry(emptyList())
        registry.registerDynamic(provider(optional, indexed = false) { error("Blank search was called") })
        assertNull(indexedLocalTracks(registry, optional, 1, 30))
    }

    @Test fun disabledAndReenabledProviderCannotPublishOldResponse() {
        val registry = MusicProviderRegistry(emptyList())
        registry.registerDynamic(provider(optional) {
            registry.setDynamicEnabled(optional, false)
            registry.setDynamicEnabled(optional, true)
            track(optional)
        })
        assertThrows(IllegalStateException::class.java) {
            runBlocking { indexedLocalTracks(registry, optional, 1, 30) }
        }
    }

    @Test fun foreignTracksAreRejectedRatherThanRekeyed() {
        val registry = MusicProviderRegistry(emptyList())
        registry.registerDynamic(provider(optional) { track(local) })
        assertThrows(IllegalStateException::class.java) {
            runBlocking { indexedLocalTracks(registry, optional, 1, 30) }
        }
    }
}
