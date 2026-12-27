package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val kuwoSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.Kuwo,
    fallbackMetadata = { ProviderTrackMetadata.Kuwo(mid = it.toLongOrNull() ?: 0L) },
)
