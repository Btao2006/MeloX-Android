package com.lladlam.melox.core.lyrics

import android.content.Context
import com.lladlam.melox.core.network.MeloXNetworkAvailability
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * 共享逐字歌词库（Cloudflare Worker + D1 + R2，见 /workspace/melox-shared-lyrics）。
 *
 * 双向都受「云控」约束：
 *  · 下载：默认开启；
 *  · 上传：只有当服务端 `UPLOAD_ENABLED=1`（`GET /v1/health` 返回 `upload:true`）时才上传，
 *    所以关掉云控就一份都不传，客户端不需要额外的本地开关。
 *
 * 所有网络调用都是尽力而为：超时、4xx、解析失败一律当作「没有」，绝不阻塞歌词显示。
 */
object MeloXSharedLyrics {
    private const val BaseUrl = "https://mapi.lladlam.top"
    private const val PreferencesName = "melox_shared_lyrics"
    private const val DeviceKey = "device_id"
    private const val RememberedKey = "uploaded_keys"
    private const val HealthAtKey = "health_checked_at"
    private const val UploadFlagKey = "upload_enabled"
    private const val UploadCountKey = "upload_count"

    /** 健康检查缓存多久：够短，能从云控及时关停；够长，不至于每首歌都打一次。 */
    private const val HealthTtlMs = 6L * 60L * 60L * 1000L
    private const val MaxRememberedUploads = 400
    private const val LookupTimeoutMs = 2_500L

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    /**
     * 歌词是长尾请求，不能走 [com.lladlam.melox.core.network.MeloXHttpClient.shared]——
     * 那里 20 秒 callTimeout 会连累别的请求；这里独立、超时更短，失败就当没有。
     */
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    private val lookupClient = client.newBuilder().callTimeout(LookupTimeoutMs, TimeUnit.MILLISECONDS).build()

    /** 共享库返回的版本标识，举报时要带上。 */
    data class Ref(val key: String, val contentHash: String)

    private val refs = java.util.concurrent.ConcurrentHashMap<String, Ref>()

    /** 当前设备已成功贡献的歌词数。 */
    fun uploadCount(context: Context): Int = preferences(context).getInt(UploadCountKey, 0)

    /** 某首歌在云端命中的版本引用；没有命中或没查过返回 null。 */
    fun refFor(platform: String, songId: String): Ref? = refs["$platform:$songId"]

    /** 安装级匿名设备号，服务端只存它的 SHA-256。 */
    fun deviceId(context: Context): String {
        val preferences = preferences(context)
        preferences.getString(DeviceKey, null)?.let { return it }
        val generated = UUID.randomUUID().toString()
        preferences.edit().putString(DeviceKey, generated).apply()
        return generated
    }

    /** 云控是否允许上传。读缓存；过期或从未读过就现场问一次。 */
    suspend fun uploadAllowed(context: Context): Boolean {
        val preferences = preferences(context)
        val checkedAt = preferences.getLong(HealthAtKey, 0L)
        if (System.currentTimeMillis() - checkedAt in 0 until HealthTtlMs) {
            return preferences.getBoolean(UploadFlagKey, false)
        }
        val state = fetchHealth(context) ?: return preferences.getBoolean(UploadFlagKey, false)
        preferences.edit()
            .putLong(HealthAtKey, System.currentTimeMillis())
            .putBoolean(UploadFlagKey, state.upload)
            .apply()
        return state.upload
    }

