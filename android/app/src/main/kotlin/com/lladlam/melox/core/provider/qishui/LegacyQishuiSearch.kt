package com.lladlam.melox.core.provider.qishui

import android.content.Context
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import com.lladlam.melox.core.music.provider.MeloXMusicProviders
import com.lladlam.melox.core.music.provider.MusicCapability
import com.lladlam.melox.core.plugin.PluginErrors
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.ReviewedQishuiSearch
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class LegacyQishuiSearch<P : Any>(
    private val session: () -> QishuiSession,
    private val approvedPlugin: () -> P?,
    private val allowSignedIn: Boolean = false,
    private val pluginSearch: suspend (P, String, Int, Int, () -> Boolean) -> MusicPage<MusicTrack>,
) {
    private data class Route<P>(val session: QishuiSession, val plugin: P?)
    private val routes = LinkedHashMap<Pair<String, Int>, Route<P>>(16, 0.75f, true)
    private val mutex = Mutex()

    suspend fun search(
        query: String,
        page: Int,
        pageSize: Int,
        nativeSearch: suspend (QishuiSession) -> MusicPage<MusicTrack>,
    ): MusicPage<MusicTrack> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val snapshot = session()
            val keyword = query.trim()
            val size = pageSize.coerceIn(1, 50)
            val key = keyword to size
            fun checkSession() {
                if (session() != snapshot) throw IOException("汽水音乐账号已切换，请从第一页重新搜索")
            }
            suspend fun nativePage(): MusicPage<MusicTrack> {
                checkSession()
                return nativeSearch(snapshot).also { checkSession() }
            }
            fun current(plugin: P) = session() == snapshot && approvedPlugin() === plugin
            suspend fun pluginPage(plugin: P, index: Int): MusicPage<MusicTrack> {
                val result = pluginSearch(plugin, keyword, index, size) { current(plugin) }
                if (!current(plugin)) throw IOException("汽水音乐插件或账号已切换，请从第一页重新搜索")
                return result.copy(items = result.items.map(::legacyTrack))
            }

            if (keyword.isEmpty()) return@withLock nativePage()
            if (page > 1) {
                val route = routes[key] ?: throw IOException("汽水音乐搜索分页已失效，请从第一页重新搜索")
                if (route.session != snapshot) throw IOException("汽水音乐账号已切换，请从第一页重新搜索")
                val plugin = route.plugin ?: return@withLock nativePage()
                if (!current(plugin)) throw IOException("汽水音乐插件已切换，请从第一页重新搜索")
                try {
                    return@withLock pluginPage(plugin, page)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (!current(plugin) || PluginErrors.code(failure) == "NOT_FOUND") {
                        throw IOException("汽水音乐搜索分页已失效，请从第一页重新搜索", failure)
                    }
                    throw failure
                }
            }

            routes.remove(key)
            val plugin = if ((allowSignedIn || !snapshot.isLoggedIn) && keyword.length <= 1024) approvedPlugin() else null
            if (plugin != null) {
                val result = try {
                    pluginPage(plugin, 1)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                if (result != null && result.items.isNotEmpty()) {
                    remember(key, Route(snapshot, plugin))
                    return@withLock result
                }
            }
            nativePage().also { remember(key, Route(snapshot, null)) }
        }
    }

    private fun remember(key: Pair<String, Int>, route: Route<P>) {
        routes[key] = route
        if (routes.size > 16) routes.remove(routes.keys.first())
    }

    companion object {
        const val DIGEST = "f2caf45136d33b738a4dd3b89658562a43aa400520e05c046977c71c870d3d38"
        const val LRC_DIGEST = "4a6883ec1e7f0388eb8110238b4b01e90f4ed1d77ca05c58925af74a6feb432f"
        const val PLAYBACK_DIGEST = "ab2e3eb6ee54787d9498a10f5127e2290c33aa96d7db4c7659070b7b0d51ed81"
        val binding = Binding(
            MusicSource.Qishui, "org.melox.qishui", Regex("[1-9][0-9]{0,31}"),
            setOf(DIGEST, LRC_DIGEST, PLAYBACK_DIGEST) + com.lladlam.melox.core.music.provider.ReviewedMigrationPackages.catalogReads(MusicSource.Qishui),
            "legacy_guest_search",
        )

        fun create(context: Context, session: () -> QishuiSession, car: Boolean = false): LegacyQishuiSearch<PluginMusicProvider> {
            val selected = if (car) ReviewedQishuiSearch.binding else binding
            return LegacyQishuiSearch(
                session = session,
                approvedPlugin = {
                    val carBinding = ReviewedQishuiSearch.binding
                    selected.initialize(context)
                    carBinding.initialize(context)
                    if (!selected.enabled.value) null
                    else (MeloXMusicProviders.pluginsOnly[selected.source] as? PluginMusicProvider)?.takeIf {
                        selected.approved(it.archiveDigest) && it.supports(MusicCapability.Search) &&
                            (car || !carBinding.approved(it.archiveDigest))
                    }
                },
                allowSignedIn = car,
                pluginSearch = { plugin, query, page, size, stillCurrent ->
                    plugin.searchSongs(query, page, size, stillCurrent)
                },
            )
        }

        internal fun legacyTrack(track: MusicTrack): MusicTrack {
            fun legacyId(id: MusicResourceId): MusicResourceId {
                require(id.sourceId == binding.source && binding.accepts(id.value))
                return MusicResourceId(binding.legacy, id.value)
            }
            return track.copy(
                id = legacyId(track.id),
                artists = track.artists.map { it.copy(id = it.id?.let(::legacyId)) },
                album = track.album?.let { it.copy(id = it.id?.let(::legacyId)) },
            )
        }
    }
}
