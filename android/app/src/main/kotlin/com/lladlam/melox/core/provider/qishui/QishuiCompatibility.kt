package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.pinnedPlaybackMode
import com.lladlam.melox.core.music.provider.AccountSummary
import com.lladlam.melox.core.music.provider.SourceAccountLifecycle
import com.lladlam.melox.core.music.provider.protectedPlaybackScope
import com.lladlam.melox.core.music.provider.LegacyProviderRegistration
import com.lladlam.melox.core.music.provider.ReviewedMediaAccount
import com.lladlam.melox.core.music.provider.capturedMediaTaskStamp

/** Legacy construction and playback cache identity for this source. */
internal val qishuiCompatibility = LegacyProviderRegistration(
    source = MusicSource.Qishui,
    construct = {
        QishuiProvider({ QishuiSessionStore.read(context) }, httpClient, context)
    },
    playbackScope = protectedPlaybackScope { context ->
        QishuiSessionStore.read(context).let {
            listOf(it.userId, it.sessionId, it.ticket, it.cookie, it.carDeviceId).joinToString("|")
        }
    },
    reviewedMediaAccount = { context -> ReviewedMediaAccount(
        captureTaskStamp = { capturedMediaTaskStamp(MusicSource.Qishui, QishuiSessionStore.read(context).let { "${it.userId}:${it.sessionId}:${it.ticket}:${it.cookie}" }) },
        bindUnlinked = {
            val car = QishuiSessionStore.read(context).takeIf { it.ticket.isNotBlank() }
            val guard: () -> Boolean = if (car == null) ({ !QishuiSessionStore.read(context).isLoggedIn }) else ({
                QishuiSessionStore.read(context) == car && (car.ticketExpiresAt <= 0L || car.ticketExpiresAt > System.currentTimeMillis())
            })
            guard
        },
    ) },
    playbackSessionMode = { context ->
        val session = QishuiSessionStore.read(context)
        pinnedPlaybackMode(session, { QishuiSessionStore.read(context) }, session.ticket.isNotBlank(),
            session.isLoggedIn, QishuiApiClient.WebAgent) {
            it.ticket.isBlank() || it.ticketExpiresAt <= 0L || it.ticketExpiresAt > System.currentTimeMillis()
        }
    },
    account = { context -> SourceAccountLifecycle(MusicSource.Qishui,
        read = { QishuiSessionStore.read(context).let { AccountSummary(it.isLoggedIn, it.userId.takeIf(String::isNotBlank)) } },
        clear = { QishuiSessionStore.clear(context) }) },
)
