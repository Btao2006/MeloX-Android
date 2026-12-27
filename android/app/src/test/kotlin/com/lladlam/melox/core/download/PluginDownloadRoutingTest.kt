package com.lladlam.melox.core.download

import com.lladlam.melox.core.audio.MusicQuality
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXLegacyUiBridge
import com.lladlam.melox.core.music.provider.MusicProviderRegistry
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginInvoker
import com.lladlam.melox.core.plugin.PluginManifest
import com.lladlam.melox.core.plugin.PluginMusicProvider
import org.junit.Assert.*
import org.junit.Test

class PluginDownloadRoutingTest {
    private val source = requireNotNull(SourceId.parse("plugin:org.example.music"))

    @Test fun pluginPlaybackCapabilityDoesNotGrantDownload() {
        val registry = MusicProviderRegistry(emptyList())
        fun provider(vararg capabilities: PluginCapability) = PluginMusicProvider(
            PluginManifest(source, "Music", "1.0.0", 1, "index.js", capabilities.toSet(), emptySet()),
            PluginInvoker { _, _ -> error("checking capabilities must not run the plugin") },
        )
        registry.registerDynamic(provider(PluginCapability.Playback))
        assertFalse(MeloXProviderDownloadStore.canDownload(registry, source))
        registry.replaceDynamic(provider(PluginCapability.Playback, PluginCapability.Download))
        assertTrue(MeloXProviderDownloadStore.canDownload(registry, source))
        registry.unregisterDynamic(source)
        assertFalse(MeloXProviderDownloadStore.canDownload(registry, source))
    }

    @Test fun batchIdentityUsesFullSourceAndTrackNotThePlaylistMember() {
        val plugin = MusicTrack(MusicResourceId(source, "42"), "Plugin track", emptyList())
        val row = MeloXLegacyUiBridge.track(plugin)
        val other = MeloXLegacyUiBridge.track(plugin.copy(id = MusicResourceId(MusicSource.Netease, "42")))
        fun key(song: com.lladlam.melox.core.model.SearchSong) =
            requireNotNull(BatchDownloadTarget.forSong(song, MusicQuality.Standard)).key
        assertEquals(key(row.copy(playlistMemberId = "one")), key(row.copy(playlistMemberId = "two")))
        assertNotEquals(key(row), key(other))
        val pluginDolby = BatchDownloadTarget.forSong(row, MusicQuality.Dolby)
        assertTrue(pluginDolby is BatchDownloadTarget.Provider)
        val legacyDolby = BatchDownloadTarget.forSong(other.copy(id = -99L), MusicQuality.Dolby) as BatchDownloadTarget.Legacy
        assertEquals(42L, legacyDolby.song.id)
        assertNull(legacyDolby.song.providerTrack)
        assertEquals(key(other), legacyDolby.key)
    }
}
