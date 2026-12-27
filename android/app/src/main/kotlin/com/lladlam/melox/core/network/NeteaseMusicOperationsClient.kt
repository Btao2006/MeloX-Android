package com.lladlam.melox.core.network

import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.library.NeteasePlaylistSummary
import com.lladlam.melox.core.provider.netease.LegacyNeteaseMessageRead
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import android.util.Log

data class MeloXMusicComment(
    val id: Long, val user: String, val avatarUrl: String?, val content: String,
    val likedCount: Long, val timeText: String, val replyCount: Int = 0,
)

data class MeloXWikiSection(val title: String, val lines: List<String>)

data class MeloXListenTogetherUser(val id: String, val name: String, val avatarUrl: String?)
data class MeloXListenTogetherRoom(
    val id: String,
    val creatorId: String,
    val users: List<MeloXListenTogetherUser>,
)
data class MeloXListenTogetherPlayback(
    val songIds: List<Long>,
    val targetSongId: Long?,
    val progressMs: Long,
    val isPlaying: Boolean,
)
data class MeloXMessageContact(
    val id: Long,
    val name: String,
    val avatarUrl: String?,
    val signature: String,
    val latestMessage: String? = null,
    val latestMessageTimeMs: Long = 0L,
    val unreadCount: Int = 0,
    val accountOwnerId: Long? = null,
)
data class MeloXPrivateMessage(
    val id: Long,
    val fromUserId: Long,
    val toUserId: Long,
    val text: String,
    val timeMs: Long,
    val resource: MeloXPrivateMessageResource? = null,
)
enum class MeloXPrivateMessageResourceKind { Song, Playlist, Album }
data class MeloXPrivateMessageResource(
    val kind: MeloXPrivateMessageResourceKind,
    val id: Long,
    val title: String,
    val subtitle: String,
    val artworkUrl: String?,
)
private data class MeloXPrivateMessagePayload(
    val text: String,
    val resource: MeloXPrivateMessageResource?,
) {
    val summary: String get() = text.takeIf(String::isNotBlank)
        ?: resource?.let { "[${when (it.kind) { MeloXPrivateMessageResourceKind.Song -> "歌曲"; MeloXPrivateMessageResourceKind.Playlist -> "歌单"; MeloXPrivateMessageResourceKind.Album -> "专辑" }}] ${it.title}" }
        ?: "私信"
}

internal data class NeteasePlaylistCreateSpec(val name: String, val privacy: Int)

/**
 * 「收藏单曲」的移动端 eapi 载荷（与官方客户端同契约）。
 *
 * 由上游 rework 拉取出来独立成函数（`NeteaseFavoriteRetryTest` 锁定字段契约）：
 * `trackId`（字符串）/ `like`（"true"/"false" 字符串）/ `time`（固定 "3"）/
 * `checkToken`（固定空串）。⚠ 移植树 `setSongLiked` 走同一接口但额外带
 * `userid`（+resolveUserId 缓存，缺 uid 时服务端写库不稳定）——两者兼容并存。
 */
internal fun neteaseSongLikePayload(songId: Long, liked: Boolean): JSONObject = JSONObject()
    .put("trackId", songId.toString())
    .put("like", if (liked) "true" else "false")
    .put("time", "3")
    .put("checkToken", "")

internal class NeteaseRequestException(val code: Int, message: String) : IOException(message)

internal suspend fun <T> retryNeteaseFavorite(
    maxAttempts: Int = 3,
    pause: suspend (Long) -> Unit = { delay(it) },
    operation: suspend () -> T,
): T {
    require(maxAttempts > 0)
    repeat(maxAttempts - 1) { attempt ->
        try {
            return operation()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: IOException) {
            val retryable = when (error) {
                is NeteaseRequestException -> error.code == 429 || error.code == 502 ||
                    error.code == 503 || error.code == 504 || error.message.orEmpty().contains("操作频繁")
                else -> true
            }
            if (!retryable) throw error
            pause(800L * (attempt + 1))
        }
    }
    return operation()
}

internal fun neteasePlaylistCreateSpec(name: String, privatePlaylist: Boolean): NeteasePlaylistCreateSpec {
    val normalizedName = name.trim()
    require(normalizedName.isNotBlank()) { "歌单名称不能为空" }
    return NeteasePlaylistCreateSpec(normalizedName, if (privatePlaylist) 10 else 0)
}

internal data class NeteasePlaylistMutationSpec(
    val songId: Long,
    val playlistId: Long,
    val operation: String,
)

internal fun neteasePlaylistMutationSpec(
    songId: Long,
    playlistId: Long,
    operation: String,
): NeteasePlaylistMutationSpec {
    require(songId > 0L) { "歌曲 ID 无效" }
    require(playlistId > 0L) { "歌单 ID 无效" }
    require(operation == "add" || operation == "del") { "歌单写操作无效" }
    return NeteasePlaylistMutationSpec(songId, playlistId, operation)
}

/**
 * `trackIds` is a JSON **string** whose payload is an array of **numbers**.
 * Sending the ids as quoted strings is accepted by the gateway but the write is
 * not persisted, which looked exactly like "the song disappears later".
 */
internal fun neteasePlaylistTrackIdsPayload(ids: List<Long>): String =
    org.json.JSONArray().apply { ids.forEach { put(it) } }.toString()

/**
 * `manipulate/tracks` reports the real outcome inside `body.code`; the outer
 * object can still say 200. Checking only the outer code made rejected writes
 * look successful (issue #119: songs silently vanished on the next refresh).
 */
internal fun neteaseMutationCode(response: JSONObject): Int {
    val outer = response.optInt("code", response.optInt("status", 200))
    val inner = response.optJSONObject("body")?.optInt("code", 200) ?: 200
    return if (outer in 200..299) inner else outer
}

