package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import android.content.Context
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration
import com.lladlam.melox.core.music.provider.ReviewedMediaAccount
import com.lladlam.melox.core.music.provider.capturedMediaTaskStamp
import com.lladlam.melox.core.music.provider.selectPlaybackSession
import com.lladlam.melox.core.music.provider.PlaybackAccountStore

/** Legacy construction and playback cache identity for this source. */
internal val qqMusicCompatibility = LegacyProviderRegistration(
    source = MusicSource.QQMusic,
    construct = {
        QQMusicProvider(
            sessionProvider = {
                if (forPlayback) qqPlaybackSession(context) else QQMusicSessionStore.read(context)
            },
            httpClient = httpClient,
            saveRefreshedSession = { old, next -> QQMusicSessionStore.replaceIfCurrent(context, old, next) },
            context = context,
        )
    },
    playbackScope = protectedPlaybackScope { context ->
        qqPlaybackSession(context).cookie
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.QQMusic, qqPlaybackSession(context).let { "${it.uin}:${it.musicKey}" }) },
        bindUnlinked = { { qqPlaybackSession(context).let { it.cookie.isBlank() && it.musicKey.isBlank() } } },
        matchesLinked = { lease -> qqPlaybackSession(context).let { it.uin == lease.fields["uin"] && it.musicKey == lease.fields["qm_keyst"] } },
    ) },
    clearPlaybackAccount = { QQMusicSessionStore.clear(it, clearWebCookies = false, playback = true) },
    account = { context -> SourceAccountLifecycle(MusicSource.QQMusic,
        read = { QQMusicSessionStore.read(context).let { AccountSummary(it.isLoggedIn, it.uin.takeIf(String::isNotBlank)) } },
        clear = { QQMusicSessionStore.clear(context, clearWebCookies = true) }) },
)

internal fun qqPlaybackSession(context: Context): QQMusicSession = selectPlaybackSession(
    PlaybackAccountStore.isEnabled(context), QQMusicSessionStore.read(context, playback = true), QQMusicSessionStore.read(context), QQMusicSession::isLoggedIn,
)
