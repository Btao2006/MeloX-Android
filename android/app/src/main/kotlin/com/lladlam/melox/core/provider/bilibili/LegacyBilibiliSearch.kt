package com.lladlam.melox.core.provider.bilibili

import android.content.Context
import com.lladlam.melox.core.music.model.MusicAccountSummary
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object LegacyBilibiliSearch {
    private const val FOLDER_RELEASE = "2a0e1728c83d06254949294ec42acaee1b7b5b9ef694ed5b053b10401cd74ad2"
    private const val DETAIL_RELEASE = "07ff3ea4b7d5b5d1e3a83a9f1c626a1388c7a29ce07a01a57497635e0047f45a"
    private val trustedDigests = setOf(
        "7eee5ca254a2cac8901b61640a9cb000a0d1a09b8fee71efb16db53bf0c66c05",
        "281274c59561fae18794844e90b5b7e22fb8c4decefa7490a6abdc1fd353b1b1",
        FOLDER_RELEASE, DETAIL_RELEASE,
    ) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Bilibili)
    private val resourcePattern = BilibiliLegacyCatalogTrack.identity
    val binding = LegacyPluginPlayback.Binding(
        MusicSource.Bilibili, "org.melox.bilibili", resourcePattern, trustedDigests + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Bilibili),
        preferenceSuffix = "legacy_guest_search",
    )
    val playback = LegacyPluginPlayback.Binding(
        MusicSource.Bilibili, "org.melox.bilibili", resourcePattern, trustedDigests,
    )

    val library = LegacyPluginPlayback.Binding(
        MusicSource.Bilibili, "org.melox.bilibili", Regex("(?:season:[1-9][0-9]{0,15}:)?[1-9][0-9]{0,15}"),
        setOf(FOLDER_RELEASE, DETAIL_RELEASE) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Bilibili), preferenceSuffix = "legacy_library",
    )

    data class LibrarySelection(val plugin: PluginMusicProvider, val stamp: String)

    fun librarySelection(context: Context, detail: Boolean): LibrarySelection? {
        library.initialize(context)
        if (!library.enabled.value) return null
        val plugin = MeloXMusicProviders.pluginsOnly[library.source] as? PluginMusicProvider ?: return null
        if (!library.approved(plugin.archiveDigest) || !plugin.supports(MusicCapability.Library)) return null
        if (detail && (!plugin.supports(MusicCapability.Playlists) || (plugin.archiveDigest != DETAIL_RELEASE &&
            plugin.archiveDigest !in com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Bilibili)))) return null
        return try {
            val stamp = PluginAccountVault(context, plugin.sourceId).sessionStamp() ?: return null
            if (stamp.substringBefore('\n').isEmpty()) null else LibrarySelection(plugin, stamp)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    suspend fun account(context: Context, userId: String, current: () -> Boolean): MusicAccountSummary? =
        libraryCall(context, userId, MusicCapability.Library, current) { _, _, account ->
            account.copy(sourceId = com.lladlam.melox.core.music.model.SourceId.fromBuiltIn(MusicSource.Bilibili))
        }

    suspend fun folders(
        context: Context,
        userId: String,
        page: Int,
        pageSize: Int,
        expected: LibrarySelection,
        legacyIsCurrent: () -> Boolean,
    ): MusicPage<MusicPlaylistSummary>? {
        if (page <= 0 || pageSize !in 1..100) return null
        return libraryCall(context, userId, MusicCapability.Library, legacyIsCurrent, expected) { plugin, stillCurrent, _ ->
            legacyFolders(plugin.userPlaylists(page, pageSize, stillCurrent))
        }
    }

    suspend fun folderDetail(
        context: Context,
        userId: String,
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
        expected: LibrarySelection,
        legacyIsCurrent: () -> Boolean,
    ): MusicPlaylistDetail? {
        if (playlist.id.sourceId.builtIn != library.legacy || !library.accepts(playlist.id.value)) return null
        val target = playlist.copy(id = MusicResourceId(library.source, playlist.id.value))
        return libraryCall(context, userId, MusicCapability.Playlists, legacyIsCurrent, expected) { plugin, stillCurrent, _ ->
            loadFolderDetail(playlist, page, pageSize) { index ->
                plugin.playlistDetail(target, index, 100, stillCurrent)
            }
        }
    }

    internal suspend fun loadFolderDetail(
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
        fetch: suspend (Int) -> MusicPlaylistDetail,
    ): MusicPlaylistDetail? {
        val size = pageSize.coerceIn(1, 20)
        if (page <= 0 || size % 5 != 0) return null
        val chunks = size / 5
        if (page.toLong() * chunks > Int.MAX_VALUE) return null
        val last = page * chunks
        val tracks = mutableListOf<MusicTrack>()
        var summary = playlist.copy(isEditable = false)
        var hasMore = false
        var videoCount: Int? = null
        for (index in (last - chunks + 1)..last) {
            val detail = fetch(index)
            require(detail.summary.id == MusicResourceId(library.source, playlist.id.value))
            detail.summary.trackCount?.let { count ->
                check(videoCount == null || videoCount == count) { "CONFLICT" }
                videoCount = count
            }
            summary = summary.copy(
                title = detail.summary.title,
                artworkUrl = summary.artworkUrl ?: detail.summary.artworkUrl,
                creatorName = detail.summary.creatorName ?: summary.creatorName,
                description = detail.summary.description ?: summary.description,
                trackCount = detail.summary.trackCount ?: summary.trackCount,
            )
            tracks += detail.tracks.map(::legacyTrack)
            hasMore = detail.hasMore == true
            if (!hasMore) break
        }
        if (hasMore && tracks.isEmpty()) return null
        // The count in the upstream summary counts videos, not expanded audio parts.
        return MusicPlaylistDetail(summary, tracks, total = null, hasMore = hasMore, preservesRepeatedTracks = true)
    }

    private suspend fun <T> libraryCall(
        context: Context,
        userId: String,
        capability: MusicCapability,
        legacyIsCurrent: () -> Boolean,
        expected: LibrarySelection? = null,
        fetch: suspend (PluginMusicProvider, () -> Boolean, MusicAccountSummary) -> T,
    ): T? = withContext(Dispatchers.IO) {
        if (!legacyIsCurrent()) return@withContext null
        val detail = capability == MusicCapability.Playlists
        val selection = librarySelection(context, detail) ?: return@withContext null
        if (expected != null && expected != selection) return@withContext null
        val plugin = selection.plugin
        val vault = PluginAccountVault(context, plugin.sourceId)
        val registry = MeloXMusicProviders.pluginsOnly
        try {
            fun stillCurrent() = legacyIsCurrent() && vault.sessionStamp() == selection.stamp &&
                registry[library.source] === plugin && library.approved(plugin.archiveDigest)
            val account = plugin.accountSummary(::stillCurrent) ?: return@withContext null
            if (account.id != userId || !stillCurrent()) return@withContext null
            fetch(plugin, ::stillCurrent, account).takeIf { stillCurrent() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (com.lladlam.melox.core.plugin.PluginErrors.code(failure) == "RATE_LIMITED") throw failure
            null
        }
    }

    internal fun legacyFolders(page: MusicPage<MusicPlaylistSummary>): MusicPage<MusicPlaylistSummary> =
        page.copy(items = page.items.map { folder ->
            require(folder.id.sourceId == library.source && library.accepts(folder.id.value))
            folder.copy(id = MusicResourceId(library.legacy, folder.id.value), isEditable = false)
        })

    suspend fun search(
        context: Context,
        query: String,
        page: Int,
        pageSize: Int,
        legacyIsGuest: () -> Boolean,
    ): MusicPage<MusicTrack>? {
        if (window(page, pageSize) == null) return null
        return guestCall(context, binding, MusicCapability.Search, legacyIsGuest) { plugin, stillCurrent ->
            loadPage(page, pageSize) { index, size -> plugin.searchSongs(query, index, size, stillCurrent) }
        }
    }

    suspend fun <T> guestCall(
        context: Context,
        route: LegacyPluginPlayback.Binding,
        capability: MusicCapability,
        legacyIsGuest: () -> Boolean,
        call: suspend (PluginMusicProvider, () -> Boolean) -> T,
    ): T? = withContext(Dispatchers.IO) {
        route.initialize(context)
        if (!route.enabled.value || !legacyIsGuest()) return@withContext null
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[route.source] as? PluginMusicProvider ?: return@withContext null
        if (!route.approved(plugin.archiveDigest) || !plugin.supports(capability)) return@withContext null
        val vault = PluginAccountVault(context, plugin.sourceId)
        try {
            val stamp = vault.sessionStamp()
            if (!stamp?.substringBefore('\n').isNullOrEmpty()) return@withContext null
            fun isCurrent() = legacyIsGuest() && vault.sessionStamp() == stamp &&
                registry[route.source] === plugin && route.approved(plugin.archiveDigest)
            call(plugin, ::isCurrent).takeIf { isCurrent() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun window(page: Int, pageSize: Int): Pair<IntRange, Int>? {
        if (page <= 0 || pageSize !in 1..50) return null
        // The released plugin translates these sizes into contiguous upstream windows.
        val size = listOf(5, 4, 2, 1).first { pageSize % it == 0 }
        val chunks = pageSize / size
        if (chunks > 10 || page.toLong() * chunks > Int.MAX_VALUE) return null
        val last = page * chunks
        return ((last - chunks + 1)..last) to size
    }

    internal suspend fun loadPage(
        page: Int,
        pageSize: Int,
        fetch: suspend (Int, Int) -> MusicPage<MusicTrack>,
    ): MusicPage<MusicTrack>? {
        val (pages, size) = window(page, pageSize) ?: return null
        val tracks = mutableListOf<MusicTrack>()
        var hasMore = false
        for (index in pages) {
            val result = fetch(index, size)
            tracks += result.items.map(::legacyTrack)
            hasMore = result.hasMore
            if (!hasMore) break
        }
        // A whole window of filtered/failed rows cannot advance the legacy UI reliably.
        if (tracks.isEmpty() && hasMore) return null
        return MusicPage(tracks, page, pageSize, hasMore = hasMore)
    }

    private fun legacyTrack(track: MusicTrack): MusicTrack = BilibiliLegacyCatalogTrack.project(track, binding.source)
}
