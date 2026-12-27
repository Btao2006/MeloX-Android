package com.lladlam.melox.playback

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import org.junit.Assert.*
import org.junit.Test

class OfflineAutoMixSourceTest {
    private val local = requireNotNull(SourceId.parse("plugin:org.melox.local"))
    private val network = requireNotNull(SourceId.parse("plugin:org.example.remote"))
    private fun provider(id: SourceId, indexed: Boolean) = object : MusicProvider {
        override val sourceId = id
        override val displayName = id.value
        override val capabilities = if (indexed) setOf(MusicCapability.IndexedLocalLibrary) else emptySet()
    }

    @Test fun availableOfflineAudioDoesNotNeedAnInstalledSource() {
        assertTrue(canAttemptOfflineAutoMix(true, { error("No identity needed") }, { error("No lookup needed") }))
    }

    @Test fun legacyLocalHintDoesNotConstructTheBuiltInProvider() {
        val neverLookup: (SourceId) -> MusicProvider? = { error("Built-in identities do not need a lookup") }
        assertTrue(canAttemptOfflineAutoMix(false, { SourceId.fromBuiltIn(MusicSource.Local) }, neverLookup))
        assertFalse(canAttemptOfflineAutoMix(false, { SourceId.fromBuiltIn(MusicSource.Jellyfin) }, neverLookup))
        assertFalse(canAttemptOfflineAutoMix(false, { null }, neverLookup))
    }

    @Test fun onlyAnEnabledMatchingIndexedPluginCanPrepareOffline() {
        val registry = MusicProviderRegistry(emptyList(), factories = mapOf(MusicSource.Local to {
            error("Plugin identities cannot initialize the legacy LocalProvider")
        }))
        registry.registerDynamic(provider(local, indexed = true))
        registry.registerDynamic(provider(network, indexed = false))
        assertTrue(canAttemptOfflineAutoMix(false, { local }, registry::get))
        assertFalse(canAttemptOfflineAutoMix(false, { network }, registry::get))
        registry.setDynamicEnabled(local, false)
        assertFalse(canAttemptOfflineAutoMix(false, { local }, registry::get))
        registry.unregisterDynamic(local)
        assertFalse(canAttemptOfflineAutoMix(false, { local }, registry::get))
        registry.registerDynamic(provider(local, indexed = true))
        assertTrue(canAttemptOfflineAutoMix(false, { local }, registry::get))
    }

    @Test fun anotherIndexedSourceCannotSubstituteForTheTrackSource() {
        assertFalse(canAttemptOfflineAutoMix(false, { local }, { provider(network, indexed = true) }))
    }
}
