package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.music.model.*
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Cookie
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Native protocol adapter for guowenye/qishui-api; no external Node service is required. */
internal class QishuiApiClient(
    private val sessionProvider: () -> QishuiSession,
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) {
    private val http = httpClient.newBuilder().callTimeout(20, TimeUnit.SECONDS).followRedirects(false).build()
    private val cursors = ConcurrentHashMap<String, String>()
    private data class PlaylistKey(val session: QishuiSession, val id: MusicResourceId, val size: Int)
    private val playlistWindows = QishuiPcPlaylistWindow<PlaylistKey>()
    private val passport = mapOf(
        "passport_jssdk_version" to "2.4.13", "passport_jssdk_type" to "normal",
        "is_from_ttaccountsdk" to "1", "aid" to "386088",
    )

    private suspend fun request(
        path: String, params: Map<String, String> = emptyMap(), body: RequestBody? = null,
        app: Boolean = false, session: QishuiSession = sessionProvider(),
    ): JSONObject = withContext(Dispatchers.IO) {
        val url = (if (app) "https://beta-luna.douyin.com".toHttpUrl() else ApiUrl).newBuilder()
            .encodedPath(path).apply { params.forEach { (key, value) -> addQueryParameter(key, value) } }.build()
        val builder = Request.Builder().url(url).header("Accept", "application/json")
            .header("User-Agent", if (path.contains("/h5/")) WebAgent else if (app) "Luna/19.1.0 Android" else "LunaPC/3.0.0(290101097)")
        if (path == "/luna/pc/me") builder.cacheControl(NoAuthCache)
        val credentials = session.cookie.takeIf(String::isNotBlank)
            ?: session.sessionId.takeIf(String::isNotBlank)?.let { "sessionid=$it" }
            ?: ""
        if (credentials.isNotBlank()) builder.header("Cookie", credentials)
        if (body != null) builder.post(body)
        http.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("汽水音乐请求失败：HTTP ${response.code}（$path）")
            }
            val text = response.body.string()
            if (text.isBlank()) throw IOException(if (path.contains("/pc/search/"))
                "汽水音乐搜索未返回数据，请先登录；此接口可能需要上游 PC 签名" else "汽水音乐返回了空响应，请稍后重试")
            val json = runCatching { JSONObject(text) }
                .getOrElse { throw IOException("汽水音乐返回了无法解析的数据") }
            val info = json.optJSONObject("status_info")
            val code = json.optInt("status_code", json.optInt("error_code", info?.optInt("status_code", 0) ?: 0))
            if (code != 0) throw IOException("汽水音乐请求未获通过（$code），请检查登录状态后重试")
            val error = QishuiParsing.text(info, "status_msg")
            if (error.startsWith("ERR_")) throw IOException("汽水音乐暂未允许本次请求，请登录后重试")
            json
        }
    }

    private suspend fun post(path: String, body: JSONObject, session: QishuiSession = sessionProvider()) =
        request(path, body = body.toString().toRequestBody(Json), app = true, session = session)

    suspend fun search(
        query: String, page: Int, pageSize: Int, session: QishuiSession = sessionProvider(),
    ): MusicPage<MusicTrack> {
        val size = pageSize.coerceIn(1, 50)
        if (query.isBlank()) return MusicPage(emptyList(), page, size, 0, false)
        val key = "search:${query.trim()}:$size:"
        val cursor = if (page <= 1) "0" else cursors["$key$page"] ?: return MusicPage(emptyList(), page, size, hasMore = false)
        val params = mapOf(
            "aid" to "386088", "app_name" to "luna_pc", "region" to "cn", "geo_region" to "cn", "os_region" to "cn",
            "device_id" to session.deviceId, "iid" to session.installId, "fp" to session.deviceId,
            "version_name" to "3.0.0", "version_code" to "30000000", "channel" to "official", "build_mode" to "master",
            "ac" to "wifi", "tz_name" to "Asia/Shanghai", "device_platform" to "windows", "device_type" to "Windows",
            "os_version" to "Windows 11", "q" to query.trim(), "cursor" to cursor, "search_method" to "input",
        )
        val body = request("/luna/pc/search/track", params, session = session)
        val tracks = QishuiParsing.searchResources(body).mapNotNull(QishuiParsing::track).distinctBy { it.id }
        val next = QishuiParsing.text(body, "next_cursor").ifBlank { QishuiParsing.text(body, "cursor") }
        val more = body.optBoolean("has_more", false) && next.isNotBlank() && next != cursor && tracks.isNotEmpty()
        if (more) cursors["$key${page.coerceAtLeast(1) + 1}"] = next
        else cursors.remove("$key${page.coerceAtLeast(1) + 1}")
        // Search batch size is determined by upstream, so never discard returned items.
        return MusicPage(tracks, page, tracks.size.coerceAtLeast(size), hasMore = more)
    }

    suspend fun home(limit: Int): MusicHomeFeed {
        val body = post("/luna/discover/mix", JSONObject().put("count", limit.coerceIn(1, 50)))
        val playlists = QishuiParsing.objects(body.optJSONArray("inner_block")).flatMap { QishuiParsing.objects(it.optJSONArray("resources")) }
            .mapNotNull(QishuiParsing::playlist).distinctBy { it.id }.take(limit)
        return MusicHomeFeed(recommendedPlaylists = playlists)
    }

    suspend fun playlist(
        playlist: MusicPlaylistSummary, page: Int, pageSize: Int, session: QishuiSession = sessionProvider(),
    ): MusicPlaylistDetail {
        require(playlist.id.source == MusicSource.Qishui)
        val size = pageSize.coerceIn(1, 100)
        val key = PlaylistKey(session, playlist.id, size)
        val window = playlistWindows.begin(key, page)
        try {
            val body = post("/luna/playlist/detail", JSONObject().put("playlist_id", playlist.id.value).put("count", size)
                .apply { if (window.cursor.isNotEmpty()) put("cursor", window.cursor) }, session)
            check(sessionProvider() == session) { "汽水音乐账号已变更，请刷新歌单" }
            // A playlist contains positions, not a set. The same song can occur in several positions.
            val tracks = QishuiParsing.objects(body.optJSONArray("media_resources")).mapNotNull(QishuiParsing::track)
            val next = QishuiParsing.text(body, "next_cursor")
            val summary = body.optJSONObject("playlist")?.let(QishuiParsing::playlist) ?: playlist
            require(summary.id == playlist.id) { "汽水音乐返回了不同歌单" }
            val more = playlistWindows.finish(key, window, tracks.size, next, body.optBoolean("has_more", next.isNotBlank()))
            val total = summary.trackCount?.toLong() ?: (window.consumed + tracks.size + if (more) 1 else 0)
            return MusicPlaylistDetail(summary, tracks, total, more, preservesRepeatedTracks = true)
        } catch (failure: Exception) {
            playlistWindows.abort(key, window)
            throw failure
        }
    }

    suspend fun seo(id: MusicResourceId): JSONObject {
        require(id.source == MusicSource.Qishui)
        return request("/luna/h5/seo_track", mapOf("track_id" to id.value, "device_platform" to "web"), app = true)
    }

    suspend fun playbackBody(track: MusicTrack, quality: AudioQualityTier): JSONObject {
        require(track.id.source == MusicSource.Qishui)
        if (sessionProvider().isLoggedIn) {
            try {
                val body = post("/luna/media-player", JSONObject().put("media_id", track.id.value)
                    .put("media_type", "track").put("queue_type", "").put("enable_refresh_api", false).put("enable_dash", false))
                val infos = QishuiParsing.objects(body.optJSONArray("player_infos"))
                val info = infos.firstOrNull { QishuiParsing.text(it, "media_id") == track.id.value }
                    ?: infos.singleOrNull()?.takeIf { QishuiParsing.text(it, "media_id").isBlank() }
                if (info != null) {
                    val normalized = JSONObject().put("track_player", info)
                    if (QishuiParsing.audio(normalized, track.durationMs, quality) != null) return normalized
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IOException) {
                // The H5 endpoint may still provide an explicitly identified preview.
            }
        }
        return seo(track.id)
    }

    suspend fun profile(session: QishuiSession = sessionProvider()): MusicAccountSummary? {
        if (!session.isLoggedIn) return null
        val response = request("/luna/pc/me", mapOf("aid" to "386088"), session = session)
        val user = response.optJSONObject("my_info") ?: response.optJSONObject("user") ?: response
        val id = QishuiParsing.text(user, "id").ifBlank { session.userId }
        if (id.isBlank()) throw IOException("汽水音乐账号状态已失效，请重新登录")
        return MusicAccountSummary(MusicSource.Qishui, id, QishuiParsing.text(user, "nickname").ifBlank { "汽水音乐用户" },
            subtitle = if (user.optBoolean("is_vip")) "汽水音乐 VIP" else "汽水音乐")
    }

    suspend fun userPlaylists(
        page: Int, pageSize: Int, session: QishuiSession = sessionProvider(),
    ): MusicPage<MusicPlaylistSummary> {
        if (!session.isLoggedIn) throw IOException("请先登录汽水音乐")
        val size = pageSize.coerceIn(1, 100)
        val response = request("/luna/pc/me/playlist", mapOf("aid" to "386088", "iid" to "27960026095955", "version_code" to "30020100"), session = session)
        val all = QishuiParsing.objects(response.optJSONArray("playlists")).mapNotNull(QishuiParsing::playlist).distinctBy { it.id }
        return MusicPage(all.drop(((page - 1L) * size).coerceIn(0, all.size.toLong()).toInt()).take(size), page, size, all.size.toLong())
    }

    class Qr(
        val token: String,
        val link: String,
        val frontier: Boolean,
        initialCookies: Map<String, String>,
        /** 出码时用的 iid，轮询必须复用同一个（见 pollQr 注释）。 */
        val installId: String,
    ) {
        val initialCookies = initialCookies.toMap()
        val cookies = initialCookies.toMutableMap()
    }
    enum class QrStatus { Waiting, Scanned, Confirmed, Expired, RateLimited, VerificationRequired }
    data class QrState(val status: QrStatus, val session: QishuiSession? = null)

    suspend fun createQr(computerName: String): Qr {
        val cookies = linkedMapOf<String, String>()
        // 🔴 2026-12-17：iid 必须**出码时定死**并在轮询里复用。原来两边各自调 localInstallId()，
        //   而它读加密存储——重装/keystore 失效时每次调用都会重新生成 ⇒ 出码一个 iid、轮询另一个，
        //   服务端直接回 2156「系统繁忙」（实测）。
        val installId = localInstallId()
        val url = passportUrl("/passport/web/get_qrcode/", mapOf(
            "next" to "https://api.qishui.com", "need_logo" to "false", "need_short_url" to "false",
            "is_new_login" to "1", "iid" to installId,
        ))
        val response = passportRequest(url, cookies).body
        val data = response.optJSONObject("data") ?: response
        checkPassportError(passportError(response, data))
        val token = QishuiParsing.text(data, "token")
        val indexUrl = QishuiParsing.text(data, "qrcode_index_url")
        val scanUrl = scanLoginUrl(indexUrl, computerName)
        if (token.isBlank() || scanUrl == null) throw IOException("汽水音乐未返回有效的登录二维码")
        return Qr(token, scanUrl, data.optBoolean("is_frontier"), cookies, installId)
    }

    suspend fun pollQr(qr: Qr): QrState {
        val form = FormBody.Builder().add("need_logo", "false").add("need_short_url", "false")
            // 🔴 2026-12-17：对齐参考实现 guowenye/qishui-api —— 轮询恒定 is_frontier=true
            //   （服务端出码返回的 is_frontier 是 false，按它发会被判异常）。
            .add("is_frontier", "true").add("token", qr.token)
            .add("is_new_login", "1").add("next", "https://api.qishui.com").build()
        val url = passportUrl("/passport/web/check_qrconnect/", mapOf("iid" to qr.installId))
        val (response, location, redirected) = passportRequest(url, qr.cookies, form)
        // 🔴 2026-12-17：服务端可能**一边下发登录态 cookie、一边回 error_code=7**。
        //   公开可用实现（ly-music-source）就是靠「从轮询响应里捡 Set-Cookie」判定成功的：
        //   只要 jar 里出现了新的 sessionid 就算登录成功，不能因为 error 7 把凭据丢掉。
        sessionCredential(qr)?.let { credential ->
            return QrState(
                QrStatus.Confirmed,
                QishuiSession(sessionId = credential, cookie = cookieHeader(qr.cookies)),
            )
        }
        val data = response.optJSONObject("data") ?: response
        when (val error = passportError(response, data)) {
            2 -> return QrState(QrStatus.Expired)
            7 -> return QrState(QrStatus.RateLimited)
            2046 -> return QrState(QrStatus.VerificationRequired)
            else -> checkPassportError(error)
        }
        val status = QishuiParsing.text(data, "status").trim().lowercase()
        if (status in setOf("expired", "expire", "timeout", "cancelled", "canceled", "refused")) {
            return QrState(QrStatus.Expired)
        }
        val confirmed = status in setOf("3", "confirmed", "success") || data.optBoolean("logged_in") ||
            (status.isBlank() && redirected && (location != null || sessionCredential(qr) != null))
        if (!confirmed) {
            return QrState(if (status in setOf("2", "scanned", "scaned")) QrStatus.Scanned else QrStatus.Waiting)
        }
        var callback = location ?: QishuiParsing.text(data, "redirect_url").takeIf(String::isNotBlank)
        var callbackBase = url
        // 🔴 2026-12-17：原来把回调域名死锁成 api.qishui.com，passport 的 SSO 跳转只要落到
        //   sso.douyin.com 或别的 qishui.com 子域就直接抛「无效的登录回调」——这也是用户看到的
        //   「提示各种」来源之一。放宽到 qishui.com / douyin.com 及其子域（仅 https），
        //   跳数 3 → 6，cookie 全程累积。
        for (hop in 0 until 6) {
            val target = callback ?: break
            if (sessionCredential(qr) != null) break
            val next = callbackBase.resolve(target)
                ?.takeIf {
                    it.isHttps && isTrustedCallbackHost(it.host) &&
                        it.username.isEmpty() && it.password.isEmpty()
                }
                ?: throw IOException("汽水音乐返回了无效的登录回调")
            callback = passportRequest(next, qr.cookies, callback = true).location
            callbackBase = next
        }
        val session = sessionCredential(qr)?.let {
            QishuiSession(sessionId = it, cookie = cookieHeader(qr.cookies))
        }
        return QrState(QrStatus.Confirmed, session)
    }

    private fun passportUrl(path: String, params: Map<String, String>): HttpUrl =
        ApiUrl.newBuilder().encodedPath(path).apply {
            (passport + params).forEach { (key, value) -> addQueryParameter(key, value) }
        }.build()

    private data class PassportResponse(val body: JSONObject, val location: String?, val redirected: Boolean)

    private suspend fun passportRequest(
        url: HttpUrl,
        cookies: MutableMap<String, String>,
        form: FormBody? = null,
        callback: Boolean = false,
    ): PassportResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).cacheControl(NoAuthCache)
            .header("Accept", "application/json").header("User-Agent", WebAgent)
        if (cookies.isNotEmpty()) builder.header("Cookie", cookieHeader(cookies))
        if (form != null) {
            // 🔴 2026-12-17：不再发 `x-tt-passport-csrf-token`。参考实现 guowenye/qishui-api 只带
            //   UA + Cookie；我们多带这个头（且 createQr 本身是无 cookie 的），怀疑被风控判异常。
            builder.post(form)
        }
        http.newCall(builder.build()).execute().use { response ->
            val redirected = response.code in 300..399
            val location = response.header("Location")?.takeIf { redirected }
            if (!response.isSuccessful && !redirected && !callback) {
                throw IOException("汽水音乐登录请求失败：HTTP ${response.code}")
            }
            response.headers.values("Set-Cookie").forEach { header ->
                // Passport may issue a cookie with a domain different from the API
                // hostname. Keep it in this QR flow and send it only to the API.
                val cookie = Cookie.parse(url, header)
                val pair = header.substringBefore(';').trim().split('=', limit = 2)
                if (pair.size == 2) {
                    val (name, value) = pair
                    if (value.isEmpty() || cookie?.expiresAt?.let { it <= System.currentTimeMillis() } == true) {
                        cookies.remove(name)
                    } else {
                        cookies[name] = value
                    }
                }
            }
            val json = if (callback) {
                JSONObject()
            } else {
                val text = response.body.string()
                runCatching { JSONObject(text) }.getOrElse {
                    if (!redirected) throw IOException("汽水音乐返回了无法解析的登录数据")
                    JSONObject()
                }
            }
            PassportResponse(json, location, redirected)
        }
    }

    private fun passportError(response: JSONObject, data: JSONObject): Int =
        data.optInt("error_code").takeIf { it != 0 }
            ?: response.optInt("error_code", response.optInt("status_code"))

    private fun checkPassportError(code: Int) {
        if (code != 0) throw IOException("汽水音乐登录请求未获通过（$code）")
    }

    /** 本机持久化的 installId（每台设备唯一），出码与轮询必须用同一个。 */
    private fun localInstallId(): String =
        sessionProvider().installId.takeIf(String::isNotBlank) ?: InstallId

    private fun cookieHeader(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" }

    /** 登录回调链允许的域名：passport 会在 qishui.com / douyin.com 之间来回跳。 */
    private fun isTrustedCallbackHost(host: String): Boolean =
        host == ApiUrl.host || host == "qishui.com" || host.endsWith(".qishui.com") ||
            host == "douyin.com" || host.endsWith(".douyin.com")

    private fun sessionCredential(qr: Qr): String? =
        sequenceOf("sessionid", "sessionid_ss", "sid_guard", "sid_tt").firstNotNullOfOrNull { name ->
            qr.cookies[name]?.takeIf { it != qr.initialCookies[name] }
        }

    companion object {
        /**
         * 兜底 iid：仅在会话存储里拿不到本机 installId 时使用。
         * 🔴 2026-12-17：原来出码/轮询都写死这个值 ⇒ 所有设备共用同一个 iid，
         *   短时间大量请求极易被服务端判成异常（表现为扫码后 error_code=7）。
         */
        private const val InstallId = "27960026095955"
        const val WebAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
        private val ApiUrl = "https://api.qishui.com".toHttpUrl()
        private val NoAuthCache = CacheControl.Builder().noCache().noStore().build()
        private val Json = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * 扫码链接 = 服务端 `qrcode_index_url` 原文（2026-12-17 修「汽水无法登录」）。
 *
 * 🔴 根因（实测）：服务端 `get_qrcode` 除了返回 token/indexUrl，还返回一张 base64 PNG 二维码。
 * 用 ZXing 解码那张官方二维码，里面编码的**正是 `qrcode_index_url` 原文**
 * （`ucenter_web/app/sdk-next?...&uc_sdk=scan-auth`）。
 *
 * 旧实现把它改写成 `light/invoke/scan_login?token=...`（上游当年因 sdk-next 404 而改），
 * 但该链接现在带 token 访问会 **302 → scan_error.html** ⇒ 抖音/汽水扫了也到错误页，登不上。
 * 服务端既然亲自把 sdk-next 编进官方二维码，就跟服务端走：不再改写，直接返回原文，
 * 让本地 ZXing 重绘的二维码与官方二维码内容字节级一致。
 *
 * ⚠ 用 PC curl 直接访问 sdk-next 会得到 404 —— 那是正常的：该落地页是给 App 扫码后
 *   在抖音/汽水内置浏览器里打开的，不是给 PC 浏览器直接访问的。判定以服务端官方
 *   二维码编码的内容为准，不是 curl 的 HTTP 状态。
 */
internal fun scanLoginUrl(indexUrl: String, computerName: String): String? {
    val parsed = indexUrl.toHttpUrlOrNull() ?: return null
    val token = parsed.queryParameter("token")?.takeIf(String::isNotBlank) ?: return null
    // computerName/os 只在旧改写链接里用；服务端官方二维码不带这两个参数，保持原样。
    return indexUrl
}
