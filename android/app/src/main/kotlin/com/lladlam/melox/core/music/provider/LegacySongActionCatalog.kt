package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.provider.applemusic.appleMusicSongActionPolicy
import com.lladlam.melox.core.provider.bilibili.bilibiliSongActionPolicy
import com.lladlam.melox.core.provider.kugou.kugouSongActionPolicy
import com.lladlam.melox.core.provider.kugou.kugouLiteSongActionPolicy
import com.lladlam.melox.core.provider.local.localSongActionPolicy
import com.lladlam.melox.core.provider.netease.neteaseSongActionPolicy
import com.lladlam.melox.core.provider.kuwo.kuwoSongActionPolicy
import com.lladlam.melox.core.provider.qishui.qishuiSongActionPolicy
import com.lladlam.melox.core.provider.qqmusic.qqMusicSongActionPolicy
import com.lladlam.melox.core.provider.spotify.spotifySongActionPolicy
import com.lladlam.melox.core.provider.youtubemusic.youTubeMusicSongActionPolicy

/** Native compatibility data for an existing, explicit song-menu action. Never calls a provider,
 * opens a URL, reads a session, selects a download, or accepts policy from an installed package. */
internal class LegacySongActionPolicy(
    val source: MusicSource,
    val publicLink: (String) -> String? = { null },
    val fallbackMetadata: (String) -> ProviderTrackMetadata = { ProviderTrackMetadata.Empty },
    /** Used only if favorite controls have no restored track. The local hint is never opened here. */
    val favoriteMetadata: (String, () -> String?) -> ProviderTrackMetadata = { id, _ -> fallbackMetadata(id) },
)

internal class LegacySongActionCatalog(registrations: List<LegacySongActionPolicy>) {
    private val entries = registrations.associateBy { it.source }
    init { require(entries.size == registrations.size) { "duplicate song action policy" } }

    fun publicLink(id: MusicResourceId): String? = entries[id.sourceId.builtIn]?.publicLink?.invoke(id.value)

    fun fallbackMetadata(id: MusicResourceId): ProviderTrackMetadata =
        entries[id.sourceId.builtIn]?.fallbackMetadata?.invoke(id.value) ?: ProviderTrackMetadata.Empty
    fun favoriteMetadata(id: MusicResourceId, localContentUri: () -> String?): ProviderTrackMetadata =
        entries[id.sourceId.builtIn]?.favoriteMetadata?.invoke(id.value, localContentUri) ?: ProviderTrackMetadata.Empty
}

// Composition only. Sources without public links or historical menu metadata need no registration.
internal val legacySongActions = LegacySongActionCatalog(listOf(
    qqMusicSongActionPolicy,
    appleMusicSongActionPolicy,
    spotifySongActionPolicy,
    youTubeMusicSongActionPolicy,
    qishuiSongActionPolicy,
    bilibiliSongActionPolicy,
    kugouSongActionPolicy,
    kugouLiteSongActionPolicy,
    neteaseSongActionPolicy,
    localSongActionPolicy,
    kuwoSongActionPolicy,
))
