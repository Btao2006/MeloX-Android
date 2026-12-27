package com.lladlam.melox.core.provider.netease

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val neteaseSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.Netease,
    favoriteMetadata = { id, _ -> ProviderTrackMetadata.Netease(numericId = id.toLongOrNull() ?: 0L) },
)
