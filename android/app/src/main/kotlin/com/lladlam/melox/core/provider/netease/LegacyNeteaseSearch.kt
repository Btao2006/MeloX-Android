package com.lladlam.melox.core.provider.netease

import android.content.Context
import com.lladlam.melox.core.model.SearchSong
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.SourceId
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.network.normalizeNeteaseSongQuery
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LegacyNeteaseSearch {
    val binding = LegacyPluginPlayback.Binding(
        MusicSource.Netease, "org.melox.netease", Regex("[1-9][0-9]{0,18}"),
        setOf("ad43502e424a0c1218f22afb7a15fccef7d8ef8aad425cb3078d662a36210e19") + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Netease),
        preferenceSuffix = "legacy_search",
    )

    internal data class Selection(val plugin: PluginMusicProvider, val accountStamp: String?)

    internal fun selection(context: Context): Selection? {
        binding.initialize(context)
        if (!binding.enabled.value) return null
        val plugin = MeloXMusicProviders.pluginsOnly[binding.source] as? PluginMusicProvider ?: return null
        if (!binding.approved(plugin.archiveDigest) || !plugin.supports(MusicCapability.Search)) return null
        return Selection(plugin, PluginAccountVault(context, binding.source).sessionStamp())
    }

    private suspend fun <T> mappedPage(selected: Selection, query: String, page: Int, size: Int,
        current: () -> Boolean, map: (MusicTrack) -> T): MusicPage<T> {
        val result = selected.plugin.searchSongs(normalizeNeteaseSongQuery(query), page, size.coerceIn(1, 20), current)
        return MusicPage(result.items.map(map), result.page, result.pageSize, result.total, result.hasMore)
    }

    internal suspend fun fetchTrackPage(selected: Selection, query: String, page: Int, size: Int,
        current: () -> Boolean): MusicPage<MusicTrack> =
        mappedPage(selected, query, page, size, current) {
            legacyNeteaseCatalogTrack(it, binding.source, binding::accepts)
        }

    suspend fun search(context: Context, query: String, page: Int, pageSize: Int): MusicPage<SearchSong>? =
        withContext(Dispatchers.IO) {
            val selected = selection(context) ?: return@withContext null
            fun current() = selection(context) == selected
            try {
                mappedPage(selected, query, page, pageSize, ::current, ::legacySong).also { check(current()) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }

    internal fun legacySong(track: MusicTrack): SearchSong {
        fun numericId(source: SourceId, id: String): Long {
            require(source == binding.source && binding.accepts(id))
            return requireNotNull(id.toLongOrNull())
        }
        return SearchSong(
            id = numericId(track.id.sourceId, track.id.value),
            name = track.title,
            artists = track.artistText,
            album = track.album?.name.orEmpty(),
            albumId = track.album?.id?.let { numericId(it.sourceId, it.value) },
            artistId = track.artists.firstOrNull()?.id?.let { numericId(it.sourceId, it.value) },
            artworkUrl = track.artworkUrl,
            durationMs = track.durationMs ?: 0L,
            bestQuality = track.bestQuality,
            bestBitrate = track.bestBitrate,
        )
    }
}
