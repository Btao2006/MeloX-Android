package com.lladlam.melox.core.provider.local

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Catalog IDs are opaque. File access is restored exclusively from the local repository. */
internal class LegacyLocalCatalog(
    private val context: Context,
    private val records: () -> Map<String, LocalTrackRecord>,
    private val restore: (LocalTrackRecord) -> MusicTrack,
) {
    private val binding = LegacyLocalPlugin.search
    fun available(cap: MusicCapability) = LegacyLocalPlugin.provider(context, binding, cap) != null
    private fun local(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == binding.source && binding.accepts(id.value))
        return MusicResourceId(binding.legacy, id.value)
    }
    private fun external(id: MusicResourceId): MusicResourceId {
        require(id.sourceId.builtIn == binding.legacy && binding.accepts(id.value))
        return MusicResourceId(binding.source, id.value)
    }
    private fun mapAlbum(row: MusicAlbumSummary) = row.copy(id = local(row.id),
        artists = row.artists.map { it.copy(id = it.id?.let(::local)) })
    private fun mapArtist(row: MusicArtistSummary) = row.copy(id = local(row.id))
    private fun tracks(rows: List<MusicTrack>): List<MusicTrack> {
        val index = records()
        return rows.map { restore(requireNotNull(index[local(it.id).value])) }
    }
    private suspend fun <T> read(cap: MusicCapability, action: suspend PluginMusicProvider.(() -> Boolean) -> T): T? =
        withContext(Dispatchers.IO) {
            val plugin = LegacyLocalPlugin.provider(context, binding, cap) ?: return@withContext null
            fun current() = LegacyLocalPlugin.provider(context, binding, cap) === plugin
            plugin.action(::current).also { check(current()) { "本地音乐插件已切换，请刷新" } }
        }
    suspend fun albums(query: String, page: Int, size: Int) = read(MusicCapability.Albums) { current ->
        LegacyLocalPlugin.window(page, size, { p, n -> searchAlbums(query, p, n, current) }, map = ::mapAlbum)
    } ?: MusicPage(emptyList(), page, size, 0L)
    suspend fun artists(query: String, page: Int, size: Int) = read(MusicCapability.Artists) { current ->
        LegacyLocalPlugin.window(page, size, { p, n -> searchArtists(query, p, n, current) }, map = ::mapArtist)
    } ?: MusicPage(emptyList(), page, size, 0L)
    suspend fun album(row: MusicAlbumSummary, page: Int, size: Int) = read(MusicCapability.Albums) { current ->
        val request = row.copy(id = external(row.id))
        var summary = row
        val result = LegacyLocalPlugin.window(page, size, { p, n ->
            val detail = albumDetail(request, p, n, current)
            summary = mapAlbum(detail.summary)
            MusicPage(detail.tracks, p, n, detail.totalTracks, requireNotNull(detail.hasMore))
        }) { it }
        MusicAlbumDetail(summary, tracks(result.items), result.total, result.hasMore)
    } ?: error("请启用本地音乐插件后重试")
    suspend fun artist(row: MusicArtistSummary, page: Int, size: Int) = read(MusicCapability.Artists) { current ->
        val request = row.copy(id = external(row.id))
        var summary = row
        val result = LegacyLocalPlugin.window(page, size, { p, n ->
            val detail = artistDetail(request, p, n, current)
            summary = mapArtist(detail.summary)
            MusicPage(detail.tracks, p, n, detail.totalTracks, requireNotNull(detail.hasMore))
        }) { it }
        MusicArtistDetail(summary, tracks(result.items), result.total, result.hasMore)
    } ?: error("请启用本地音乐插件后重试")
}
