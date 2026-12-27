package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.ReviewedQishuiLibrary
import com.lladlam.melox.core.plugin.ReviewedQishuiMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keep a legacy pagination run on the chosen transport. A reviewed failure does not switch accounts or cursors. */
internal class LegacyQishuiCarCatalog(private val context: Context, private val session: () -> QishuiSession) {
    private data class Key(val playlist: String?, val size: Int)
    private data class Route(val session: QishuiSession, val revision: Long, val plugin: PluginMusicProvider?, val stamp: String?)
    private val routes = LinkedHashMap<Key, Route>(16, 0.75f, true)
    private val lock = Mutex()
    private val gate = ReviewedQishuiLibrary.binding
    private val vault = PluginAccountVault(context, gate.source)

    private suspend fun <T : Any> load(key: Key, page: Int, before: QishuiSession, native: suspend () -> T,
        reviewed: suspend PluginMusicProvider.(() -> Boolean) -> T): T = withContext(Dispatchers.IO) {
        lock.withLock {
            val registry = MeloXMusicProviders.pluginsOnly
            gate.initialize(context)
            val revision = QishuiSessionStore.carRevision()
            fun approved(): PluginMusicProvider? {
                val plugin = registry[gate.source] as? PluginMusicProvider ?: return null
                return plugin.takeIf { gate.approved(it.archiveDigest) && ReviewedQishuiMedia.authorized(it.manifest, it.archiveDigest) &&
                    it.supports(MusicCapability.Library) && (key.playlist == null || it.supports(MusicCapability.Playlists)) &&
                    ReviewedQishuiMedia.activeSession(context, vault.selected()) == before }
            }
            check(session() == before) { "CANCELLED" }
            val existing = routes[key]
            val route = if (page == 1) {
                routes.remove(key)
                val stamp = vault.sessionStamp()
                val plugin = approved()
                check(plugin == null || vault.sessionStamp() == stamp) { "CANCELLED" }
                Route(before, revision, plugin, stamp)
            } else {
                // Account list paging can be requested directly on the old PC route. Car detail
                // pages and previously observed routes must match the original account/run.
                if (existing == null && before.ticket.isBlank() && key.playlist == null) {
                    Route(before, revision, null, null)
                } else {
                    check(existing != null && existing.session == before && existing.revision == revision) { "CONFLICT" }
                    existing
                }
            }
            fun current() = session() == before && QishuiSessionStore.carRevision() == route.revision &&
                (route.plugin == null || (approved() === route.plugin && vault.sessionStamp() == route.stamp))
            check(current()) { "CANCELLED" }
            val result = if (route.plugin != null) reviewed(route.plugin, ::current) else native()
            check(current()) { "CANCELLED" }
            routes[key] = route
            if (routes.size > 16) routes.remove(routes.keys.first())
            result
        }
    }

    suspend fun playlists(before: QishuiSession, page: Int, pageSize: Int,
        native: suspend () -> MusicPage<MusicPlaylistSummary>): MusicPage<MusicPlaylistSummary> {
        require(page in 1..100) { "INVALID_ARGUMENT" }
        val size = pageSize.coerceIn(1, 100)
        return load(Key(null, size), page, before, native) { current ->
            val result = userPlaylists(page, size, current)
            result.copy(items = result.items.map { row ->
                require(row.id.sourceId == gate.source && gate.accepts(row.id.value))
                row.copy(id = MusicResourceId(MusicSource.Qishui, row.id.value), isEditable = false)
            })
        }
    }

    suspend fun detail(before: QishuiSession, row: MusicPlaylistSummary, page: Int, pageSize: Int,
        native: suspend () -> MusicPlaylistDetail): MusicPlaylistDetail {
        require(page in 1..100 && row.id.sourceId.builtIn == MusicSource.Qishui && gate.accepts(row.id.value)) { "INVALID_ARGUMENT" }
        val size = pageSize.coerceIn(1, 100)
        return load(Key(row.id.value, size), page, before, native) { current ->
            val target = row.copy(id = MusicResourceId(gate.source, row.id.value))
            LegacyQishuiPlaylist.legacyDetail(row, playlistDetail(target, page, size, current))
        }
    }
}
