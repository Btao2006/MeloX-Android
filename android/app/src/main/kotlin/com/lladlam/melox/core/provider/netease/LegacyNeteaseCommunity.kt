package com.lladlam.melox.core.provider.netease

import android.content.Context
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.provider.*
import com.lladlam.melox.core.network.*
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.core.plugin.PluginPackageTrust
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A client owns its continuation pins. No cookies or grants are retained between requests. */
internal class LegacyNeteaseCommunity(private val context: Context?, private val cookie: () -> String) {
    companion object {
        private fun route(key: String) = Binding(MusicSource.Netease, "org.melox.netease", Regex("[1-9][0-9]{0,18}"),
            ReviewedMigrationPackages.approved(MusicSource.Netease), key)
        val community = route("legacy_community")
        val library = route("legacy_account_library")
        val edits = route("legacy_library_mutation")
        val messages = route("legacy_private_messages")
        val supplemental = route("legacy_podcast_cloud")
        val charts = route("legacy_rankings")
        val radio = route("legacy_recommendations")
    }
    suspend fun mutation(input: org.json.JSONObject, op: String, expected: org.json.JSONObject,
        original: String = cookie()): LegacyNeteaseMutation {
        val app = context
        fun same() = cookie() == original && NeteaseSessionStore.containsMusicU(original) &&
            (app == null || NeteaseFavoriteOutbox.owner(NeteaseSessionStore.readCookie(app)) == NeteaseFavoriteOutbox.owner(original))
        check(same()) { "网易云账号已变更" }
        val native = LegacyNeteaseMutation(expected, ::same)
        if (app == null) return native
        edits.initialize(app)
        if (!edits.enabled.value) return native
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = registry[edits.source] as? PluginMusicProvider ?: return native
        if (!edits.approved(plugin.archiveDigest)) return native
        require(com.lladlam.melox.core.plugin.PluginCapability.LibraryMutation in plugin.manifest.capabilities)
        val vault = PluginAccountVault(app, edits.source)
        val stamp = vault.sessionStamp()
        val lease = checkNotNull(vault.lease(plugin.archiveDigest)) { "请重新关联网易云账号" }
        check(lease.linkedFingerprint != null && lease.policy == plugin.manifest.authentication &&
            lease.token == NeteaseSessionStore.parseCookie(original)["MUSIC_U"]) { "关联账号不匹配" }
        fun current() = same() && edits.approved(plugin.archiveDigest) && registry[edits.source] === plugin &&
            vault.sessionStamp() == stamp && lease.current.invoke()
        check(current())
        val plan = plugin.libraryMutation(input, ::current)
        check(current())
        return LegacyNeteaseMutation(LegacyNeteaseMutation.validate(plan, op, expected), ::current)
    }

    suspend fun privateMessageRead(spec: LegacyNeteaseMessageRead, original: String): LegacyNeteaseMutation {
        val token = NeteaseSessionStore.parseCookie(original)["MUSIC_U"].orEmpty()
        fun same() = token.isNotBlank() && cookie() == original
        check(same()) { "网易云账号已变更" }
        val native = LegacyNeteaseMutation(spec.payload, ::same)
        val app = context ?: return native
        messages.initialize(app)
        val registry = MeloXMusicProviders.pluginsOnly
        val plugin = (registry[messages.source] as? PluginMusicProvider)?.takeIf {
            messages.approved(it.archiveDigest) && com.lladlam.melox.core.plugin.PluginCapability.PrivateMessageRead in it.manifest.capabilities
        } ?: return native
        val vault = PluginAccountVault(app, messages.source)
        val stamp = vault.sessionStamp()
        val lease = vault.lease(plugin.archiveDigest)?.takeIf {
            it.linkedFingerprint != null && it.token == token && it.policy == plugin.manifest.authentication
        } ?: return native
        fun current() = same() && messages.approved(plugin.archiveDigest) && registry[messages.source] === plugin &&
            vault.sessionStamp() == stamp && lease.current()
        check(current()) { "网易云账号或音源已变更" }
        val plan = plugin.privateMessageRead(spec.input, ::current)
        check(current()) { "网易云账号或音源已变更" }
        return LegacyNeteaseMutation(LegacyNeteaseMutation.validate(plan, spec.operation, spec.payload), ::current)
    }

