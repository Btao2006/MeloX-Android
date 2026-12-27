package com.lladlam.melox.core.audio

import android.util.Log
import com.lladlam.melox.core.account.NeteaseSessionStore
import com.lladlam.melox.core.remoteconfig.MeloXHotStrategies
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class NeteasePlaybackSource(
    val url: String,
    val bitrate: Int?,
    val format: String?,
    val quality: MusicQuality?,
)

class NeteasePlaybackUnavailableException(
    message: String,
    cause: Throwable? = null,
    /**
     * 官方接口这一侧到底看到了什么（版权位 / 会员位 / 每档音质的返回码）。
     *
     * 不带这个字段时，上层只能把「会员、无版权、只有试听、没有 url」全部混成一句
     * 「暂无可播放音源」，用户无法判断该去开会员还是换音源。见 [NeteasePlaybackDetail]。
     */
    val detail: NeteasePlaybackDetail? = null,
) : MeloXPlaybackUnavailableException(message, cause)

/**
 * `/api/v3/song/detail` 的 `privileges[0]` —— 网易云自己对「这首能不能播」的判断。
 *
 * 字段含义（按官方接口实际返回整理）：
 *  · [st]      < 0 表示资源已不可用（无版权 / 下架），是最硬的「播不了」证据；
 *  · [fee]     0 免费 / 1 需要会员 / 4 需要购买数字专辑 / 8 低音质免费；
 *  · [payed]   是否已付费（购买专辑后为 true）；
 *  · [pl]      可播放的最高码率，0 表示完全不可播；
 *  · [maxbr]   该曲最高码率（不等于有权限）。
 */
data class NeteasePrivilege(
    val st: Int? = null,
    val fee: Int? = null,
    val payed: Boolean? = null,
    val pl: Int? = null,
    val dl: Int? = null,
    val maxbr: Int? = null,
    val flag: Int? = null,
)

/** 某一档音质实际请求到的结果。 */
data class NeteaseQualityAttempt(
    val level: String,
    val code: Int? = null,
    val fee: Int? = null,
    val payed: Boolean? = null,
    val hasUrl: Boolean = false,
    val preview: Boolean = false,
    val bitrate: Int? = null,
    val error: String? = null,
)

/** 官方链路的一次完整失败快照。 */
data class NeteasePlaybackDetail(
    val loggedIn: Boolean,
    val privilege: NeteasePrivilege? = null,
    val availability: SongAudioAvailability? = null,
    val attempts: List<NeteaseQualityAttempt> = emptyList(),
    /** 请求的音质档位（用户选择），用于解释「档位不存在」还是「档位没权限」。 */
    val requestedQuality: String? = null,
)

/**
 * Android port of the quality-sensitive parts of MeloX NeteaseAPI.
 *
 * The fallback order, level names, FLAC encodeType and sky/c51 handling mirror
 * the Swift implementation. A real MUSIC_U session is preserved for every
 * candidate request; logged-in playback never falls back to anonymous outer-url.
 */
