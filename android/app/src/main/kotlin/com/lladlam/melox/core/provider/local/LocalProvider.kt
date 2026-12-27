package com.lladlam.melox.core.provider.local

import android.content.Context
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.provider.AlbumCapability
import com.lladlam.melox.core.music.provider.ArtistCapability
import com.lladlam.melox.core.music.provider.CatalogSearchCapability
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.provider.MeloXUnifiedFavorites
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.LocalAggregationCapability
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.FavoriteStateCapability
import com.lladlam.melox.core.music.provider.FavoriteTracksCapability
import com.lladlam.melox.core.music.provider.PlaylistCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.lyrics.AmlldbLyricsClient
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import java.util.UUID

class LocalProvider(context: Context) : com.lladlam.melox.core.music.provider.PlaylistTransferDestination, MusicProvider, CatalogSearchCapability, AlbumCapability, ArtistCapability, SearchCapability, PlaybackCapability,
    LocalAggregationCapability, FavoriteStateCapability, FavoriteTracksCapability, PlaylistCapability, PlaylistWriteCapability, PlaylistSyncCapability, LyricsCapability,
    com.lladlam.melox.core.music.provider.PlaylistRemoveMemberCapability, com.lladlam.melox.core.music.provider.PlaylistReorderCapability {
    private val repository = LocalMusicRepository(context)
    private val appContext = context.applicationContext
    private val isUnifiedFavorites: (MusicPlaylistSummary) -> Boolean = { playlist ->
        playlist.id.sourceId.builtIn == MusicSource.Local && playlist.id.value == MeloXUnifiedFavorites.PlaylistId
    }

    override val source: MusicSource = MusicSource.Local
    override val displayName: String = source.displayName
    private val catalog = LegacyLocalCatalog(appContext, { repository.tracks().associateBy(LocalTrackRecord::fileKey) }) { it.toMusicTrack() }
    private val baseCapabilities = setOf(
        MusicCapability.IndexedLocalLibrary,
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Library,
        MusicCapability.Playlists,
        MusicCapability.PlaylistWrite,
        MusicCapability.PlaylistRemoveMember,
        MusicCapability.PlaylistReorder,
        MusicCapability.Favorites,
        MusicCapability.Lyrics,
    )

    override val capabilities: Set<MusicCapability>
        get() = baseCapabilities + listOf(MusicCapability.Albums, MusicCapability.Artists).filter(catalog::available)

    override suspend fun searchAlbums(query: String, page: Int, pageSize: Int) = catalog.albums(query, page, pageSize)
    override suspend fun searchArtists(query: String, page: Int, pageSize: Int) = catalog.artists(query, page, pageSize)
    override suspend fun albumDetail(album: MusicAlbumSummary, page: Int, pageSize: Int) = catalog.album(album, page, pageSize)
    override suspend fun artistDetail(artist: MusicArtistSummary, page: Int, pageSize: Int) = catalog.artist(artist, page, pageSize)
    override suspend fun searchPlaylists(query: String, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> {
        val binding = LegacyLocalPlugin.playlists
        val plugin = LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Playlists)
        if (plugin != null) {
            fun current() = LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Playlists) === plugin
            LegacyLocalPlugin.readOrFallback {
                val index = repository.playlists().associateBy(LocalPlaylist::id)
                val result = LegacyLocalPlugin.window(page, pageSize, { p, n -> plugin.searchPlaylists(query, p, n, ::current) }) {
                    require(it.id.sourceId == binding.source && it.id.value != MeloXUnifiedFavorites.PlaylistId)
                    requireNotNull(index[it.id.value]).toSummary()
                }
                check(current())
                result
            }?.let { return it }
        }
        val rows = repository.playlists().filter { it.id != MeloXUnifiedFavorites.PlaylistId && it.name.contains(query.trim(), true) }
        val start = ((page.coerceAtLeast(1) - 1L) * pageSize.coerceAtLeast(1)).coerceAtMost(rows.size.toLong()).toInt()
        return MusicPage(rows.drop(start).take(pageSize.coerceAtLeast(1)).map { it.toSummary() }, page, pageSize, rows.size.toLong())
    }

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceAtLeast(1)
        val binding = LegacyLocalPlugin.search
        val plugin = LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Search)
        if (plugin != null) {
            LegacyLocalPlugin.readOrFallback {
                val result = LegacyLocalPlugin.searchPage(safePage, safeSize) { index, size ->
                    check(LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Search) === plugin)
                    plugin.searchSongs(query.trim(), index, size)
                }
                val indexed = repository.tracks().associateBy(LocalTrackRecord::fileKey)
                val items = result.items.map { requireNotNull(indexed[it.value]).toMusicTrack() }
                check(LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Search) === plugin)
                MusicPage(items, result.page, result.pageSize, result.total, result.hasMore)
            }?.let { return it }
        }
        val keyword = query.trim()
        val all = repository.tracks().filter { it.matchesSearch(keyword) }
        val from = ((safePage.toLong() - 1) * safeSize).coerceAtMost(all.size.toLong()).toInt()
        return MusicPage(
            items = all.drop(from).take(safeSize).map { it.toMusicTrack() },
            page = safePage,
            pageSize = safeSize,
            total = all.size.toLong(),
        )
    }

    override suspend fun aggregationTracks(page: Int, pageSize: Int): MusicPage<MusicTrack> =
        searchSongs("", page, pageSize)

    override suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution {
        require(track.id.sourceId.builtIn == source)
        val record = repository.track(track.id.value) ?: return PlaybackResolution.Unavailable("本地歌曲记录不存在")
        val uri = LocalFileAccess.resolve(appContext, repository, record)
            ?: return PlaybackResolution.Unavailable("本地歌曲的目录或系统音频权限不可用")
        return PlaybackResolution.Playable(url = uri.toString(), requestedQuality = quality,
            nativeMediaCurrent = { LocalFileAccess.permitted(appContext, repository, record) })
    }

    override suspend fun favoriteTracks(): List<MusicTrack> =
        indexedLocalFavoriteTracks(repository.tracks())

    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) {
        val plugin = favoritePlugin(track)
        if (plugin == null) {
            repository.setFavorite(track.id.value, favorite)
        } else {
            // A failed response can arrive after the shared index has accepted the write.
            plugin.setFavorite(track.copy(id = MusicResourceId(plugin.sourceId, track.id.value)), favorite)
        }
    }

    override suspend fun isFavorite(track: MusicTrack): Boolean {
        val plugin = favoritePlugin(track)
        if (plugin != null) {
            LegacyLocalPlugin.readOrFallback {
                val value = plugin.isFavorite(track.copy(id = MusicResourceId(plugin.sourceId, track.id.value)))
                check(favoritePlugin(track) === plugin)
                value
            }?.let { return it }
        }
        return repository.track(track.id.value)?.isFavorite == true
    }

    private fun favoritePlugin(track: MusicTrack) = LegacyLocalPlugin.favorites.let { binding ->
        if (track.id.sourceId.builtIn != source || !binding.accepts(track.id.value)) null
        else LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Favorites)
    }

    override suspend fun lyrics(track: MusicTrack): LyricsDocument {
        val local = repository.track(track.id.value) ?: return LyricsDocument(emptyList())
        local.cachedLyrics?.let { cached ->
            val binding = LegacyLocalPlugin.lyrics
            if (track.id.sourceId.builtIn == source && binding.accepts(track.id.value)) {
                val plugin = LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Lyrics)
                if (plugin != null) {
                    LegacyLocalPlugin.readOrFallback {
                        val wire = plugin.lyrics(track.copy(id = MusicResourceId(plugin.sourceId, track.id.value)))
                        check(LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Lyrics) === plugin)
                        LegacyLocalPlugin.restoreLyricMetadata(wire, cached)
                    }?.let { return it }
                }
            }
            return cached
        }
        val id = local.recognizedNeteaseId
            ?: return LyricsDocument(emptyList())
        val document = AmlldbLyricsClient().lyrics(id)
        if (document.lines.isNotEmpty() && repository.updateLyrics(local, document)) return document
        val current = repository.track(local.fileKey)
        return if (current != null && current.matchesFileSnapshot(local) && current.recognizedNeteaseId == id) {
            current.cachedLyrics ?: document
        } else LyricsDocument(emptyList())
    }

    override suspend fun writablePlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> {
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceAtLeast(1)
        val binding = LegacyLocalPlugin.playlists
        val plugin = LegacyLocalPlugin.provider(appContext, binding, MusicCapability.PlaylistWrite)
        if (plugin != null) {
            LegacyLocalPlugin.readOrFallback {
                val result = LegacyLocalPlugin.window(safePage, safeSize, plugin::writablePlaylists) { summary ->
                    check(summary.id.sourceId == binding.source && summary.id.value != MeloXUnifiedFavorites.PlaylistId)
                    summary.id.value
                }
                val indexed = repository.playlists().associateBy(LocalPlaylist::id)
                val entries = result.items.map { requireNotNull(indexed[it]).toSummary() }
                check(LegacyLocalPlugin.provider(appContext, binding, MusicCapability.PlaylistWrite) === plugin)
                MusicPage(entries, result.page, result.pageSize, result.total, result.hasMore)
            }?.let { return it }
        }
        val all = repository.playlists().filterNot { it.id == MeloXUnifiedFavorites.PlaylistId }.map { it.toSummary() }
        val from = ((safePage.toLong() - 1) * safeSize).coerceAtMost(all.size.toLong()).toInt()
        return MusicPage(all.drop(from).take(safeSize), safePage, safeSize, all.size.toLong())
    }

    private fun LocalPlaylist.toSummary() = MusicPlaylistSummary(
        id = MusicResourceId(source, id), title = name, trackCount = trackKeys.size, isEditable = true,
    )

    override suspend fun playlistDetail(
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
    ): MusicPlaylistDetail {
        if (isUnifiedFavorites(playlist)) {
            val tracks = MeloXUnifiedFavorites.tracks(appContext)
            return MusicPlaylistDetail(
                playlist.copy(trackCount = tracks.size),
                tracks,
                tracks.size.toLong(),
            )
        }
        val binding = LegacyLocalPlugin.playlists
        val plugin = LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Playlists)
        if (plugin != null && playlist.id.sourceId.builtIn == source) {
            LegacyLocalPlugin.readOrFallback {
                // Legacy callers expect the entire playlist regardless of the requested page.
                val target = playlist.copy(id = MusicResourceId(binding.source, playlist.id.value))
                val result = LegacyLocalPlugin.window(1, 1000, { index, size ->
                    val detail = plugin.playlistDetail(target, index, size)
                    check(requireNotNull(detail.total) <= 1000)
                    MusicPage(detail.tracks, index, size, detail.total, requireNotNull(detail.hasMore))
                }, distinct = false) { track ->
                    check(track.id.sourceId == binding.source)
                    track.id.value
                }
                val detail = localPlaylistDetail(playlist)
                check(result.items == detail.tracks.map { it.id.value })
                check(LegacyLocalPlugin.provider(appContext, binding, MusicCapability.Playlists) === plugin)
                detail
            }?.let { return it }
        }
        return localPlaylistDetail(playlist)
    }

    private fun localPlaylistDetail(summary: MusicPlaylistSummary): MusicPlaylistDetail = repository.transaction {
        val playlist = repository.playlists().firstOrNull { it.id == summary.id.value }
            ?: return@transaction MusicPlaylistDetail(summary, emptyList(), 0)
        val indexed = repository.tracks().associateBy { it.fileKey }
        val members = LocalPlaylistMembers(playlist)
        val visible = playlist.trackKeys.mapIndexedNotNull { i, key -> indexed[key]?.let { it.toMusicTrack() to members.id(i) } }
        MusicPlaylistDetail(summary.copy(trackCount = visible.size), visible.map { it.first }, visible.size.toLong(),
            memberIds = visible.map { it.second }, preservesRepeatedTracks = true)
    }

    private fun playlistPlugin(playlist: MusicPlaylistSummary, capability: MusicCapability): PluginMusicProvider? {
        if (playlist.id.sourceId.builtIn != source || isUnifiedFavorites(playlist)) return null
        return LegacyLocalPlugin.provider(appContext, LegacyLocalPlugin.playlists, capability)
    }

    private fun MusicPlaylistSummary.forPlugin(plugin: PluginMusicProvider) =
        copy(id = MusicResourceId(plugin.sourceId, id.value), isEditable = true)

    override suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        if (isUnifiedFavorites(playlist)) {
            MeloXUnifiedFavorites.set(appContext, track, true)
            return
        }
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistWrite)
        if (plugin != null && track.id.sourceId.builtIn == source &&
            repository.track(track.id.value) != null && repository.playlists().any { it.id == playlist.id.value }) {
            plugin.addTrackToPlaylist(track.copy(id = MusicResourceId(plugin.sourceId, track.id.value)), playlist.forPlugin(plugin))
            return
        }
        repository.transaction {
            val current = repository.playlists().firstOrNull { it.id == playlist.id.value }
                ?: LocalPlaylist(playlist.id.value, playlist.title)
            repository.savePlaylist(current.withTrack(track.id.value))
        }
    }

    override fun bindDestination(stillSelected: () -> Boolean): com.lladlam.melox.core.music.provider.TransferWriter? {
        // Account-less local storage is pinned by source selection. When a plugin route is enabled
        // it must bind its own writer; never switch an in-flight transfer to/from that route.
        val route = LegacyLocalPlugin.playlists
        route.initialize(appContext)
        if (route.enabled.value) return null
        val active = { stillSelected() && !route.enabled.value }
        return com.lladlam.melox.core.music.provider.guardedTransferWriter(active, { title ->
            repository.transaction {
                check(active())
                val row = LocalPlaylist(UUID.randomUUID().toString(), title.ifBlank { "本地歌单" })
                repository.savePlaylist(row)
                MusicPlaylistSummary(MusicResourceId(source, row.id), row.name, isEditable = true)
            }
        }, { track, destination ->
            require(track.id.sourceId.builtIn == source && destination.id.sourceId.builtIn == source)
            repository.transaction {
                check(active() && !isUnifiedFavorites(destination))
                val row = checkNotNull(repository.playlists().find { it.id == destination.id.value })
                check(repository.track(track.id.value) != null)
                repository.savePlaylist(row.withTrack(track.id.value))
            }
        })
    }

    override suspend fun createPlaylist(name: String): MusicPlaylistSummary {
        val plugin = LegacyLocalPlugin.provider(appContext, LegacyLocalPlugin.playlists, MusicCapability.PlaylistCreate)
        val title = name.ifBlank { "本地歌单" }
        if (plugin != null && title == title.trim() && title.length <= 4096) {
            val created = plugin.createPlaylist(title)
            return created.copy(id = MusicResourceId(source, created.id.value))
        }
        val playlist = LocalPlaylist(UUID.randomUUID().toString(), title)
        repository.savePlaylist(playlist)
        return MusicPlaylistSummary(MusicResourceId(source, playlist.id), playlist.name, trackCount = 0)
    }

    override val canDeletePlaylists = true
    // Unified Favorites and old cached pages have no per-entry token.
    override val allowsUniqueTrackRemovalWithoutMembers = true
    override val allowsTrackReorderWithoutMembers = true

    override suspend fun deletePlaylist(playlist: MusicPlaylistSummary) {
        if (isUnifiedFavorites(playlist)) return
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistDelete)
        if (plugin != null && repository.playlists().any { it.id == playlist.id.value }) {
            plugin.deletePlaylist(playlist.forPlugin(plugin))
            return
        }
        repository.removePlaylist(playlist.id.value)
    }

    override suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) {
        if (isUnifiedFavorites(playlist)) return
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistRename)
        if (plugin != null && name.isNotBlank() && name == name.trim() && name.length <= 4096 &&
            repository.playlists().any { it.id == playlist.id.value }) {
            plugin.renamePlaylist(playlist.forPlugin(plugin), name)
            return
        }
        repository.transaction {
            repository.playlists().firstOrNull { it.id == playlist.id.value }?.let {
                repository.savePlaylist(it.copy(name = name.ifBlank { it.name }))
            }
        }
    }

    override suspend fun removeTrackFromPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        if (isUnifiedFavorites(playlist)) {
            MeloXUnifiedFavorites.set(appContext, track, false)
            return
        }
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistRemoveMember)
        if (plugin != null && track.id.sourceId.builtIn == source && track.id.value.length <= 1024 &&
            repository.playlists().firstOrNull { it.id == playlist.id.value }?.trackKeys?.count { it == track.id.value } == 1) {
            plugin.removePlaylistMember(playlist.forPlugin(plugin), track.id.value)
            return
        }
        repository.transaction {
            repository.playlists().firstOrNull { it.id == playlist.id.value }?.let {
                val updated = it.withoutUniqueTrack(track.id.value)
                if (updated !== it) repository.savePlaylist(updated)
            }
        }
    }

    override suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String) {
        require(playlist.id.sourceId.builtIn == source && !isUnifiedFavorites(playlist))
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistRemoveMember)
        if (plugin != null) {
            plugin.removePlaylistMember(playlist.forPlugin(plugin), memberId)
            return
        }
        repository.transaction {
            val current = repository.playlists().firstOrNull { it.id == playlist.id.value } ?: error("NOT_FOUND")
            val position = LocalPlaylistMembers(current).position(memberId)
            repository.savePlaylist(current.copy(trackKeys = current.trackKeys.toMutableList().apply { removeAt(position) }))
        }
    }

    override suspend fun movePlaylistMember(playlist: MusicPlaylistSummary, memberId: String, anchorId: String, before: Boolean) {
        require(playlist.id.sourceId.builtIn == source && !isUnifiedFavorites(playlist))
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistReorder)
        if (plugin != null) {
            plugin.movePlaylistMember(playlist.forPlugin(plugin), memberId, anchorId, before)
            return
        }
        repository.transaction {
            val current = repository.playlists().firstOrNull { it.id == playlist.id.value } ?: error("NOT_FOUND")
            val members = LocalPlaylistMembers(current)
            val from = members.position(memberId)
            val anchor = members.position(anchorId)
            require(from != anchor)
            val at = anchor - (if (from < anchor) 1 else 0) + (if (before) 0 else 1)
            if (at != from) {
                val keys = current.trackKeys.toMutableList()
                val moved = keys.removeAt(from)
                keys.add(at, moved)
                repository.savePlaylist(current.copy(trackKeys = keys))
            }
        }
    }

    override suspend fun reorderPlaylistTrack(playlist: MusicPlaylistSummary, track: MusicTrack, newIndex: Int) {
        if (isUnifiedFavorites(playlist)) {
            MeloXUnifiedFavorites.reorder(appContext, track, newIndex)
            return
        }
        val plugin = playlistPlugin(playlist, MusicCapability.PlaylistReorder)
        if (plugin != null && track.id.sourceId.builtIn == source) {
            val keys = repository.playlists().firstOrNull { it.id == playlist.id.value }?.trackKeys
            if (keys != null && track.id.value in keys && keys.size == keys.toSet().size) {
                val remaining = keys.filterNot { it == track.id.value }
                val index = newIndex.coerceIn(0, remaining.size)
                if (index == keys.indexOf(track.id.value)) return
                val successor = remaining.getOrNull(index)
                val anchor = successor ?: remaining.last()
                plugin.movePlaylistMember(playlist.forPlugin(plugin), track.id.value, anchor, before = successor != null)
                return
            }
        }
        repository.transaction {
            repository.playlists().firstOrNull { it.id == playlist.id.value }?.let {
                val keys = it.trackKeys.toMutableList()
                check(keys.count { key -> key == track.id.value } == 1) { "请刷新本地歌单以按成员排序" }
                val moved = keys.removeAt(keys.indexOf(track.id.value))
                keys.add(newIndex.coerceIn(0, keys.size), moved)
                repository.savePlaylist(it.copy(trackKeys = keys))
            }
        }
    }
}
