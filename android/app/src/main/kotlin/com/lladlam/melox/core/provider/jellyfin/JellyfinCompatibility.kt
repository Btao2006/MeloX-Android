package com.lladlam.melox.core.provider.jellyfin

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration

/** Legacy construction and playback cache identity for this source. */
internal val jellyfinCompatibility = LegacyProviderRegistration(
    source = MusicSource.Jellyfin,
    construct = {
        JellyfinProvider({ JellyfinSessionStore.read(context) }, httpClient, context)
    },
    playbackScope = protectedPlaybackScope { context ->
        JellyfinSessionStore.snapshot(context).orEmpty()
    },
    linkedLanPlayback = jellyfinLinkedPlayback,
    account = { context -> SourceAccountLifecycle(MusicSource.Jellyfin,
        read = { JellyfinSessionStore.read(context).let { AccountSummary(it.isLoggedIn, it.userName.takeIf(String::isNotBlank)) } },
        clear = { JellyfinSessionStore.clear(context) }) },
)
