package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.plugin.PluginCapability
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A cursor belongs to one provider instance, account snapshot and query. Never splice pages. */
internal class ReviewedGuestCatalog(
    private val context: Context?,
    private val route: Binding,
    private val guestScope: () -> Any?,
    private val contract: GuestCatalogContract = GuestCatalogContract(),
    private val track: (MusicTrack) -> MusicTrack,
) {
    private data class Key(val operation: String, val resource: String, val size: Int)
    private data class Origin(val scope: Any?, val plugin: PluginMusicProvider?)
    private val origins = LinkedHashMap<Key, Origin>(24, 0.75f, true)
    private val lock = Mutex()
    private var servedPluginPage = false

    private fun legacy(id: MusicResourceId): MusicResourceId {
        require(id.sourceId == route.source && route.accepts(id.value))
        return MusicResourceId(route.legacy, id.value)
    }
    private fun external(id: MusicResourceId): MusicResourceId {
        require(id.sourceId.builtIn == route.legacy && route.accepts(id.value))
        return MusicResourceId(route.source, id.value)
    }
    private fun album(value: MusicAlbumSummary) = value.copy(id = legacy(value.id),
        artists = value.artists.map { it.copy(id = it.id?.let(::legacy)) })
    private fun playlist(value: MusicPlaylistSummary) = value.copy(id = legacy(value.id), isEditable = false)
    private fun artist(value: MusicArtistSummary) = value.copy(id = legacy(value.id))
    private fun rankingId(id: MusicResourceId, toExternal: Boolean): MusicResourceId {
        val accepts = contract.acceptsRankingKey ?: return if (toExternal) external(id) else legacy(id)
        require(accepts(id.value))
        if (toExternal) {
            require(id.sourceId.builtIn == route.legacy)
            return MusicResourceId(route.source, id.value)
        }
        require(id.sourceId == route.source)
        return MusicResourceId(route.legacy, id.value)
    }
    private fun ranking(value: MusicRankingSummary) = value.copy(id = rankingId(value.id, false), previewTracks = value.previewTracks.map(track))

    private suspend fun <T : Any> read(
        capability: MusicCapability, operation: String, resource: String, page: Int, size: Int,
        searchCapability: PluginCapability? = null,
        action: suspend PluginMusicProvider.(() -> Boolean) -> T,
    ): T? {
        val app = context ?: return null
        if (page < 1 || size !in 1..200) return null
        route.initialize(app)
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val key = Key(operation, resource, size)
                val previous = if (page == 1) { origins.remove(key); null } else origins[key]
                fun restart(cause: Throwable? = null): Nothing = throw IOException("音源分页已变更，请从第一页刷新", cause)
                val scope = guestScope()
                fun pin(plugin: PluginMusicProvider?) {
                    origins[key] = Origin(scope, plugin)
                    if (origins.size > 48) origins.remove(origins.keys.first())
                }
                if (page > 1) {
                    if (previous == null && !servedPluginPage && !route.enabled.value) return@withLock null
                    if (previous == null || previous.scope != scope) restart()
                    if (previous.plugin == null) return@withLock null
                }
                if (!route.enabled.value || scope == null) {
                    if (previous != null) restart()
                    pin(null)
                    return@withLock null
                }
                val registry = MeloXMusicProviders.pluginsOnly
                fun selected() = (registry[route.source] as? PluginMusicProvider)?.takeIf {
                    route.approved(it.archiveDigest) && (it.supports(capability) ||
                        searchCapability != null && it.supportsReviewedCatalogSearch(searchCapability))
                }
                val plugin = selected()
                if (previous != null && (scope != previous.scope || previous.plugin !== plugin)) restart()
                if (plugin == null) {
                    check(contract.mayUseCompatibility(operation, null)) { "已选择的插件不可用或不支持此操作" }
                    pin(null)
                    return@withLock null
                }
                fun current() = guestScope() == scope && selected() === plugin
                val result = try {
                    plugin.action(::current)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (previous != null || !current()) restart(e)
                    if (!contract.mayUseCompatibility(operation, com.lladlam.melox.core.plugin.PluginErrors.code(e))) throw e
                    pin(null)
                    return@withLock null
                }
                if (!current()) restart()
                servedPluginPage = true
                pin(plugin)
                result
            }
        }
    }

    // Preserve caller offsets when the adapter declares a narrower upstream page.
    private suspend fun <T> catalogWindow(page: Int, size: Int, limit: Int?,
        fetch: suspend (Int, Int) -> MusicPage<T>): MusicPage<T> =
        if (limit != null) cappedPluginPageWindow(page, size, limit, fetch)
        else pluginPageWindow(page, size, get = fetch)

    suspend fun songs(q: String, page: Int, size: Int) = read(MusicCapability.Search, "songs", q, page, size) { guard ->
        val result = catalogWindow(page, size, contract.songWidth) { p, n -> searchSongs(q, p, n, guard) }
        result.copy(items = result.items.map(track))
    }
    suspend fun playlists(q: String, page: Int, size: Int) = read(MusicCapability.Playlists, "playlists", q, page, size, PluginCapability.Playlists) { guard ->
        val result = catalogWindow(page, size, contract.searchWidth) { p, n -> searchPlaylists(q, p, n, guard, searchOnly = true) }
        result.copy(items = result.items.map(::playlist))
    }
    suspend fun albums(q: String, page: Int, size: Int) = read(MusicCapability.Albums, "albums", q, page, size, PluginCapability.Albums) { guard ->
        val result = catalogWindow(page, size, contract.searchWidth) { p, n -> searchAlbums(q, p, n, guard, searchOnly = true) }
        result.copy(items = result.items.map(::album))
    }
    suspend fun artists(q: String, page: Int, size: Int) = read(MusicCapability.Artists, "artists", q, page, size, PluginCapability.Artists) { guard ->
        val result = catalogWindow(page, size, contract.searchWidth) { p, n -> searchArtists(q, p, n, guard, searchOnly = true) }
        result.copy(items = result.items.map(::artist))
    }
    suspend fun playlistDetail(row: MusicPlaylistSummary, page: Int, size: Int) = read(MusicCapability.Playlists, "playlist", row.id.value, page, size) { guard ->
        val target = row.copy(id = external(row.id))
        var summary = row
        val window = catalogWindow(page, size, contract.detailWidth) { p, n ->
            val part = playlistDetail(target, p, n, guard)
            require(part.summary.id == target.id)
            summary = playlist(part.summary)
            MusicPage(part.tracks, p, n, part.total, requireNotNull(part.hasMore))
        }
        MusicPlaylistDetail(summary, window.items.map(track), window.total, window.hasMore, preservesRepeatedTracks = true)
    }
    suspend fun albumDetail(row: MusicAlbumSummary, page: Int, size: Int) = read(MusicCapability.Albums, "album", row.id.value, page, size) { guard ->
        val target = row.copy(id = external(row.id))
        var summary = row
        val window = catalogWindow(page, size, contract.detailWidth) { p, n ->
            val part = albumDetail(target, p, n, guard)
            require(part.summary.id == target.id)
            summary = album(part.summary)
            MusicPage(part.tracks, p, n, part.totalTracks, requireNotNull(part.hasMore))
        }
        MusicAlbumDetail(summary, window.items.map(track), window.total, window.hasMore)
    }
    suspend fun artistDetail(row: MusicArtistSummary, page: Int, size: Int) = read(MusicCapability.Artists, "artist", row.id.value, page, size) { guard ->
        val target = row.copy(id = external(row.id))
        var summary = row
        val window = catalogWindow(page, size, contract.detailWidth) { p, n ->
            val part = artistDetail(target, p, n, guard)
            require(part.summary.id == target.id)
            summary = artist(part.summary)
            MusicPage(part.tracks, p, n, part.totalTracks, requireNotNull(part.hasMore))
        }
        MusicArtistDetail(summary, window.items.map(track), window.total, window.hasMore)
    }
    // The legacy YouTube detail screens consume one complete list. Never merge an incomplete
    // plugin prefix with the native full list, even when a continuation fails.
    suspend fun fullAlbum(row: MusicAlbumSummary) = read(MusicCapability.Albums, "albumAll", row.id.value, 1, 100) { guard ->
        val target = row.copy(id = external(row.id))
        val result = completeCatalogDetail { page, size ->
            val part = albumDetail(target, page, size, guard)
            CatalogDetailSlice(album(part.summary), part.tracks.map(track), part.totalTracks, requireNotNull(part.hasMore))
        }
        MusicAlbumDetail(result.summary, result.items, result.items.size.toLong(), hasMore = false)
    }
    suspend fun fullArtist(row: MusicArtistSummary) = read(MusicCapability.Artists, "artistAll", row.id.value, 1, 100) { guard ->
        val target = row.copy(id = external(row.id))
        val result = completeCatalogDetail { page, size ->
            val part = artistDetail(target, page, size, guard)
            CatalogDetailSlice(artist(part.summary), part.tracks.map(track), part.totalTracks, requireNotNull(part.hasMore))
        }
        MusicArtistDetail(result.summary, result.items, result.items.size.toLong(), hasMore = false)
    }
    suspend fun rankings(page: Int, size: Int) = read(MusicCapability.Rankings, "rankings", "", page, size) { guard ->
        val result = catalogWindow(page, size, contract.detailWidth) { p, n -> rankings(p, n, guard) }
        result.copy(items = result.items.map(::ranking))
    }
    suspend fun rankingTracks(row: MusicRankingSummary, page: Int, size: Int) = read(MusicCapability.Rankings, "ranking", row.id.value, page, size) { guard ->
        val result = catalogWindow(page, size, contract.detailWidth) { p, n -> rankingTracks(row.copy(id = rankingId(row.id, true)), p, n, guard) }
        result.copy(items = result.items.map(track))
    }
    suspend fun home(p: Int, n: Int, r: Int): MusicHomeFeed? = home(GuestHomeRequest(p, n, r))

    suspend fun home(request: GuestHomeRequest): MusicHomeFeed? = with(request) {
        read(MusicCapability.HomeRecommendations, "home", "$playlistLimit:$newSongLimit:$rankingLimit", 1, 1) { guard ->
            val result = homeFeed(playlistLimit, newSongLimit, rankingLimit, guard)
            val requireAll = contract.requireRequestedHomeSections
            // Reject here, before read() can pin a successful reviewed response.
            requireNotNull(projectReviewed(result, requireAll) {
                MusicHomeFeed(it.recommendedPlaylists.map(::playlist), it.newSongs.map(track), it.rankings.map(::ranking))
            })
        }
    }
}
