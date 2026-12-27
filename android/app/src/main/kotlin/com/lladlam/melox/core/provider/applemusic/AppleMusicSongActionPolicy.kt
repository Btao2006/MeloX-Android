package com.lladlam.melox.core.provider.applemusic

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val appleMusicSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.AppleMusic,
    publicLink = { "https://music.apple.com/song/$it" },
    favoriteMetadata = { id, _ -> ProviderTrackMetadata.AppleMusic(catalogId = id, storefront = "us") },
)
