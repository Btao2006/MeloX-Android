package com.lladlam.melox.core.provider.qishui

import com.lladlam.melox.core.network.singleDispatch
import com.lladlam.melox.core.network.singleUse
import android.util.Base64
import java.io.IOException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import org.json.JSONObject

/**
 * 汽水音乐登录（抖音开放平台「车机 OAuth」通道）。
 *
 * 🔴 2026-12-17 背景：原来走的 `api.qishui.com/passport/web/get_qrcode` 已经废了——
 *   它把二维码内容写死指向 `bff-pc.qishui.com/ucenter_web/app/sdk-next`，该页 404：
 *   抖音扫了没反应，汽水扫只到 `scanned`，PC 端轮询一律 `error 7`/`2156`。
 *   换成车机开放平台的 OAuth 码之后，抖音/汽水都能扫并确认（已在真机跑通）。
 *
 * 链路：get_qrcode → check_qrcode(confirmed, auth_code) → access/code/get(access_code)
 *      → get_access_ticket(ticket + guard 证书) → 之后请求带签名头。
 *
 * 与 sessionid 通道的区别：这里拿到的是 **ticket 凭证**（配合本地 P-256 私钥签名），
 * 不是 `sessionid` cookie，所以不能复用 `QishuiApiClient` 的 luna/pc 请求。
 */