    private data class Origin(val plugin: PluginMusicProvider?, val stamp: String?, val account: String)
    private val pins = LinkedHashMap<String, Origin>(16, 0.75f, true)
    private val mutex = Mutex()
    private var servedPluginPage = false
    private suspend fun <T : Any> read(route: Binding, capability: MusicCapability?, key: String? = null,
        first: Boolean = true, strictSelection: Boolean = false, action: suspend PluginMusicProvider.(() -> Boolean) -> T): T? {
        val app = context ?: return null
        route.initialize(app)
        return mutex.withLock {
            fun restart(): Nothing = throw IOException("账号或音源已变更，请重新加载")
            if (key != null && !first && key !in pins && !route.enabled.value && !servedPluginPage) return@withLock null
            val prior = if (key == null || first) null else pins[key] ?: restart()
            if (key != null && first) pins.remove(key)
            fun token() = NeteaseSessionStore.parseCookie(cookie())["MUSIC_U"].orEmpty()
            val auth = token()
            val identity = PluginPackageTrust.sha256(auth.toByteArray())
            fun pin(origin: Origin) {
                if (key != null) {
                    pins[key] = origin
                    if (pins.size > 48) pins.remove(pins.keys.first())
                }
            }
            val selectedOnly = strictSelection && route.enabled.value
            fun native(): T? {
                check(!selectedOnly) { "已选择的插件不能提供完整榜单" }
                if (prior?.plugin != null || token() != auth) restart()
                pin(Origin(null, null, identity))
                return null
            }
            if (prior != null) {
                if (prior.account != identity) restart()
                if (prior.plugin == null) return@withLock null
            }
            if (!route.enabled.value || (route !== community && route !== charts && route !== supplemental && auth.isBlank())) return@withLock native()
            val registry = MeloXMusicProviders.pluginsOnly
            val plugin = registry[route.source] as? PluginMusicProvider ?: return@withLock native()
            if (!route.approved(plugin.archiveDigest) || capability != null && !plugin.supports(capability)) return@withLock native()
            val vault = PluginAccountVault(app, route.source)
            val stamp = vault.sessionStamp()
            val origin = Origin(plugin, stamp, identity)
            if (prior != null && origin != prior) restart()
            val lease = if (auth.isBlank()) {
                if (!stamp?.substringBefore('\n').isNullOrBlank()) return@withLock native()
                null
            } else {
                val active = vault.lease(plugin.archiveDigest) ?: return@withLock native()
                if (active.linkedFingerprint == null || active.policy != plugin.manifest.authentication || active.token != auth)
                    return@withLock native()
                active
            }
            fun current() = registry[route.source] === plugin && route.approved(plugin.archiveDigest) &&
                stamp == vault.sessionStamp() && token() == auth && lease?.current?.invoke() != false
            if (!current()) restart()
            val value = try { plugin.action(::current) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (!current()) restart()
                return@withLock native()
            }
            if (!current()) restart()
            if (key != null) servedPluginPage = true
            pin(origin)
            value
        }
    }
    suspend fun <T : Any> supplemental(method: String, mode: String, id: Long?, offset: Int, size: Int,
        ascending: Boolean = false, privateRead: Boolean = false,
        decode: PluginMusicProvider.(org.json.JSONObject) -> T): T? {
        if (privateRead && !NeteaseSessionStore.containsMusicU(cookie())) return null
        val key = if (mode in setOf("category", "subscriptions", "episodes", "cloud")) "$method:$mode:$id:$size:$ascending" else null
        return read(supplemental, null, key, offset == 0) { guard ->
            val input = org.json.JSONObject().put("mode", mode).put("offset", offset).put("limit", size).put("ascending", ascending)
            id?.let { input.put("id", it.toString()) }
            val result = supplementalCatalog(method, input, guard)
            require(result.getInt("offset") == offset && result.getInt("limit") == size)
            decode(result)
        }
    }

