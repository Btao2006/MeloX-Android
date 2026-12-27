package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.provider.bilibili.bilibiliLyricCatalog
import com.lladlam.melox.core.provider.kugou.kugouLyricCatalog
import com.lladlam.melox.core.provider.netease.neteaseLyricCatalog
import com.lladlam.melox.core.provider.qqmusic.qqMusicLyricCatalog

/** Lookup order for a historical catalog *search*. Names select from an already populated registry;
 * they do not authorize opening a local file, granting credentials, or enabling a package. */
internal class LegacyLyricCatalog(
    val primary: MusicSource,
    nativeAliases: Set<MusicSource> = emptySet(),
    pluginIds: List<String>,
) {
    val nativeSources: Set<MusicSource> = nativeAliases + primary
    val fallbackSources: List<SourceId> = pluginIds.map { requireNotNull(SourceId.parse(it)) }
    init {
        require(fallbackSources.all { it.value.startsWith("plugin:") } && fallbackSources.distinct().size == fallbackSources.size)
    }
    fun owns(source: SourceId): Boolean = source.builtIn in nativeSources || source in fallbackSources
}

/** Independent of current selection, accounts and installation at construction time. */
internal object LegacyLyricCatalogs {
    val qq = qqMusicLyricCatalog
    val netease = neteaseLyricCatalog
    val kugou = kugouLyricCatalog
    private val byNative = buildMap {
        for (catalog in listOf(qq, netease, kugou, bilibiliLyricCatalog)) {
            for (source in catalog.nativeSources) check(put(source, catalog) == null)
        }
    }

    /** The originally requested built-in (including Lite) is always checked before plugin aliases. */
    fun <T : Any> resolve(source: MusicSource, registered: (SourceId) -> T?): T? {
        registered(SourceId.fromBuiltIn(source))?.let { return it }
        for (candidate in byNative[source]?.fallbackSources.orEmpty()) registered(candidate)?.let { return it }
        return null
    }
}
