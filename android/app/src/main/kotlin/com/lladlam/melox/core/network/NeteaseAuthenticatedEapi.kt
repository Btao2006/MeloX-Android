package com.lladlam.melox.core.network

import com.lladlam.melox.core.account.NeteaseSessionStore
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Shared EAPI transport used by feature modules. */
internal class NeteaseAuthenticatedEapi(
    private val cookieProvider: () -> String,
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) {
    // 设备身份由进程级单例提供：修复前每个实例各自随机、每次启动换新。
    private val writes by lazy { httpClient.singleDispatch() }
    private val deviceId: String get() = NeteaseDeviceIdentity.deviceId

    fun post(
        uri: String,
        data: JSONObject = JSONObject(),
        authenticated: Boolean = true,
        domain: String = "https://interface.music.163.com",
        cookieOs: String? = null,
        expected: String? = null,
        current: () -> Boolean = { true },
    ): JSONObject = postWithResponseCookies(uri, data, authenticated, domain, cookieOs, expected, current).let { response ->
        if (response.httpCode !in 200..299) throw IOException("网易云请求失败：HTTP ${response.httpCode}")
        val result = response.body
        val code = result.optInt("code", 200)
        if (code !in 200..299) throw IOException(result.optString("message").ifBlank { result.optString("msg") }.ifBlank { "请求失败（$code）" })
        result
    }

    fun postWithResponseCookies(
        uri: String,
        data: JSONObject = JSONObject(),
        authenticated: Boolean = true,
        domain: String = "https://interface.music.163.com",
        cookieOs: String? = null,
        expected: String? = null,
        current: () -> Boolean = { true },
    ): NeteaseEapiResponse {
        val cookie = cookieProvider()
        if (authenticated && !NeteaseSessionStore.containsMusicU(cookie)) throw IOException("请先登录网易云音乐")
        val now = System.currentTimeMillis()
        val cookies = NeteaseSessionStore.parseCookie(cookie)
        val header = if (authenticated) authenticatedHeader(cookies, now, cookieOs) else JSONObject()
            .put("os", if (cookieOs == "osx") "osx" else NeteaseDeviceIdentity.OS)
            .put("appver", if (cookieOs == "osx") "3.0.18" else NeteaseDeviceIdentity.APP_VERSION)
            .put("osver", if (cookieOs == "osx") "14.5" else NeteaseDeviceIdentity.OS_VERSION)
            .put("buildver", NeteaseDeviceIdentity.BUILD_VERSION).put("channel", NeteaseDeviceIdentity.CHANNEL)
            .put("requestId", "${now}_0000").put("__csrf", "")
        val payload = JSONObject(data.toString()).put("header", header).put("e_r", false)
        val json = payload.toString()
        val digest = md5Hex("nobody${uri}use${json}md5forencrypt")
        val encrypted = "$uri-36cd479b6b5-$json-36cd479b6b5-$digest"
        val params = aes(encrypted.toByteArray(), "e82ckenh8dichen8".toByteArray()).toHex()
        val requestBuilder = Request.Builder()
            .url("${domain.trimEnd('/')}${uri.replace("/api/", "/eapi/")}")
            .header("Accept", "*/*")
            .apply { if (isNonIdempotentNeteaseApi(uri)) header(RetryInterceptor.NO_RETRY_HEADER, "true") }
            .header("User-Agent", if (cookieOs == "osx") "NeteaseMusic 3.0.18 (Macintosh; Intel Mac OS X 14_5)" else NeteaseDeviceIdentity.USER_AGENT)
        if (authenticated) {
            requestBuilder.header("Cookie", encodedCookie(header))
        } else if (cookie.isNotBlank()) {
            requestBuilder.header("Cookie", NeteaseSessionStore.normalizeCookie(cookie))
        }
        val write = isNonIdempotentNeteaseApi(uri)
        val form = FormBody.Builder().add("params", params).build()
        val request = requestBuilder.post(if (write) form.singleUse() else form).build()
        check((expected == null || expected == cookie) && (!write || cookieProvider() == cookie) && current()) { "网易云账号已切换" }
        (if (write) writes else httpClient).newCall(request).execute().use { response ->
            val body = response.body.string()
            if (body.isBlank()) {
                if (!response.isSuccessful) throw IOException("网易云请求失败：HTTP ${response.code}")
                throw IOException("网易云返回了空响应")
            }
            return NeteaseEapiResponse(
                body = JSONObject(body),
                setCookieHeaders = response.headers.values("Set-Cookie"),
                httpCode = response.code,
            )
        }
    }

    private fun authenticatedHeader(cookies: Map<String, String>, now: Long, cookieOs: String?) = JSONObject()
        .put("osver", cookies["osver"] ?: if (cookieOs == "osx") "14.5" else NeteaseDeviceIdentity.OS_VERSION)
        .put("deviceId", cookies["deviceId"] ?: deviceId).put("os", cookieOs ?: cookies["os"] ?: NeteaseDeviceIdentity.OS)
        .put("appver", cookies["appver"] ?: NeteaseDeviceIdentity.APP_VERSION)
        .put("versioncode", cookies["versioncode"] ?: NeteaseDeviceIdentity.VERSION_CODE)
        .put("buildver", cookies["buildver"] ?: NeteaseDeviceIdentity.BUILD_VERSION)
        .put("resolution", cookies["resolution"] ?: NeteaseDeviceIdentity.RESOLUTION)
        .put("__csrf", cookies["__csrf"] ?: "").put("channel", cookies["channel"] ?: NeteaseDeviceIdentity.CHANNEL)
        .put("requestId", "${now}_${randomDigits(4)}").apply { cookies["MUSIC_U"]?.takeIf(String::isNotBlank)?.let { put("MUSIC_U", it) } }
    private fun encodedCookie(value: JSONObject): String = buildList { val keys = value.keys(); while (keys.hasNext()) add(keys.next()) }.sorted().joinToString("; ") { key -> "${encode(key)}=${encode(value.optString(key))}" }
    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
    private fun randomDigits(count: Int) = buildString(count) { repeat(count) { append(('0'.code + SecureRandom().nextInt(10)).toChar()) } }
    private fun md5Hex(value: String) = MessageDigest.getInstance("MD5").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun aes(data: ByteArray, key: ByteArray) = Cipher.getInstance("AES/ECB/PKCS5Padding").run { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")); doFinal(data) }
    private fun ByteArray.toHex() = joinToString("") { "%02X".format(it) }
}

internal data class NeteaseEapiResponse(
    val body: JSONObject,
    val setCookieHeaders: List<String>,
    val httpCode: Int,
)
