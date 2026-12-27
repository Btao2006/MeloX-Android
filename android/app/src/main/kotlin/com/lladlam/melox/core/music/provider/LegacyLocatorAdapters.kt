package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.provider.netease.neteaseLocator
import com.lladlam.melox.core.provider.kuwo.kuwoLocator
import com.lladlam.melox.core.provider.bilibili.bilibiliLocator
import com.lladlam.melox.core.provider.qqmusic.qqmusicLocator
import com.lladlam.melox.core.provider.kugou.kugouLocator
import com.lladlam.melox.core.provider.applemusic.applemusicLocator
import com.lladlam.melox.core.provider.spotify.spotifyLocator
import com.lladlam.melox.core.provider.local.localLocator

/** Only a static legacy format registry. Independent packages use their standardTrack envelope. */
internal val legacyLocatorCatalog = LegacyLocatorCatalog(listOf(
    neteaseLocator, kuwoLocator, bilibiliLocator, qqmusicLocator, kugouLocator, applemusicLocator, spotifyLocator, localLocator,
    LegacyLocatorCodec(setOf(MusicSource.YouTubeMusic, MusicSource.Qishui, MusicSource.Jellyfin), { _, _ -> ProviderTrackMetadata.Empty }),
))
