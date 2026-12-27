package com.lladlam.melox.core.provider.qqmusic

import android.content.Context
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.ProviderTrackMetadata
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback
import kotlinx.coroutines.CancellationException

internal object LegacyQQMusicCatalog {
    val binding = LegacyPluginPlayback.Binding(
        MusicSource.QQMusic, "org.melox.qqmusic", Regex("[A-Za-z0-9]{1,40}"),
        setOf(
            "8fb0fce61acfe4b6f92481ad9a83e135636a355d073131751164b5346f34aeb2",
            "4edd7307c58f280d57e304b0a77abd04e2a7a3dba72d67fa6128305b0fac8c4c",
        ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.QQMusic),
        preferenceSuffix = "legacy_catalog_search",
    )

    suspend fun <T> search(
        context: Context?,
        capability: MusicCapability,
        page: Int,
        pageSize: Int,
        fetch: suspend (PluginMusicProvider, Int, Int) -> MusicPage<T>,
        remap: (T, (MusicResourceId) -> MusicResourceId) -> T,
    ): MusicPage<T>? {
        if (context == null) return null
        binding.initialize(context)
        if (!binding.enabled.value) return null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[binding.source] as? PluginMusicProvider ?: return null
        fun isCurrent() = registry[binding.source] === plugin && binding.approved(plugin.archiveDigest)
        if (!isCurrent() || !plugin.supports(capability)) return null
        return try {
            val result = qqMusicCatalogWindow(page.coerceAtLeast(1), pageSize.coerceIn(1, 50)) { index, size ->
                check(isCurrent())
                fetch(plugin, index, size)
            }
            val rows = result.items.map { row -> remap(row, ::legacyId) }
            check(isCurrent())
            result.copy(items = rows)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    internal fun legacyTrack(track: MusicTrack): MusicTrack {
        val id = legacyId(track.id)
        val media = track.albumTrackId?.also { require(binding.accepts(it)) }
        return track.copy(id = id, artists = track.artists.map { it.copy(id = it.id?.let(::legacyId)) },
            album = track.album?.let { it.copy(id = it.id?.let(::legacyId)) }, albumTrackId = null,
            providerMetadata = ProviderTrackMetadata.QQMusic(id.value, media))
    }

    private fun legacyId(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == binding.source && binding.accepts(id.value))
        return MusicResourceId(binding.legacy, id.value)
    }
}
