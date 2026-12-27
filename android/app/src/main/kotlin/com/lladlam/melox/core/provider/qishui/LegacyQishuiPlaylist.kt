package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginErrors
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class LegacyQishuiPlaylist(private val context: Context, private val session: () -> QishuiSession) {
    private data class Route(val session: QishuiSession, val plugin: PluginMusicProvider?)
    private val routes = LinkedHashMap<Pair<MusicResourceId, Int>, Route>(16, 0.75f, true)
    private val mutex = Mutex()

    suspend fun load(
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
        native: suspend (QishuiSession) -> MusicPlaylistDetail,
    ): MusicPlaylistDetail = withContext(Dispatchers.IO) {
        mutex.withLock {
            val snapshot = session()
            val size = pageSize.coerceIn(1, 100)
            val key = playlist.id to size
            val previous = routes[key]
            fun restart(cause: Throwable? = null): Nothing =
                throw IOException("汽水音乐歌单分页已失效，请重新打开歌单", cause)

            binding.initialize(context)
            val registry = MeloXMusicProviders.pluginsOnly
            fun approved() = (registry[binding.source] as? PluginMusicProvider)?.takeIf {
                !snapshot.isLoggedIn && playlist.id.source == MusicSource.Qishui && playlist.isEditable != true &&
                    binding.accepts(playlist.id.value) && binding.approved(it.archiveDigest) && it.supports(MusicCapability.Playlists)
            }
            suspend fun nativePage(): MusicPlaylistDetail {
                if (session() != snapshot) restart()
                return native(snapshot).also { if (session() != snapshot) restart() }
            }
            fun remember(plugin: PluginMusicProvider?) {
                routes[key] = Route(snapshot, plugin)
                if (routes.size > 16) routes.remove(routes.keys.first())
            }
            suspend fun pluginPage(plugin: PluginMusicProvider, index: Int): MusicPlaylistDetail {
                fun current() = session() == snapshot && approved() === plugin
                if (!current()) restart()
                try {
                    val mapped = playlist.copy(id = MusicResourceId(binding.source, playlist.id.value))
                    val result = plugin.playlistDetail(mapped, index, size, ::current)
                    if (!current()) restart()
                    return legacyDetail(playlist, result)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (!current() || PluginErrors.code(failure) == "NOT_FOUND") restart(failure)
                    throw failure
                }
            }
            if (page > 1) {
                if (previous == null || previous.session != snapshot) restart()
                return@withLock previous.plugin?.let { pluginPage(it, page) } ?: nativePage()
            }
            routes.remove(key)
            approved()?.let { plugin ->
                val result = try {
                    pluginPage(plugin, 1)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (result != null && result.tracks.isNotEmpty()) {
                    remember(plugin)
                    return@withLock result
                }
            }
            nativePage().also { remember(null) }
        }
    }

    companion object {
        val binding = Binding(MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
            setOf(LegacyQishuiSearch.PLAYBACK_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.approved(MusicSource.Qishui), "legacy_guest_playlists")

        internal fun legacyDetail(original: MusicPlaylistSummary, detail: MusicPlaylistDetail): MusicPlaylistDetail {
            val summary = detail.summary
            require(summary.id == MusicResourceId(binding.source, original.id.value))
            return detail.copy(
                summary = summary.copy(id = original.id, artworkUrl = summary.artworkUrl ?: original.artworkUrl,
                    description = summary.description ?: original.description, creatorName = summary.creatorName ?: original.creatorName,
                    trackCount = summary.trackCount ?: original.trackCount, playCount = summary.playCount ?: original.playCount,
                    isEditable = false),
                tracks = detail.tracks.map { LegacyQishuiSearch.legacyTrack(it) },
            )
        }
    }
}
