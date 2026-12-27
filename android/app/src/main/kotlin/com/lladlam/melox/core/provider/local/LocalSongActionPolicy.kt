package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val localSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.Local,
    favoriteMetadata = { id, readUri -> ProviderTrackMetadata.Local(contentUri = readUri().orEmpty(), fileKey = id) },
)
