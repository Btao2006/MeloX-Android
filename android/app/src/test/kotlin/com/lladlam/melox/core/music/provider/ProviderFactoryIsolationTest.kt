package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import org.junit.Assert.*
import org.junit.Test

class ProviderFactoryIsolationTest {
    private fun stub(id: SourceId) = object : MusicProvider {
        override val sourceId = id
        override val displayName = id.value
        override val capabilities = emptySet<MusicCapability>()
    }

    @Test fun pluginLookupAndRemovalDoNotInitializeBuiltIns() {
        var created = 0
        val local = SourceId.fromBuiltIn(MusicSource.Local)
        val optional = requireNotNull(SourceId.parse("plugin:org.melox.local"))
        val registry = MusicProviderRegistry(emptyList(), factories = mapOf(MusicSource.Local to {
            created++
            stub(local)
        }))
        val dynamic = stub(optional)
        registry.registerDynamic(dynamic)
        assertSame(dynamic, registry[optional])
        registry.unregisterDynamic(optional)
        assertNull(registry[optional])
        assertNull(registry[MusicSource.Spotify])
        assertEquals(0, created)
        assertSame(registry[local], registry[MusicSource.Local])
        assertEquals(1, created)
    }

    @Test fun compatibilityCandidatesNeverConstructExcludedFactoryOrIncludeDynamicProvider() {
        val local = stub(SourceId.fromBuiltIn(MusicSource.Local))
        val registry = MusicProviderRegistry(emptyList(), factories = linkedMapOf(
            MusicSource.Spotify to { error("Excluded factory initialized") },
            MusicSource.Local to { local },
        ))
        registry.registerDynamic(stub(requireNotNull(SourceId.parse("plugin:org.melox.optional"))))
        assertEquals(listOf(local), registry.compatibilityAlternatives(MusicSource.Spotify))
    }

    @Test fun duplicateRegistrationFailsWithoutConstructingAnyPlatformClient() {
        val one = LegacyProviderRegistration(MusicSource.Local, { error("eager construction") }, { error("eager playback scope") }, { error("eager account read") })
        assertThrows(IllegalArgumentException::class.java) { LegacyProviderCatalog(listOf(one, one)) }
    }

    @Test fun factoriesCannotSubstituteAnotherIdentity() {
        val registry = MusicProviderRegistry(emptyList(), factories = mapOf(MusicSource.Local to {
            stub(SourceId.fromBuiltIn(MusicSource.Spotify))
        }))
        assertThrows(IllegalArgumentException::class.java) { registry.require(MusicSource.Local) }
    }
}
