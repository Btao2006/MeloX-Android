package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.LegacyLyricCatalog

internal val qqMusicLyricCatalog = LegacyLyricCatalog(
    primary = MusicSource.QQMusic,
    pluginIds = listOf("plugin:org.melox.qqmusic"),
)
