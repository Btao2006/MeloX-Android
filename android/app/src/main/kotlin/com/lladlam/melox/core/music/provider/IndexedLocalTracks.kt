package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId

/**
 * Read the exact requested source's existing device index. No account, sibling provider or
 * legacy alias can stand in for a disabled plugin. File access remains the host's responsibility.
 */
internal suspend fun indexedLocalTracks(
    registry: MusicProviderRegistry,
    source: SourceId,
    page: Int,
    pageSize: Int,
): MusicPage<MusicTrack>? {
    val generation = registry.generation
    val provider = registry[source] ?: return null
    val reader = (provider as? SearchCapability)?.takeIf {
        provider.supports(MusicCapability.IndexedLocalLibrary) && provider.supports(MusicCapability.Search)
    } ?: return null
    val result = reader.searchSongs("", page, pageSize)
    check(registry[source] === provider && (source.builtIn != null || registry.generation == generation)) { "音源状态已变化" }
    check(result.items.all { it.id.sourceId == source }) { "本地音乐索引返回了其他音源" }
    return result
}
