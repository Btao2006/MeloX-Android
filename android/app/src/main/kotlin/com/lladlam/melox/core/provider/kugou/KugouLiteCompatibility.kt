package com.lladlam.melox.core.provider.kugou

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration
import com.lladlam.melox.core.music.provider.ReviewedMediaAccount
import com.lladlam.melox.core.music.provider.capturedMediaTaskStamp

/** Legacy construction and playback cache identity for this source. */
internal val kugouLiteCompatibility = LegacyProviderRegistration(
    source = MusicSource.KugouLite,
    construct = {
        KugouLiteProvider(
            sessionProvider = { KugouSessionStore.readLite(context) },
            context = context,
            httpClient = httpClient,
            persistAuth = { auth -> KugouSessionStore.updateLiteEntitlements(context, auth = auth) },
            persistDfid = { dfid -> KugouSessionStore.updateLiteDfid(context, dfid) },
            onAuthExpired = { KugouSessionStore.clearLiteLogin(context) },
            persistVip = { vip ->
                KugouSessionStore.updateLiteEntitlements(
                    context = context,
                    vipType = vip.vipType,
                    vipExpiresAtEpochSeconds = vip.expiresAtEpochSeconds,
                    superVip = vip.superVip,
                    vipActive = vip.isVip,
                    freeListenEligible = vip.freeListen,
                )
            },
        )
    },
    playbackScope = protectedPlaybackScope { context ->
        KugouSessionStore.readLite(context).let { session ->
            listOf(session.userId, session.token, session.vipToken, session.dfid, session.auth).joinToString("|")
        }
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.KugouLite, KugouSessionStore.readLite(context).let { "${it.userId}:${it.token}" }) },
        bindUnlinked = { { KugouSessionStore.readLite(context).let { it.token.isBlank() && it.userId == 0L && it.auth.isBlank() } } },
        matchesLinked = { lease -> KugouSessionStore.readLite(context).let { it.userId.toString() == lease.fields["userid"] && it.token == lease.fields["token"] && it.mid == lease.fields["mid"] && it.dfid.ifBlank { "-" } == lease.fields["dfid"] } },
    ) },
    account = { context -> SourceAccountLifecycle(MusicSource.KugouLite,
        read = { KugouSessionStore.readLite(context).let { AccountSummary(it.isLoggedIn, it.userId.takeIf { id -> id > 0L }?.toString()) } },
        clear = { KugouSessionStore.clearLiteLogin(context) }) },
)
