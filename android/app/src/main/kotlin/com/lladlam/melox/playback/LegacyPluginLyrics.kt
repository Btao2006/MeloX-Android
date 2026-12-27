package com.lladlam.melox.playback

import android.content.Context
import com.lladlam.melox.core.provider.spotify.LegacySpotifySearch
import com.lladlam.melox.core.provider.youtubemusic.LegacyYouTubeSearch
import com.lladlam.melox.core.provider.qishui.LegacyQishuiSearch
import com.lladlam.melox.core.provider.qishui.QishuiSessionStore
import com.lladlam.melox.core.provider.kugou.LegacyKugouSearch
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider

internal object LegacyPluginLyrics {
    private val bindings = listOf(
        LegacyPluginPlayback.Binding(
            MusicSource.Spotify, "org.melox.spotify", Regex("[A-Za-z0-9]{22}"),
            setOf("3bf194736e2dd6dadb778b71ef6716338de59ba4ced74780751fc2dbb406487e", LegacySpotifySearch.DIGEST, LegacySpotifySearch.CATALOG_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Spotify),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.YouTubeMusic, "org.melox.youtube-music", Regex("[A-Za-z0-9_-]{11}"),
            setOf(LegacyYouTubeSearch.DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.YouTubeMusic),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
            setOf(LegacyQishuiSearch.LRC_DIGEST, LegacyQishuiSearch.PLAYBACK_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Qishui),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.QQMusic, "org.melox.qqmusic", Regex("[a-zA-Z0-9]{1,40}"),
            setOf(
                "8fb0fce61acfe4b6f92481ad9a83e135636a355d073131751164b5346f34aeb2",
                "4edd7307c58f280d57e304b0a77abd04e2a7a3dba72d67fa6128305b0fac8c4c",
            ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.QQMusic),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.Netease, "org.melox.netease", Regex("[1-9][0-9]{0,19}"),
            setOf(
                "03013fca4fef1cff9ed734ee315551d1ade9b2c51a03039c53765594343425df",
                "5bb60d623f6fb0d709a0b49fa32eddca5092a178162bbf86358ee2f4d16b8d78",
                "ad43502e424a0c1218f22afb7a15fccef7d8ef8aad425cb3078d662a36210e19",
            ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Netease),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.Kugou, "org.melox.kugou", Regex("[0-9A-Fa-f]{32}"),
            setOf(
                "86bda078868b070c536369c39d98e7431a46b0a26eee16979ea7964b3b4371da",
                "17d599159c2cb6cc6b4811bf3de8552bc90babdfded4cb5af5e619109ee1ea93",
                LegacyKugouSearch.STANDARD_DIGEST,
                LegacyKugouSearch.STANDARD_GROUPED_DIGEST,
            ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Kugou),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.KugouLite, "org.melox.kugou-lite", Regex("[0-9A-Fa-f]{32}"),
            setOf(
                "fac796fa5170442d4371904c7f7310328420a3cb4afe0346c5da9ddcaa2d0a08",
                "2d513aeaededf0b761557a85463a284376cd008e52ba143084c6c7798e1ab188",
                LegacyKugouSearch.LITE_DIGEST,
                LegacyKugouSearch.LITE_GROUPED_DIGEST,
            ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.KugouLite),
            preferenceSuffix = "legacy_lyrics",
        ),
        LegacyPluginPlayback.Binding(
            MusicSource.Kuwo, "org.melox.kuwo", Regex("[1-9][0-9]{0,19}"),
            setOf(
                "e30fcdf8749575769c65ac121b7fc9b863c9045e0d489682c5898ac986e43a1b",
                "b8f7c78b0201e88a9e2b85931286afe789e907bedb504862907d348067e44141",
            ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Kuwo),
            preferenceSuffix = "legacy_lyrics",
        ),
    )

    fun forPlugin(source: SourceId) = bindings.firstOrNull { it.source == source }

    fun provider(context: Context, resource: MusicResourceId): PluginMusicProvider? {
        val binding = bindings.firstOrNull { it.legacy == resource.sourceId.builtIn } ?: return null
        if (!binding.accepts(resource.value)) return null
        binding.initialize(context)
        if (!binding.enabled.value) return null
        val provider = MeloXMusicProviders.pluginsOnly[binding.source] as? PluginMusicProvider ?: return null
        if (!binding.approved(provider.archiveDigest) || !provider.supports(MusicCapability.Lyrics)) return null
        if (binding.legacy == MusicSource.Qishui && QishuiSessionStore.read(context).isLoggedIn) return null
        return provider
    }
}
