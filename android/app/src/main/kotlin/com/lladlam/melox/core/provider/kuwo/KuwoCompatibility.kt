package com.lladlam.melox.core.provider.kuwo

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration
import com.lladlam.melox.core.music.provider.ReviewedMediaAccount
import com.lladlam.melox.core.music.provider.capturedMediaTaskStamp
import com.lladlam.melox.core.music.provider.PlaybackAccountStore

/** Legacy construction and playback cache identity for this source. */
internal val kuwoCompatibility = LegacyProviderRegistration(
    source = MusicSource.Kuwo,
    construct = {
        KuwoProviderRegistration.create(context, httpClient, forPlayback)
    },
    playbackScope = protectedPlaybackScope { context ->
        KuwoProviderRegistration.playbackSession(context).let {
            listOf(it.userId, it.token).joinToString("|")
        }
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.Kuwo, KuwoProviderRegistration.playbackSession(context).let { "${it.userId}:${it.token}" }) },
        bindUnlinked = { { KuwoSessionStore.read(context).token.isBlank() && (!PlaybackAccountStore.isEnabled(context) || KuwoSessionStore.read(context, playback = true).token.isBlank()) } },
        matchesLinked = { lease -> KuwoProviderRegistration.playbackSession(context).let { it.userId == lease.fields["uid"] && it.token == lease.fields["loginSid"] } },
    ) },
    clearPlaybackAccount = { KuwoProviderRegistration.clearPlaybackAccount(it) },
    account = { context -> SourceAccountLifecycle(MusicSource.Kuwo,
        read = { KuwoProviderRegistration.account(context).let { (loggedIn, id) -> AccountSummary(loggedIn, id) } },
        clear = { KuwoProviderRegistration.logout(context) }) },
)