/** Authenticated write/comment/wiki routes mirrored from upstream MeloX NeteaseAPI. */
class NeteaseMusicOperationsClient(
    private val cookieProvider: () -> String,
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val context: android.content.Context? = null,
) {
    private val migration = com.lladlam.melox.core.provider.netease.LegacyNeteaseCommunity(context, cookieProvider)
    // 设备身份由进程级单例提供（2026-11-30）：修复前每个实例各自随机、每次启动换新。
    private val deviceId: String get() = NeteaseDeviceIdentity.deviceId
    private val authenticatedWeapi = NeteaseAuthenticatedWeapi(cookieProvider, httpClient)

    private val writes by lazy { httpClient.singleDispatch() }

    /**
     * 收藏 / 取消收藏单曲（写进「我喜欢的音乐」）。
     *
     * ⚠⚠⚠ **不能用 `/api/radio/like`**（2026-10-19 用户报障「在 MeloX 喜欢的歌曲，
     *   过一段时间就被移除」的真正根因）：那是**私人 FM 的「喜欢」**通道，
     *   只影响 FM / 心动模式的推荐池，**不会把歌加进「我喜欢的音乐」歌单**。
     *   旧实现一直调它，于是：
     *     ① 点红心后界面立刻变成实心（乐观状态）——看起来"收藏成功了"；
     *     ② 列表数据来自 `/api/song/like/get`（读的是**歌单**），服务端根本没这条记录；
     *     ③ 任何一次刷新/N 分钟后的冷启动（`FRESH_WINDOW_MS = 30min`）就用服务端真值
     *        覆盖本地 ⇒ 歌"被移除"，且每次刷新都少一点、越来越多。
     *   ⇒ 正路是 `/api/song/like`：eapi，参数 `trackId` + `userid` + `like`（布尔），
     *     与官方客户端「收藏单曲」完全同一个接口。
     */
    suspend fun setSongLiked(songId: Long, liked: Boolean, onDispatch: () -> Unit = {}): Long = withContext(Dispatchers.IO) {
        require(songId > 0)
        ensureLoggedIn()
        val before = cookieProvider()
        val uid = resolveUserId(before)
        check(cookieProvider() == before)
        val plan = migration.mutation(JSONObject().put("action", "favorite").put("song", songId.toString()).put("value", liked),
            "songLike", JSONObject().put("trackId", songId).put("like", liked))
        eapi("/api/song/like", plan.payload.put("userid", uid), true, before) {
            check(plan.current())
            onDispatch()
        }
        check(plan.current()) { "账号已变更，请刷新收藏" }
        uid
    }

    private suspend fun resolveUserId(cookie: String): Long {
        val userId = NeteaseSearchClient(httpClient = httpClient, cookieProvider = cookieProvider).accountProfile(cookie).userId
        check(userId > 0 && cookieProvider() == cookie) { "账号已变更，请重新登录" }
        return userId
    }

    suspend fun addSongToPlaylist(songId: Long, playlistId: Long) = changeMember(songId, playlistId, true)
    suspend fun removeSongFromPlaylist(songId: Long, playlistId: Long) = changeMember(songId, playlistId, false)

    private suspend fun changeMember(songId: Long, playlistId: Long, add: Boolean) = withContext(Dispatchers.IO) {
        val spec = neteasePlaylistMutationSpec(songId, playlistId, if (add) "add" else "del")
        ensureLoggedIn()
        val before = cookieProvider()
        val input = JSONObject().put("action", "member").put("playlist", playlistId.toString())
            .put("song", songId.toString()).put("value", add)
        val expected = JSONObject().put("op", spec.operation).put("pid", spec.playlistId)
            .put("trackIds", neteasePlaylistTrackIdsPayload(listOf(spec.songId))).put("imme", "true")
        val plan = migration.mutation(input, "playlistTracks", expected)
        eapi("/api/v1/playlist/manipulate/tracks", plan.payload, true, before) { check(plan.current()) }
            .requirePlaylistMutationAccepted()
        check(plan.current()) { "账号已变更，请刷新歌单" }
    }

    suspend fun createPlaylist(name: String, privatePlaylist: Boolean): NeteasePlaylistSummary =
        withContext(Dispatchers.IO) {
            val spec = neteasePlaylistCreateSpec(name, privatePlaylist)
            ensureLoggedIn()
            val before = cookieProvider()
            val plan = migration.mutation(JSONObject().put("action", "create").put("name", spec.name).put("value", privatePlaylist),
                "playlistCreate", JSONObject().put("name", spec.name).put("privacy", spec.privacy))
            val response = eapi("/api/playlist/create", plan.payload, true, before) { check(plan.current()) }
            check(plan.current()) { "账号已变更，请刷新歌单" }
            val playlist = response.optJSONObject("playlist")
                ?: throw IOException("网易云没有返回新建歌单")
            val id = playlist.optLong("id", 0L)
            if (id <= 0L) throw IOException("网易云没有返回有效的歌单 ID")
            val creator = playlist.optJSONObject("creator")
            NeteasePlaylistSummary(
                id = id,
                name = playlist.optString("name").ifBlank { spec.name },
                coverUrl = secure(playlist.optString("coverImgUrl").takeIf(String::isNotBlank)),
                trackCount = playlist.optInt("trackCount", 0),
                creatorName = creator?.optString("nickname").orEmpty(),
                creatorUserId = creator?.optLong("userId", 0L)?.takeIf { it > 0L },
                playCount = playlist.optLong("playCount", 0L),
                description = playlist.optString("description").takeIf(String::isNotBlank),
            )
        }

    suspend fun setPlaylistSubscribed(playlistId: Long, subscribed: Boolean) = withContext(Dispatchers.IO) {
        require(playlistId > 0)
        ensureLoggedIn()
        val before = cookieProvider()
        val input = JSONObject().put("action", "subscribe").put("playlist", playlistId.toString()).put("value", subscribed)
        val expected = JSONObject().put("id", playlistId.toString()).apply { if (subscribed) put("t", 1) }
        val plan = migration.mutation(input, if (subscribed) "playlistSubscribe" else "playlistUnsubscribe", expected)
        val path = if (subscribed) "/api/playlist/subscribe" else "/api/playlist/unsubscribe"
        authenticatedWeapi.postMutation(path, plan.payload, before, plan.current)
        check(plan.current()) { "账号已变更，请刷新歌单" }
    }

    suspend fun deletePlaylist(playlistId: Long) = withContext(Dispatchers.IO) {
        require(playlistId > 0)
        ensureLoggedIn()
        val before = cookieProvider()
        val uid = resolveUserId(before)
        val target = com.lladlam.melox.core.library.NeteaseLibraryClient({ before }, httpClient, context)
            .userPlaylistsBlocking(uid).singleOrNull { it.id == playlistId }
        check(target != null && target.creatorUserId == uid && target.specialType == 0 && cookieProvider() == before) {
            "只能删除已确认属于当前账号的普通歌单"
        }
        val plan = migration.mutation(JSONObject().put("action", "delete").put("playlist", playlistId.toString()),
            "playlistDelete", JSONObject().put("pid", playlistId.toString()))
        authenticatedWeapi.postMutation("/api/playlist/delete", plan.payload, before, plan.current)
        check(plan.current()) { "账号已变更，请刷新歌单" }
    }

    suspend fun songComments(songId: Long, limit: Int = 100): List<MeloXMusicComment> = withContext(Dispatchers.IO) {
        migration.comments(songId, 0, 0L, limit)?.let { return@withContext (it.hotComments + it.comments).distinctBy { row -> row.id } }
        val path = "/api/v1/resource/comments/R_SO_4_$songId"; val data = JSONObject().put("rid", songId).put("limit", limit.coerceIn(1, 100)).put("offset", 0).put("beforeTime", 0)
        val loggedIn = NeteaseSessionStore.containsMusicU(cookieProvider()); val result = if (loggedIn) try { authenticatedWeapi.post(path, data) } catch (error: IOException) { if (!error.message.orEmpty().contains("空响应")) throw error; eapi(path, data, true) } else eapi(path, data, false)
        val hot = result.optJSONArray("hotComments") ?: JSONArray(); val normal = result.optJSONArray("comments") ?: JSONArray(); val seen = mutableSetOf<Long>()
        buildList { fun addArray(values: JSONArray) { for (i in 0 until values.length()) { val c = values.optJSONObject(i) ?: continue; val id = c.optLong("commentId", -1L); if (id <= 0L || !seen.add(id)) continue; val user = c.optJSONObject("user"); add(MeloXMusicComment(id, user?.optString("nickname").orEmpty().ifBlank { "网易云用户" }, secure(user?.optString("avatarUrl")?.takeIf(String::isNotBlank)), c.optString("content").ifBlank { "…" }, c.optLong("likedCount", 0L), c.optString("timeStr"), c.optInt("replyCount", c.optJSONArray("beReplied")?.length() ?: 0))) } }; addArray(hot); addArray(normal) }
    }

    suspend fun songWiki(songId: Long): List<MeloXWikiSection> = withContext(Dispatchers.IO) {
        require(songId > 0L) { "歌曲 ID 无效" }
        migration.wiki(songId)?.let { return@withContext it }
        val payload = JSONObject().put("songId", songId)
        val loggedIn = NeteaseSessionStore.containsMusicU(cookieProvider())
        // The wiki endpoint also answers anonymous requests. Prefer the
        // signed-in cookie, but never let an expired cookie make the page
        // unopenable: fall back to the anonymous eapi request.
        val result = if (loggedIn) {
            try {
                eapi("/api/song/play/about/block/page", payload, true)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                eapi("/api/song/play/about/block/page", payload, false)
            }
        } else {
            eapi("/api/song/play/about/block/page", payload, false)
        }
        parseSongWikiSections(result)
    }

internal fun parseSongWikiSections(result: JSONObject): List<MeloXWikiSection> {
    val blocks = result.optJSONObject("data")?.optJSONArray("blocks")
        ?: result.optJSONArray("blocks")
        ?: JSONArray()
    return buildList {
        for (i in 0 until blocks.length()) {
            val block = blocks.optJSONObject(i) ?: continue
            val title = block.optJSONObject("uiElement")
                ?.optJSONObject("mainTitle")
                ?.optString("title")
                ?.takeIf(String::isNotBlank)
                ?: when (block.optString("code")) {
                    "SONG_PLAY_ABOUT_MUSIC_MEMORY" -> "音乐记忆"
                    "SONG_PLAY_ABOUT_SIMILAR_SONG" -> "相似歌曲"
                    "SONG_PLAY_ABOUT_RELATED_PLAYLIST" -> "相关歌单"
                    "SONG_PLAY_ABOUT_SONG_BASIC" -> "歌曲信息"
                    else -> "歌曲百科"
                }
            val lines = mutableListOf<String>()
            val creatives = block.optJSONArray("creatives") ?: JSONArray()
            for (j in 0 until creatives.length()) {
                val creative = creatives.optJSONObject(j) ?: continue
                collectWikiUiText(creative.optJSONObject("uiElement"), lines)
                val resources = creative.optJSONArray("resources") ?: JSONArray()
                for (k in 0 until resources.length()) {
                    collectWikiUiText(
                        resources.optJSONObject(k)?.optJSONObject("uiElement"),
                        lines,
                    )
                }
            }
            // Some blocks (notably similar songs / related playlists) put their
            // resources directly on the block instead of inside a creative.
            val directResources = block.optJSONArray("resources") ?: JSONArray()
            for (j in 0 until directResources.length()) {
                val resource = directResources.optJSONObject(j) ?: continue
                collectWikiUiText(resource.optJSONObject("uiElement"), lines)
                val type = resource.optString("resourceType")
                if (type.isBlank()) continue
                val ext = resource.optJSONObject("extensionInfo")
                if (type.equals("FIRST_LISTEN", true)) {
                    ext?.optJSONObject("musicFirstListen")
                        ?.optString("date")
                        ?.takeIf(String::isNotBlank)
                        ?.let { lines.add("第一次听：$it") }
                }
                if (type.equals("TOTAL_PLAY", true)) {
                    ext?.optJSONObject("musicTotalPlay")?.let { total ->
                        val count = total.optLong("playCount", 0L)
                        if (count > 0L) lines.add("累计播放：$count 次")
                    }
                }
            }
            val unique = lines.map(String::trim).filter(String::isNotBlank).distinct()
            if (unique.isNotEmpty()) add(MeloXWikiSection(title, unique))
        }
    }
}

private fun collectWikiUiText(ui: JSONObject?, lines: MutableList<String>) {
    if (ui == null) return
    ui.optJSONObject("mainTitle")
        ?.optString("title")
        ?.takeIf(String::isNotBlank)
        ?.let(lines::add)
    val descriptions = ui.optJSONArray("descriptions") ?: JSONArray()
    for (i in 0 until descriptions.length()) {
        val description = descriptions.optJSONObject(i) ?: continue
        description.optString("description")
            .takeIf(String::isNotBlank)
            ?.let(lines::add)
            ?: description.optString("text")
                .takeIf(String::isNotBlank)
                ?.let(lines::add)
    }
    val subtitles = ui.optJSONArray("subTitles") ?: JSONArray()
    for (i in 0 until subtitles.length()) {
        subtitles.optJSONObject(i)
            ?.optString("title")
            ?.takeIf(String::isNotBlank)
            ?.let(lines::add)
    }
    val buttons = ui.optJSONArray("buttons") ?: JSONArray()
    for (i in 0 until buttons.length()) {
        val button = buttons.optJSONObject(i) ?: continue
        button.optString("text")
            .takeIf(String::isNotBlank)
            ?.let(lines::add)
            ?: button.optString("title")
                .takeIf(String::isNotBlank)
                ?.let(lines::add)
    }
}

    suspend fun createListenTogetherRoom(): MeloXListenTogetherRoom = withContext(Dispatchers.IO) {
        ensureLoggedIn()
        val before = cookieProvider()
        val plan = migration.mutation(JSONObject().put("action", "roomCreate"), "roomCreate",
            JSONObject().put("refer", "songplay_more"))
        val response = eapi("/api/listen/together/room/create", plan.payload, true, before) { check(plan.current()) }
        check(plan.current())
        parseListenTogetherRoom(response.optJSONObject("data")?.optJSONObject("roomInfo"))
            ?: throw IOException("网易云没有返回有效的一起听房间")
    }

    suspend fun listenTogetherRoomStatus(): MeloXListenTogetherRoom? = withContext(Dispatchers.IO) {
        ensureLoggedIn()
        val response = try {
            authenticatedWeapi.post("/api/listen/together/status/get")
        } catch (error: IOException) {
            // Upstream MeloX only falls back when WEAPI returns an empty body.
            // Preserve that behavior instead of masking real authentication/server errors.
            if (!error.message.orEmpty().contains("空响应")) throw error
            eapi("/api/listen/together/status/get", JSONObject(), true)
        }
        val data = response.optJSONObject("data") ?: return@withContext null
        val roomInfo = data.optJSONObject("roomInfo")
        val inRoom = if (data.has("inRoom")) data.optBoolean("inRoom", false) else roomInfo != null
        if (!inRoom) return@withContext null
        parseListenTogetherRoom(roomInfo)
    }

    suspend fun joinListenTogetherRoom(roomId: String, inviterId: String): MeloXListenTogetherRoom = withContext(Dispatchers.IO) {
        ensureLoggedIn()

        val before = cookieProvider()
        // A stale local UI can ask to join a room the current NetEase account is
        // already in. The server then correctly reports joinable=false. Restore
        // that existing session instead of turning it into a misleading join error.
        listenTogetherRoomStatus()?.takeIf { it.id == roomId }?.let { return@withContext it }

        val checkResponse = eapi(
            "/api/listen/together/room/check",
            JSONObject().put("roomId", roomId),
            true,
        )
        val check = checkResponse.optJSONObject("data")
            ?: throw IOException(
                checkResponse.optString("message")
                    .ifBlank { checkResponse.optString("msg") }
                    .ifBlank { "网易云没有返回一起听房间状态" },
            )
        // Upstream MeloX models the official response field as `joinable`.
        // Only fall back to the older guessed `canJoin` spelling when the
        // canonical field is absent.
        val joinable = if (check.has("joinable")) {
            check.optBoolean("joinable", false)
        } else {
            check.optBoolean("canJoin", false)
        }
        if (!joinable) {
            val status = check.optString("status").trim()
            val type = check.optString("type").trim()
            val serverMessage = checkResponse.optString("message")
                .ifBlank { checkResponse.optString("msg") }
                .trim()
            val reason = when {
                status.equals("FULL", true) -> "一起听房间人数已满"
                status.equals("END", true) || status.equals("ENDED", true) || status.equals("CLOSED", true) ->
                    "一起听房间已结束"
                serverMessage.isNotBlank() -> serverMessage
                status.isNotBlank() && type.isNotBlank() -> "该一起听房间当前无法加入（status=$status，type=$type）"
                status.isNotBlank() -> "该一起听房间当前无法加入（status=$status）"
                type.isNotBlank() -> "该一起听房间当前无法加入（type=$type）"
                else -> "该一起听房间当前无法加入"
            }
            throw IOException(reason)
        }

        check(cookieProvider() == before)
        val input = JSONObject().put("action", "roomJoin").put("room", roomId).put("user", inviterId)
        val plan = migration.mutation(input, "roomJoin", JSONObject().put("refer", "inbox_invite")
            .put("roomId", roomId).put("inviterId", inviterId))
        val response = eapi("/api/listen/together/play/invitation/accept", plan.payload, true, before) { check(plan.current()) }
        check(plan.current())
        parseListenTogetherRoom(response.optJSONObject("data")?.optJSONObject("roomInfo"))
            ?: listenTogetherRoomStatus()?.takeIf { it.id == roomId }
            ?: throw IOException("加入成功，但未能读取目标房间信息")
    }

    suspend fun listenTogetherPlayback(roomId: String): MeloXListenTogetherPlayback = withContext(Dispatchers.IO) {
        ensureLoggedIn()
        val data = eapi(
            "/api/listen/together/sync/playlist/get",
            JSONObject().put("roomId", roomId),
            true,
        ).optJSONObject("data") ?: throw IOException("房间暂时没有播放数据")
        val playlist = data.optJSONObject("playlist")
        val display = playlist?.optJSONObject("displayList")?.optJSONArray("result")
            ?: playlist?.optJSONArray("displayList") ?: JSONArray()
        val ids = buildList {
            for (index in 0 until display.length()) {
                display.optString(index).toLongOrNull()?.takeIf { it > 0L }?.let(::add)
            }
        }
        val command = data.optJSONObject("playCommand") ?: JSONObject()
        MeloXListenTogetherPlayback(
            songIds = ids,
            targetSongId = sequenceOf("targetSongId", "songId").map { command.optString(it).toLongOrNull() }.firstOrNull { it != null && it > 0L },
            progressMs = command.optLong("progress", 0L).coerceAtLeast(0L),
            isPlaying = command.optString("playStatus", "PLAY").equals("PLAY", true),
        )
    }

    suspend fun reportListenTogetherPlaylist(roomId: String, userId: Long, songIds: List<Long>, version: Int) =
        withContext(Dispatchers.IO) {
            ensureLoggedIn()
            val ids = songIds.filter { it > 0L }.distinct()
            val versionJson = JSONArray().put(JSONObject().put("userId", userId).put("version", version))
            val playlist = JSONObject()
                .put("commandType", "REPLACE")
                .put("version", versionJson)
                .put("anchorSongId", "")
                .put("anchorPosition", -1)
                .put("randomList", JSONArray(ids.map(Long::toString)))
                .put("displayList", JSONArray(ids.map(Long::toString)))
            eapi(
                "/api/listen/together/sync/list/command/report",
                JSONObject().put("roomId", roomId).put("playlistParam", playlist.toString()),
                true,
            )
            Unit
        }

    suspend fun sendListenTogetherHeartbeat(
        roomId: String,
        songId: Long,
        isPlaying: Boolean,
        progressMs: Long,
    ) = withContext(Dispatchers.IO) {
        ensureLoggedIn()
        eapi(
            "/api/listen/together/heartbeat",
            JSONObject().put("roomId", roomId).put("songId", songId)
                .put("playStatus", if (isPlaying) "PLAY" else "PAUSE")
                .put("progress", progressMs.coerceAtLeast(0L)),
            true,
        )
        Unit
    }

    suspend fun endListenTogetherRoom(roomId: String) = withContext(Dispatchers.IO) {
        ensureLoggedIn()
        val before = cookieProvider()
        val plan = migration.mutation(JSONObject().put("action", "roomEnd").put("room", roomId),
            "roomEnd", JSONObject().put("roomId", roomId))
        eapi("/api/listen/together/end/v2", plan.payload, true, before) { check(plan.current()) }
        check(plan.current())
        Unit
    }

    suspend fun markSongNotInterested(songId: Long) = dismissRecommendation(songId, false)
    suspend fun trashSong(songId: Long) = dismissRecommendation(songId, true)

    private suspend fun dismissRecommendation(songId: Long, radio: Boolean) = withContext(Dispatchers.IO) {
        if (songId <= 0L) return@withContext
        val before = cookieProvider()
        if (!NeteaseSessionStore.containsMusicU(before)) return@withContext
        val action = if (radio) "radioTrash" else "recommendationDislike"
        val input = JSONObject().put("action", action).put("song", songId.toString())
        val expected = if (radio) JSONObject().put("alg", "RT").put("songId", songId).put("time", 25)
            else JSONObject().put("resId", songId).put("resType", 4).put("sceneType", 1)
        try {
            val plan = migration.mutation(input, action, expected)
            val path = if (radio) "/api/radio/trash" else "/api/v2/discovery/recommend/dislike"
            authenticatedWeapi.postMutation(path, plan.payload, before, plan.current)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { /* The local preference remains in effect. */ }
        Unit
    }

    suspend fun messageContacts(userId: Long, limit: Int = 200): List<MeloXMessageContact> = withContext(Dispatchers.IO) {
        val expected = signedInCookie()
        check(resolveUserId(expected) == userId) { "网易云账号已变更，请刷新联系人" }
        socialRead(LegacyNeteaseMessageRead.contacts(userId, limit), expected) { response ->
            parseMessageContacts(response.optJSONArray("follow")).map { it.copy(accountOwnerId = userId) }
        }
    }

    suspend fun privateMessageConversations(currentUserId: Long, limit: Int = 50): List<MeloXMessageContact> = withContext(Dispatchers.IO) {
        val expected = signedInCookie()
        check(resolveUserId(expected) == currentUserId) { "网易云账号已变更，请刷新会话" }
        socialRead(LegacyNeteaseMessageRead.conversations(limit), expected) { response ->
            val messages = response.optJSONArray("msgs") ?: JSONArray()
            buildList<MeloXMessageContact> {
                for (index in 0 until messages.length()) {
                    val value = messages.optJSONObject(index) ?: continue
                    val latestMessage = parsePrivateMessagePayload(value.optString("lastMsg")).summary
                    val latestTime = value.optLong("lastMsgTime", value.optLong("time", 0L))
                    val unreadCount = value.optInt(
                        "newMsgCount",
                        value.optInt("unreadCount", value.optInt("newCount", 0)),
                    ).coerceAtLeast(0)
                    val from = parseMessageContact(value.optJSONObject("fromUser"))
                    val to = parseMessageContact(value.optJSONObject("toUser"))
                    val participant = when {
                        from?.id == currentUserId -> to
                        to?.id == currentUserId -> from
                        // Some releases omit the local participant from conversation summaries.
                        from == null -> to
                        to == null -> from
                        else -> null
                    }?.takeIf { it.id != currentUserId } ?: continue
                    if (none { it.id == participant.id }) add(
                        participant.copy(
                            latestMessage = latestMessage,
                            latestMessageTimeMs = latestTime,
                            unreadCount = unreadCount,
                            accountOwnerId = currentUserId,
                        ),
                    )
                }
            }.sortedByDescending(MeloXMessageContact::latestMessageTimeMs)
        }
    }

    suspend fun privateMessageHistory(userId: Long, limit: Int = 100, expectedOwner: Long? = null): List<MeloXPrivateMessage> = withContext(Dispatchers.IO) {
        val expected = signedInCookie()
        val self = resolveUserId(expected)
        check(expectedOwner == null || self == expectedOwner) { "网易云账号已变更，请重新打开会话" }
        socialRead(LegacyNeteaseMessageRead.history(userId, limit), expected) { response ->
            val messages = response.optJSONArray("msgs") ?: JSONArray()
            buildList {
                for (index in 0 until messages.length()) {
                    val value = messages.optJSONObject(index) ?: continue
                    val from = value.optJSONObject("fromUser")?.optLong("userId") ?: 0L
                    val to = value.optJSONObject("toUser")?.optLong("userId") ?: 0L
                    if (!(from == self && to == userId || from == userId && to == self)) continue
                    val time = value.optLong("time", 0L)
                    val serialized = value.optString("msg")
                    val payload = parsePrivateMessagePayload(serialized)
                    add(MeloXPrivateMessage(
                        id = value.optLong("id", time),
                        fromUserId = from,
                        toUserId = to,
                        text = payload.text,
                        timeMs = time,
                        resource = payload.resource,
                    ))
                }
            }.sortedBy(MeloXPrivateMessage::timeMs)
        }
    }

    suspend fun sendPrivateText(message: String, userId: Long, expectedOwner: Long) = withContext(Dispatchers.IO) {
        val before = signedInCookie()
        check(expectedOwner > 0 && resolveUserId(before) == expectedOwner) { "网易云账号已变更，请重新打开会话" }
        val text = message.trim()
        if (text.isBlank()) throw IOException("请输入私信内容")
        require(userId > 0)
        // A private message body is never given to the plugin; it only selects the fixed recipient envelope.
        val plan = migration.mutation(JSONObject().put("action", "message").put("user", userId.toString()), "privateText",
            JSONObject().put("type", "text").put("userIds", "[$userId]"), original = before)
        eapi("/api/msg/private/send", plan.payload.put("msg", text), true, before) { check(plan.current()) }
        check(plan.current())
        Unit
    }

    private fun signedInCookie() = cookieProvider().also {
        if (!NeteaseSessionStore.containsMusicU(it)) throw IOException("请先登录网易云音乐")
    }

    private suspend fun <T> socialRead(spec: LegacyNeteaseMessageRead, expected: String, map: (JSONObject) -> T): T {
        val plan = migration.privateMessageRead(spec, expected)
        return kotlinx.coroutines.runInterruptible(Dispatchers.IO) {
            fun current() = !Thread.currentThread().isInterrupted && cookieProvider() == expected && plan.current()
            check(current()) { "网易云账号或音源已变更" }
            val response = try {
                authenticatedWeapi.postScopedRead(spec.path, plan.payload, expected, ::current)
            } catch (e: IOException) {
                if (!e.message.orEmpty().contains("空响应")) throw IOException("读取网易云私信失败")
                check(current()) { "网易云账号或音源已变更" }
                // Only read fallback; the same snapshot and fixed endpoint are required again.
                try { eapi(spec.path, plan.payload, true, expected, scopedRead = true) { check(current()) } }
                catch (_: IOException) { throw IOException("读取网易云私信失败") }
            }
            check(current()) { "网易云账号或音源已变更" }
            map(response).also { check(current()) { "网易云账号或音源已变更" } }
        }
    }

    private fun parseMessageContacts(values: JSONArray?): List<MeloXMessageContact> = buildList {
        val source = values ?: JSONArray()
        for (index in 0 until source.length()) parseMessageContact(source.optJSONObject(index))?.let(::add)
    }

    private fun parseMessageContact(value: JSONObject?): MeloXMessageContact? {
        value ?: return null
        val id = value.optLong("userId", 0L)
        if (id <= 0L) return null
        val remarkName = value.optCleanString("remarkName")
        val nickname = value.optCleanString("nickname")
        val avatarUrl = value.optCleanString("avatarUrl").takeIf(String::isNotBlank)
        val signature = value.optCleanString("signature")
        return MeloXMessageContact(
            id = id,
            name = remarkName.ifBlank { nickname }.ifBlank { "网易云用户" },
            avatarUrl = secure(avatarUrl),
            signature = signature,
        )
    }

    private fun parsePrivateMessagePayload(serialized: String): MeloXPrivateMessagePayload {
        val cleanRaw = serialized.trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
        val payload = runCatching { JSONObject(cleanRaw) }.getOrNull()
        if (payload == null) return MeloXPrivateMessagePayload(cleanRaw, null)
        val text = payload.optCleanString("msg")
        val resource = listOf(
            MeloXPrivateMessageResourceKind.Song to payload.optJSONObject("song"),
            MeloXPrivateMessageResourceKind.Playlist to payload.optJSONObject("playlist"),
            MeloXPrivateMessageResourceKind.Album to payload.optJSONObject("album"),
        ).firstNotNullOfOrNull { (kind, value) -> value?.let { parsePrivateMessageResource(kind, it) } }
        return MeloXPrivateMessagePayload(text, resource)
    }

    private fun parsePrivateMessageResource(
        kind: MeloXPrivateMessageResourceKind,
        value: JSONObject,
    ): MeloXPrivateMessageResource? {
        val id = value.optLong("id", 0L)
        if (id <= 0L) return null
        val album = value.optJSONObject("al") ?: value.optJSONObject("album")
        val artists = value.optJSONArray("ar") ?: value.optJSONArray("artists")
        val artistText = buildList {
            if (artists != null) for (index in 0 until artists.length()) {
                artists.optJSONObject(index)?.optCleanString("name")?.takeIf(String::isNotBlank)?.let(::add)
            }
        }.joinToString(" / ")
        val creator = value.optJSONObject("creator")?.optCleanString("nickname").orEmpty()
        return MeloXPrivateMessageResource(
            kind = kind,
            id = id,
            title = value.optCleanString("name").ifBlank { "网易云音乐" },
            subtitle = if (kind == MeloXPrivateMessageResourceKind.Playlist) creator else artistText,
            artworkUrl = secure(when (kind) {
                MeloXPrivateMessageResourceKind.Song -> album?.optCleanString("picUrl")
                MeloXPrivateMessageResourceKind.Playlist -> value.optCleanString("coverImgUrl").ifBlank { value.optCleanString("picUrl") }
                MeloXPrivateMessageResourceKind.Album -> value.optCleanString("picUrl")
            }?.takeIf(String::isNotBlank)),
        )
    }

    /** 规避 Android JSONObject.optString 对 JSON null 值返回字面字符串 "null" 的坑。 */
    private fun JSONObject.optCleanString(key: String): String {
        if (isNull(key)) return ""
        val raw = optString(key, "").trim()
        return if (raw.equals("null", ignoreCase = true)) "" else raw
    }

    private fun parseListenTogetherRoom(value: JSONObject?): MeloXListenTogetherRoom? {
        value ?: return null
        val id = value.optString("roomId").ifBlank { value.optLong("roomId", 0L).takeIf { it > 0L }?.toString().orEmpty() }
        if (id.isBlank()) return null
        val users = value.optJSONArray("roomUsers") ?: JSONArray()
        return MeloXListenTogetherRoom(
            id = id,
            creatorId = value.optString("creatorId").ifBlank { value.optLong("creatorId", 0L).takeIf { it > 0L }?.toString().orEmpty() },
            users = buildList {
                for (index in 0 until users.length()) {
                    val entry = users.optJSONObject(index) ?: continue
                    val profile = entry.optJSONObject("userInfo") ?: entry
                    val userId = profile.optString("userId").ifBlank { profile.optLong("userId", 0L).toString() }
                    add(MeloXListenTogetherUser(
                        id = userId,
                        name = profile.optString("nickname").ifBlank { "网易云用户" },
                        avatarUrl = secure(profile.optString("avatarUrl").takeIf(String::isNotBlank)),
                    ))
                }
            },
        )
    }

    private companion object {
        const val NETEASE_CHECK_TOKEN = "9ca17ae2e6ffcda170e2e6ee8af14fbabdb988f225b3868eb2c15a879b9a83d274a790ac8ff54a97b889d5d42af0feaec3b92af58cff99c470a7eafd88f75e839a9ea7c14e909da883e83fb692a3abdb6b92adee9e"
    }

    private fun ensureLoggedIn() {
        if (!NeteaseSessionStore.containsMusicU(cookieProvider())) throw IOException("请先登录网易云音乐")
    }

    private fun JSONObject.requirePlaylistMutationAccepted(): JSONObject {
        val code = neteaseMutationCode(this)
        if (code !in 200..299) {
            val nested = optJSONObject("body")
            val message = nested?.optString("message").orEmpty()
                .ifBlank { nested?.optString("msg").orEmpty() }
                .ifBlank { optString("message") }
                .ifBlank { optString("msg") }
                .ifBlank { "歌单写入失败（$code）" }
            throw NeteaseRequestException(code, message)
        }
        return this
    }

    private fun eapi(uri: String, data: JSONObject, authenticated: Boolean, expected: String? = null,
        scopedRead: Boolean = false, beforeSend: () -> Unit = {}): JSONObject {
        val now=System.currentTimeMillis(); val cookie=cookieProvider(); val cookies=NeteaseSessionStore.parseCookie(cookie)
        val header=if(authenticated) authenticatedHeader(cookies,now) else JSONObject().put("os",NeteaseDeviceIdentity.OS).put("appver",NeteaseDeviceIdentity.APP_VERSION).put("osver",NeteaseDeviceIdentity.OS_VERSION).put("buildver",NeteaseDeviceIdentity.BUILD_VERSION).put("channel",NeteaseDeviceIdentity.CHANNEL).put("requestId","${now}_0000")
        val payload=JSONObject(data.toString()).put("header",header).put("e_r",false); val json=payload.toString()
        val digest=md5Hex("nobody${uri}use${json}md5forencrypt"); val encrypted="$uri-36cd479b6b5-$json-36cd479b6b5-$digest"
        val params=aes(encrypted.toByteArray(),"e82ckenh8dichen8".toByteArray()).toHex()
        val b=Request.Builder().url("https://interface.music.163.com${uri.replace("/api/","/eapi/")}")
            .header("Accept","*/*").header("User-Agent",NeteaseDeviceIdentity.USER_AGENT)
        if(authenticated)b.header("Cookie",encodedCookie(header))
        // Creating / deleting / updating resources is not idempotent: a retry
        // would create a second playlist (or delete twice).
        val single = scopedRead || isNonIdempotentNeteaseApi(uri)
        if (single) {
            b.header(RetryInterceptor.NO_RETRY_HEADER, "true")
        }
        val form = FormBody.Builder().add("params", params).build()
        val req = b.post(if (single) form.singleUse() else form).build()
        val call = (if (single) writes else httpClient).newCall(req)
        if (expected != null) check(cookie == expected && cookieProvider() == expected)
        beforeSend()
        call.execute().use { response ->
            val body=response.body.string(); if(!response.isSuccessful)throw NeteaseRequestException(response.code, "网易云请求失败：HTTP ${response.code}")
            if(body.isBlank())throw IOException("网易云返回了空响应"); val result=JSONObject(body); val code=result.optInt("code",response.code)
            if(code !in 200..299)throw NeteaseRequestException(code, (result.optString("message").ifBlank{result.optString("msg")}.ifBlank{"请求失败（$code）"})+" | ${body.take(300)}"); return result
        }
    }
    private fun authenticatedHeader(c:Map<String,String>,now:Long)=JSONObject().put("osver",c["osver"]?:NeteaseDeviceIdentity.OS_VERSION).put("deviceId",c["deviceId"]?:deviceId).put("os",c["os"]?:NeteaseDeviceIdentity.OS).put("appver",c["appver"]?:NeteaseDeviceIdentity.APP_VERSION).put("versioncode",c["versioncode"]?:NeteaseDeviceIdentity.VERSION_CODE).put("mobilename",c["mobilename"]?:"").put("buildver",c["buildver"]?:NeteaseDeviceIdentity.BUILD_VERSION).put("resolution",c["resolution"]?:NeteaseDeviceIdentity.RESOLUTION).put("__csrf",c["__csrf"]?:"").put("channel",c["channel"]?:NeteaseDeviceIdentity.CHANNEL).put("requestId","${now}_${randomDigits(4)}").apply{c["MUSIC_U"]?.takeIf(String::isNotBlank)?.let{put("MUSIC_U",it)}}
    private fun encodedCookie(v:JSONObject)=buildList{val it=v.keys();while(it.hasNext())add(it.next())}.sorted().joinToString("; "){k->"${enc(k)}=${enc(v.optString(k))}"}
    private fun enc(v:String)=URLEncoder.encode(v,Charsets.UTF_8.name()).replace("+","%20")
    private fun secure(v:String?)=v?.let{if(it.startsWith("http://",true))"https://${it.substringAfter("://")}" else it}
    private fun randomDigits(n:Int)=buildString(n){repeat(n){append(('0'.code+SecureRandom().nextInt(10)).toChar())}}
    private fun md5Hex(v:String)=MessageDigest.getInstance("MD5").digest(v.toByteArray()).joinToString(""){"%02x".format(it)}
    private fun aes(d:ByteArray,k:ByteArray)=Cipher.getInstance("AES/ECB/PKCS5Padding").run{init(Cipher.ENCRYPT_MODE,SecretKeySpec(k,"AES"));doFinal(d)}
    private fun ByteArray.toHex()=joinToString(""){"%02X".format(it)}
}


/**
 * NetEase endpoints that mutate server state. A replayed request would create
 * a second playlist, delete twice, ...
 */
private val NON_IDEMPOTENT_API_MARKERS = listOf(
    "/create", "/delete", "/del", "/remove", "/add", "/update", "/subscribe", "/unsubscribe",
    "/like", "/comment", "/upload", "/pub/", "/tracks", "/end/",
    "/send", "/accept", "/heartbeat", "/trash", "/dislike", "/djradio/sub", "/djradio/unsub", "/nos/token/alloc", "/share/friends/resource", "/command/report", "/captcha/sent", "/login",
)

/** Read/query endpoints are safe to retry even when their path mentions a resource. */
private val READ_ONLY_NETEASE_API_SUFFIXES = listOf("/get", "/check", "/list", "/detail", "/query", "/status")

internal fun isNonIdempotentNeteaseApi(uri: String): Boolean {
    if (uri in setOf("/api/sms/captcha/sent", "/api/w/login/cellphone")) return true
    val path = uri.substringBefore('?').trimEnd('/')
    if (READ_ONLY_NETEASE_API_SUFFIXES.any(path::endsWith)) return false
    if (path.contains("/comments/") || path.contains("/comments?")) return false
    return NON_IDEMPOTENT_API_MARKERS.any(path::contains)
}
