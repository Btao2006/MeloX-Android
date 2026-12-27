package com.lladlam.melox.core.provider.spotify

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val spotifySongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.Spotify,
    publicLink = { "https://open.spotify.com/track/$it" },
    favoriteMetadata = { id, _ -> ProviderTrackMetadata.Spotify(trackId = id) },
)
