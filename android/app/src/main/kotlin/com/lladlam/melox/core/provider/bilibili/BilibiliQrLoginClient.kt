package com.lladlam.melox.core.provider.bilibili

import com.lladlam.melox.core.network.MeloXHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

/**
 * B 站 Web 扫码登录（2026-12-17）。
 *
 * 两个端点实测可用（curl，2026-12-17）：
 * - `GET /x/passport-login/web/qrcode/generate` → `data.url`（给 ZXing 本地绘制）+ `data.qrcode_key`
 * - `GET /x/passport-login/web/qrcode/poll?qrcode_key=…`：`data.code`
 *   `86101` 未扫 / `86090` 已扫待确认 / `86038` 已过期 / `0` 成功
 *
 * 成功时登录 cookie 在 **poll 响应的 Set-Cookie 头**里（SESSDATA / bili_jct / DedeUserID），
 * 不在 body 里 —— 所以这里直接读 `response.headers("Set-Cookie")`，拼成
 * `BilibiliSessionStore` 能解析的字符串。⛔ 不要用 WebView CookieManager：扫码是纯 HTTP 流程。
 */
object BilibiliQrLoginClient {
    private const val GenerateUrl =
        "https://passport.bilibili.com/x/passport-login/web/qrcode/generate"
    private const val PollUrl =
        "https://passport.bilibili.com/x/passport-login/web/qrcode/poll"
    private const val Referer = "https://passport.bilibili.com/login"

    data class Session(val url: String, val key: String)

    sealed interface State {
        data object Waiting : State
        data object Scanned : State
        data object Expired : State
        data class LoggedIn(val cookie: String) : State
    }

    suspend fun create(): Session = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(GenerateUrl)
            .header("User-Agent", BilibiliProvider.UserAgent)
            .header("Referer", Referer)
            .build()
        MeloXHttpClient.shared.newCall(request).execute().use { response ->
            val json = JSONObject(response.body?.string().orEmpty())
            require(json.optInt("code") == 0) {
                json.optString("message").ifBlank { "生成二维码失败" }
            }
            val data = json.getJSONObject("data")
            Session(data.getString("url"), data.getString("qrcode_key"))
        }
    }

    suspend fun poll(key: String): State = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$PollUrl?qrcode_key=$key")
            .header("User-Agent", BilibiliProvider.UserAgent)
            .header("Referer", Referer)
            .build()
        MeloXHttpClient.shared.newCall(request).execute().use { response ->
            // 成功态的登录 cookie 只在这里；每个 Set-Cookie 只取第一段 key=value。
            val cookie = response.headers("Set-Cookie")
                .map { it.substringBefore(";").trim() }
                .filter { it.contains('=') }
                .joinToString("; ")
            val json = JSONObject(response.body?.string().orEmpty())
            require(json.optInt("code") == 0) {
                json.optString("message").ifBlank { "查询扫码状态失败" }
            }
            when (json.getJSONObject("data").optInt("code")) {
                0 -> State.LoggedIn(cookie)
                86101 -> State.Waiting
                86090 -> State.Scanned
                86038 -> State.Expired
                else -> State.Waiting
            }
        }
    }
}
