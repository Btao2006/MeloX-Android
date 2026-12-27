package com.lladlam.melox.playback

import android.content.Context
import com.lladlam.melox.core.provider.kugou.LegacyKugouSearch
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.model.MusicSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Legacy records can be sent only to the specific release reviewed for this migration. */
internal object LegacyPluginPlayback {
    class Binding(
        val legacy: MusicSource,
        pluginId: String,
        private val resourcePattern: Regex,
        private val trustedDigests: Set<String>,
        preferenceSuffix: String = "legacy_playback",
    ) {
        val source = requireNotNull(SourceId.parse("plugin:$pluginId"))
        private val key = "${legacy.storageValue}_$preferenceSuffix"
        private val state = MutableStateFlow(false)
        val enabled = state.asStateFlow()
        private var initialized = false

        @Synchronized
        fun initialize(context: Context) {
            if (initialized) return
            state.value = preferences(context).getBoolean(key, false)
            initialized = true
        }

        @Synchronized
        fun setEnabled(context: Context, enabled: Boolean) {
            preferences(context).edit().putBoolean(key, enabled).apply()
            state.value = enabled
            initialized = true
        }

        fun isTrusted(digest: String) = digest in trustedDigests
        fun approved(digest: String) = state.value && isTrusted(digest)
        fun accepts(resource: String) = resourcePattern.matches(resource)

        private fun preferences(context: Context) =
            context.applicationContext.getSharedPreferences("melox_source_migration", Context.MODE_PRIVATE)
    }

    private val bindings by lazy { listOf(
        Binding(MusicSource.QQMusic, "org.melox.qqmusic", Regex("[a-zA-Z0-9]{1,40}"),
            com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.QQMusic)),
        Binding(MusicSource.Netease, "org.melox.netease", Regex("[1-9][0-9]{0,18}"),
            com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Netease)),
        Binding(MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"), setOf(
            com.lladlam.melox.core.provider.qishui.LegacyQishuiSearch.PLAYBACK_DIGEST,
        ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Qishui)),
        com.lladlam.melox.core.provider.jellyfin.LegacyJellyfinSearch.playback,
        com.lladlam.melox.core.provider.bilibili.LegacyBilibiliSearch.playback,
        Binding(MusicSource.Kuwo, "org.melox.kuwo", Regex("[1-9][0-9]{0,19}"), setOf(
            "b2dc08b120c0462bd6f3f93e3a66a2ce21d52b64fba0e73e7f3d1d167b9cdd1a",
            "e30fcdf8749575769c65ac121b7fc9b863c9045e0d489682c5898ac986e43a1b",
            "b8f7c78b0201e88a9e2b85931286afe789e907bedb504862907d348067e44141",
        ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Kuwo)),
        Binding(MusicSource.Kugou, "org.melox.kugou", Regex("[0-9A-Fa-f]{32}"), setOf(
            "86bda078868b070c536369c39d98e7431a46b0a26eee16979ea7964b3b4371da",
            "17d599159c2cb6cc6b4811bf3de8552bc90babdfded4cb5af5e619109ee1ea93",
            LegacyKugouSearch.STANDARD_DIGEST,
            LegacyKugouSearch.STANDARD_GROUPED_DIGEST,
        ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Kugou)),
        Binding(MusicSource.KugouLite, "org.melox.kugou-lite", Regex("[0-9A-Fa-f]{32}"), setOf(
            "fac796fa5170442d4371904c7f7310328420a3cb4afe0346c5da9ddcaa2d0a08",
            "2d513aeaededf0b761557a85463a284376cd008e52ba143084c6c7798e1ab188",
            LegacyKugouSearch.LITE_DIGEST,
            LegacyKugouSearch.LITE_GROUPED_DIGEST,
        ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.KugouLite)),
        Binding(MusicSource.Local, "org.melox.local", Regex("[0-9a-f]{64}"), setOf(
            "1eff3e494d02f81d21a064581a3ebe0dbdd9aa86eb557a3f384ad17960bfcbac",
            "b587db27bc0393fda0116ce59943aa549a1bd5db14cf69a8b56417841825e05f",
            "9c202f6067cbae34766baece64bf4d91950c28fda4e5139280780a990d0b63e3",
            com.lladlam.melox.core.provider.local.LegacyLocalPlugin.CURRENT_ARCHIVE,
        ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Local)),
    ) }

    fun initialize(context: Context) = bindings.forEach { it.initialize(context) }
    fun forLegacy(source: MusicSource?) = bindings.firstOrNull { it.legacy == source }
    fun forPlugin(source: SourceId) = bindings.firstOrNull { it.source == source }
}
