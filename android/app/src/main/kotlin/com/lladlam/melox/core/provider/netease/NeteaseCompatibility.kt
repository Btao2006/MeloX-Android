package com.lladlam.melox.core.provider.netease

import android.content.Context
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration
import com.lladlam.melox.core.music.provider.ReviewedMediaAccount
import com.lladlam.melox.core.music.provider.capturedMediaTaskStamp
import com.lladlam.melox.core.music.provider.selectPlaybackSession
import com.lladlam.melox.core.music.provider.PlaybackAccountStore

/** Legacy construction and playback cache identity for this source. */
internal val neteaseCompatibility = LegacyProviderRegistration(
    source = MusicSource.Netease,
    construct = {
        NeteaseProvider(
            cookieProvider = {
                if (forPlayback) neteasePlaybackCookie(context) else NeteaseSessionStore.readCookie(context)
            },
            httpClient = httpClient,
            context = context,
        )
    },
    playbackScope = protectedPlaybackScope { context ->
        neteasePlaybackCookie(context)
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.Netease, NeteaseSessionStore.parseCookie(neteasePlaybackCookie(context))["MUSIC_U"].orEmpty()) },
        bindUnlinked = { { neteasePlaybackCookie(context).isBlank() } },
        matchesLinked = { lease -> NeteaseSessionStore.parseCookie(neteasePlaybackCookie(context))["MUSIC_U"] == lease.token },
    ) },
    clearPlaybackAccount = { NeteaseSessionStore.clearPlayback(it) },
    account = { neteaseManagementAccount(it) },
)

/** Only the NetEase compatibility UI supplies a live profile store. Default diagnostics preserve
 * their historical cookie-only summary rather than opening a second profile/session. */
internal fun neteaseManagementAccount(context: Context, supplied: NeteaseSessionStore? = null): SourceAccountLifecycle {
    val app = context.applicationContext
    return SourceAccountLifecycle(MusicSource.Netease,
        read = { AccountSummary((supplied?.cookie ?: NeteaseSessionStore.readCookie(app)).isNotBlank(),
            supplied?.profile?.userId?.toString()) },
        clear = { (supplied ?: NeteaseSessionStore(app)).clear() })
}

internal fun neteasePlaybackCookie(context: Context): String = selectPlaybackSession(
    PlaybackAccountStore.isEnabled(context), NeteaseSessionStore.readPlaybackCookie(context), NeteaseSessionStore.readCookie(context), NeteaseSessionStore::containsMusicU,
)
