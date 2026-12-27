package com.lladlam.melox.core.network

import com.lladlam.melox.core.account.NeteaseSessionStore
import java.io.IOException
import java.math.BigInteger
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * Authenticated WEAPI transport matching the upstream MeloX/Netease API behavior.
 * Listen Together status is one of the routes that explicitly requires WEAPI.
 */
internal class NeteaseAuthenticatedWeapi(
    private val cookieProvider: () -> String,
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) {
    private val writes by lazy { httpClient.singleDispatch() }
    private val random = SecureRandom()
    private val publicKey: RSAPublicKey by lazy {
        val spec = X509EncodedKeySpec(Base64.getDecoder().decode(WEAPI_PUBLIC_KEY_BASE64))
        KeyFactory.getInstance("RSA").generatePublic(spec) as RSAPublicKey
    }

    fun post(uri: String, data: JSONObject = JSONObject()): JSONObject {
        val rawCookie = cookieProvider()
        if (!NeteaseSessionStore.containsMusicU(rawCookie)) throw IOException("请先登录网易云音乐")
        return postInternal(uri, data, rawCookie)
    }

    fun postMutation(uri: String, data: JSONObject, expected: String, current: () -> Boolean): JSONObject {
        require(isNonIdempotentNeteaseApi(uri) && NeteaseSessionStore.containsMusicU(expected))
        check(cookieProvider() == expected && current())
        return requestOnce(uri, data, expected, current)
    }

    fun postScopedRead(uri: String, data: JSONObject, expected: String, current: () -> Boolean): JSONObject {
        require(!isNonIdempotentNeteaseApi(uri) && NeteaseSessionStore.containsMusicU(expected))
        fun guard() = !Thread.currentThread().isInterrupted && cookieProvider() == expected && current()
        check(guard()) { "网易云账号或音源已变更" }
        return postInternal(uri, data, expected, scopedRead = true, current = ::guard).also { check(guard()) { "网易云账号或音源已变更" } }
    }

    private fun postInternal(uri: String, data: JSONObject, rawCookie: String, scopedRead: Boolean = false,
        current: () -> Boolean = { true }): JSONObject {
        if (isNonIdempotentNeteaseApi(uri)) return requestOnce(uri, data, rawCookie)
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            try {
                return requestOnce(uri, data, rawCookie, current, scopedRead)
            } catch (error: IOException) {
                lastError = error
                if (!error.message.orEmpty().contains("空响应") || attempt == 2) throw error
                Thread.sleep(180L * (attempt + 1))
            }
        }
        throw IOException("网易云 WEAPI 请求失败", lastError)
    }

    private fun requestOnce(uri: String, data: JSONObject, rawCookie: String, current: () -> Boolean = { true },
        scopedRead: Boolean = false): JSONObject {
        val write = isNonIdempotentNeteaseApi(uri)
        val single = write || scopedRead
        val cookies = NeteaseSessionStore.parseCookie(rawCookie).toMutableMap()
        val csrf = cookies["__csrf"].orEmpty()
        val payload = JSONObject(data.toString()).put("csrf_token", csrf)
        val secret = randomString(16, BASE62)
        val firstPass = aesCbc(payload.toString().toByteArray(), PRESET_KEY.toByteArray())
        val firstBase64 = Base64.getEncoder().encodeToString(firstPass)
        val secondPass = aesCbc(firstBase64.toByteArray(), secret.toByteArray())
        val params = Base64.getEncoder().encodeToString(secondPass)
        val encSecKey = rsaEncrypt(secret)
        val path = uri.replace("/api/", "/weapi/")

        val request = Request.Builder()
            .url("https://music.163.com$path")
            .header("Accept", "*/*")
            .header("User-Agent", NeteaseDeviceIdentity.WEB_USER_AGENT)
            .header("Referer", "https://music.163.com")
            .header("Cookie", processedCookie(cookies, uri))
            .apply { if (single) header(RetryInterceptor.NO_RETRY_HEADER, "true") }
            .post(FormBody.Builder().add("params", params).add("encSecKey", encSecKey).build().let { if (single) it.singleUse() else it })
            .build()

        check((!write || cookieProvider() == rawCookie) && current()) { "网易云账号或音源已变更" }
        (if (single) writes else httpClient).newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw NeteaseRequestException(response.code, "网易云请求失败：HTTP ${response.code}")
            if (body.isBlank()) throw IOException("网易云返回了空响应")
            val result = JSONObject(body)
            val code = result.optInt("code", response.code)
            if (code !in 200..299) {
                val detail = result.optString("message").ifBlank { result.optString("msg") }
                    .takeUnless { it.isBlank() || it == "成功" || it.equals("success", ignoreCase = true) }
                    ?: "网易云请求失败"
                throw NeteaseRequestException(code, "$detail（$code）")
            }
            return result
        }
    }

    private fun processedCookie(values: MutableMap<String, String>, uri: String): String {
        values["__remember_me"] = "true"
        values["ntes_kaola_ad"] = "1"
        values.putIfBlank("_ntes_nuid", NeteaseDeviceIdentity.ntesNuid)
        values.putIfBlank("_ntes_nnid", NeteaseDeviceIdentity.ntesNnid)
        values.putIfBlank("WNMCID", NeteaseDeviceIdentity.wnmcId)
        values.putIfBlank("WEVNSM", "1.0.0")
        // ★ 2026-11-30 B 方案（经用户核对后修正）：weapi 是**浏览器通道**，身份只由 UA 表达，
        //   而 UA 与登录 WebView 逐字一致（macOS Chrome 124）。所以这里只补浏览器也会有的
        //   `os=pc` / `appver`（仅缺省时），**不再**把 PC 客户端的 `osver` 塞进 cookie ——
        //   旧代码是用 `osver=Microsoft-Windows-10...` 配 macOS UA，正是 kumone #221 里
        //   「UA 与 header 不同源」的同类混搭。网页端也没有 `deviceId`。
        values.putIfBlank("os", NeteaseDeviceIdentity.WEB_OS)
        values.putIfBlank("appver", NeteaseDeviceIdentity.WEB_APP_VERSION)
        values.remove("deviceId")
        // 登录 cookie 里如果已经带 NMTID（WebView 登录时服务端下发），就用它 ——
        // 那才是这台浏览器真正的设备 token；只有缺省时才用持久化的兜底值。
        // （旧实现是每个请求随机覆盖，等于每请求换一台"设备"。）
        if (!uri.contains("login")) values.putIfBlank("NMTID", NeteaseDeviceIdentity.nmtid)
        return values.keys.sorted().joinToString("; ") { key ->
            "${encode(key)}=${encode(values[key].orEmpty())}"
        }
    }

    private fun MutableMap<String, String>.putIfBlank(key: String, value: String) {
        if (this[key].isNullOrBlank()) this[key] = value
    }

    private fun aesCbc(data: ByteArray, key: ByteArray): ByteArray =
        Cipher.getInstance("AES/CBC/PKCS5Padding").run {
            init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(WEAPI_IV.toByteArray()))
            doFinal(data)
        }

    private fun rsaEncrypt(secret: String): String {
        val message = BigInteger(1, secret.reversed().toByteArray())
        val encrypted = message.modPow(publicKey.publicExponent, publicKey.modulus)
        val hexLength = (publicKey.modulus.bitLength() + 3) / 4
        return encrypted.toString(16).padStart(hexLength, '0')
    }

    private fun randomString(length: Int, alphabet: String): String = buildString(length) {
        repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) }
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    private companion object {
        const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
        const val WEAPI_IV = "0102030405060708"
        const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
        const val WEB_USER_AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0"
        const val WEAPI_PUBLIC_KEY_BASE64 = "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ37BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvaklV8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44oncaTWz7OBGLbCiK45wIDAQAB"
    }
}
