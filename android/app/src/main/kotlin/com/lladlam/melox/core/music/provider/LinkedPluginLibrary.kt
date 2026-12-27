package com.lladlam.melox.core.music.provider

import android.content.Context
import com.lladlam.melox.core.music.model.*
import com.lladlam.melox.core.plugin.PluginAccountVault
import com.lladlam.melox.core.plugin.PluginMusicProvider
import com.lladlam.melox.playback.LegacyPluginPlayback.Binding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Private library bridge. Only explicit links may act on old records; imported accounts are separate. */
internal object LinkedPluginLibrary {
    val routes = LinkedLibrarySources.all.map { it.binding }

    private suspend fun <T> read(context: Context?, source: MusicSource, user: () -> String?,
        matchesGrant: (Map<String, String>) -> Boolean = { true },
        fallbackOnError: Boolean = true,
        acceptsSelection: (PluginMusicProvider, String?) -> Boolean = { _, _ -> true },
        action: suspend PluginMusicProvider.(Binding, () -> Boolean) -> T): T? {
        val app = context ?: return null
        val policy = LinkedLibrarySources[source] ?: return null
        val binding = policy.binding
        binding.initialize(app)
        if (!binding.enabled.value) return null
        return withContext(Dispatchers.IO) {
            val account = user()?.takeIf { it.isNotBlank() } ?: return@withContext null
            val registry = MeloXMusicProviders.pluginsOnly
            val plugin = registry[binding.source] as? PluginMusicProvider ?: return@withContext null
            if (!binding.approved(plugin.archiveDigest) || !plugin.supports(MusicCapability.Library)) return@withContext null
            val vault = PluginAccountVault(app, binding.source)
            val lease = try {
                vault.lease(plugin.archiveDigest)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (!policy.allowUnavailableLeaseFallback) throw e
                null
            } ?: return@withContext null
            if (lease.policy != plugin.manifest.authentication || lease.linkedFingerprint == null || lease.account.accountId != account ||
                !matchesGrant(lease.fields) || !acceptsSelection(plugin, lease.selectionStamp))
                return@withContext null
            fun current() = registry[binding.source] === plugin && binding.approved(plugin.archiveDigest) &&
                vault.sessionStamp() == lease.selectionStamp && lease.current() &&
                lease.expiresAt?.let { it > System.currentTimeMillis() } != false && user() == account
            if (!current()) return@withContext null
            try {
                plugin.action(binding, ::current).also { check(current()) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                check(current()) { "账号或插件已更换，请刷新" }
                if (!fallbackOnError || policy.propagate(e)) throw e
                null
            }
        }
    }

    suspend fun playlists(context: Context?, source: MusicSource, page: Int, size: Int,
        matchesGrant: (Map<String, String>) -> Boolean = { true },
        acceptsSelection: (PluginMusicProvider, String?) -> Boolean = { _, _ -> true }, user: () -> String?): MusicPage<MusicPlaylistSummary>? {
        if (page < 1 || size !in 1..200) return null
        return read(context, source, user, matchesGrant, acceptsSelection = acceptsSelection) { binding, guard ->
            requireNotNull(LinkedLibrarySources[source]).playlists(binding,page,size) { p,n -> userPlaylists(p,n,guard) }
        }
    }

    suspend fun account(context: Context?, source: MusicSource, matchesGrant: (Map<String, String>) -> Boolean,
        user: () -> String?): MusicAccountSummary? = read(context, source, user, matchesGrant) { binding, guard ->
        val profile = accountSummary(guard) ?: return@read null
        require(profile.sourceId == binding.source && profile.id == user()) { "关联账号不匹配" }
        profile.copy(sourceId = SourceId.fromBuiltIn(source))
    }

    suspend fun detail(context: Context?, row: MusicPlaylistSummary, page: Int, size: Int,
        matchesGrant: (Map<String, String>) -> Boolean,
        acceptsSelection: (PluginMusicProvider, String?) -> Boolean = { _, _ -> true }, user: () -> String?): MusicPlaylistDetail? {
        if (page < 1 || size !in 1..200) return null
        val source = row.id.sourceId.builtIn ?: return null
        val policy = LinkedLibrarySources[source] ?: return null
        if (policy.requirePrivateScope && row.privateLibraryScope == null) return null
        return read(context, source, user, matchesGrant, fallbackOnError = !policy.requirePrivateScope, acceptsSelection = acceptsSelection) { binding, guard ->
            require(binding.accepts(row.id.value))
            val scope = if (policy.requirePrivateScope) policy.scope(this) ?: return@read null else null
            val target = row.copy(id = MusicResourceId(binding.source, row.id.value), privateLibraryScope = scope)
            val detail = policy.detail(row,target,page,size) { p,n -> playlistDetail(target,p,n,guard) }
            detail.copy(tracks = detail.tracks.map { track ->
                require(track.id.sourceId == binding.source)
                policy.track(track)
            })
        }
    }

    /** Private track lists are positional. Keep duplicate tracks and reject a shifted or sparse continuation. */
    internal suspend fun detailWindow(row: MusicPlaylistSummary, target: MusicPlaylistSummary, page: Int, size: Int,
        limit: Int, fetch: suspend (Int, Int) -> MusicPlaylistDetail): MusicPlaylistDetail {
        require(page > 0 && size in 1..200 && limit in 1..100)
        val start = (page - 1L) * size
        val end = start + size
        val width = minOf(size, limit)
        val first = start / width + 1
        val last = (end - 1) / width + 1
        require(last <= Int.MAX_VALUE)
        val items = mutableListOf<MusicTrack>()
        var total: Long? = null
        var more = false
        var summary = row
        val proof = row.id.sourceId.builtIn?.let { LinkedLibrarySources[it]?.memberProof }
        var qqProof = proof != null
        var snapshotKey: String? = null
        val members = mutableListOf<String>()
        for (wire in first..last) {
            val part = fetch(wire.toInt(), width)
            require(part.summary.id == target.id && part.tracks.size <= width)
            if (part.total != null) {
                check(total == null || total == part.total) { "歌单已变化，请刷新" }
                total = part.total
            }
            val index = (wire - 1) * width
            val offset = (start - index).coerceAtLeast(0).toInt()
            val hasFollowingPage = part.hasMore == true
            check(!hasFollowingPage || part.tracks.size == width) { "歌单分页不完整，请刷新" }
            if (wire == first) summary = row.copy(title = part.summary.title,
                artworkUrl = part.summary.artworkUrl ?: row.artworkUrl, creatorName = part.summary.creatorName ?: row.creatorName,
                trackCount = part.summary.trackCount ?: row.trackCount, description = part.summary.description ?: row.description,
                playCount = part.summary.playCount ?: row.playCount)
            val selected = part.tracks.drop(offset).take(size - items.size)
            if (qqProof) {
                val ids = part.memberIds
                val key = ids?.firstOrNull()?.let { proof?.invoke(it, index) }
                if (part.summary.isEditable != true || ids == null || ids.size != part.tracks.size || key == null ||
                    (snapshotKey != null && key != snapshotKey) || ids.withIndex().any { (i, id) -> proof?.invoke(id, index + i) != key }) {
                    qqProof = false
                } else {
                    snapshotKey = key
                    members += ids.drop(offset).take(selected.size)
                }
            }
            items += selected
            more = hasFollowingPage || index + part.tracks.size > end
            if (!hasFollowingPage) break
        }
        val memberIds = members.takeIf { qqProof && it.isNotEmpty() && it.size == items.size }
        if (proof != null) summary = summary.copy(isEditable = memberIds != null)
        return MusicPlaylistDetail(summary, items, total, more, memberIds, preservesRepeatedTracks = true)
    }
}