class NeteaseQualityClient(
    private val cookieProvider: () -> String = { "" },
    private val httpClient: OkHttpClient = com.lladlam.melox.core.network.MeloXHttpClient.shared,
) {
    // 设备身份由进程级单例提供（2026-11-30）：修复前每个实例各自随机、每次启动换新。
    private val deviceId: String get() = com.lladlam.melox.core.network.NeteaseDeviceIdentity.deviceId

    suspend fun audioAvailability(songId: Long): SongAudioAvailability =
        withContext(Dispatchers.IO) { audioAvailabilityBlocking(songId) }

    fun audioAvailabilityBlocking(songId: Long): SongAudioAvailability =
        audioSnapshotBlocking(songId).availability

    /**
     * 一次 `/api/v3/song/detail` 同时拿到「有哪些音质」和「版权权限位」。
     *
     * 拆成两个请求会多一次往返，而这两个信息本来就在同一个响应里：`songs[0]` 带
     * `l/m/h/sq/hr/je/sk/jm`，`privileges[0]` 带 `st/fee/payed/pl`。失败诊断两者都缺不了。
     */
    internal fun audioSnapshotBlocking(songId: Long): NeteaseAudioSnapshot {
        if (songId <= 0L) return NeteaseAudioSnapshot(SongAudioAvailability.Unknown, null)
        return runCatching {
            val songs = JSONArray().put(JSONObject().put("id", songId))
            val response = eapi(
                uri = "/api/v3/song/detail",
                data = JSONObject().put("c", songs.toString()),
            )
            val availability = parseAvailability(response, songId)
            val privilege = response.optJSONArray("privileges")
                ?.optJSONObject(0)
                ?.let(::parsePrivilege)
            NeteaseAudioSnapshot(availability, privilege)
        }.getOrElse { error ->
            if (error is kotlinx.coroutines.CancellationException) throw error
            Log.w(TAG, "Audio details unavailable: song=$songId reason=${error.javaClass.simpleName}")
            NeteaseAudioSnapshot(SongAudioAvailability.Unknown, null)
        }
    }

    fun playbackSourceBlocking(
        songId: Long,
        requestedQuality: MusicQuality,
    ): NeteasePlaybackSource {
        val currentCookie = cookieProvider()
        val loggedIn = NeteaseSessionStore.containsMusicU(currentCookie)
        val snapshot = audioSnapshotBlocking(songId)
        val availability = snapshot.availability
        var lastError: Throwable? = null
        var retryableError: Throwable? = null
        var serverReportedUnavailable = false
        // 每档音质各自的结果。失败时它就是「为什么」的唯一证据：哪一档返回了什么码、
        // 是不是只有试听、有没有 url。以前这些信息只留一个 lastError，全部丢失。
        val attempts = mutableListOf<NeteaseQualityAttempt>()
        // Signed `compat` strategy: cap the request at 高品质 so lossless and
        // immersive endpoints can be abandoned remotely.
        val effectiveQuality = if (MeloXHotStrategies.neteaseCompatMode()) {
            if (requestedQuality.ordinal > MusicQuality.High.ordinal) MusicQuality.High else requestedQuality
        } else {
            requestedQuality
        }
        val candidates = effectiveQuality.playbackCandidates(availability)
        if (availability.isKnown && candidates.isEmpty()) {
            serverReportedUnavailable = true
        }

        for (candidate in candidates) {
            var attempt = NeteaseQualityAttempt(level = candidate.apiLevel)
            var responseReceived = false
            try {
                val payload = JSONObject()
                    .put("ids", "[$songId]")
                    .put("level", candidate.apiLevel)
                    .put("encodeType", "flac")
                if (candidate.requiresImmersiveType) {
                    payload.put("immerseType", "c51")
                }

                val response = eapi(
                    uri = "/api/song/enhance/player/url/v1",
                    data = payload,
                    authenticated = loggedIn,
                    cookieHeaderOverride = currentCookie.takeIf(String::isNotBlank),
                    clientOsOverride = "pc".takeIf { candidate == MusicQuality.Dolby },
                )
                responseReceived = true
                val sources = response.optJSONArray("data")
                if (sources == null) {
                    val error = IOException("网易云音频接口响应缺少 data")
                    retryableError = retryableError ?: error
                    attempts += attempt.copy(error = error.message)
                    continue
                }
                val source = (0 until sources.length())
                    .asSequence()
                    .mapNotNull(sources::optJSONObject)
                    .firstOrNull { responseSongId(it) == songId }
                if (source == null) {
                    serverReportedUnavailable = true
                    val error = IOException("no source for ${candidate.apiLevel}")
                    lastError = error
                    attempts += attempt.copy(error = error.message)
                    continue
                }
                attempt = attempt.copy(
                    code = source.optIntOrNull("code"),
                    fee = source.optIntOrNull("fee"),
                    payed = source.optBooleanLoose("payed"),
                    hasUrl = isUsableHttpUrl(source.optString("url")),
                    preview = isPreviewSource(source),
                    bitrate = source.optInt("br").takeIf { it > 0 },
                )
                val sourceCode = attempt.code
                if (sourceCode == 408 || sourceCode == 429 || sourceCode != null && sourceCode in 500..599) {
                    val error = IOException("网易云音频接口暂时不可用：$sourceCode")
                    retryableError = retryableError ?: error
                    attempts += attempt.copy(error = error.message)
                    continue
                }
                if (sourceCode != null && sourceCode != 200) {
                    serverReportedUnavailable = true
                    attempts += attempt.copy(error = "网易云未授权此音频响应：$sourceCode")
                    continue
                }
                if (attempt.preview) {
                    serverReportedUnavailable = true
                    val error = IOException("网易云返回试听音源 ${candidate.apiLevel}")
                    lastError = error
                    attempts += attempt.copy(error = error.message)
                    continue
                }
                val rawUrl = source.optString("url").takeIf(::isUsableHttpUrl)
                if (rawUrl == null) {
                    serverReportedUnavailable = true
                    val error = IOException("no URL for ${candidate.apiLevel}")
                    lastError = error
                    attempts += attempt.copy(error = error.message)
                    continue
                }

                val actual = resolvedQuality(source, candidate)

                val levelPresent = !source.isNull("level") && source.optString("level").isNotBlank()
                Log.i(
                    TAG,
                    "Playback quality resolved: song=$songId requested=${requestedQuality.apiLevel} candidate=${candidate.apiLevel} actual=${actual?.apiLevel ?: "unknown"} bitrate=${source.optInt("br")} " +
                        "levelPresent=$levelPresent detailKnown=${availability.isKnown}",
                )
                return NeteasePlaybackSource(
                    url = secureUrl(rawUrl),
                    bitrate = source.optInt("br").takeIf { it > 0 },
                    format = source.optString("type").takeIf(String::isNotBlank),
                    quality = actual,
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (!responseReceived) retryableError = retryableError ?: error
                attempts += attempt.copy(error = error.message?.take(MAX_DETAIL_CHARS))
                lastError = error
            }
        }

        terminalPlaybackFailure(
            loggedIn = loggedIn,
            serverReportedUnavailable = serverReportedUnavailable,
            retryableError = retryableError,
            requestedQuality = requestedQuality,
            lastError = lastError,
            detail = NeteasePlaybackDetail(
                loggedIn = loggedIn,
                privilege = snapshot.privilege,
                availability = availability,
                attempts = attempts,
                requestedQuality = requestedQuality.apiLevel,
            ),
        )?.let { throw it }

        Log.w(TAG, "Playback quality fallback: song=$songId requested=${requestedQuality.apiLevel} actual=unknown authenticated=false")
        return NeteasePlaybackSource(
            url = "https://music.163.com/song/media/outer/url?id=$songId",
            bitrate = null,
            format = null,
            quality = null,
        )
    }

    internal companion object {
        const val TAG = "MeloXQuality"

        fun terminalPlaybackFailure(
            loggedIn: Boolean,
            serverReportedUnavailable: Boolean,
            requestedQuality: MusicQuality,
            lastError: Throwable?,
            detail: NeteasePlaybackDetail? = null,
            retryableError: Throwable? = null,
        ): IOException? = when {
            // 后续档位无源不能覆盖前面需要重试的错误。
            retryableError != null -> IOException(
                "网易云音质协商未完成，可重试：${retryableError.message?.take(MAX_DETAIL_CHARS) ?: "网络异常"}",
                retryableError,
            )
            serverReportedUnavailable -> NeteasePlaybackUnavailableException(
                "网易云未返回可播放的 ${requestedQuality.title} 音源，且 MeloX 降级链路也没有可用资源",
                lastError,
                detail,
            )
            // 接口层失败（HTTP 403 / 超时 / 空响应）：仍然保持「可重试」语义，不改成
            // 不可播放异常 —— 否则整队会被跳过。但把真实原因写进 message，用户至少能看到
            // 是网络问题而不是「没有音源」。
            loggedIn -> IOException(
                "网易云音频接口请求失败：${lastError?.message?.take(MAX_DETAIL_CHARS) ?: "未知原因"}",
                lastError,
            )
            else -> null
        }

        private const val MAX_DETAIL_CHARS = 160

        fun resolvedQuality(source: JSONObject, candidate: MusicQuality): MusicQuality? {
            MusicQuality.fromApiLevel(source.optString("level").trim().lowercase())?.let { return it }
            if (candidate == MusicQuality.Dolby) {
                throw IOException("网易云未确认杜比全景声音质")
            }
            return null
        }

        private fun responseSongId(row: JSONObject): Long? = when (val value = row.opt("id")) {
            is String -> value.toLongOrNull()
            is Long -> value
            is Int -> value.toLong()
            else -> null
        }

        internal fun exactDownloadRow(response: JSONObject, songId: Long): JSONObject? {
            val rows = when (val data = response.opt("data")) {
                is JSONObject -> listOf(data)
                is JSONArray -> (0 until data.length()).mapNotNull(data::optJSONObject)
                else -> emptyList()
            }
            return rows.singleOrNull { responseSongId(it) == songId }
                ?.takeIf { !it.has("code") || it.optInt("code", -1) == 200 }
        }

        fun parseAvailability(response: JSONObject, songId: Long): SongAudioAvailability {
            fun findSong(rows: JSONArray?): JSONObject? = rows?.let { entries ->
                (0 until entries.length()).asSequence()
                    .mapNotNull(entries::optJSONObject)
                    .firstOrNull { responseSongId(it) == songId }
            }

            val song = findSong(response.optJSONArray("songs")) ?: return SongAudioAvailability.Unknown
            val privilege = findSong(response.optJSONArray("privileges"))
            val embeddedPrivilege = song.optJSONObject("privilege")

            fun maxQuality(privilege: JSONObject?): MusicQuality? {
                if (privilege == null) return null
                val level = privilege.optString("playMaxBrLevel").takeUnless { it.isBlank() || it == "null" }
                    ?: privilege.optString("maxBrLevel")
                return MusicQuality.fromApiLevel(level)
            }

            fun resource(key: String): SongAudioResource? {
                val value = song.optJSONObject(key) ?: return null
                return SongAudioResource(
                    bitrate = value.optInt("br").takeIf { it > 0 },
                    sampleRate = value.optInt("sr").takeIf { it > 0 },
                    size = value.optLong("size").takeIf { it > 0L },
                )
            }

            val keys = listOf("l", "m", "h", "sq", "hr", "je", "sk", "jm", "dl")
            val privilegeFlags = (privilege?.optInt("flag") ?: 0).coerceAtLeast(0) or
                (embeddedPrivilege?.optInt("flag") ?: 0).coerceAtLeast(0)
            val maxQuality = maxQuality(privilege) ?: maxQuality(embeddedPrivilege)

            return SongAudioAvailability(
                standard = resource("l"),
                medium = resource("m"),
                high = resource("h"),
                lossless = resource("sq"),
                hiResolution = resource("hr"),
                highDefinitionSurround = resource("je"),
                immersiveSurround = resource("sk"),
                ultraClearMaster = resource("jm"),
                dolby = resource("dl"),
                privilegeFlags = privilegeFlags,
                isKnown = keys.any(song::has) || maxQuality != null,
                maxQuality = maxQuality,
            )
        }

        /** NetEase may return a valid HTTP URL for a 30-second preview. */
        fun isPreviewSource(source: JSONObject): Boolean {
            val freeTrialInfo = source.opt("freeTrialInfo")
            if (freeTrialInfo != null && freeTrialInfo != JSONObject.NULL) {
                when (freeTrialInfo) {
                    is JSONObject -> if (freeTrialInfo.length() > 0) return true
                    is JSONArray -> if (freeTrialInfo.length() > 0) return true
                    is String -> if (freeTrialInfo.isNotBlank() && freeTrialInfo != "null") return true
                }
            }
            val privilege = source.optJSONObject("freeTrialPrivilege") ?: return false
            return privilege.optBoolean("resConsumable", false) ||
                privilege.optBoolean("userConsumable", false) ||
                privilege.optInt("listenType", 0) > 0
        }
    }

    fun downloadSourceBlocking(
        songId: Long,
        requestedQuality: MusicQuality,
    ): NeteasePlaybackSource {
        val expected = cookieProvider()
        val availability = audioAvailabilityBlocking(songId)
        val loggedIn = NeteaseSessionStore.containsMusicU(expected)
        fun checkCurrent() = check(cookieProvider() == expected) { "网易云账号已切换" }
        var lastError: Throwable? = null
        for (candidate in requestedQuality.playbackCandidates(availability)) {
            checkCurrent()
            try {
                val payload = JSONObject()
                    .put("id", songId)
                    .put("level", candidate.apiLevel)
                if (candidate.requiresImmersiveType) payload.put("immerseType", "c51")
                val response = eapi(
                    uri = "/api/song/enhance/download/url/v1",
                    data = payload,
                    authenticated = loggedIn,
                    cookieHeaderOverride = expected,
                    clientOsOverride = "pc".takeIf { candidate == MusicQuality.Dolby },
                )
                checkCurrent()
                val data = exactDownloadRow(response, songId) ?: throw IOException("download route returned no matching source")
                if (isPreviewSource(data)) throw IOException("网易云返回试听下载音源")
                val rawUrl = data.optString("url").takeIf(::isUsableHttpUrl)
                    ?: throw IOException("download route returned no URL")
                val actual = resolvedQuality(data, candidate)
                return NeteasePlaybackSource(
                    url = secureUrl(rawUrl),
                    bitrate = data.optInt("br").takeIf { it > 0 },
                    format = data.optString("type").takeIf(String::isNotBlank),
                    quality = actual,
                )
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                lastError = error
            }
        }
        // Upstream DownloadStore falls back to the ordinary playback source when
        // the account-specific download route is unavailable.
        checkCurrent()
        return runCatching { playbackSourceBlocking(songId, requestedQuality).also { checkCurrent() } }
            .getOrElse { throw IOException("无法取得下载音源", lastError ?: it) }
    }

    private fun parsePrivilege(privilege: JSONObject): NeteasePrivilege = NeteasePrivilege(
        st = privilege.optIntOrNull("st"),
        fee = privilege.optIntOrNull("fee"),
        payed = privilege.optBooleanLoose("payed"),
        pl = privilege.optIntOrNull("pl"),
        dl = privilege.optIntOrNull("dl"),
        maxbr = privilege.optIntOrNull("maxbr"),
        flag = privilege.optIntOrNull("flag"),
    )

    private fun eapi(
        uri: String,
        data: JSONObject,
        authenticated: Boolean? = null,
        cookieHeaderOverride: String? = null,
        clientOsOverride: String? = null,
    ): JSONObject {
        val timestampMillis = System.currentTimeMillis()
        val cookieHeader = cookieHeaderOverride ?: cookieProvider()
        val cookies = NeteaseSessionStore.parseCookie(cookieHeader)
        val useAuthenticatedSession = authenticated
            ?: NeteaseSessionStore.containsMusicU(cookieHeader)

        val header = if (useAuthenticatedSession) {
            authenticatedEapiHeader(cookies, timestampMillis)
        } else {
            JSONObject()
                .put("os", com.lladlam.melox.core.network.NeteaseDeviceIdentity.OS)
                .put("appver", com.lladlam.melox.core.network.NeteaseDeviceIdentity.APP_VERSION)
                .put("osver", com.lladlam.melox.core.network.NeteaseDeviceIdentity.OS_VERSION)
                .put("buildver", com.lladlam.melox.core.network.NeteaseDeviceIdentity.BUILD_VERSION)
                .put("channel", com.lladlam.melox.core.network.NeteaseDeviceIdentity.CHANNEL)
                .put("requestId", "${timestampMillis}_0000")
                .put("__csrf", "")
        }

        clientOsOverride?.let { header.put("os", it) }

        val requestData = JSONObject(data.toString())
            .put("header", header)
            .put("e_r", false)
        val json = requestData.toString()
        val digest = md5Hex("nobody${uri}use${json}md5forencrypt")
        val encryptedPayload = "$uri-36cd479b6b5-$json-36cd479b6b5-$digest"
        val params = aesEcbEncrypt(
            encryptedPayload.toByteArray(Charsets.UTF_8),
            "e82ckenh8dichen8".toByteArray(Charsets.UTF_8),
        ).toHexUppercase()

        val path = uri.replace("/api/", "/eapi/")
        val requestBuilder = Request.Builder()
            .url("https://interface.music.163.com$path")
            .header("User-Agent", com.lladlam.melox.core.network.NeteaseDeviceIdentity.USER_AGENT)
            .header("Accept", "*/*")

        if (useAuthenticatedSession || clientOsOverride != null) {
            requestBuilder.header("Cookie", encodedCookieHeader(header))
        }

        val request = requestBuilder
            .post(FormBody.Builder().add("params", params).build())
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                throw IOException("网易云请求失败：HTTP ${response.code}")
            }
            if (body.isBlank()) throw IOException("网易云返回了空响应")
            val result = JSONObject(body)
            val code = result.optInt("code", response.code)
            if (code !in 200..299) {
                val message = result.optString("message")
                    .ifBlank { result.optString("msg") }
                    .ifBlank { "请求失败" }
                throw IOException("网易云请求失败（$code）：$message")
            }
            return result
        }
    }

    private fun authenticatedEapiHeader(
        cookies: Map<String, String>,
        timestampMillis: Long,
    ): JSONObject {
        val header = JSONObject()
            .put("osver", cookies["osver"] ?: com.lladlam.melox.core.network.NeteaseDeviceIdentity.OS_VERSION)
            .put("deviceId", cookies["deviceId"] ?: deviceId)
            .put("os", cookies["os"] ?: com.lladlam.melox.core.network.NeteaseDeviceIdentity.OS)
            .put("appver", cookies["appver"] ?: com.lladlam.melox.core.network.NeteaseDeviceIdentity.APP_VERSION)
            .put("versioncode", cookies["versioncode"] ?: com.lladlam.melox.core.network.NeteaseDeviceIdentity.VERSION_CODE)
            .put("mobilename", cookies["mobilename"] ?: "")
            .put("buildver", cookies["buildver"] ?: com.lladlam.melox.core.network.NeteaseDeviceIdentity.BUILD_VERSION)
            .put("resolution", cookies["resolution"] ?: com.lladlam.melox.core.network.NeteaseDeviceIdentity.RESOLUTION)
            .put("__csrf", cookies["__csrf"] ?: "")
            .put("channel", cookies["channel"] ?: "distribution")
            .put("requestId", "${timestampMillis}_${randomDigits(4)}")
        cookies["MUSIC_U"]?.takeIf(String::isNotBlank)?.let { header.put("MUSIC_U", it) }
        return header
    }

    private fun encodedCookieHeader(values: JSONObject): String {
        val keys = buildList {
            val iterator = values.keys()
            while (iterator.hasNext()) add(iterator.next())
        }.sorted()
        return keys.joinToString("; ") { key ->
            "${encodeURIComponent(key)}=${encodeURIComponent(values.optString(key))}"
        }
    }

    private fun secureUrl(url: String): String =
        if (url.startsWith("http://", ignoreCase = true)) {
            "https://${url.substringAfter("://")}"
        } else {
            url
        }

    private fun isUsableHttpUrl(value: String): Boolean =
        value.isNotBlank() &&
            !value.equals("null", ignoreCase = true) &&
            (value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true))

    private fun encodeURIComponent(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%21", "!")
            .replace("%27", "'")
            .replace("%28", "(")
            .replace("%29", ")")
            .replace("%7E", "~")

    private fun randomDigits(length: Int): String = buildString(length) {
        repeat(length) { append(('0'.code + SecureRandom().nextInt(10)).toChar()) }
    }

    private fun md5Hex(value: String): String =
        MessageDigest.getInstance("MD5")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun aesEcbEncrypt(data: ByteArray, key: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(data)
    }

    private fun ByteArray.toHexUppercase(): String =
        joinToString("") { "%02X".format(it) }
}

/** `/api/v3/song/detail` 一次请求里与「能不能播」有关的全部字段。 */
data class NeteaseAudioSnapshot(
    val availability: SongAudioAvailability,
    val privilege: NeteasePrivilege?,
)

/** `optInt` 无法区分「字段缺失」和「值为 0」，而诊断恰恰需要这个区别。 */
private fun JSONObject.optIntOrNull(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

/** 网易云的布尔字段在 player/url 与 song/detail 里有时是 bool、有时是 0/1、有时是字符串。 */
private fun JSONObject.optBooleanLoose(key: String): Boolean? {
    if (!has(key) || isNull(key)) return null
    return when (val value = opt(key)) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> value.equals("true", ignoreCase = true) || value == "1"
        else -> null
    }
}
