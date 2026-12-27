package com.lladlam.melox.core.provider.jellyfin

import android.content.Context
import com.lladlam.melox.core.lyrics.LyricsDocument
import com.lladlam.melox.core.lyrics.withoutPlaceholderLyrics
import com.lladlam.melox.core.music.provider.LyricsCapability
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.audioQualityForBitrate
import com.lladlam.melox.core.music.model.MusicAlbumRef
import com.lladlam.melox.core.music.model.MusicAlbumDetail
import com.lladlam.melox.core.music.model.MusicAlbumSummary
import com.lladlam.melox.core.music.model.MusicArtistRef
import com.lladlam.melox.core.music.model.MusicArtistDetail
import com.lladlam.melox.core.music.model.MusicArtistSummary
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.model.PlaybackResolution
import com.lladlam.melox.core.music.model.TrackAvailability
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.music.provider.MusicProvider
import com.lladlam.melox.core.music.provider.PlaybackCapability
import com.lladlam.melox.core.music.provider.SearchCapability
import com.lladlam.melox.core.music.provider.CatalogSearchCapability
import com.lladlam.melox.core.music.provider.ScopedCatalogTrackCollectionCapability
import com.lladlam.melox.core.music.provider.ScopedPlaylistCollectionCapability
import com.lladlam.melox.core.music.provider.collectAlbumTracks
import com.lladlam.melox.core.music.provider.collectArtistTracks
import com.lladlam.melox.core.music.provider.collectPlaylistPages
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.music.provider.UserLibraryCapability
import com.lladlam.melox.core.music.provider.FavoriteStateCapability
import com.lladlam.melox.core.music.provider.FavoriteToggleCapability
import com.lladlam.melox.core.music.provider.FavoriteTracksCapability
import com.lladlam.melox.core.music.provider.PlaylistWriteCapability
import com.lladlam.melox.core.music.provider.PlaylistSyncCapability
import com.lladlam.melox.core.music.provider.PlaylistRemoveMemberCapability
import com.lladlam.melox.core.music.provider.PlaylistReorderCapability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject

