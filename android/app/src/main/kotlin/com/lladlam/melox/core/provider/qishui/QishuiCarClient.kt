package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.provider.ReviewedMediaSelection
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.network.singleDispatch
import com.lladlam.melox.core.network.singleUse
import com.lladlam.melox.core.music.model.AudioQualityTier
import com.lladlam.melox.core.music.model.MusicPage
import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicTrack
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 车机开放平台业务客户端（open.douyin.com/api/luna/v1/platform）。
 *
 * 🔴 2026-12-17 背景：luna/pc（bff-pc / api.qishui.com/luna/pc）与 passport 一样在平台侧逐步失效
 *   （`/luna/pc/search/track` 即使合规设备也只回 HTTP 200 + 空体），所以搜索/歌词/播放统一迁到
 *   车机协议——它匿名可搜可看歌词（实测），播放 `player_info` 需要登录态。
 *
 * 认证分两种（对齐 node 包 guowenye/qishui-api）：
 *  - 公开读（search/media/lyrics）：`access-token: <client_token>` + 登录时带 `common_params.user_id`；
 *  - 账号接口（me/info）：ticket-guard 签名头（见 [QishuiCarAuth.guardHeaders]）。
 * 两种通道是**并列**的：车机 OAuth 登录拿的是 ticket，不是 sessionid cookie，不能复用 QishuiApiClient。
 */