internal class QishuiCarAuth(
    httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) {
    private val http = httpClient.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()
    private val writes by lazy { http.singleDispatch() }

    /** 出码结果：二维码 PNG 由服务端直接下发（base64），本地无需再生成。 */
    data class CarQr(val token: String, val pngBase64: String, val expireAt: Long)

    enum class CarQrStatus { Waiting, Scanned, Confirmed, Expired, Refused }

    data class CarQrState(val status: CarQrStatus, val authCode: String = "")

    /** 本地生成的授权材料：私钥（PKCS#8 DER，base64）+ 待签名的 CSR。 */
    data class Guard(val privateKeyB64: String, val csrB64: String)

    /** 换票后的登录凭证。 */
    data class CarCredential(
        val ticket: String,
        val guardTsSign: String,
        val guardCert: String,
        val privateKeyB64: String,
        val openId: String,
        val accessCode: String,
        val expiresAt: Long,
    )

    suspend fun createQr(): CarQr = withContext(Dispatchers.IO) {
        val url = "https://open.douyin.com/oauth/get_qrcode/".toHttpUrl().newBuilder()
            .apply { qrParams().forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val json = getJson(url, "获取登录二维码")
        val data = json.optJSONObject("data")?.optJSONObject("data") ?: json.optJSONObject("data") ?: json
        val token = data.optString("token")
        val png = data.optString("qrcode")
        if (token.isBlank() || png.isBlank()) throw IOException("汽水音乐未返回有效的登录二维码")
        CarQr(token = token, pngBase64 = png.substringAfter(',', png), expireAt = System.currentTimeMillis() + 300_000)
    }

    suspend fun checkQr(token: String): CarQrState = withContext(Dispatchers.IO) {
        val url = "https://open.douyin.com/oauth/check_qrcode/".toHttpUrl().newBuilder()
            .apply {
                qrParams().forEach { (k, v) -> addQueryParameter(k, v) }
                addQueryParameter("token", token)
                addQueryParameter("timestamp", System.currentTimeMillis().toString())
            }.build()
        val json = getJson(url, "查询扫码状态")
        val data = json.optJSONObject("data")?.optJSONObject("data") ?: json.optJSONObject("data") ?: json
        when (data.optString("status").lowercase()) {
            "confirmed" -> CarQrState(CarQrStatus.Confirmed, data.optString("code").ifBlank { data.optString("auth_code") })
            "scanned" -> CarQrState(CarQrStatus.Scanned)
            "expired" -> CarQrState(CarQrStatus.Expired)
            "refused" -> CarQrState(CarQrStatus.Refused)
            else -> CarQrState(CarQrStatus.Waiting)
        }
    }

    /** 用 auth_code 换 access_code，再用它换 ticket + guard 证书。 */
    suspend fun exchange(authCode: String, guard: Guard, deviceId: String): CarCredential = withContext(Dispatchers.IO) {
        if (authCode.isBlank()) throw IOException("汽水音乐未返回授权码")
        val codeUrl = "https://open.qishui.com$Prefix/access/code/get/".toHttpUrl().newBuilder()
            .apply {
                addQueryParameter("auth_code", authCode)
                platformParams(deviceId).forEach { (k, v) -> addQueryParameter(k, v) }
            }.build()
        val codeJson = getJson(codeUrl, "换取授权码", oneShot = true)
        val access = codeJson.optJSONObject("data")?.optJSONObject("data") ?: codeJson.optJSONObject("data") ?: codeJson
        val accessCode = access.optString("access_code")
        if (accessCode.isBlank()) throw IOException("汽水音乐未返回访问凭据")
        val openId = access.optString("open_id").ifBlank { access.optString("open_uid") }

        val ticketUrl = "https://open-client.douyin.com/passport/open/get_access_ticket/".toHttpUrl().newBuilder()
            .apply {
                addQueryParameter("aid", "1128")
                addQueryParameter("client_key", ClientKey)
                addQueryParameter("device_platform", "android")
            }.build()
        val body = FormBody.Builder().add("access_code", accessCode).add("open_id", openId).build()
        val request = Request.Builder().url(ticketUrl).post(body.singleUse())
            .header(com.lladlam.melox.core.network.RetryInterceptor.NO_RETRY_HEADER, "true")
            .header("Accept", "application/json")
            .header("User-Agent", UserAgent)
            .header("bd-ticket-guard-version", "1")
            .header("bd-ticket-guard-client-csr", guard.csrB64)
            .build()
        writes.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("汽水音乐换票失败：HTTP ${response.code}")
            val raw = response.header("bd-ticket-guard-server-data")
                ?: throw IOException("汽水音乐未下发授权证书")
            val server = JSONObject(String(Base64.decode(raw, Base64.DEFAULT)))
            val ticket = server.optString("ticket")
            val tsSign = server.optString("ts_sign")
            val certRaw = server.optString("client_cert")
            if (ticket.isBlank() || tsSign.isBlank() || certRaw.isBlank()) throw IOException("汽水音乐授权证书不完整")
            // 证书可能是 PEM 原文，也可能已经是 base64(PEM)；统一成 base64(PEM)。
            val certB64 = if (certRaw.contains("-----BEGIN")) {
                Base64.encodeToString(certRaw.toByteArray(), Base64.NO_WRAP)
            } else {
                certRaw
            }
            CarCredential(
                ticket = ticket,
                guardTsSign = tsSign,
                guardCert = certB64,
                privateKeyB64 = guard.privateKeyB64,
                openId = openId,
                accessCode = accessCode,
                expiresAt = expiresAtOf(access.opt("expires_time")),
            )
        }
    }

    /**
     * 读账号资料，用来在登录成功后显示昵称（同时验证 ticket 链路可用）。
     * ⚠ 业务接口在 **open.douyin.com** 且是 **POST JSON**（只有 access/code/get 走 open.qishui.com + query），
     *   这里曾写成 open.qishui.com 的 GET，导致登录后昵称一直取不到。
     */
    /** 账号资料：id / nickname / 头像（服务端下发的完整签名 URL，可直接加载）。 */
    data class CarProfile(val id: String, val nickname: String, val avatarUrl: String?)

    suspend fun profile(credential: CarCredential, deviceId: String): CarProfile = withContext(Dispatchers.IO) {
        val url = "https://open.douyin.com$Prefix/me/info/".toHttpUrl().newBuilder()
            .apply { platformParams(deviceId).forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val builder = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", UserAgent)
            .header("Content-Type", "application/json")
        guardHeaders(credential, "/me/info/").forEach { (k, v) -> builder.header(k, v) }
        val payload = JSONObject().put("common_params", JSONObject().put("user_id", credential.openId))
        builder.post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        http.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("汽水音乐读取账号失败：HTTP ${response.code}")
            val text = response.body.string()
            val json = runCatching { JSONObject(text) }.getOrElse { throw IOException("汽水音乐返回了无法解析的账号数据") }
            val data = json.optJSONObject("data")?.optJSONObject("data") ?: json.optJSONObject("data") ?: json
            val user = data.optJSONObject("my_info") ?: data
            val nickname = user.optString("nickname")
            val id = user.opt("id")?.toString().orEmpty()
            // 头像：me/info 的头像字段是**对象**（对齐 node auth.cjs getUser）：
            //   user.medium_avatar_url / avatar_url / thumb_avatar_url → { urls:[完整签名 https URL] }。
            // 之前误读成 user.avatar 字符串，导致一直拿不到。
            fun avatarFrom(value: Any?): String? {
                val arr = when (value) {
                    is JSONObject -> value.optJSONArray("urls")
                    is String -> return value.takeIf { it.startsWith("https://") }
                    else -> null
                }
                return (0 until (arr?.length() ?: 0)).mapNotNull { arr?.optString(it) }
                    .firstOrNull { it.startsWith("https://") }
            }
            val avatarUrl = listOf("medium_avatar_url", "avatar_url", "thumb_avatar_url", "avatar")
                .map { user.opt(it) }.firstNotNullOfOrNull { avatarFrom(it) }
            CarProfile(id, nickname, avatarUrl)
        }
    }

    /** 生成一次性授权材料：新 P-256 密钥对 + 对应 CSR（DER 手工拼装，见 [buildCsr]）。 */
    fun createGuard(): Guard {
        val generator = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }
        val keyPair = generator.generateKeyPair()
        val privateB64 = Base64.encodeToString(keyPair.private.encoded, Base64.NO_WRAP)
        val csrDer = buildCsr(keyPair)
        val pem = buildString {
            append("-----BEGIN CERTIFICATE REQUEST-----\n")
            append(Base64.encodeToString(csrDer, Base64.NO_WRAP).chunked(64).joinToString("\n"))
            append("\n-----END CERTIFICATE REQUEST-----\n")
        }
        return Guard(privateB64, Base64.encodeToString(pem.toByteArray(), Base64.NO_WRAP))
    }

    /** 业务请求的签名头：req_sign 覆盖 `ticket=..&path=..&timestamp=..`。 */
    fun guardHeaders(credential: CarCredential, path: String): Map<String, String> {
        val timestamp = System.currentTimeMillis() / 1000
        val content = "ticket=${credential.ticket}&path=$Prefix$path&timestamp=$timestamp"
        val key = KeyFactory.getInstance("EC")
            .generatePrivate(PKCS8EncodedKeySpec(Base64.decode(credential.privateKeyB64, Base64.DEFAULT)))
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(key); update(content.toByteArray()); sign()
        }
        val data = JSONObject()
            .put("ts_sign", credential.guardTsSign)
            .put("req_content", "ticket,path,timestamp")
            .put("req_sign", Base64.encodeToString(signature, Base64.NO_WRAP))
            .put("timestamp", timestamp)
        return mapOf(
            "access-token" to credential.ticket,
            "bd-ticket-guard-version" to "1",
            "bd-ticket-guard-client-cert" to credential.guardCert,
            "bd-ticket-guard-client-data" to Base64.encodeToString(data.toString().toByteArray(), Base64.NO_WRAP),
        )
    }

    private fun getJson(url: okhttp3.HttpUrl, action: String, oneShot: Boolean = false): JSONObject {
        val request = Request.Builder().url(url).header("Accept", "application/json").header("User-Agent", UserAgent).apply {
            if (oneShot) header(com.lladlam.melox.core.network.RetryInterceptor.NO_RETRY_HEADER, "true")
        }.build()
        val sent = java.util.concurrent.atomic.AtomicBoolean()
        val transport = if (!oneShot) http else writes.newBuilder().addNetworkInterceptor { chain ->
            if (!sent.compareAndSet(false, true)) throw IOException("汽水授权不能重发")
            chain.proceed(chain.request())
        }.build()
        transport.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("$action 失败：HTTP ${response.code}")
            val text = response.body.string()
            return runCatching { JSONObject(text) }.getOrElse { throw IOException("$action 返回了无法解析的数据") }
        }
    }

    /** 出码/查询码都用同一套参数；`app_identity` 与 `signature` 是车机客户端的固定值。 */
    private fun qrParams(): List<Pair<String, String>> = listOf(
        "aid" to "1128",
        "client_key" to ClientKey,
        "scope" to "user_info,luna.openapi.platform.interaction,luna.openapi.platform.me_tab,luna.commerce.openapi_platform.vip_info",
        "state" to "",
        "next" to "",
        "jump_type" to "native",
        "optional_scope_check" to "",
        "optional_scope_uncheck" to "",
        "customize_params" to """{"source":"pc_auth","not_skip_confirm":"true"}""",
        "source_from" to "native",
        "device_platform" to "android",
        "app_identity" to appIdentity(),
        "signature" to CarSignature,
    )

    internal fun platformParams(deviceId: String): List<Pair<String, String>> = listOf(
        "aid" to "765213", "app_id" to "765213", "app_name" to "byte_autoservice_lite",
        "version_code" to "100010", "version_name" to "1.0.10", "channel" to "bydSong",
        "sdk_aid" to "753999", "caller_name" to "luna_open_sdk", "sdk_version_code" to "100000100",
        "sdk_version_name" to "0.0.1", "sdk_channel" to "Test", "vehicle_type" to "BYD",
        "device_brand" to "BYD", "device_type" to "BYD", "device_platform" to "android",
        "resolution" to "1920x1080", "os_version" to "13", "ac" to "wifi",
        "device_id" to deviceId, "did" to deviceId, "iid" to deviceId,
        "vehicle_id" to "qishui-$deviceId",
        "_timestamp" to (System.currentTimeMillis() / 1000).toString(),
        "_nonce" to ((System.nanoTime() ushr 8) and 0xFFFF).toString(),
    )

    private fun expiresAtOf(raw: Any?): Long {
        val value = (raw as? Number)?.toLong() ?: 0L
        return when {
            value > 1_000_000_000_000L -> value
            value > 1_000_000_000L -> value * 1000
            value > 0 -> System.currentTimeMillis() + value * 1000
            else -> System.currentTimeMillis() + 6 * 3_600_000L
        }
    }

    private fun appIdentity(): String =
        MessageDigest.getInstance("MD5").digest("com.luna.music.car".toByteArray())
            .joinToString("") { "%02x".format(it) }

    /**
     * 手写 PKCS#10：Subject = CN=bd-ticket-guard，算法 ecdsa-with-SHA256。
     * 服务端只校验结构与签名，所以不必引入 BouncyCastle。
     */
    private fun buildCsr(keyPair: java.security.KeyPair): ByteArray {
        fun der(tag: Int, vararg values: ByteArray): ByteArray {
            val value = if (values.isEmpty()) ByteArray(0) else values.reduce { a, b -> a + b }
            val length = when {
                value.size < 128 -> byteArrayOf(value.size.toByte())
                value.size < 256 -> byteArrayOf(0x81.toByte(), value.size.toByte())
                else -> byteArrayOf(0x82.toByte(), (value.size shr 8).toByte(), (value.size and 0xFF).toByte())
            }
            return byteArrayOf(tag.toByte()) + length + value
        }
        fun rdn(oidId: Int, value: String): ByteArray = der(
            0x31,
            der(0x30, der(0x06, byteArrayOf(0x55, 0x04, oidId.toByte())), der(0x0C, value.toByteArray())),
        )
        val subject = der(0x30, rdn(3, "bd-ticket-guard"), rdn(11, ""), rdn(10, ""))
        val info = der(
            0x30,
            der(0x02, byteArrayOf(0)),
            subject,
            keyPair.public.encoded,
            der(0xA0),
        )
        // 1.2.840.10045.4.3.2 = ecdsa-with-SHA256
        val algorithm = der(0x30, der(0x06, byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0xCE.toByte(), 0x3D, 0x04, 0x03, 0x02)))
        val signature = Signature.getInstance("SHA256withECDSA").run {
            initSign(keyPair.private); update(info); sign()
        }
        return der(0x30, info, algorithm, der(0x03, byteArrayOf(0) + signature))
    }

    private companion object {
        const val ClientKey = "aw4bbxfujo741d09"
        const val CarSignature = "cf9024ea72d9c71813238b13ea107a3d"
        const val Prefix = "/api/luna/v1/platform"
        const val UserAgent = "LunaOpenSDK/1.0.10"
    }
}
