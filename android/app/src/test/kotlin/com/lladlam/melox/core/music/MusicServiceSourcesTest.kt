package com.lladlam.melox.core.music

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MusicServiceSources
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginManager
import com.lladlam.melox.core.plugin.PluginManifest
import com.lladlam.melox.core.plugin.PluginUiEntry
import com.lladlam.melox.core.plugin.PluginUiSlot
import com.lladlam.melox.core.plugin.localScanPageAllowed
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MusicServiceSourcesTest {
    private val id = requireNotNull(SourceId.parse("plugin:org.melox.qqmusic"))
    private val resolver = requireNotNull(SourceId.parse("plugin:org.example.resolver"))
    private val extension = requireNotNull(SourceId.parse("plugin:org.example.extensions"))
    private fun state(source: SourceId, status: PluginManager.Status, vararg capabilities: PluginCapability) =
        PluginManager.State(PluginManifest(source, MusicSource.QQMusic.displayName, "1.0.0", 1, "index.js", capabilities.toSet(), emptySet()), status)

    @Test fun installedRowIsVisibleBeforeEnableButRequiresLiveRegistryToSwitch() {
        val installed = state(id, PluginManager.Status.Disabled, PluginCapability.Search)
        fun row(state: PluginManager.State, registered: Boolean) = MusicServiceSources.pluginEntries(mapOf(id to state),
            if (registered) setOf(id) else emptySet()).single()
        assertFalse(row(installed, false).canSelect)
        assertFalse(row(installed, true).canSelect) // stale runtime cannot override disabled state
        val enabled = installed.copy(status = PluginManager.Status.Enabled)
        assertFalse(row(enabled, false).canSelect) // account update or runtime removal in progress
        assertTrue(row(enabled, true).canSelect)
        assertTrue(row(enabled, true).canSearch)
        assertFalse(row(installed.copy(status = PluginManager.Status.Failed), true).canSelect)
        assertTrue(MusicServiceSources.pluginEntries(emptyMap(), setOf(id)).isEmpty())
    }

    @Test fun resolverAndExtensionNeverBecomeSourceRowsAndNamesNeverAliasBuiltIns() {
        val rows = MusicServiceSources.pluginEntries(mapOf(
            id to state(id, PluginManager.Status.Enabled, PluginCapability.Playback),
            resolver to state(resolver, PluginManager.Status.Enabled, PluginCapability.Resolver),
            extension to state(extension, PluginManager.Status.Enabled, PluginCapability.UserInterface),
        ), setOf(id, resolver, extension))
        assertEquals(listOf(id), rows.map { it.id })
        assertNull(rows.single().id.builtIn)
        assertNotEquals(SourceId.fromBuiltIn(MusicSource.QQMusic), rows.single().id)
        assertTrue(rows.single().canSelect)
        assertFalse(rows.single().canSearch)
    }

    @Test fun serviceScanMustMatchTheOfficialLocalEntrySlotAndRootPage() {
        val local = requireNotNull(SourceId.parse("plugin:org.melox.local"))
        val serviceEntry = PluginUiEntry("service-scan", "Scan", PluginUiSlot.Services)
        val manifest = state(local, PluginManager.Status.Enabled, PluginCapability.LocalMedia).manifest
            .copy(contributions = listOf(serviceEntry))
        fun request(page: String = "service-scan") = JSONObject().put("entry", "service-scan").put("page", page)
        assertTrue(localScanPageAllowed(manifest, request()))
        assertFalse(localScanPageAllowed(manifest, request("scan")))
        assertFalse(localScanPageAllowed(manifest, request().put("scope", JSONObject())))
        assertFalse(localScanPageAllowed(manifest.copy(sourceId = id), request()))
        assertFalse(localScanPageAllowed(manifest.copy(contributions = listOf(serviceEntry.copy(slot = PluginUiSlot.Home))), request()))
        assertTrue(localScanPageAllowed(manifest, JSONObject().put("entry", "scan").put("page", "scan")))
    }

}
