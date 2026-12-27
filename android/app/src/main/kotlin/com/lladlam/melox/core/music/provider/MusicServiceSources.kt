package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginManager

/** Installed music sources are visible; only a live, enabled provider can become the active source. */
internal object MusicServiceSources {
    data class Entry(val plugin: PluginManager.State, val canSelect: Boolean) {
        val id: SourceId get() = plugin.manifest.sourceId
        val canSearch: Boolean get() = canSelect && PluginCapability.Search in plugin.manifest.capabilities
    }

    fun pluginEntries(states: Map<SourceId, PluginManager.State>, registered: Set<SourceId>): List<Entry> =
        states.values.asSequence()
            .filter { it.manifest.isMusicSource }
            .map { Entry(it, it.status == PluginManager.Status.Enabled && it.manifest.sourceId in registered) }
            .sortedWith(compareBy({ it.plugin.manifest.name }, { it.id.value }))
            .toList()
}
