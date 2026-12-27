package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.account.InMemorySharedPreferences
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import org.junit.Assert.*
import org.junit.Test

class UnifiedSourcePreferencesTest {
    private val native = SourceId.fromBuiltIn(MusicSource.QQMusic)
    private val plugin = requireNotNull(SourceId.parse("plugin:org.example.music"))
    private val sibling = requireNotNull(SourceId.parse("plugin:org.example.other"))
    private fun prefs(current: SourceId = plugin) = InMemorySharedPreferences().apply {
        edit().putString("selected_source", native.value).putString("selected_source_id", current.value).apply()
    }
    private fun scope(p: InMemorySharedPreferences) = MusicProviderSelectionStore.unifiedPreferences(p)

    @Test fun firstEnablePinsActivePluginNotStaleNativeAndDoesNotEnableFallback() {
        val p = prefs()
        val s = scope(p)
        assertFalse(s.enabled())
        assertEquals(setOf(plugin), s.sourceIds())
        assertFalse(p.contains("unified_sources"))
        s.setEnabled(true)
        assertTrue(s.enabled())
        assertEquals(emptySet<String>(), p.getStringSet("unified_sources", null))
        assertEquals(setOf(plugin.value), p.getStringSet("unified_plugin_sources", null))
        assertFalse(s.automaticFallbackEnabled())
        p.edit().putString("selected_source_id", sibling.value).apply()
        assertEquals(setOf(plugin), scope(p).sourceIds())
    }

    @Test fun nativeAndLegacyOnlyInstallsKeepTheirSingleVisibleDefault() {
        val p = prefs(native)
        p.edit().remove("selected_source_id").apply()
        val s = scope(p)
        s.setEnabled(true)
        assertEquals(setOf(native), s.sourceIds())
        assertEquals(setOf(native.value), p.getStringSet("unified_sources", null))
        assertEquals(emptySet<String>(), p.getStringSet("unified_plugin_sources", null))
        s.setAutomaticFallbackEnabled(true)
        assertTrue(s.automaticFallbackEnabled())
        s.setEnabled(false)
        assertFalse(s.automaticFallbackEnabled())
        s.setAutomaticFallbackEnabled(true)
        assertFalse(s.automaticFallbackEnabled())
        s.setEnabled(true)
        assertFalse(s.automaticFallbackEnabled())
        assertEquals(setOf(native), s.sourceIds())
    }

    @Test fun preserveStoredWhitelistsEvenWhenCurrentSelectionChanges() {
        val p = prefs()
        p.edit().putStringSet("unified_plugin_sources", mutableSetOf(sibling.value)).apply()
        scope(p).setEnabled(true)
        assertEquals(setOf(sibling), scope(p).sourceIds())
        assertFalse(p.contains("unified_sources"))
        p.edit().putStringSet("unified_sources", mutableSetOf(native.value)).apply()
        scope(p).setEnabled(true)
        assertEquals(setOf(native, sibling), scope(p).sourceIds())
        p.edit().putStringSet("unified_plugin_sources", mutableSetOf()).apply()
        assertEquals(setOf(native), scope(p).sourceIds())
    }

    @Test fun pluginOnlyAndMixedEditsNormalizeTheUnionNotEachHalf() {
        val p = prefs()
        val s = scope(p)
        s.setEnabled(true)
        assertEquals(setOf(plugin, native), s.setNativeEnabled(MusicSource.QQMusic, true))
        s.setPluginEnabled(sibling, true)
        s.setNativeSources(emptySet())
        assertEquals(setOf(plugin, sibling), s.sourceIds())
        s.setPluginEnabled(plugin, false)
        assertEquals(setOf(sibling), scope(p).sourceIds())
        s.setPluginEnabled(sibling, false)
        assertEquals(setOf(plugin), scope(p).sourceIds())
        assertEquals(emptySet<String>(), p.getStringSet("unified_sources", null))
    }

    @Test fun invalidOrMisfiledEntriesDoNotBecomeAnotherNative() {
        val p = prefs()
        p.edit().putStringSet("unified_sources", mutableSetOf("?", plugin.value, MusicSource.AppleMusic.storageValue))
            .putStringSet("unified_plugin_sources", mutableSetOf(native.value, "invalid space")).apply()
        assertEquals(setOf(plugin), scope(p).sourceIds())
        // A saved future identity remains exact. This store does not enable it or create a provider.
        val unknown = requireNotNull(SourceId.parse("future_source"))
        p.edit().putString("selected_source_id", unknown.value).apply()
        assertEquals(setOf(unknown), scope(p).sourceIds())
        p.edit().putString("selected_source_id", MusicSource.AppleMusic.storageValue).apply()
        assertEquals(setOf(SourceId.fromBuiltIn(MusicSource.Netease)), scope(p).sourceIds())
    }

    @Test fun firstEnableRepairsAnEmptyLegacyWhitelistButDoesNotGuessAboutValidSavedSources() {
        val p = prefs()
        p.edit().putStringSet("unified_sources", mutableSetOf()).putStringSet("unified_plugin_sources", mutableSetOf("?")).apply()
        val s = scope(p)
        s.setEnabled(true)
        assertEquals(setOf(plugin.value), p.getStringSet("unified_plugin_sources", null))
        p.edit().putString("selected_source_id", sibling.value).apply()
        assertEquals(setOf(plugin), scope(p).sourceIds())
    }

    @Test fun pluginCapChecksBeforeWritingAndIdempotentUpdatesStillWorkAtLimit() {
        val p = prefs()
        val s = scope(p)
        s.setEnabled(true)
        repeat(31) { s.setPluginEnabled(requireNotNull(SourceId.parse("plugin:org.example.p$it")), true) }
        val saved = s.sourceIds()
        assertEquals(32, saved.size)
        s.setPluginEnabled(plugin, true)
        assertThrows(IllegalArgumentException::class.java) { s.setPluginEnabled(sibling, true) }
        assertThrows(IllegalArgumentException::class.java) { s.setPluginEnabled(native, true) }
        assertEquals(saved, scope(p).sourceIds())
    }
}