    suspend fun rankings() = read(charts, MusicCapability.Rankings, strictSelection = true) { guard ->
        completeNeteaseChartPlaylists(rankingSnapshot(guard), charts.source)
    }

    suspend fun playlists(user: Long) = read(library, MusicCapability.Library) { guard ->
        require(accountSummary(guard)?.id == user.toString())
        val rows = mutableListOf<com.lladlam.melox.core.library.NeteasePlaylistSummary>()
        val ids = mutableSetOf<Long>()
        var page = 1
        while (true) {
            val result = userPlaylists(page, 20, guard)
            for (item in result.items) {
                val id = item.id.value.toLong()
                require(id > 0 && ids.add(id) && item.id.sourceId == library.source)
                rows.add(com.lladlam.melox.core.library.NeteasePlaylistSummary(id, item.title, item.artworkUrl,
                    item.trackCount ?: 0, item.collectionType, item.creatorName.orEmpty(), item.creatorId?.toLong(),
                    item.playCount ?: 0, item.description, item.isSubscribed))
            }
            if (!result.hasMore) break
            require(result.items.size == 20 && page < 100)
            page++
        }
        require(rows.count { it.specialType == 5 } == 1)
        rows.toList()
    }
    suspend fun favorites(user: Long) = read(library, MusicCapability.LibraryHistory) { guard ->
        require(accountSummary(guard)?.id == user.toString())
        favoriteTrackIds(guard).map { it.toLong().also { id -> require(id > 0) } }
    }
    suspend fun recent(limit: Int) = read(library, MusicCapability.LibraryHistory) { guard ->
        recentTracks(limit, guard).map(LegacyNeteaseSearch::legacySong)
    }

    private fun legacy(row: CommunityComment) = MeloXMusicComment(row.id.toLong().also { require(it > 0) },
        row.user, row.avatarUrl, row.content, row.likedCount, row.timeText, row.replyCount)

    suspend fun comments(song: Long, offset: Int, before: Long, size: Int) =
        read(community, MusicCapability.Comments, "comments:$song:$size", offset == 0 && before == 0L) { guard ->
            val page = trackComments(song.toString(), offset, before, size.coerceIn(1, 100), guard)
            require(!page.hasMore || page.nextOffset < 5000 || (page.beforeTime > 0 && page.beforeTime != before))
            MeloXCommentsPage(page.hotComments.map(::legacy), page.comments.map(::legacy), page.totalCount,
                page.hasMore, page.nextOffset, page.beforeTime)
        }
    suspend fun replies(song: Long, parent: Long, time: Long, size: Int) =
        read(community, MusicCapability.Comments, "replies:$song:$parent:$size", time == -1L) { guard ->
            val page = commentReplies(song.toString(), parent.toString(), time, size.coerceIn(1, 100), guard)
            MeloXCommentRepliesPage(page.owner?.let(::legacy), page.replies.map(::legacy), page.totalCount, page.hasMore, page.nextTime)
        }
    suspend fun wiki(song: Long) = read(community, MusicCapability.Comments) { guard ->
        trackWiki(song.toString(), guard).map { MeloXWikiSection(it.title, it.lines) }.also { require(it.isNotEmpty()) }
    }
    suspend fun songs(mode: RecommendationMode, limit: Int = 100, seed: Long? = null, playlist: Long? = null) =
        read(radio, MusicCapability.DailyRecommendations) { guard ->
            recommendations(mode, seed?.toString().orEmpty(), playlist?.toString().orEmpty(), limit, guard)
                .map(LegacyNeteaseSearch::legacySong).also { require(it.isNotEmpty()) }
        }
}
