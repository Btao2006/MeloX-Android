package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding

/** Guest/pure reads only. Private library reads additionally need their account/server lease. */
internal suspend fun <T> reviewedCapabilityRead(context: Context, route: Binding, capability: PluginCapability,
    read: suspend PluginMusicProvider.(() -> Boolean) -> T): SelectedCatalogRead<T> =
    selectedPluginRead(context, route, { capability in it.manifest.capabilities }, read)

/** The selector checks the exact active package. A private adapter must also verify its account
 * and server scope inside read and combine that predicate with the supplied package guard. */
internal suspend fun <T> selectedPluginRead(context: Context, route: Binding,
    accepts: (PluginMusicProvider) -> Boolean, read: suspend PluginMusicProvider.(() -> Boolean) -> T): SelectedCatalogRead<T> {
    route.initialize(context)
    if (!route.enabled.value) return SelectedCatalogRead.NotSelected
    val registry = MeloXMusicProviders.create(context)
    val plugin = registry[route.source] as? PluginMusicProvider ?: return SelectedCatalogRead.Failed
    if (!route.approved(plugin.archiveDigest) || !accepts(plugin)) return SelectedCatalogRead.Failed
    fun current() = registry[route.source] === plugin && route.approved(plugin.archiveDigest)
    return selectedCatalogRead(::current) { plugin.read(::current) }
}
