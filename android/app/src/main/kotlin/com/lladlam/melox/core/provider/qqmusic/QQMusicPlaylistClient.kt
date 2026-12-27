package com.lladlam.melox.core.provider.qqmusic

import com.lladlam.melox.core.music.model.MusicPlaylistDetail
import com.lladlam.melox.core.music.model.MusicPlaylistSummary
import com.lladlam.melox.core.music.model.MusicResourceId
import com.lladlam.melox.core.music.model.MusicSource
import java.io.IOException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class QQMusicPlaylistClient(
    private val sessionProvider: () -> QQMusicSession,
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) {
    suspend fun detail(
        playlist: MusicPlaylistSummary,
        page: Int = 1,
        pageSize: Int = 100,
        session: QQMusicSession = sessionProvider(),
    ): MusicPlaylistDetail {
        require(playlist.id.source == MusicSource.QQMusic)
        val playlistId = playlist.id.value.toLongOrNull()
            ?: throw IOException("QQ音乐歌单 ID 无效：${playlist.id.value}")
        val safePage = page.coerceAtLeast(1)
        val safeSize = pageSize.coerceIn(1, 200)
        val data = postMusicu(
            module = "music.srfDissInfo.DissInfo",
            method = "CgiGetDiss",
            session = session,
            param = JSONObject()
                .put("disstid", playlistId)
                .put("dirid", 0)
                .put("tag", true)
                .put("song_begin", (safePage - 1L) * safeSize)
                .put("song_num", safeSize)
                .put("userinfo", true)
                .put("orderlist", true)
                .put("onlysonglist", false),
        )
        val info = data.optJSONObject("dirinfo")
        val summary = (info?.let(::parseSummary) ?: playlist).also { require(it.id == playlist.id) { "QQ 音乐歌单已变化，请刷新" } }
        val songs = data.optJSONArray("songlist") ?: JSONArray()
        val tracks = buildList {
            for (index in 0 until songs.length()) {
                songs.optJSONObject(index)?.let(QQMusicPlaylistTracks::parse)?.let(::add)
            }
        }
        val total = data.optLong("total_song_num", -1L).takeIf { it >= 0 }
        return MusicPlaylistDetail(summary, tracks, total,
            hasMore = total?.let { (safePage - 1L) * safeSize + songs.length() < it } ?: (songs.length() == safeSize),
            preservesRepeatedTracks = true)
    }

    private fun parseSummary(item: JSONObject): MusicPlaylistSummary? {
        val id = qqPlaylistNumber(item, "id", "tid", "dissid", "disstid").takeIf { it > 0 }?.toString()
            ?: qqPlaylistText(item, "id", "tid", "dissid", "disstid").takeIf(String::isNotBlank)
            ?: return null
        val creator = item.optJSONObject("creator")
        return MusicPlaylistSummary(
            id = MusicResourceId(MusicSource.QQMusic, id),
            title = qqPlaylistText(item, "title", "dissname", "name").ifBlank { "QQ音乐歌单" },
            artworkUrl = qqPlaylistText(item, "picurl", "picUrl", "logo", "cover").takeIf(String::isNotBlank)?.let(::secureUrl),
            creatorName = creator?.let { qqPlaylistText(it, "nick", "nickname", "name") }?.takeIf(String::isNotBlank),
            description = qqPlaylistText(item, "desc", "description").takeIf(String::isNotBlank),
            trackCount = qqPlaylistNumber(item, "songnum", "songNum", "song_cnt").takeIf { it >= 0 }?.toInt(),
            playCount = qqPlaylistNumber(item, "listennum", "playCnt", "play_cnt").takeIf { it >= 0 },
        )
    }

    private fun postMusicu(module: String, method: String, param: JSONObject, session: QQMusicSession): JSONObject {
        check(sessionProvider() == session) { "QQ 音乐账号已切换，请刷新" }
        val gtk = hash33(session.musicKey)
        val payload = JSONObject()
            .put(
                "comm",
                JSONObject()
                    .put("ct", 24)
                    .put("cv", 4_747_474)
                    .put("platform", "yqq.json")
                    .put("chid", "0")
                    .put("uin", session.uin.toLongOrNull() ?: 0L)
                    .put("g_tk", gtk)
                    .put("g_tk_new_20200303", gtk)
                    .put("format", "json")
                    .put("inCharset", "utf-8")
                    .put("outCharset", "utf-8")
                    .put("notice", 0)
                    .put("need_new_code", 1),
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
            .header("User-Agent", DesktopUserAgent)
            .header("Referer", "https://y.qq.com/")
            .apply { if (session.cookie.isNotBlank()) header("Cookie", session.cookie) }
            .post(payload.toString().toRequestBody(JsonMediaType))
            .build()
        httpClient.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw IOException("QQ音乐歌单请求失败：HTTP ${response.code}")
            val root = JSONObject(body)
            val req = root.optJSONObject("req_0") ?: throw IOException("QQ音乐歌单响应缺少 req_0")
            val code = req.optInt("code", 0)
            if (code != 0) throw IOException(req.optString("message").ifBlank { "QQ音乐歌单错误码 $code" })
            check(sessionProvider().let { it.uin == session.uin && it.isLoggedIn == session.isLoggedIn }) { "QQ 音乐账号已切换，请刷新" }
            return req.optJSONObject("data") ?: JSONObject()
        }
    }

    private fun secureUrl(value: String): String =
        if (value.startsWith("http://", true)) "https://${value.substringAfter("://")}" else value

    private fun hash33(value: String): Long {
        var hash = 5381L
        value.forEach { char ->
            hash += (hash shl 5) + char.code
            hash = hash and 0xFFFF_FFFFL
        }
        return hash and 0x7FFF_FFFFL
    }

    private companion object {
        val JsonMediaType = "application/json; charset=utf-8".toMediaType()
        const val DesktopUserAgent =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
                "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
    }
}
