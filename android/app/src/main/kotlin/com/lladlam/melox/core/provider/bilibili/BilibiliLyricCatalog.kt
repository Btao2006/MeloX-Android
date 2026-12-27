package com.lladlam.melox.core.provider.bilibili

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.LegacyLyricCatalog

internal val bilibiliLyricCatalog = LegacyLyricCatalog(
    primary = MusicSource.Bilibili,
    pluginIds = listOf("plugin:org.melox.bilibili"),
)
