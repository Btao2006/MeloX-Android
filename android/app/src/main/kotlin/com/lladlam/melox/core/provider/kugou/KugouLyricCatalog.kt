package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.LegacyLyricCatalog

internal val kugouLyricCatalog = LegacyLyricCatalog(
    primary = MusicSource.Kugou,
    nativeAliases = setOf(MusicSource.KugouLite),
    pluginIds = listOf("plugin:org.melox.kugou-lite", "plugin:org.melox.kugou"),
)