class JellyfinProvider(
    private val sessionProvider: () -> JellyfinSession,
    httpClient: OkHttpClient,
    private val context: Context? = null,
) : com.lladlam.melox.core.music.provider.PlaylistTransferDestination, MusicProvider, SearchCapability, PlaybackCapability, LyricsCapability, CatalogSearchCapability,
    ScopedCatalogTrackCollectionCapability, ScopedPlaylistCollectionCapability, UserLibraryCapability, FavoriteStateCapability, FavoriteToggleCapability, FavoriteTracksCapability,
    PlaylistWriteCapability, PlaylistSyncCapability, PlaylistRemoveMemberCapability, PlaylistReorderCapability {
    private val api = JellyfinApiClient(httpClient)

    override val source = MusicSource.Jellyfin
    override val displayName = source.displayName
    override val capabilities = setOf(
        MusicCapability.Search,
        MusicCapability.Playback,
        MusicCapability.Lyrics,
        MusicCapability.Library,
        MusicCapability.Albums,
        MusicCapability.Artists,
        MusicCapability.Playlists,
        MusicCapability.Favorites,
    )

    override suspend fun searchSongs(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> =
        LegacyJellyfinSearch.read(context, sessionProvider, MusicCapability.Search) { plugin, current ->
            val result = plugin.searchSongs(query, page.coerceAtLeast(1), pageSize.coerceIn(1, 100), current)
            result.copy(items = result.items.map(LegacyJellyfinSearch::legacyTrack))
        } ?: withContext(Dispatchers.IO) {
            val session = requireSession()
            val size = pageSize.coerceIn(1, 100)
            val json = api.get(
                session,
                "/Users/${session.userId}/Items",
                mapOf(
                    "IncludeItemTypes" to "Audio",
                    "Recursive" to "true",
                    "SearchTerm" to query,
                    "StartIndex" to ((page - 1).coerceAtLeast(0) * size).toString(),
                    "Limit" to size.toString(),
                    "SortBy" to "SortName",
                ),
            )
            val items = json.optJSONArray("Items") ?: return@withContext MusicPage(emptyList(), page, size, 0L)
            val tracks = buildList {
                for (index in 0 until items.length()) items.optJSONObject(index)?.let { add(toTrack(it)) }
            }
            MusicPage(tracks, page, size, json.optLong("TotalRecordCount").takeIf { it > 0L })
        }

    override suspend fun resolvePlayback(track: MusicTrack, quality: AudioQualityTier): PlaybackResolution =
        withContext(Dispatchers.IO) {
            require(track.id.source == source) { "只能播放 Jellyfin 曲目" }
            val app = context
            val snapshot = app?.let(JellyfinSessionStore::snapshot)
            val session = requireSession()
            val current = if (app != null) {
                { JellyfinSessionStore.snapshot(app) == snapshot }
            } else {
                { sessionProvider() == session }
            }
            resolveJellyfinNativePlayback(track, quality, session, current)
        }

    override suspend fun lyrics(track: MusicTrack): LyricsDocument {
        val route = LegacyJellyfinSearch.lyrics
        if (track.id.sourceId.builtIn != source || !route.accepts(track.id.value)) return LyricsDocument(emptyList())
        return withContext(Dispatchers.IO) {
            LegacyJellyfinSearch.readScoped(context, route, sessionProvider, MusicCapability.Lyrics) { plugin, stillCurrent ->
                val mapped = track.copy(id = LegacyJellyfinSearch.pluginId(track.id))
                plugin.lyrics(mapped, stillCurrent).withoutPlaceholderLyrics().takeIf { it.lines.isNotEmpty() }
            } ?: LyricsDocument(emptyList())
        }
    }

    override suspend fun searchAlbums(query: String, page: Int, pageSize: Int): MusicPage<MusicAlbumSummary> =
        LegacyJellyfinSearch.read(context, sessionProvider, MusicCapability.Albums) { plugin, current ->
            val result = plugin.searchAlbums(query, page.coerceAtLeast(1), pageSize.coerceIn(1, 100), current)
            result.copy(items = result.items.map { row ->
                row.copy(
                    id = LegacyJellyfinSearch.legacyId(row.id),
                    artists = row.artists.map { it.copy(id = it.id?.let(LegacyJellyfinSearch::legacyId)) },
                )
            })
        } ?: withContext(Dispatchers.IO) { itemPage("MusicAlbum", query, page, pageSize) { toAlbum(it) } }

    override suspend fun searchArtists(query: String, page: Int, pageSize: Int): MusicPage<MusicArtistSummary> =
        LegacyJellyfinSearch.read(context, sessionProvider, MusicCapability.Artists) { plugin, current ->
            val result = plugin.searchArtists(query, page.coerceAtLeast(1), pageSize.coerceIn(1, 100), current)
            result.copy(items = result.items.map { row ->
                row.copy(id = LegacyJellyfinSearch.legacyId(row.id))
            })
        } ?: withContext(Dispatchers.IO) { itemPage("MusicArtist", query, page, pageSize) { toArtist(it) } }

    override suspend fun searchPlaylists(query: String, page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        LegacyJellyfinSearch.read(context, sessionProvider, MusicCapability.Playlists) { plugin, current ->
            val result = plugin.searchPlaylists(query, page.coerceAtLeast(1), pageSize.coerceIn(1, 100), current)
            result.copy(items = result.items.map { row ->
                row.copy(id = LegacyJellyfinSearch.legacyId(row.id), isEditable = null)
            })
        } ?: withContext(Dispatchers.IO) { itemPage("Playlist", query, page, pageSize) { toPlaylist(it) } }

    override suspend fun accountSummary() = sessionProvider().takeIf { it.isLoggedIn }?.let {
        com.lladlam.melox.core.music.model.MusicAccountSummary(source, it.userId, it.userName, subtitle = it.serverUrl)
    }

    override suspend fun userPlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        LegacyJellyfinSearch.read(context, sessionProvider, MusicCapability.Library) { plugin, current ->
            val result = plugin.userPlaylists(page.coerceAtLeast(1), pageSize.coerceIn(1, 100), current)
            result.copy(items = result.items.map { row ->
                row.copy(id = LegacyJellyfinSearch.legacyId(row.id))
            })
        } ?: withContext(Dispatchers.IO) { itemPage("Playlist", "", page, pageSize) { toPlaylist(it) } }

    override suspend fun playlistDetail(playlist: MusicPlaylistSummary, page: Int, pageSize: Int): MusicPlaylistDetail =
        withPlaylistPages(playlist, pageSize) { load -> load(page.coerceAtLeast(1)) }

    override suspend fun playlistCollection(playlist: MusicPlaylistSummary, pageSize: Int): MusicPlaylistDetail =
        withPlaylistPages(playlist, pageSize.coerceIn(1, 200)) { load ->
            // A fresh validator per attempt lets an obsolete plugin pass be discarded wholesale.
            val validator = JellyfinPlaylistConsistency()
            collectPlaylistPages(playlist) { page -> load(page).also(validator::checkPage) }
        }

    private suspend fun <T : Any> withPlaylistPages(
        playlist: MusicPlaylistSummary, pageSize: Int, collect: suspend (suspend (Int) -> MusicPlaylistDetail) -> T,
    ): T {
        require(playlist.id.sourceId.builtIn == source && pageSize in 1..200)
        return withJellyfinPages(MusicCapability.Playlists, collect,
            pluginPage = { plugin, current, page -> pluginPlaylistPage(plugin, current, playlist, page, pageSize) },
            nativePage = { session, page -> nativePlaylistPage(session, playlist, page, pageSize) },
        )
    }

    private suspend fun pluginPlaylistPage(
        plugin: PluginMusicProvider, current: () -> Boolean, playlist: MusicPlaylistSummary, page: Int, pageSize: Int,
    ): MusicPlaylistDetail {
        val target = playlist.copy(id = LegacyJellyfinSearch.pluginId(playlist.id))
        val window = LegacyJellyfinSearch.detailWindow(page.coerceAtLeast(1), pageSize)
        val rows = mutableListOf<Pair<MusicTrack, String?>>()
        var total: Long? = null
        var summary = playlist
        var hasMore = false
        for (index in window.pages) {
            val detail = plugin.playlistDetail(target, index, window.width, current)
            require(detail.total == null || total == null || detail.total == total) { "Jellyfin 歌单已变化，请刷新" }
            total = detail.total ?: total
            if (index == window.pages.first) summary = detail.summary.copy(id = playlist.id,
                artworkUrl = detail.summary.artworkUrl ?: playlist.artworkUrl)
            else require(summary.isEditable == detail.summary.isEditable) { "Jellyfin 歌单权限已变化，请刷新" }
            rows += detail.tracks.mapIndexed { offset, track ->
                LegacyJellyfinSearch.legacyTrack(track) to detail.memberIds?.get(offset)
            }
            hasMore = detail.hasMore == true
            if (!hasMore) break
            require(detail.tracks.size == window.width) { "Jellyfin 歌单分页不完整" }
        }
        val selected = rows.drop(window.skip).take(window.take)
        val members = selected.mapNotNull { it.second }
        return MusicPlaylistDetail(summary, selected.map { it.first }, total, hasMore || rows.size > window.skip + window.take,
            members.takeIf { it.size == selected.size && it.all(LegacyJellyfinSearch.playlistWrites::accepts) && it.toSet().size == it.size }, preservesRepeatedTracks = true)
    }

    private fun nativePlaylistPage(
        session: JellyfinSession, playlist: MusicPlaylistSummary, page: Int, pageSize: Int,
    ): MusicPlaylistDetail {
        val json = api.get(session, "/Playlists/${playlist.id.value}/Items", mapOf(
            "UserId" to session.userId,
            "StartIndex" to ((page.coerceAtLeast(1) - 1L) * pageSize).toString(),
            "Limit" to pageSize.toString(),
        ))
        val items = json.optJSONArray("Items")?.let { array ->
            (0 until array.length()).mapNotNull(array::optJSONObject)
        }.orEmpty()
        val tracks = items.map { toTrack(it, session) }
        val members = items.map { it.optString("PlaylistItemId") }
        val total = json.optLong("TotalRecordCount", -1L).takeIf { it >= 0L }
        val hasMore = total?.let { page.coerceAtLeast(1).toLong() * pageSize < it }
            ?: (items.size >= pageSize)
        return MusicPlaylistDetail(
            playlist, tracks, total, hasMore,
            memberIds = members.takeIf {
                it.all(LegacyJellyfinSearch.playlistWrites::accepts) && it.toSet().size == it.size
            },
            preservesRepeatedTracks = true,
        )
    }

    override suspend fun albumDetail(album: MusicAlbumSummary, page: Int, pageSize: Int): MusicAlbumDetail =
        withAlbumPages(album, pageSize.coerceIn(1, 100)) { load -> load(page.coerceAtLeast(1)) }

    override suspend fun albumCollection(album: MusicAlbumSummary, pageSize: Int): MusicAlbumDetail {
        val size = pageSize.coerceIn(1, 100)
        return withAlbumPages(album, size) { load -> collectAlbumTracks(size, load) }
    }

    private suspend fun <R : Any> withAlbumPages(
        album: MusicAlbumSummary, size: Int, collect: suspend (suspend (Int) -> MusicAlbumDetail) -> R,
    ): R = withJellyfinPages(MusicCapability.Albums, collect,
        pluginPage = { plugin, current, page ->
            val target = album.copy(id = LegacyJellyfinSearch.pluginId(album.id))
            val detail = plugin.albumDetail(target, page, size, current)
            detail.copy(
                summary = album.copy(artworkUrl = detail.summary.artworkUrl ?: album.artworkUrl),
                tracks = detail.tracks.map(LegacyJellyfinSearch::legacyTrack),
            )
        },
        nativePage = { session, page ->
            val result = queryTracks(session, mapOf("ParentId" to album.id.value), page, size)
            MusicAlbumDetail(album, result.items, result.total)
        },
    )

    override suspend fun artistDetail(artist: MusicArtistSummary, page: Int, pageSize: Int): MusicArtistDetail =
        withArtistPages(artist, pageSize.coerceIn(1, 100)) { load -> load(page.coerceAtLeast(1)) }

    override suspend fun artistCollection(artist: MusicArtistSummary, pageSize: Int): MusicArtistDetail {
        val size = pageSize.coerceIn(1, 100)
        return withArtistPages(artist, size) { load -> collectArtistTracks(size, load) }
    }

    private suspend fun <R : Any> withArtistPages(
        artist: MusicArtistSummary, size: Int, collect: suspend (suspend (Int) -> MusicArtistDetail) -> R,
    ): R = withJellyfinPages(MusicCapability.Artists, collect,
        pluginPage = { plugin, current, page ->
            val target = artist.copy(id = LegacyJellyfinSearch.pluginId(artist.id))
            val detail = plugin.artistDetail(target, page, size, current)
            detail.copy(
                summary = artist.copy(artworkUrl = detail.summary.artworkUrl ?: artist.artworkUrl),
                tracks = detail.tracks.map(LegacyJellyfinSearch::legacyTrack),
            )
        },
        nativePage = { session, page ->
            val result = queryTracks(session, mapOf("ArtistIds" to artist.id.value), page, size)
            MusicArtistDetail(artist, result.items, result.total)
        },
    )

    private suspend fun <P, R : Any> withJellyfinPages(
        capability: MusicCapability,
        collect: suspend (suspend (Int) -> P) -> R,
        pluginPage: suspend (PluginMusicProvider, () -> Boolean, Int) -> P,
        nativePage: (JellyfinSession, Int) -> P,
    ): R = withContext(Dispatchers.IO) {
        val lease = pinnedSession()
        readJellyfinScopedPages(
            sessionCurrent = lease.current,
            collect = collect,
            reviewed = { read ->
                LegacyJellyfinSearch.readScoped(context, LegacyJellyfinSearch.binding, { lease.session }, capability,
                    sessionCurrent = { lease.current() }) { plugin, current ->
                    read { page -> pluginPage(plugin, current, page) }
                }
            },
            native = { page -> nativePage(lease.session, page) },
        )
    }

    override suspend fun isFavorite(track: MusicTrack): Boolean =
        withContext(Dispatchers.IO) { readFavorite(track, pinnedSession()) }

    override suspend fun toggleFavorite(track: MusicTrack): Boolean = withContext(Dispatchers.IO) {
        val lease = pinnedSession()
        toggleJellyfinFavorite(lease.current, read = { readFavorite(track, lease) }) { favorite ->
            writeFavorite(track, favorite, lease)
        }
    }

    private data class PinnedSession(val session: JellyfinSession, val current: () -> Boolean)

    private fun pinnedSession(): PinnedSession {
        val app = context
        val snapshot = app?.let(JellyfinSessionStore::snapshot)
        val session = requireSession()
        return PinnedSession(session) {
            if (app == null) sessionProvider() == session else JellyfinSessionStore.snapshot(app) == snapshot
        }
    }

    private suspend fun readFavorite(track: MusicTrack, lease: PinnedSession): Boolean {
        val route = LegacyJellyfinSearch.favorites
        require(track.id.source == source && route.accepts(track.id.value)) { "无效的 Jellyfin 曲目 ID" }
        check(lease.current()) { "Jellyfin 会话已切换" }
        val session = lease.session
        val pluginTrack = track.copy(id = LegacyJellyfinSearch.pluginId(track.id))
        LegacyJellyfinSearch.readScoped(context, route, { session }, MusicCapability.Favorites,
            sessionCurrent = { lease.current() },
        ) { plugin, stillCurrent ->
            if (LegacyJellyfinSearch.hasExplicitFavoriteState(plugin.archiveDigest)) {
                plugin.isFavorite(pluginTrack, stillCurrent)
            } else null
        }?.let { return it }
        check(lease.current()) { "Jellyfin 会话已切换" }
        val result = api.get(session, "/Users/${session.userId}/Items/${track.id.value}")
        check(lease.current()) { "Jellyfin 会话已切换" }
        return result.optJSONObject("UserData")?.opt("IsFavorite") as? Boolean
            ?: error("Jellyfin 未返回收藏状态")
    }

    /** The legacy Jellyfin library stores likes as item user data, not as a named playlist. */
    override suspend fun favoriteTracks(): List<MusicTrack> = withContext(Dispatchers.IO) {
        val app = context
        val snapshot = app?.let(JellyfinSessionStore::snapshot)
        val session = requireSession()
        readJellyfinFavoritePages(
            current = { if (app != null) JellyfinSessionStore.snapshot(app) == snapshot else sessionProvider() == session },
            fetch = { parameters -> api.get(session, "/Users/${session.userId}/Items", parameters) },
            // Do not persist private cover URLs containing inline credentials in the local playlist.
            toTrack = { toTrack(it, session).copy(artworkUrl = null) },
        )
    }

    override suspend fun setFavorite(track: MusicTrack, favorite: Boolean) =
        withContext(Dispatchers.IO) { writeFavorite(track, favorite, pinnedSession()) }

    private suspend fun writeFavorite(track: MusicTrack, favorite: Boolean, lease: PinnedSession) {
        val route = LegacyJellyfinSearch.favorites
        require(track.id.source == source && route.accepts(track.id.value)) { "无效的 Jellyfin 曲目 ID" }
        check(lease.current()) { "Jellyfin 会话已切换" }
        val session = lease.session
        val pluginTrack = track.copy(id = LegacyJellyfinSearch.pluginId(track.id))
        if (LegacyJellyfinSearch.write(
                context, route, session, sessionProvider, MusicCapability.Favorites, sessionCurrent = { lease.current() },
            ) { plugin, stillCurrent -> plugin.setFavorite(pluginTrack, favorite, stillCurrent) }
        ) return
        check(lease.current()) { "Jellyfin 会话已切换" }
        if (favorite) api.post(session, "/Users/${session.userId}/FavoriteItems/${track.id.value}")
        else api.delete(session, "/Users/${session.userId}/FavoriteItems/${track.id.value}")
        check(lease.current()) { "Jellyfin 会话已切换，请刷新确认收藏结果" }
    }

    override suspend fun writablePlaylists(page: Int, pageSize: Int): MusicPage<MusicPlaylistSummary> =
        LegacyJellyfinSearch.read(context, sessionProvider, MusicCapability.PlaylistWrite) { plugin, current ->
            val result = plugin.userPlaylists(page.coerceAtLeast(1), pageSize.coerceIn(1, 100), current)
            // The wire adapter marks writable-list results editable. Filter the server's original flag instead.
            result.copy(items = result.items.filter { it.isEditable == true }.map { row ->
                row.copy(id = LegacyJellyfinSearch.legacyId(row.id))
            })
        } ?: withContext(Dispatchers.IO) {
            val result = itemPage("Playlist", "", page, pageSize) { toPlaylist(it) }
            result.copy(items = result.items.filter { it.isEditable != false })
        }

    override suspend fun addTrackToPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        withContext(Dispatchers.IO) {
            require(track.id.source == source && playlist.id.source == source) {
                "只能将 Jellyfin 曲目添加到 Jellyfin 歌单"
            }
            val session = requireSession()
            val route = LegacyJellyfinSearch.playlistWrites
            if (playlist.isEditable == true && route.accepts(track.id.value) && route.accepts(playlist.id.value)) {
                val target = playlist.copy(id = LegacyJellyfinSearch.pluginId(playlist.id))
                val pluginTrack = track.copy(id = LegacyJellyfinSearch.pluginId(track.id))
                if (LegacyJellyfinSearch.write(context, route, session, sessionProvider, MusicCapability.PlaylistWrite) { plugin, stillCurrent ->
                        plugin.addTrackToPlaylist(pluginTrack, target, stillCurrent)
                    }
                ) return@withContext
            }
            check(sessionProvider() == session) { "Jellyfin 会话已切换" }
            api.post(session, "/Playlists/${playlist.id.value}/Items?Ids=${track.id.value}")
        }
    }

    override fun bindDestination(stillSelected: () -> Boolean): com.lladlam.melox.core.music.provider.TransferWriter? {
        val app = context ?: return null
        val route = LegacyJellyfinSearch.playlistWrites
        route.initialize(app)
        if (route.enabled.value) return null
        val before = pinnedSession()
        val active = { stillSelected() && !route.enabled.value && before.current() && sessionProvider() == before.session }
        return com.lladlam.melox.core.music.provider.guardedTransferWriter(active, { title ->
            toPlaylist(api.post(before.session, "/Playlists?Name=${java.net.URLEncoder.encode(title, "UTF-8")}"))
        }, { track, destination ->
            require(track.id.sourceId.builtIn == source && destination.id.sourceId.builtIn == source)
            require(route.accepts(track.id.value) && route.accepts(destination.id.value))
            api.post(before.session, "/Playlists/${destination.id.value}/Items?Ids=${track.id.value}")
            Unit
        })
    }

    override suspend fun createPlaylist(name: String): MusicPlaylistSummary = withContext(Dispatchers.IO) {
        val session = requireSession()
        var created: MusicPlaylistSummary? = null
        if (LegacyJellyfinSearch.write(
                context, LegacyJellyfinSearch.playlistWrites, session, sessionProvider, MusicCapability.PlaylistCreate,
            ) { plugin, stillCurrent ->
                val result = plugin.createPlaylist(name, stillCurrent)
                created = result.copy(id = LegacyJellyfinSearch.legacyId(result.id))
            }
        ) return@withContext checkNotNull(created)
        check(sessionProvider() == session) { "Jellyfin 会话已切换" }
        val json = api.post(session, "/Playlists?Name=${java.net.URLEncoder.encode(name, "UTF-8")}")
        toPlaylist(json)
    }

    private val deleteRoute get() = com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.jellyfinDelete
    override val canDeletePlaylists: Boolean
        get() {
            val app = context ?: return false
            deleteRoute.initialize(app)
            if (!deleteRoute.enabled.value) return false
            val plugin = com.lladlam.melox.core.music.provider.MeloXMusicProviders.pluginsOnly[deleteRoute.source]
                as? com.lladlam.melox.core.plugin.PluginMusicProvider ?: return false
            return deleteRoute.approved(plugin.archiveDigest) && plugin.supports(MusicCapability.PlaylistDelete)
        }

    override suspend fun deletePlaylist(playlist: MusicPlaylistSummary) {
        withContext(Dispatchers.IO) {
            require(playlist.id.sourceId.builtIn == source && playlist.isEditable == true && deleteRoute.accepts(playlist.id.value))
            val target = playlist.copy(id = LegacyJellyfinSearch.pluginId(playlist.id))
            check(LegacyJellyfinSearch.write(context, deleteRoute, requireSession(), sessionProvider,
                MusicCapability.PlaylistDelete) { plugin, guard -> plugin.deletePlaylist(target, guard) }) {
                "请确认 Jellyfin 插件、服务器与账号后刷新歌单"
            }
        }
    }

    override suspend fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) {
        withContext(Dispatchers.IO) {
            require(playlist.id.source == source && playlist.isEditable != false)
            val session = requireSession()
            val route = LegacyJellyfinSearch.playlistWrites
            if (playlist.isEditable == true && route.accepts(playlist.id.value)) {
                val target = playlist.copy(id = LegacyJellyfinSearch.pluginId(playlist.id))
                if (LegacyJellyfinSearch.write(
                        context, route, session, sessionProvider, MusicCapability.PlaylistRename,
                    ) { plugin, stillCurrent -> plugin.renamePlaylist(target, name, stillCurrent) }
                ) return@withContext
            }
            check(sessionProvider() == session) { "Jellyfin 会话已切换" }
            api.post(session, "/Playlists/${playlist.id.value}", JSONObject().put("Name", name))
        }
    }

    override suspend fun removeTrackFromPlaylist(track: MusicTrack, playlist: MusicPlaylistSummary) {
        error("请刷新 Jellyfin 歌单以获取成员 ID")
    }

    override suspend fun removePlaylistMember(playlist: MusicPlaylistSummary, memberId: String) {
        withContext(Dispatchers.IO) {
            val route = LegacyJellyfinSearch.playlistWrites
            require(playlist.id.source == source && playlist.isEditable != false &&
                route.accepts(playlist.id.value) && route.accepts(memberId)) { "无效的 Jellyfin 歌单或成员 ID" }
            val session = requireSession()
            if (playlist.isEditable == true) {
                val target = playlist.copy(id = LegacyJellyfinSearch.pluginId(playlist.id))
                if (LegacyJellyfinSearch.write(
                        context, route, session, sessionProvider, MusicCapability.PlaylistRemoveMember,
                    ) { plugin, stillCurrent -> plugin.removePlaylistMember(target, memberId, stillCurrent) }
                ) return@withContext
            }
            check(sessionProvider() == session) { "Jellyfin 会话已切换" }
            api.delete(session, "/Playlists/${playlist.id.value}/Items?EntryIds=$memberId&UserId=${session.userId}")
        }
    }

    override suspend fun reorderPlaylistTrack(playlist: MusicPlaylistSummary, track: MusicTrack, newIndex: Int) {
        error("请刷新 Jellyfin 歌单以获取成员 ID")
    }

    override suspend fun movePlaylistMember(playlist: MusicPlaylistSummary, memberId: String, anchorId: String, before: Boolean) {
        withContext(Dispatchers.IO) {
            val route = LegacyJellyfinSearch.playlistWrites
            require(playlist.id.source == source && playlist.isEditable != false && memberId != anchorId &&
                listOf(playlist.id.value, memberId, anchorId).all(route::accepts)) { "无效的 Jellyfin 歌单或成员 ID" }
            val session = requireSession()
            if (playlist.isEditable == true) {
                val target = playlist.copy(id = LegacyJellyfinSearch.pluginId(playlist.id))
                if (LegacyJellyfinSearch.write(
                        context, route, session, sessionProvider, MusicCapability.PlaylistReorder,
                    ) { plugin, stillCurrent -> plugin.movePlaylistMember(target, memberId, anchorId, before, stillCurrent) }
                ) return@withContext
            }
            val path = "/Playlists/${playlist.id.value}/Items"
            var memberIndex = -1
            var anchorIndex = -1
            val size = 100
            for (page in 0 until 100) {
                check(sessionProvider() == session) { "Jellyfin 会话已切换" }
                val start = page * size
                val result = api.get(session, path, mapOf(
                    "UserId" to session.userId, "StartIndex" to start.toString(), "Limit" to size.toString(),
                ))
                val items = result.optJSONArray("Items") ?: break
                for (index in 0 until items.length()) {
                    when (items.optJSONObject(index)?.optString("PlaylistItemId")) {
                        memberId -> memberIndex = start + index
                        anchorId -> anchorIndex = start + index
                    }
                }
                if (memberIndex >= 0 && anchorIndex >= 0) {
                    val destination = anchorIndex + (if (before) 0 else 1) - (if (memberIndex < anchorIndex) 1 else 0)
                    check(sessionProvider() == session) { "Jellyfin 会话已切换" }
                    if (destination != memberIndex) {
                        api.post(session, "$path/$memberId/Move/$destination")
                    }
                    return@withContext
                }
                if (items.length() < size) break
            }
            error("找不到 Jellyfin 歌单成员，请刷新后重试")
        }
    }

    private fun requireSession(): JellyfinSession = sessionProvider().takeIf { it.isLoggedIn }
        ?: throw IllegalStateException("Jellyfin 尚未登录")

    private fun <T> itemPage(type: String, query: String, page: Int, pageSize: Int, map: (JSONObject) -> T): MusicPage<T> {
        val session = requireSession()
        val size = pageSize.coerceIn(1, 100)
        val json = api.get(session, "/Users/${session.userId}/Items", mapOf(
            "IncludeItemTypes" to type, "Recursive" to "true", "SearchTerm" to query,
            "StartIndex" to ((page - 1).coerceAtLeast(0) * size).toString(), "Limit" to size.toString(),
        ))
        val array = json.optJSONArray("Items")
        val items = if (array == null) emptyList() else buildList {
            for (index in 0 until array.length()) array.optJSONObject(index)?.let { add(map(it)) }
        }
        return MusicPage(items, page, size, json.optLong("TotalRecordCount").takeIf { it > 0 })
    }

    private data class TrackQueryResult(val items: List<MusicTrack>, val total: Long?)

    private fun queryTracks(session: JellyfinSession, filters: Map<String, String>, page: Int, pageSize: Int): TrackQueryResult {
        val size = pageSize.coerceIn(1, 100)
        val json = api.get(session, "/Users/${session.userId}/Items", filters + mapOf(
            "IncludeItemTypes" to "Audio", "Recursive" to "true",
            "StartIndex" to ((page - 1).coerceAtLeast(0) * size).toString(), "Limit" to size.toString(),
        ))
        val array = json.optJSONArray("Items")
        val items = if (array == null) emptyList() else buildList {
            for (index in 0 until array.length()) array.optJSONObject(index)?.let { add(toTrack(it, session)) }
        }
        return TrackQueryResult(items, json.optLong("TotalRecordCount", -1L).takeIf { it >= 0L })
    }

    private fun toTrack(item: JSONObject, session: JellyfinSession = sessionProvider()): MusicTrack {
        val itemId = item.optString("Id")
        val artistItems = item.optJSONArray("ArtistItems")
        val artist = item.optString("AlbumArtist").ifBlank { artistItems?.optJSONObject(0)?.optString("Name").orEmpty() }
        val artistName = artist.ifBlank { "未知歌手" }
        val album = item.optString("Album").takeIf(String::isNotBlank)
        val artwork = if (session.isLoggedIn) "${session.baseUrl}/Items/$itemId/Images/Primary?api_key=${session.accessToken}" else null
        return MusicTrack(
            id = MusicResourceId(MusicSource.Jellyfin, itemId),
            title = item.optString("Name").ifBlank { itemId },
            artists = listOf(MusicArtistRef(name = artistName)),
            album = album?.let { MusicAlbumRef(name = it) },
            artworkUrl = artwork,
            durationMs = item.optLong("RunTimeTicks").takeIf { it > 0L }?.div(10_000L),
            availability = TrackAvailability.Playable,
            bestBitrate = item.optLong("Bitrate").takeIf { it > 0L }?.toInt(),
            bestQuality = audioQualityForBitrate(item.optLong("Bitrate").takeIf { it > 0L }?.toInt())
                ?: AudioQualityTier.Lossless,
        )
    }

    private fun toAlbum(item: JSONObject) = MusicAlbumSummary(
        MusicResourceId(source, item.optString("Id")), item.optString("Name"), imageUrl(item),
        listOf(MusicArtistRef(name = item.optString("AlbumArtist").ifBlank { "未知歌手" })),
        item.optString("PremiereDate").takeIf(String::isNotBlank), item.optLong("ChildCount").takeIf { it > 0 },
    )

    private fun toArtist(item: JSONObject) = MusicArtistSummary(
        MusicResourceId(source, item.optString("Id")), item.optString("Name"), imageUrl(item),
    )

    private fun toPlaylist(item: JSONObject) = MusicPlaylistSummary(
        MusicResourceId(source, item.optString("Id")), item.optString("Name"), imageUrl(item),
        trackCount = item.optInt("ChildCount").takeIf { it > 0 },
        isEditable = item.opt("CanEdit") as? Boolean,
    )

    private fun imageUrl(item: JSONObject): String? = sessionProvider().takeIf { it.isLoggedIn }?.let {
        "${it.baseUrl}/Items/${item.optString("Id")}/Images/Primary?api_key=${it.accessToken}"
    }
}