internal class QishuiCarClient(
    private val sessionProvider: () -> QishuiSession,
    private val deviceIdProvider: () -> String,
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val context: android.content.Context? = null,
) {
    private val adapter = LegacyCarAdapter(context, sessionProvider)
    private val http = httpClient.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()
    private val writes = http.singleDispatch()
    private val carAuth = QishuiCarAuth(http)
    private val tokenLock = Any()
    // Rotate the entire cache together. A late callback can only mutate its detached instance.
    private class Cache(val scope: String, val epoch: Long) {
        val searchIds = ConcurrentHashMap<String, String>()
        val owners = ConcurrentHashMap<String, String>()
        val cursors = ConcurrentHashMap<String, String>()
        val privateDetails = QishuiCarDetailWindow()
        @Volatile var library: List<MusicPlaylistSummary>? = null
        @Volatile var libraryIds: Set<String> = emptySet()
        @Volatile var likedPlaylist: String? = null
        @Volatile var likes: Pair<Long, Set<String>>? = null
    }
    @Volatile private var activeCache: Cache? = null
    @Synchronized private fun cache(before: QishuiSession): Cache {
        check(before == session()) { "汽水账号已切换" }
        val key = com.lladlam.melox.core.plugin.PluginPackageTrust.sha256(
            listOf(before.userId, before.ticket, before.carDeviceId, before.guardTsSign, before.guardCert, before.guardKey)
                .joinToString("\u0000").toByteArray())
        val epoch = favorites.readEpoch()
        return activeCache?.takeIf { it.scope == key && it.epoch == epoch } ?: Cache(key, epoch).also { activeCache = it }
    }
    private fun verify(before: QishuiSession, state: Cache) {
        check(before == session() && activeCache === state && favorites.isCurrent(state.epoch)) { "汽水账号或歌单已变更，请刷新" }
    }

    @Volatile
    private var clientToken: String? = null

    private fun session() = sessionProvider()

    private fun credential(): QishuiCarAuth.CarCredential? {
        val s = session()
        if (s.ticket.isBlank() || s.ticketExpiresAt > 0L && s.ticketExpiresAt <= System.currentTimeMillis()) return null
        return QishuiCarAuth.CarCredential(
            ticket = s.ticket,
            guardTsSign = s.guardTsSign,
            guardCert = s.guardCert,
            privateKeyB64 = s.guardKey,
            openId = s.userId,
            accessCode = s.accessCode,
            expiresAt = s.ticketExpiresAt,
        )
    }

    private fun deviceId(): String = deviceIdProvider().ifBlank { session().carDeviceId }

    // ============ 搜索 ============

    suspend fun search(query: String, page: Int, pageSize: Int): MusicPage<MusicTrack> {
        val size = pageSize.coerceIn(1, 50)
        if (query.isBlank()) return MusicPage(emptyList(), page, size, 0, false)
        val before = session()
        val state = cache(before)
        val searchId = state.searchIds.computeIfAbsent(query.trim()) { java.util.UUID.randomUUID().toString() }
        val offset = (page - 1).coerceAtLeast(0) * size
        val body = searchReply(query.trim(), offset, searchId, before)
        val groups = QishuiParsing.objects(body.optJSONArray("result_groups"))
        val group = groups.firstOrNull { QishuiParsing.text(it, "id").endsWith("tracks") } ?: groups.firstOrNull()
        val rows = QishuiParsing.carSearchTracks(body)
        val tracks = (adapter.tracks(rows) ?: rows.mapNotNull(QishuiParsing::carTrack)).distinctBy { it.id }
        val more = group?.optBoolean("has_more", false) == true && tracks.isNotEmpty()
        // 车机搜索批次由上游决定，不丢弃返回条目。
        verify(before, state)
        return MusicPage(tracks, page, tracks.size.coerceAtLeast(size), hasMore = more)
    }

    internal suspend fun searchReply(query: String, offset: Int, searchId: String, before: QishuiSession,
        current: () -> Boolean = { true }): JSONObject =
            platform("/search/", JSONObject()
                .put("q", query)
                .put("cursor", offset.toString())
                .put("search_id", searchId)
                .put("from_search_id", searchId)
                .put("search_method", "input")
                .put("search_type", "track")
                .put("search_scene", "normal")
                .put("scene_name", "search")
                .put("ab_param", "")
                .put("last_viewed_media", JSONObject()), pinned = before, current = current)

    // ============ 歌词 ============

    suspend fun lyrics(track: MusicTrack): String? {
        val before = session()
        val raw = lyricText(track.id.value, before) ?: return null
        val converted = adapter.convertLyrics(raw) ?: QishuiParsing.krcToLrc(raw)
        check(session() == before) { "汽水账号已切换" }
        return converted
    }

    internal suspend fun lyricText(id: String, before: QishuiSession, current: () -> Boolean = { true }): String? {
        val entity = trackDetail(id, pinned = before, current = current) ?: return null
        val lyricInfo = entity.optJSONObject("display_info")?.optJSONObject("lyric_info") ?: return null
        val content = lyricInfo.optJSONObject("lyric_entity")?.optString("content").orEmpty().ifBlank { lyricInfo.optString("content") }
        return content.takeIf(String::isNotBlank)
    }

    // ============ 播放 ============

    suspend fun audio(track: MusicTrack, quality: AudioQualityTier, strictMetadata: Boolean = false): QishuiParsing.Audio? {
        // 车机 media/mget 是公开读：client_token + common_params.user_id（对齐 node client.cjs platform）。
        // ⚠ 不能用 ticket-guard 签名请求 media/mget——平台只把 guard 用于 me/* 账号接口，
        //   对公开读取端点用 guard 会被判 28001003（真机已验证）。
        val before = session()
        val entity = trackDetail(track.id.value, useGuard = false) ?: return null
        // 1) 直接读 video_model_info.video_model.video_list（明文 https 音源）。
        val fullDuration = entity.optJSONObject("base_info")?.optLong("duration_ms")?.takeIf { it > 0 }
            ?: entity.optLong("duration_ms").takeIf { it > 0 } ?: track.durationMs
        val choices = QishuiParsing.carCandidates(entity, fullDuration, quality, strictMetadata)
        val direct = ReviewedMediaSelection.order(context, MusicSource.Qishui, quality, choices, { session() == before }) {
            ReviewedMediaSelection.Choice(it.tier, it.bitrate, it.format.orEmpty())
        }.firstOrNull()
        check(session() == before)
        if (direct != null && !direct.preview) return direct
        // 2) 车机有时只给 url_player_info（VOD PlayInfoList），对齐 node playback.cjs。
        val vod = resolvePlayerInfoVod(entity, quality, before, fullDuration, strictMetadata)
        check(session() == before)
        if (vod != null) return vod
        // 只有片段也返回，交给上层按 Preview 处理；彻底拿不到则返回 null 由 luna 兜底。
        return direct
    }

    /**
     * 从 player_info.{full,preview}.video_model_info.url_player_info 取 VOD 播放清单。
     * node playback.cjs：GET → PlayInfoList[]，逐项过滤加密/不可信主机后按码率排序。
     */
    private suspend fun resolvePlayerInfoVod(entity: JSONObject, quality: AudioQualityTier, before: QishuiSession,
        fullDurationMs: Long?, strictMetadata: Boolean): QishuiParsing.Audio? {
        val player = entity.optJSONObject("player_info") ?: return null
        for (variant in listOf("full", "preview")) {
            val entry = player.optJSONObject(variant) ?: continue
            val info = entry.optJSONObject("video_model_info") ?: continue
            if (QishuiParsing.carEncrypted(entry) || QishuiParsing.carEncrypted(info)) continue
            val rawUrl = QishuiParsing.text(info, "url_player_info").ifBlank { continue }
            val url = runCatching { rawUrl.toHttpUrl() }.getOrNull() ?: run {
                android.util.Log.i("MeloXQishui", "vod: untrusted url host skipped")
                continue
            }
            if (!QishuiParsing.isAudioUrl(rawUrl)) {
                android.util.Log.i("MeloXQishui", "vod: host rejected by isAudioUrl=" + url.host)
                continue
            }
            val json = try {
                kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
                    check(session() == before) { "CANCELLED" }
                    getJson(url, "读取车机播放清单")
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                continue
            }
            val list = json.optJSONArray("PlayInfoList")
                ?: json.optJSONObject("data")?.optJSONArray("PlayInfoList")
                ?: json.optJSONObject("Result")?.optJSONObject("Data")?.optJSONArray("PlayInfoList")
                ?: continue
            val candidates = QishuiParsing.objects(list).mapNotNull { item ->
                if (QishuiParsing.carEncrypted(item)) return@mapNotNull null
                val audioUrl = QishuiParsing.text(item, "MainPlayUrl")
                    .takeIf(QishuiParsing::isAudioUrl) ?: return@mapNotNull null
                val meta = item.optJSONObject("video_meta")
                val rawQuality = QishuiParsing.text(meta, "quality").ifBlank { QishuiParsing.text(item, "Quality") }
                val tier = (if (strictMetadata) QishuiParsing.knownCarQuality(rawQuality) else QishuiParsing.carQuality(rawQuality))
                    ?: return@mapNotNull null
                val duration = QishuiParsing.carDuration(item.optDouble("Duration"))
                    ?: QishuiParsing.carDuration(info.optDouble("video_duration"))
                val preview = variant == "preview" || QishuiParsing.carPreview(entry) || QishuiParsing.carPreview(info) ||
                    QishuiParsing.carPreview(item) || (duration != null && fullDurationMs != null && duration + 2000 < fullDurationMs)
                if (strictMetadata && !preview && !QishuiParsing.matchesFullDuration(duration, fullDurationMs)) return@mapNotNull null
                val expires = QishuiParsing.carExpiry(info.optLong("expire_at"), item.optLong("ExpireTime"))
                if (expires != null && expires <= System.currentTimeMillis()) return@mapNotNull null
                QishuiParsing.Audio(audioUrl,
                    meta?.optInt("bitrate", 0)?.takeIf { it > 0 } ?: item.optInt("Bitrate", 0),
                    QishuiParsing.text(item, "Format").takeIf(String::isNotBlank), duration, expires, preview, tier)
            }
            if (candidates.isEmpty()) continue
            val rank = { tier: AudioQualityTier -> QishuiParsing.carQualityRank(tier) }
            val allowed = candidates.filter { rank(requireNotNull(it.tier)) <= rank(quality) }
            val eligible = if (strictMetadata) allowed else allowed.ifEmpty { candidates }
            if (eligible.isEmpty()) continue
            val choices = eligible.filterNot { it.preview }.ifEmpty { eligible }
                .sortedWith(compareByDescending<QishuiParsing.Audio> { rank(requireNotNull(it.tier)) }.thenByDescending { it.bitrate })
            return ReviewedMediaSelection.order(context, MusicSource.Qishui, quality, choices, { session() == before }) {
                ReviewedMediaSelection.Choice(it.tier, it.bitrate, it.format.orEmpty())
            }.firstOrNull()
        }
        return null
    }

    private suspend fun trackDetail(id: String, useGuard: Boolean = false,
        pinned: QishuiSession = session(), current: () -> Boolean = { true }): JSONObject? {
        val body = try {
            platform("/media/mget/", JSONObject()
                .put("media_list", JSONArray().put(JSONObject().put("id", id).put("type", "track")))
                .put("card_context", JSONObject()), useGuard, pinned = pinned, current = current)
        } catch (e: Exception) {
            android.util.Log.e("MeloXQishui", "media/mget(" + (if (useGuard) "guard" else "public") + ") request failed: " + e.message)
            throw e
        }
        val list = QishuiParsing.objects(body.optJSONArray("media_list"))
        val media = list.firstOrNull {
            val outer = QishuiParsing.text(it, "media_id")
            val inner = it.optJSONObject("track_entity")?.optJSONObject("base_info")?.optString("id").orEmpty()
            (outer == id || inner == id) && (outer.isBlank() || outer == id) && (inner.isBlank() || inner == id)
        }
        return media?.optJSONObject("track_entity")
    }

    // ============ 账号资料（ticket-guard） ============

    /** 读 me/info 的账号资料（id/nickname/头像），仅在持票时有效；未登录返回 null。 */
    suspend fun profile(): QishuiCarAuth.CarProfile? {
        val before = session()
        val cred = credential() ?: return null
        check(session() == before && cred.ticket == before.ticket)
        return carAuth.profile(cred, deviceId()).also { check(session() == before) }
    }

    // ============ 音乐库（ticket-guard） ============


    /**
     * 账号歌单（音乐库）。车机 `/me/playlist/` 用 ticket-guard，游标分页。
     * luna/pc 的 `/luna/pc/me/playlist` 在车机 OAuth 下恒回「登录状态已失效」，所以必须走这里。
     */
    suspend fun userPlaylists(page: Int, pageSize: Int, current: () -> Boolean = { true }): MusicPage<MusicPlaylistSummary> {
        val size = pageSize.coerceIn(1, 100)
        val offset = (page - 1).coerceAtLeast(0) * size
        val before = session()
        val state = cache(before)
        val all = state.library ?: run {
            val owners = mutableMapOf<String, String>()
            val ids = mutableSetOf<String>()
            var liked: String? = null
            if (credential() == null) throw IOException("请先登录汽水音乐")
            val collected = mutableListOf<MusicPlaylistSummary>()
            var cursor = ""
            val pager = QishuiFavoriteState.CursorWindow()
            while (true) {
                val body = platform("/me/playlist/", JSONObject()
                    .put("count", 100).put("cursor", cursor)
                    .put("item_types", JSONArray().put("playlist")), useGuard = true, pinned = before, current = current)
                val rows = QishuiFavoriteState.rows(body, "playlists", "playlist_list")
                collected.addAll(adapter.playlists(rows) ?: rows.mapNotNull(QishuiParsing::carPlaylist))
                // 记住每个歌单的 owner_id：车机 /playlist/detail/ 读私人歌单必须带 owner_id。
                rows.forEach { row ->
                    val pl = row.optJSONObject("playlist") ?: row
                    val base = pl.optJSONObject("base_info") ?: pl
                    val pid = QishuiParsing.text(base, "id").ifBlank { QishuiParsing.text(pl, "id") }
                    val owner = QishuiParsing.text(base, "owner_id").ifBlank { QishuiParsing.text(pl, "owner_id") }
                    if (pid.isNotBlank()) ids += pid
                    if (pid.isNotBlank() && owner.isNotBlank()) {
                        val previous = owners.put(pid, owner)
                        if (previous != null && previous != owner) throw IOException("汽水歌单归属已变更")
                    }
                    if (base.optInt("type", 0) == 1) {
                        if (!LegacyCarAdapter.favorites.accepts(pid) || owner.isBlank() || liked?.let { it != pid } == true)
                            throw IOException("汽水收藏歌单身份不完整")
                        liked = pid
                    }
                }
                cursor = pager.advance(body, rows.size) ?: break
            }
            verify(before, state)
            state.owners.putAll(owners)
            state.libraryIds = ids.toSet()
            state.likedPlaylist = liked
            collected.distinctBy { it.id }.also { state.library = it }
        }
        verify(before, state)
        val slice = all.drop(offset).take(size)
        return MusicPage(slice, page, size, total = all.size.toLong(), hasMore = offset + size < all.size)
    }

    /**
     * 歌单详情（含“我喜欢的音乐”）。
     *
     * luna `/luna/playlist/detail` 对私人歌单在车机 OAuth 下无 sessionid ⇒ 恒失败，
     * 所以登录态下必须走车机 `/playlist/detail/`（公开读，但私人歌单要带 owner_id + type=1）。
     */
    suspend fun playlistDetail(
        playlist: MusicPlaylistSummary,
        page: Int,
        pageSize: Int,
        strict: Boolean = false,
        current: () -> Boolean = { true },
    ): MusicPlaylistDetail {
        val size = pageSize.coerceIn(1, 100)
        val before = session()
        val state = cache(before)
        val key = "playlist:${playlist.id.value}:$size:"
        val owner = state.owners[playlist.id.value].orEmpty()
        if (strict) check(LegacyCarAdapter.favorites.accepts(playlist.id.value) &&
            state.library != null && current() &&
            // A row from the account library that lacks owner identity must not be requested as public.
            (owner.isNotBlank() || playlist.id.value !in state.libraryIds)) { "CONFLICT" }
        val windowKey = "$key$owner"
        val request = if (strict) state.privateDetails.begin(windowKey, page) else null
        return try {
            val cursor = request?.cursor ?: if (page <= 1) "" else state.cursors[key + page] ?: throw IOException("请从歌单第一页刷新")
            val body = platform("/playlist/detail/", JSONObject()
                .put("playlist_id", playlist.id.value)
                .put("owner_id", owner)
                .put("count", size)
                .put("cursor", cursor)
                .put("type", 1), pinned = before, current = current)
            val rows = if (strict) QishuiFavoriteState.rows(body, "media_entities", "media_list") else
                QishuiParsing.objects(body.optJSONArray("media_entities")).ifEmpty { QishuiParsing.objects(body.optJSONArray("media_list")) }
            val tracks = if (strict) rows.map { row -> QishuiParsing.carTrack(row) ?: error("CONFLICT") }
                else adapter.tracks(rows) ?: rows.mapNotNull(QishuiParsing::carTrack)
            val responsePlaylist = body.optJSONObject("playlist")
            val actual = responsePlaylist?.let(QishuiParsing::carPlaylist)
            if (strict) {
                check(tracks.size <= size && (responsePlaylist == null || actual != null) &&
                    (page > 1 || actual != null || owner.isNotBlank())) { "CONFLICT" }
                val base = responsePlaylist?.optJSONObject("base_info") ?: responsePlaylist
                val declaredOwner = base?.let { QishuiParsing.text(it, "owner_id") }.orEmpty()
                check(owner.isBlank() || declaredOwner.isBlank() || declaredOwner == owner) { "CONFLICT" }
            }
            val summary = actual ?: playlist
            check(summary.id == playlist.id) { "CONFLICT" }
            val declared = summary.trackCount?.takeIf { it > 0 }?.toLong() ?: body.optLong("total", 0).takeIf { it > 0 }
                ?: body.optJSONObject("stats")?.optLong("track_cnt", 0)?.takeIf { it > 0 }
            verify(before, state)
            check(current()) { "CANCELLED" }
            val more = if (request != null) state.privateDetails.finish(windowKey, request, body, tracks.size, declared) else {
                val next = QishuiParsing.text(body, "next_cursor")
                val hasMore = next.isNotBlank() && next != cursor && body.optBoolean("has_more", true) && tracks.isNotEmpty()
                if (page <= 1) state.cursors.keys.filter { it.startsWith(key) }.forEach { state.cursors.remove(it) }
                if (hasMore) state.cursors[key + (page + 1)] = next
                hasMore
            }
            val total = declared ?: if (strict) null else ((page - 1L) * size + tracks.size + if (more) 1 else 0)
            MusicPlaylistDetail(summary, tracks, total, more, preservesRepeatedTracks = true)
        } finally {
            if (request != null) state.privateDetails.abort(windowKey, request)
        }
    }

    // ============ 喜欢（写入 / 状态） ============

    /**
     * 收藏/取消收藏。车机走 ticket-guard 的 `/media/collect/`、`/media/cancel/collect/`，
     * 写完后失效歌单缓存（曲目数、游标、liked id 集合），否则 UI 仍显示旧数据。
     */
    suspend fun setFavorite(track: MusicTrack, favorite: Boolean, current: () -> Boolean = { true }) {
        val before = session()
        if (credential() == null) throw IOException("请先登录汽水音乐")
        require(track.id.sourceId.builtIn == MusicSource.Qishui)
        check(current()) { "CANCELLED" }
        // Resolve offline before the shared write lock; a reviewed host RPC already holds the worker gate.
        val plan = adapter.plan(track.id.value, favorite)
        dispatchFavorite(before, track.id.value, favorite) { current() && plan?.invoke() != false }
    }

    internal suspend fun dispatchFavorite(before: QishuiSession, id: String, favorite: Boolean, current: () -> Boolean) {
        val (path, body) = LegacyCarAdapter.fixedFavorite(id, favorite)
        favorites.write(current) {
            platform(path, body, useGuard = true, expected = before, current = current)
        }
    }

    suspend fun isFavorite(id: String, current: () -> Boolean = { true }): Boolean {
        require(LegacyCarAdapter.favorites.accepts(id)) { "INVALID_ARGUMENT" }
        val before = session()
        val state = cache(before)
        fun verifyRead() {
            check(current()) { "CANCELLED" }
            verify(before, state)
        }
        verifyRead()
        val cached = state.likes
        if (cached != null && System.currentTimeMillis() - cached.first in 0L..119_999L) return id in cached.second
        if (state.library == null) userPlaylists(1, 100, current)
        verifyRead()
        val pid = state.likedPlaylist ?: throw IOException("汽水未返回收藏歌单，请刷新")
        val owner = state.owners[pid] ?: throw IOException("汽水收藏歌单身份不完整")
        val ids = mutableSetOf<String>()
        var cursor = ""
        val pager = QishuiFavoriteState.CursorWindow()
        while (true) {
            val body = platform("/playlist/detail/", JSONObject().put("playlist_id", pid).put("owner_id", owner)
                .put("count", 100).put("cursor", cursor).put("type", 1), pinned = before, current = current)
            verifyRead()
            body.optJSONObject("playlist")?.let { row ->
                val summary = row.optJSONObject("base_info") ?: row
                val returned = QishuiParsing.text(summary, "id").ifBlank { QishuiParsing.text(row, "id") }
                val returnedOwner = QishuiParsing.text(summary, "owner_id").ifBlank { QishuiParsing.text(row, "owner_id") }
                if (returned != pid || returnedOwner.isNotBlank() && returnedOwner != owner) throw IOException("汽水收藏歌单已变更")
            }
            val rows = QishuiFavoriteState.rows(body, "media_entities", "media_list")
            rows.forEach { row ->
                val track = row.optJSONObject("track_entity") ?: row.optJSONObject("entity") ?: row
                val trackId = QishuiParsing.text(track.optJSONObject("base_info") ?: track, "id")
                    .ifBlank { QishuiParsing.text(track, "id") }
                val outer = QishuiParsing.text(row, "media_id")
                if (!LegacyCarAdapter.favorites.accepts(trackId) || outer.isNotBlank() && outer != trackId)
                    throw IOException("汽水收藏曲目身份不完整")
                ids += trackId
            }
            cursor = pager.advance(body, rows.size) ?: break
        }
        verifyRead()
        state.likes = System.currentTimeMillis() to ids
        return id in ids
    }

    // ============ 平台请求核心 ============

    private suspend fun platform(path: String, body: JSONObject, useGuard: Boolean = false, expected: QishuiSession? = null,
        pinned: QishuiSession = expected ?: session(), current: () -> Boolean = { true }): JSONObject {
        val coroutine = currentCoroutineContext()
        fun checkCurrent() {
            coroutine.ensureActive()
            check(current() && session() == pinned) { "CANCELLED" }
        }
        checkCurrent()
        val cred = credential()
        check(session() == pinned)
        if (useGuard && cred?.ticket != pinned.ticket) throw IOException("汽水音乐车机登录已过期")
        if (useGuard && cred == null) throw IOException("请先登录汽水音乐")
        val useGuardNow = useGuard && cred != null
        var attempt = 0
        while (true) {
            try {
                return withContext(Dispatchers.IO) {
                    requestRaw(path, body, useGuardNow, cred, expected, pinned, ::checkCurrent)
                }.also { checkCurrent() }
            } catch (expired: TokenExpired) {
                // 仅公开 token 过期可刷新重试；ticket-guard 失败直接报错。
                if (useGuardNow || attempt >= 1) throw IOException("汽水音乐请求未获通过（28001008）")
                clientToken = null
                attempt++
            }
        }
    }

    private fun requestRaw(path: String, body: JSONObject, useGuard: Boolean, cred: QishuiCarAuth.CarCredential?, expected: QishuiSession?, pinned: QishuiSession, checkCurrent: () -> Unit): JSONObject {
        val url = "https://open.douyin.com$Prefix$path".toHttpUrl().newBuilder()
            .apply { carAuth.platformParams(deviceId()).forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val payload = JSONObject().put("common_params", JSONObject().apply {
            val uid = pinned.userId
            if (uid.isNotBlank()) put("user_id", uid)
        })
        body.keys().forEach { payload.put(it, body.get(it)) }
        val builder = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", UserAgent)
            .header("Content-Type", "application/json; charset=utf-8")
            .post(payload.toString().toRequestBody(Json).let { if (expected != null) it.singleUse() else it })
        val headers = if (useGuard) carAuth.guardHeaders(cred!!, path) else mapOf("access-token" to clientToken())
        headers.forEach { (k, v) -> builder.header(k, v) }
        val transport = if (expected != null) {
            check(session() == expected && cred?.ticket == expected.ticket) { "汽水账号已切换" }
            builder.header(com.lladlam.melox.core.network.RetryInterceptor.NO_RETRY_HEADER, "true")
            writes
        } else http
        checkCurrent()
        return try {
            transport.newCall(builder.build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("汽水音乐请求失败：HTTP ${response.code}（$path）")
                val text = response.body.string()
                if (text.isBlank()) throw IOException("汽水音乐返回了空响应（$path）")
                val json = runCatching { JSONObject(text) }.getOrElse { throw IOException("汽水音乐返回了无法解析的数据") }
                val inner = json.optJSONObject("data")
                if (expected != null) QishuiFavoriteState.requireWriteAcknowledgement(json, inner)
                val errNo = json.optInt("err_no", json.optInt("error_code", 0))
                val innerErr = inner?.optInt("error_code", 0) ?: 0
                val code = if (errNo != 0) errNo else innerErr
                if (code != 0) {
                    if (!useGuard && code == 28001008) throw TokenExpired
                    throw IOException("汽水音乐请求未获通过（$code）")
                }
                inner ?: json
            }
        } catch (e: IOException) {
            // Once the write may have reached the server, the caller must refresh rather than re-dispatch.
            if (expected != null) throw IOException("WRITE_OUTCOME_UNKNOWN", e)
            throw e
        }
    }

    private fun clientToken(): String {
        clientToken?.let { return it }
        synchronized(tokenLock) {
            clientToken?.let { return it }
            val url = "https://open.qishui.com$Prefix/client/token/get/".toHttpUrl().newBuilder()
                .apply { carAuth.platformParams(deviceId()).forEach { (k, v) -> addQueryParameter(k, v) } }
                .addQueryParameter("trigger_type", "cold_start")
                .build()
            val json = getJson(url, "获取客户端令牌")
            val token = json.optString("client_token")
                .ifBlank { json.optJSONObject("data")?.optString("client_token").orEmpty() }
            if (token.isBlank()) throw IOException("汽水音乐未返回客户端令牌")
            clientToken = token
            return token
        }
    }

    private fun getJson(url: HttpUrl, action: String): JSONObject {
        val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", UserAgent).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("$action 失败：HTTP ${response.code}")
            val text = response.body.string()
            return runCatching { JSONObject(text) }.getOrElse { throw IOException("$action 返回了无法解析的数据") }
        }
    }

    private object TokenExpired : Exception()

    private companion object {
        val favorites = QishuiFavoriteState()
        const val Prefix = "/api/luna/v1/platform"
        const val UserAgent = "LunaOpenSDK/1.0.10"
        val Json = "application/json; charset=utf-8".toMediaType()
    }
}
