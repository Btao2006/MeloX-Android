package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val qqMusicSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.QQMusic,
    publicLink = { "https://y.qq.com/n/ryqq/songDetail/$it" },
    favoriteMetadata = { id, _ -> ProviderTrackMetadata.QQMusic(songMid = id) },
)
