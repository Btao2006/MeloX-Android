package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.LegacyLyricCatalog

internal val neteaseLyricCatalog = LegacyLyricCatalog(
    primary = MusicSource.Netease,
    pluginIds = listOf("plugin:org.melox.netease"),
)
