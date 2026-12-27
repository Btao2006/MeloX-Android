package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.network.singleDispatch
import com.lladlam.melox.core.network.singleUse
import com.lladlam.melox.core.music.model.MusicSource
import com.lladlam.melox.core.music.model.MusicTrack
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal const val QQ_LIKED_DIRECTORY_ID = 201
internal fun qqFavoriteWriteMethod(favorite: Boolean): String =
    if (favorite) "AddSonglist" else "DelSonglist"

internal fun qqMusicLoginType(musicKey: String): Int =
    if (musicKey.startsWith("W_X")) 1 else 2

/** Authenticated QQ Music "我喜欢" writer. */
class QQMusicFavoriteClient(
    private val sessionProvider: () -> QQMusicSession,
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
    private val context: android.content.Context? = null,
) {
    private val writes by lazy { httpClient.singleDispatch() }
    internal data class SongWriteRef(
        val songId: Long,
        val songType: Int,
    )

    suspend fun setFavorite(track: MusicTrack, favorite: Boolean, expected: QQMusicSession = sessionProvider()) = withContext(Dispatchers.IO) {
        require(track.id.source == MusicSource.QQMusic) { "QQMusicFavoriteClient only accepts QQ Music tracks" }
        val session = expected
        check(sessionProvider() == session) { "CANCELLED" }
        if (!session.isLoggedIn) throw IOException("请先登录 QQ音乐账号")

        val songMid = track.id.value
        val song = resolveWriteRef(songMid, session)
        check(sessionProvider() == session) { "QQ 音乐账号已切换" }
        val plan = LegacyQQFavorite.plan(context, sessionProvider, session, songMid, song, favorite)
        val coroutine = currentCoroutineContext()
        fun current() = coroutine.isActive && sessionProvider() == session && plan?.current?.invoke() != false
        favoriteIndex.write(::current) {
            val data = postMusicu(session, "music.musicasset.PlaylistDetailWrite",
                plan?.method ?: qqFavoriteWriteMethod(favorite), plan?.params ?: buildWriteParam(song), ::current)
            check(current()) { "QQ 音乐账号已切换，请刷新收藏" }
            // Only an explicit business rejection can use the alternate web endpoint. A missing
            // response, a transport error or a cancelled request must never become another write.
            val retCode = findInt(data, "retCode", "retcode", "code") ?: 0
            if (retCode != 0) {
                if (plan != null || session.cookie.isBlank()) throw IOException("QQ音乐账号写入返回 $retCode")
                legacySetFavorite(session, songMid, song, favorite)
                check(current())
            }
            Unit
        }
    }

    internal fun ownedDirectories(session: QQMusicSession, current: () -> Boolean): List<QQMusicPlaylistWriteBoundary.Row> =
        QQMusicPlaylistWriteBoundary.ownedRows(libraryData(session, current), session.uin)

    private fun libraryData(session: QQMusicSession, current: () -> Boolean): JSONObject {
        require(session.isLoggedIn)
        val data = postMusicu(session, "music.musicasset.PlaylistBaseRead", "GetPlaylistByUin",
            JSONObject().put("uin", session.uin), current)
        check(current()) { "CANCELLED" }
        return data
    }

    suspend fun isFavorite(track: MusicTrack, expected: QQMusicSession): Boolean {
        require(track.id.sourceId.builtIn == MusicSource.QQMusic)
        if (!expected.isLoggedIn) return false
        return isFavoriteStrict(expected, track.id.value) { sessionProvider() == expected }
    }

    internal suspend fun isFavoriteStrict(session: QQMusicSession, mid: String, guard: () -> Boolean): Boolean =
        withContext(Dispatchers.IO) {
            require(QQMusicPlaylistWriteBoundary.acceptsTrack(mid)) { "INVALID_ARGUMENT" }
            val coroutine = currentCoroutineContext()
            fun current() = coroutine.isActive && sessionProvider() == session && guard()
            val scope = com.lladlam.melox.core.plugin.PluginPackageTrust.sha256("${session.uin}\n${session.musicKey}".toByteArray())
            val epoch = favoriteIndex.readEpoch()
            fun currentRead() = current() && favoriteIndex.isCurrent(epoch)
            check(currentRead()) { "CANCELLED" }
            favoriteIndex.snapshot(scope, epoch, android.os.SystemClock.elapsedRealtime())?.let {
                check(currentRead()) { "CANCELLED" }
                return@withContext mid in it
            }
            val ids = mutableSetOf<String>()
            val directory = QQMusicPlaylistWriteBoundary.favoriteDirectory(libraryData(session, ::currentRead), session.uin)
            val width = 50
            var expectedTotal: Long? = null
            for (page in 0 until 100) {
                val start = page.toLong() * width
                val data = postMusicu(session, "music.srfDissInfo.DissInfo", "CgiGetDiss", JSONObject()
                    .put("disstid", directory.publicId.toLong()).put("dirid", directory.dirId).put("tag", true)
                    .put("song_begin", start).put("song_num", width).put("userinfo", true)
                    .put("orderlist", true).put("onlysonglist", false), ::currentRead)
                check(currentRead()) { "CANCELLED" }
                val slice = QQMusicPlaylistWriteBoundary.likedPage(data, directory, start, width)
                check(expectedTotal == null || expectedTotal == slice.total) { "CONFLICT" }
                expectedTotal = slice.total
                ids.addAll(slice.mids)
                if (start + slice.mids.size >= slice.total) {
                    favoriteIndex.publish(scope, epoch, android.os.SystemClock.elapsedRealtime(), ids)
                    check(currentRead()) { "CANCELLED" }
                    return@withContext mid in ids
                }
                if (mid in ids) return@withContext true
            }
            error("CONFLICT")
        }

    internal suspend fun setFavoriteStrict(session: QQMusicSession, mid: String, favorite: Boolean, guard: () -> Boolean) =
        withContext(Dispatchers.IO) {
            require(QQMusicPlaylistWriteBoundary.acceptsTrack(mid)) { "INVALID_ARGUMENT" }
            val coroutine = currentCoroutineContext()
            fun current() = coroutine.isActive && sessionProvider() == session && guard()
            val original = QQMusicPlaylistWriteBoundary.favoriteDirectory(libraryData(session, ::current), session.uin)
            val song = resolveNativeRef(mid, session, ::current) ?: error("NOT_FOUND")
            check(QQMusicPlaylistWriteBoundary.favoriteDirectory(libraryData(session, ::current), session.uin) == original) { "CONFLICT" }
            favoriteIndex.write(::current) {
                sendCheckedWrite(session, song, original.dirId, qqFavoriteWriteMethod(favorite), ::current)
            }
        }

    internal suspend fun appendToOwnedDirectory(session: QQMusicSession, playlist: String, mid: String, guard: () -> Boolean) =
        withContext(Dispatchers.IO) {
            require(QQMusicPlaylistWriteBoundary.acceptsPlaylist(playlist) && QQMusicPlaylistWriteBoundary.acceptsTrack(mid)) { "INVALID_ARGUMENT" }
            val coroutine = currentCoroutineContext()
            fun current() = coroutine.isActive && sessionProvider() == session && guard()
            check(current()) { "CANCELLED" }
            fun target() = ownedDirectories(session, ::current).singleOrNull { it.directory.publicId == playlist }?.directory
                ?: error("NOT_FOUND")
            ownedWrites.withLock {
                val original = target()
                val song = resolveNativeRef(mid, session, ::current) ?: error("NOT_FOUND")
                check(target() == original) { "CONFLICT" }
                sendCheckedWrite(session, song, original.dirId, "AddSonglist", ::current)
            }
        }

    private fun ownedTarget(session: QQMusicSession, playlist: String, current: () -> Boolean) =
        ownedDirectories(session, current).singleOrNull { it.directory.publicId == playlist }?.directory

    private fun readMembers(session: QQMusicSession, directory: QQMusicPlaylistWriteBoundary.Directory,
        current: () -> Boolean): QQMusicPlaylistWriteBoundary.Snapshot {
        val rows = mutableListOf<QQMusicPlaylistWriteBoundary.Member>()
        val width = 50
        var expectedTotal: Long? = null
        for (page in 0 until QQMusicPlaylistWriteBoundary.MAX_MEMBERS / width) {
            val start = page.toLong() * width
            val data = postMusicu(session, "music.srfDissInfo.DissInfo", "CgiGetDiss", JSONObject()
                .put("disstid", directory.publicId.toLong()).put("dirid", directory.dirId).put("tag", true)
                .put("song_begin", start).put("song_num", width).put("userinfo", true)
                .put("orderlist", true).put("onlysonglist", false), current)
            check(current()) { "CANCELLED" }
            val slice = QQMusicPlaylistWriteBoundary.memberPage(data, directory, start, width)
            check(expectedTotal == null || expectedTotal == slice.total) { "CONFLICT" }
            expectedTotal = slice.total
            rows += slice.rows
            if (rows.size.toLong() == slice.total) return QQMusicPlaylistWriteBoundary.Snapshot(directory, rows.toList())
        }
        error("CONFLICT")
    }

    internal fun ownedMembers(session: QQMusicSession, playlist: String, current: () -> Boolean): QQMusicPlaylistWriteBoundary.Snapshot? {
        val directory = ownedTarget(session, playlist, current) ?: return null
        val snapshot = readMembers(session, directory, current)
        check(ownedTarget(session, playlist, current) == directory) { "CONFLICT" }
        return snapshot
    }

    internal suspend fun removeOwnedMember(session: QQMusicSession, playlist: String, token: String,
        scope: String, guard: () -> Boolean) = withContext(Dispatchers.IO) {
        require(QQMusicPlaylistWriteBoundary.acceptsPlaylist(playlist) && QQMusicPlaylistWriteBoundary.acceptsMember(token)) { "INVALID_ARGUMENT" }
        val coroutine = currentCoroutineContext()
        fun current() = coroutine.isActive && sessionProvider() == session && guard()
        ownedWrites.withLock {
            check(current()) { "CANCELLED" }
            val directory = ownedTarget(session, playlist, ::current) ?: error("NOT_FOUND")
            val first = readMembers(session, directory, ::current)
            val member = first.resolve(scope, token)
            val ref = resolveNativeRef(member.mid, session, ::current, strict = true) ?: error("CONFLICT")
            check(ref.songId == member.songId && ref.songType == member.songType) { "CONFLICT" }
            check(readMembers(session, directory, ::current) == first &&
                ownedTarget(session, playlist, ::current) == directory) { "CONFLICT" }
            // This service has no compare-and-swap for the remote snapshot. Never retry.
            sendCheckedWrite(session, ref, directory.dirId, qqFavoriteWriteMethod(false), ::current)
        }
    }

    private fun sendCheckedWrite(session: QQMusicSession, song: SongWriteRef, directory: Int, method: String, current: () -> Boolean) {
        check(current()) { "CANCELLED" }
        val data = try {
            postMusicu(session, "music.musicasset.PlaylistDetailWrite", method, buildWriteParam(song, directory), current)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: IOException) { throw IOException("WRITE_OUTCOME_UNKNOWN", e) }
        check(current()) { "CANCELLED" }
        QQMusicPlaylistWriteBoundary.confirmWrite(data)
    }

    private fun resolveNativeRef(mid: String, session: QQMusicSession, current: () -> Boolean, strict: Boolean = false): SongWriteRef? {
        val data = postMusicu(session, "music.trackInfo.UniformRuleCtrl", "CgiGetTrackInfo", JSONObject()
            .put("ctx", 0).put("client", 1).put("types", JSONArray().put(0))
            .put("modify_stamp", JSONArray().put(0)).put("mids", JSONArray().put(mid)), current)
        check(current()) { "CANCELLED" }
        if (!strict) return parseWriteRef(data, mid)
        val tracks = findArray(data, "tracks", "track_list", "songlist") ?: return null
        if (tracks.length() != 1) return null
        val row = QQMusicPlaylistWriteBoundary.member(tracks.getJSONObject(0))
        return SongWriteRef(row.songId, row.songType).takeIf { row.mid == mid }
    }

    private fun resolveWriteRef(songMid: String, session: QQMusicSession): SongWriteRef {
        val appResult = runCatching { resolveNativeRef(songMid, session, current = { sessionProvider() == session }) }
            .getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else null }
        if (appResult != null) return appResult

        return resolveWebSongRef(songMid, session)
            ?: throw IOException("QQ音乐无法解析歌曲收藏标识")
    }

    private fun resolveWebSongRef(songMid: String, session: QQMusicSession): SongWriteRef? {
        val url = "https://c.y.qq.com/v8/fcg-bin/fcg_play_single_song.fcg".toHttpUrl()
            .newBuilder()
            .addQueryParameter("songmid", songMid)
            .addQueryParameter("tpl", "yqq_song_detail")
            .addQueryParameter("format", "json")
            .addQueryParameter("g_tk", hash33(session.musicKey).toString())
            .addQueryParameter("loginUin", session.uin)
            .addQueryParameter("hostUin", "0")
            .addQueryParameter("outCharset", "utf8")
            .addQueryParameter("notice", "0")
            .addQueryParameter("platform", "yqq")
            .addQueryParameter("needNewCode", "0")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", DesktopUserAgent)
            .header("Referer", "https://y.qq.com/")
            .header("Cookie", session.cookie)
            .get()
            .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val root = runCatching { JSONObject(response.body.string()) }.getOrNull() ?: return null
            val item = root.optJSONArray("data")?.optJSONObject(0) ?: return null
            if (firstString(item, "mid", "songmid", "songMid") != songMid) return null
            val id = firstLong(item, "id", "songid", "songId")
            if (id <= 0L) return null
            val type = firstInt(item, "type", "songtype", "songType") ?: 0
            return SongWriteRef(id, type)
        }
    }

    internal fun buildWriteParam(song: SongWriteRef, directory: Int = QQ_LIKED_DIRECTORY_ID): JSONObject = JSONObject()
        .put("dirId", directory)
        .put("tid", 0)
        .put("bFmtUtf8", true)
        .put(
            "v_songInfo",
            JSONArray().put(
                JSONObject()
                    .put("songId", song.songId)
                    .put("songType", song.songType),
            ),
        )

    internal fun parseWriteRef(data: JSONObject, expectedMid: String): SongWriteRef? {
        val tracks = findArray(data, "tracks", "track_list", "songlist") ?: return null
        val matches = (0 until tracks.length()).mapNotNull { index ->
            val item = tracks.optJSONObject(index) ?: return@mapNotNull null
            val mid = firstString(item, "mid", "songmid", "songMid")
            if (mid != expectedMid) return@mapNotNull null
            val id = firstLong(item, "id", "songid", "songId")
            val type = firstInt(item, "type", "songtype", "songType") ?: 0
            SongWriteRef(id, type)
        }.distinct()
        return matches.singleOrNull()?.takeIf { it.songId > 0 && it.songType >= 0 }
    }

    private fun postMusicu(
        session: QQMusicSession,
        module: String,
        method: String,
        param: JSONObject,
        current: () -> Boolean = { sessionProvider() == session },
    ): JSONObject {
        val payload = JSONObject()
            .put(
                "comm",
                JSONObject()
                    .put("ct", AndroidClientType)
                    .put("cv", AndroidClientVersion)
                    .put("v", AndroidClientVersion)
                    .put("chid", "10003505")
                    .put("qq", session.uin)
                    .put("authst", session.musicKey)
                    .put("tmeAppID", "qqmusic")
                    .put("tmeLoginType", qqMusicLoginType(session.musicKey)),
            )
            .put(
                "req_0",
                JSONObject()
                    .put("module", module)
                    .put("method", method)
                    .put("param", param),
            )

        val request = Request.Builder()
            .url("https://u.y.qq.com/cgi-bin/musicu.fcg")
            .header("User-Agent", "QQMusic $AndroidClientVersion(android 15)")
            .header(com.lladlam.melox.core.network.RetryInterceptor.NO_RETRY_HEADER, "true")
            .apply { if (session.cookie.isNotBlank()) header("Cookie", session.cookie) }
            .post(payload.toString().toRequestBody(JsonMediaType).singleUse())
            .build()

        check(current()) { "CANCELLED" }
        val sent = java.util.concurrent.atomic.AtomicBoolean()
        val once = writes.newBuilder().addNetworkInterceptor { chain ->
            if (!sent.compareAndSet(false, true) || !current()) throw IOException("CANCELLED")
            chain.proceed(chain.request())
        }.build()
        once.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw IOException("QQ音乐账号写入请求失败：HTTP ${response.code}")
            if (body.isBlank()) throw IOException("QQ音乐账号写入返回空响应")
            val root = runCatching { JSONObject(body) }
                .getOrElse { throw IOException("QQ音乐账号写入返回无法解析的数据", it) }
            if (root.has("code") && root.optInt("code", -1) != 0) throw IOException("QQ 音乐账号请求未获通过")
            val req = root.optJSONObject("req_0")
                ?: throw IOException("QQ音乐账号写入响应缺少 req_0")
            val code = req.optInt("code", -1)
            if (code != 0) {
                throw IOException(
                    req.optString("message")
                        .ifBlank { req.optString("msg") }
                        .ifBlank { "QQ音乐账号写入错误码 $code" },
                )
            }
            return req.optJSONObject("data") ?: throw IOException("QQ音乐账号响应不完整")
        }
    }

    private fun legacySetFavorite(
        session: QQMusicSession,
        songMid: String,
        song: SongWriteRef,
        favorite: Boolean,
    ) {
        val gtk = hash33(session.musicKey).toString()
        val builder = if (favorite) {
            "https://c.y.qq.com/splcloud/fcgi-bin/fcg_music_add2songdir.fcg".toHttpUrl()
                .newBuilder()
                .addQueryParameter("g_tk", gtk)
                .addQueryParameter("midlist", songMid)
                .addQueryParameter("typelist", "13")
                .addQueryParameter("dirid", QQ_LIKED_DIRECTORY_ID.toString())
                .addQueryParameter("addtype", "")
                .addQueryParameter("sender", "4")
                .addQueryParameter("formsender", "4")
                .addQueryParameter("r2", "0")
                .addQueryParameter("r3", "1")
                .addQueryParameter("utf8", "1")
        } else {
            "https://c.y.qq.com/qzone/fcg-bin/fcg_music_delbatchsong.fcg".toHttpUrl()
                .newBuilder()
                .addQueryParameter("g_tk", gtk)
                .addQueryParameter("loginUin", session.uin)
                .addQueryParameter("hostUin", "0")
                .addQueryParameter("format", "json")
                .addQueryParameter("inCharset", "utf8")
                .addQueryParameter("outCharset", "utf-8")
                .addQueryParameter("notice", "0")
                .addQueryParameter("platform", "yqq.post")
                .addQueryParameter("needNewCode", "0")
                .addQueryParameter("uin", session.uin)
                .addQueryParameter("dirid", QQ_LIKED_DIRECTORY_ID.toString())
                .addQueryParameter("ids", song.songId.toString())
                .addQueryParameter("source", "103")
                .addQueryParameter("types", "3")
                .addQueryParameter("formsender", "4")
                .addQueryParameter("flag", "2")
                .addQueryParameter("utf8", "1")
                .addQueryParameter("from", "3")
        }
        val request = Request.Builder()
            .url(builder.build())
            .header("User-Agent", DesktopUserAgent)
            .header(com.lladlam.melox.core.network.RetryInterceptor.NO_RETRY_HEADER, "true")
            .header("Referer", "https://y.qq.com/n/yqq/playlist")
            .header("Cookie", session.cookie)
            .get()
            .build()
        check(sessionProvider() == session)
        val sent = java.util.concurrent.atomic.AtomicBoolean()
        val once = writes.newBuilder().addNetworkInterceptor { chain ->
            if (!sent.compareAndSet(false, true) || sessionProvider() != session) throw IOException("收藏请求已变更")
            chain.proceed(chain.request())
        }.build()
        once.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("QQ音乐 Web 收藏请求失败：HTTP ${response.code}")
            val body = response.body.string().trim()
            if (body.isBlank()) throw IOException("QQ音乐 Web 收藏返回空响应")
            val json = runCatching { JSONObject(stripJsonp(body)) }
                .getOrElse { throw IOException("QQ音乐 Web 收藏响应无法解析", it) }
            val code = firstInt(json, "code") ?: -1
            if (code != 0) throw IOException(json.optString("msg").ifBlank { "QQ音乐 Web 收藏错误码 $code" })
        }
    }

    private fun stripJsonp(value: String): String {
        val trimmed = value.trim()
        if (trimmed.startsWith('{')) return trimmed
        val first = trimmed.indexOf('{')
        val last = trimmed.lastIndexOf('}')
        if (first >= 0 && last > first) return trimmed.substring(first, last + 1)
        throw IOException("QQ音乐返回无法解析的数据")
    }

    private fun hash33(value: String): Int {
        var hash = 5381L
        value.forEach { char -> hash += (hash shl 5) + char.code }
        return (hash and 0x7fffffffL).toInt()
    }

    private fun findArray(value: Any?, vararg keys: String): JSONArray? = when (value) {
        is JSONObject -> {
            keys.asSequence().mapNotNull(value::optJSONArray).firstOrNull()
                ?: value.keys().asSequence().mapNotNull { key -> findArray(value.opt(key), *keys) }.firstOrNull()
        }
        is JSONArray -> (0 until value.length()).asSequence().mapNotNull { index -> findArray(value.opt(index), *keys) }.firstOrNull()
        else -> null
    }

    private fun findInt(value: Any?, vararg keys: String): Int? {
        return when (value) {
            is JSONObject -> {
                for (key in keys) {
                    when (val raw = value.opt(key)) {
                        is Number -> return raw.toInt()
                        is String -> raw.toIntOrNull()?.let { return it }
                    }
                }
                value.keys().asSequence().mapNotNull { key -> findInt(value.opt(key), *keys) }.firstOrNull()
            }
            is JSONArray -> (0 until value.length()).asSequence().mapNotNull { index -> findInt(value.opt(index), *keys) }.firstOrNull()
            else -> null
        }
    }

    private fun firstString(value: JSONObject, vararg keys: String): String =
        keys.asSequence().map(value::optString).firstOrNull(String::isNotBlank).orEmpty()

    private fun firstLong(value: JSONObject, vararg keys: String): Long =
        keys.asSequence().mapNotNull { key ->
            when (val raw = value.opt(key)) {
                is Long -> raw
                is Int -> raw.toLong()
                is String -> raw.toLongOrNull()
                else -> null
            }
        }.firstOrNull() ?: -1L

    private fun firstInt(value: JSONObject, vararg keys: String): Int? =
        keys.asSequence().mapNotNull { key ->
            when (val raw = value.opt(key)) {
                is Number -> raw.toInt()
                is String -> raw.toIntOrNull()
                else -> null
            }
        }.firstOrNull()

    private companion object {
        val favoriteIndex = QQMusicFavoriteIndex()
        val ownedWrites = Mutex()
        const val AndroidClientType = 11
        const val AndroidClientVersion = 14_090_008
        val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        const val DesktopUserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
