package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.provider.LegacySongActionPolicy

internal val youTubeMusicSongActionPolicy = LegacySongActionPolicy(
    source = MusicSource.YouTubeMusic,
    publicLink = { "https://music.youtube.com/watch?v=$it" },
    favoriteMetadata = { id, _ -> ProviderTrackMetadata.YouTube(videoId = id) },
)
