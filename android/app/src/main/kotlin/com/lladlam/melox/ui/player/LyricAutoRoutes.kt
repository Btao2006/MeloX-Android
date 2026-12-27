package com.lladlam.melox.ui.player

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.LegacyLyricCatalog
import com.lladlam.melox.core.music.provider.LegacyLyricCatalogs

internal enum class LyricAutoSource(val timeoutMs: Long, val catalog: LegacyLyricCatalog? = null) {
    AmlL(6_000L),
    QQMusic(12_000L, LegacyLyricCatalogs.qq),
    Netease(8_000L, LegacyLyricCatalogs.netease),
    Kugou(8_000L, LegacyLyricCatalogs.kugou),
    Current(8_000L),
}

private val defaultLyricOrder = listOf(
    LyricAutoSource.Current, LyricAutoSource.AmlL,
    LyricAutoSource.QQMusic, LyricAutoSource.Netease, LyricAutoSource.Kugou,
)

internal fun automaticLyricSourcesFor(sourceId: SourceId): List<LyricAutoSource> =
    defaultLyricOrder.filterNot { it.catalog?.owns(sourceId) == true }

internal fun automaticLyricSourcesFor(source: MusicSource): List<LyricAutoSource> =
    automaticLyricSourcesFor(SourceId.fromBuiltIn(source))
