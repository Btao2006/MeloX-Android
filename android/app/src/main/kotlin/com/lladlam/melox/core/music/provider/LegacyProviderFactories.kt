package com.lladlam.melox.core.music.provider

import com.lladlam.melox.core.provider.netease.neteaseCompatibility
import com.lladlam.melox.core.provider.qqmusic.qqMusicCompatibility
import com.lladlam.melox.core.provider.kugou.kugouCompatibility
import com.lladlam.melox.core.provider.kugou.kugouLiteCompatibility
import com.lladlam.melox.core.provider.qishui.qishuiCompatibility
import com.lladlam.melox.core.provider.kuwo.kuwoCompatibility
import com.lladlam.melox.core.provider.applemusic.appleMusicCompatibility
import com.lladlam.melox.core.provider.bilibili.bilibiliCompatibility
import com.lladlam.melox.core.provider.jellyfin.jellyfinCompatibility
import com.lladlam.melox.core.provider.local.localCompatibility
import com.lladlam.melox.core.provider.youtubemusic.youTubeMusicCompatibility
import com.lladlam.melox.core.provider.spotify.spotifyCompatibility

/** Application composition root; registrations do not instantiate their platform clients until selected. */
internal val legacyProviderCatalog = LegacyProviderCatalog(listOf(
    neteaseCompatibility,
    qqMusicCompatibility,
    kugouCompatibility,
    kugouLiteCompatibility,
    qishuiCompatibility,
    kuwoCompatibility,
    appleMusicCompatibility,
    bilibiliCompatibility,
    jellyfinCompatibility,
    localCompatibility,
    youTubeMusicCompatibility,
    spotifyCompatibility,
))
