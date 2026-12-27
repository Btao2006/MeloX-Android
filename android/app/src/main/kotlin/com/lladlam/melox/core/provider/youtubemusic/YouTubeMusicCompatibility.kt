package com.lladlam.melox.core.provider.youtubemusic

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration
import com.lladlam.melox.core.music.provider.ReviewedMediaAccount
import com.lladlam.melox.core.music.provider.capturedMediaTaskStamp

/** Legacy construction and playback cache identity for this source. */
internal val youTubeMusicCompatibility = LegacyProviderRegistration(
    source = MusicSource.YouTubeMusic,
    construct = {
        YouTubeMusicProvider(context, httpClient)
    },
    playbackScope = protectedPlaybackScope { context ->
        YouTubeSessionStore.authFingerprint(context)
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.YouTubeMusic, YouTubeSessionStore.authFingerprint(context)) },
    ) },
    account = { context -> SourceAccountLifecycle(MusicSource.YouTubeMusic,
        read = { YouTubeSessionStore.read(context).let { AccountSummary(it.isLoggedIn, it.accountName.takeIf(String::isNotBlank)) } },
        clear = { YouTubeSessionStore.clear(context) }) },
)
