package com.lladlam.melox.core.provider.local

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration

/** Legacy construction and playback cache identity for this source. */
internal val localCompatibility = LegacyProviderRegistration(
    source = MusicSource.Local,
    construct = {
        LocalProvider(context)
    },
    indexedFavoriteUri = { context, key -> LocalMusicRepository(context).track(key)?.contentUri },
    playbackScope = protectedPlaybackScope { "local" },
    account = { _ -> SourceAccountLifecycle(MusicSource.Local,
        read = { AccountSummary(true, "local") },
        clear = { Unit }) },
)