    /**
     * 查询云端逐字歌词。命中返回 [LyricsDocument]（source = [LyricSource.Shared]），
     * 没有命中或网络失败返回 `null`。
     */
    suspend fun lookup(
        context: Context,
        title: String,
        artist: String,
        durationMs: Long,
        platform: String? = null,
        songId: String? = null,
    ): LyricsDocument? {
        if (title.isBlank() || durationMs <= 0L) return null
        if (!MeloXNetworkAvailability.isOnline(context)) return null
        val url = buildString {
            append(BaseUrl)
            append("/v1/lyrics?title=").append(urlEncode(title))
            append("&artist=").append(urlEncode(artist))
            append("&duration=").append(durationMs.coerceAtLeast(0L))
            if (!platform.isNullOrBlank() && !songId.isNullOrBlank()) {
                append("&platform=").append(urlEncode(platform))
                append("&songId=").append(urlEncode(songId))
            }
        }
        val body = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).header("Accept", "application/json").build()
                lookupClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) null else response.body?.string()
                }
            }.getOrNull()
        } ?: return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val document = runCatching { parseDocument(json) }.getOrNull() ?: return null
        if (document.lines.isEmpty()) return null
        val key = json.optString("key")
        val contentHash = json.optJSONArray("versions")?.optJSONObject(0)?.optString("contentHash").orEmpty()
        if (key.isNotBlank() && contentHash.isNotBlank() && !platform.isNullOrBlank() && !songId.isNullOrBlank()) {
            refs["$platform:$songId"] = Ref(key, contentHash)
        }
        android.util.Log.i(
            "MeloXSharedLyrics",
            "cloud hit: $title / $artist / ${durationMs}ms -> ${document.lines.size} lines",
        )
        return document
    }

    enum class UploadResult {
        Accepted, AlreadyShared, AlreadyUploaded, Ineligible, Offline, Unavailable,
        DeviceLimit, RateLimited, InvalidTimeline, Removed, Failed,
    }

    /** Shared by manual and automatic contributions; the UI decides whether to display feedback. */
    suspend fun upload(
        context: Context,
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
        platform: String,
        songId: String,
        document: LyricsDocument,
        language: String? = null,
    ): UploadResult {
        fun finish(result: UploadResult, http: Int? = null): UploadResult {
            android.util.Log.i("MeloXSharedLyrics",
                "upload $platform:$songId source=${document.source} quality=${document.quality} " +
                    "lines=${document.lines.size} wordLines=${document.lines.count { it.contributionSyllables().isNotEmpty() }} " +
                    "result=$result http=${http ?: "-"}")
            return result
        }
        if (document.source == LyricSource.Shared) return finish(UploadResult.AlreadyShared)
        if (!document.isShareable()) return finish(UploadResult.Ineligible)
        val lines = document.lines.filter { it.text.isNotBlank() }
        val payload = runCatching {
            JSONObject()
                .put("platform", platform)
                .put("songId", songId)
                .put("title", title)
                .put("artist", artist)
                .put("album", album)
                .put("durationMs", durationMs)
                .put("language", language ?: "")
                .put(
                    "quality",
                    when (document.quality) {
                        LyricQuality.Authored -> "authored"
                        LyricQuality.LineSynchronized -> "line"
                        else -> "word"
                    },
                )
                .put("lines", encodeLines(lines, dropSyllables = document.quality == LyricQuality.LineSynchronized))
                .toString()
        }.getOrNull() ?: return finish(UploadResult.Failed)

        // Old keys did not identify the timeline: a previously posted LRC could block its YRC upgrade.
        val remember = "v2:" + java.security.MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        if (remembered(context).contains(remember)) return finish(UploadResult.AlreadyUploaded)
        if (!MeloXNetworkAvailability.isOnline(context)) return finish(UploadResult.Offline)
        if (!uploadAllowed(context)) return finish(UploadResult.Unavailable)

        var httpCode: Int? = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$BaseUrl/v1/lyrics")
                    .header("x-melox-device", deviceId(context))
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                client.newCall(request).execute().use { response ->
                    httpCode = response.code
                    val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                    when {
                        response.isSuccessful && json?.optBoolean("hidden") == true -> UploadResult.Removed
                        response.isSuccessful && json?.optBoolean("accepted") == true -> UploadResult.Accepted
                        else -> when (json?.optString("error")) {
                            "device_limit" -> UploadResult.DeviceLimit
                            "ip_limit", "rate_limited" -> UploadResult.RateLimited
                            "upload_disabled" -> UploadResult.Unavailable
                            "invalid_payload", "too_large" -> UploadResult.InvalidTimeline
                            "blocked", "removed" -> UploadResult.Removed
                            else -> UploadResult.Failed
                        }
                    }
                }
            }.getOrElse { error ->
                if (error is kotlinx.coroutines.CancellationException) throw error
                UploadResult.Failed
            }
        }
        if (result == UploadResult.Accepted) {
            remember(context, remember)
            val preferences = preferences(context)
            preferences.edit().putInt(UploadCountKey, preferences.getInt(UploadCountKey, 0) + 1).apply()
        }
        return finish(result, httpCode)
    }

    /** 撤回本设备的全部投稿；返回撤回条数，失败返回 null。 */
    suspend fun withdraw(context: Context): Int? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("$BaseUrl/v1/me")
                .header("x-melox-device", deviceId(context))
                .delete()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val json = JSONObject(response.body?.string().orEmpty())
                if (json.optBoolean("ok", false)) {
                    preferences(context).edit().putInt(UploadCountKey, 0).apply()
                    json.optInt("withdrawn", 0)
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    /** 标记「这版歌词属于别的歌/别的版本」，3 票后服务端自动下架该版本。 */
    suspend fun flag(context: Context, ref: Ref, reason: String = "other_version"): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("key", ref.key)
                .put("contentHash", ref.contentHash)
                .put("reason", reason)
                .toString()
            val request = Request.Builder()
                .url("$BaseUrl/v1/flag")
                .header("x-melox-device", deviceId(context))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful && runCatching {
                    JSONObject(response.body?.string().orEmpty()).optBoolean("ok", false)
                }.getOrDefault(false)
            }
        }.getOrDefault(false)
    }

    /** 服务端当前的每日限额（上传, 举报）；拿不到返回 null。 */
    suspend fun dailyLimits(context: Context): Pair<Int, Int>? {
        val state = fetchHealth(context) ?: return null
        return state.uploadPerDay to state.reportPerDay
    }

    /** 举报某个云端版本；失败静默返回 false。 */
    suspend fun report(context: Context, ref: Ref, reason: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val payload = JSONObject()
                .put("key", ref.key)
                .put("contentHash", ref.contentHash)
                .put("reason", reason)
                .toString()
            val request = Request.Builder()
                .url("$BaseUrl/v1/report")
                .header("x-melox-device", deviceId(context))
                .post(payload.toRequestBody(jsonMedia))
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful && runCatching {
                    JSONObject(response.body?.string().orEmpty()).optBoolean("ok", false)
                }.getOrDefault(false)
            }
        }.getOrDefault(false)
    }

    private data class Health(
        val upload: Boolean,
        val download: Boolean,
        val uploadPerDay: Int = 20,
        val reportPerDay: Int = 5,
    )

    private suspend fun fetchHealth(context: Context): Health? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url("$BaseUrl/v1/health").header("Accept", "application/json").build()
            lookupClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val json = JSONObject(response.body?.string().orEmpty())
                val limits = json.optJSONObject("limits")
                Health(
                    upload = json.optBoolean("upload", false),
                    download = json.optBoolean("download", true),
                    uploadPerDay = limits?.optInt("uploadPerDay", 20) ?: 20,
                    reportPerDay = limits?.optInt("reportPerDay", 5) ?: 5,
                )
            }
        }.getOrNull()
    }

    /* ───────────────────────── 序列化 ───────────────────────── */

    private fun encodeLines(lines: List<LyricLine>, dropSyllables: Boolean = false): JSONArray {
        val array = JSONArray()
        for (line in lines) {
            val item = JSONObject()
                .put("t", line.timeMs)
                .put("text", line.text)
            line.durationMs?.let { item.put("d", it) }
            val timed = if (dropSyllables) emptyList() else line.contributionSyllables()
            if (timed.isNotEmpty()) {
                val syllables = JSONArray()
                for (syllable in timed) {
                    syllables.put(
                        JSONObject()
                            .put("x", syllable.text)
                            .put("t", syllable.startTimeMs)
                            .put("e", syllable.endTimeMs),
                    )
                }
                item.put("s", syllables)
            }
            line.translation?.takeIf { it.isNotBlank() }?.let { item.put("tr", it) }
            line.romanization?.takeIf { it.isNotBlank() }?.let { item.put("ro", it) }
            array.put(item)
        }
        return array
    }

    private fun parseDocument(json: JSONObject): LyricsDocument {
        val array = json.optJSONArray("lines") ?: JSONArray()
        val lines = ArrayList<LyricLine>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val text = item.optString("text")
            if (text.isBlank()) continue
            val syllables = buildList {
                val raw = item.optJSONArray("s")
                if (raw != null) {
                    for (position in 0 until raw.length()) {
                        val syllable = raw.optJSONObject(position) ?: continue
                        val value = syllable.optString("x")
                        val start = syllable.optLong("t", -1L)
                        val end = syllable.optLong("e", -1L)
                        if (value.isBlank() || start < 0L || end <= start) continue
                        add(LyricSyllable(text = value, startTimeMs = start, endTimeMs = end))
                    }
                }
            }
            lines += LyricLine(
                timeMs = item.optLong("t", 0L),
                durationMs = item.optLong("d", -1L).takeIf { it > 0L },
                text = text,
                syllables = syllables,
                translation = item.optString("tr").takeIf { it.isNotBlank() },
                romanization = item.optString("ro").takeIf { it.isNotBlank() },
                timingKind = if (syllables.isEmpty()) LyricTimingKind.LineSynchronized else LyricTimingKind.Precise,
            )
        }
        if (lines.isEmpty()) return LyricsDocument(emptyList())
        val quality = when (json.optString("quality")) {
            "authored" -> LyricQuality.Authored
            "line" -> LyricQuality.LineSynchronized
            else -> LyricQuality.WordSynchronized
        }
        return LyricsDocument(
            lines = lines,
            source = LyricSource.Shared,
            quality = quality,
            pseudoTimingAllowed = false,
        )
    }

    /* ───────────────────────── 去重 & 杂项 ───────────────────────── */

    private fun remembered(context: Context): Set<String> =
        preferences(context).getStringSet(RememberedKey, emptySet()) ?: emptySet()

    private fun remember(context: Context, key: String) {
        val current = remembered(context).toMutableSet()
        current += key
        val trimmed = if (current.size <= MaxRememberedUploads) {
            current
        } else {
            current.toList().takeLast(MaxRememberedUploads).toSet()
        }
        preferences(context).edit().putStringSet(RememberedKey, trimmed).apply()
    }

    private fun preferences(context: Context) =
        context.applicationContext.getSharedPreferences(PreferencesName, Context.MODE_PRIVATE)

    private fun urlEncode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
