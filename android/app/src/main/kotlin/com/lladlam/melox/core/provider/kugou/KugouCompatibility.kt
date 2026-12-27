package com.lladlam.melox.core.provider.kugou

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
internal val kugouCompatibility = LegacyProviderRegistration(
    source = MusicSource.Kugou,
    construct = {
        KugouProvider({ if (forPlayback) kugouPlaybackSession(context) else KugouSessionStore.read(context) },
            httpClient, context)
    },
    playbackScope = protectedPlaybackScope { context ->
        kugouPlaybackSession(context).let { session ->
            listOf(session.userId, session.token, session.vipToken, session.dfid).joinToString("|")
        }
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.Kugou, kugouPlaybackSession(context).let { "${it.userId}:${it.token}" }) },
        bindUnlinked = { { kugouPlaybackSession(context).let { it.token.isBlank() && it.userId == 0L } } },
        matchesLinked = { lease -> kugouPlaybackSession(context).let { it.userId.toString() == lease.fields["userid"] && it.token == lease.fields["token"] && it.mid == lease.fields["mid"] && it.dfid.ifBlank { "-" } == lease.fields["dfid"] } },
    ) },
    clearPlaybackAccount = { KugouSessionStore.clearLogin(it, playback = true) },
    account = { context -> SourceAccountLifecycle(MusicSource.Kugou,
        read = { KugouSessionStore.read(context).let { AccountSummary(it.isLoggedIn, it.userId.takeIf { id -> id > 0L }?.toString()) } },
        clear = { KugouSessionStore.clearLogin(context) }) },
)

internal fun kugouPlaybackSession(context: Context): KugouSession = selectPlaybackSession(
    PlaybackAccountStore.isEnabled(context), KugouSessionStore.read(context, playback = true), KugouSessionStore.read(context), KugouSession::isLoggedIn,
)
